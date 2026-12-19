package com.xingbaogu.core.database.backup

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.model.backup.BackupManifest
import java.io.File
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

internal class BackupZipCodec(private val currentVersion: Int) {
    fun encode(
        zip: File,
        database: File,
        images: File,
        metadata: BackupManifest,
        verifyActive: () -> Unit = {},
    ) {
        val files = imageFiles(images)
        val checksums = files.mapValues { (_, file) -> file.sha256(verifyActive) }
        val manifest = metadata.copy(checksum = database.sha256(verifyActive)).toJson(checksums)
        val bytes = manifest.toString().toByteArray(Charsets.UTF_8)
        corruptUnless(bytes.size.toLong() <= MAX_MANIFEST, "Manifest is too large")
        zip.outputStream().use { file ->
            ZipOutputStream(file.buffered()).use { output ->
                output.putNextEntry(ZipEntry(MANIFEST))
                output.write(bytes)
                output.closeEntry()
                var remaining = MAX_EXPANDED - bytes.size
                fun write(name: String, source: File, limit: Long) {
                    output.putNextEntry(ZipEntry(name))
                    remaining -= source.inputStream().use { it.copyBounded(output, minOf(remaining, limit), verifyActive) }
                    output.closeEntry()
                }
                write(DATABASE, database, MAX_DATABASE)
                for ((name, source) in files) write("$IMAGES/$name", source, MAX_IMAGE)
                output.finish()
                output.flush()
                file.fd.sync()
            }
        }
    }

    fun decode(zip: File, stage: File, verifyActive: () -> Unit = {}): BackupManifest = try {
        corruptUnless(zip.length() in 1..MAX_ARCHIVE, "Invalid archive size")
        ZipFile(zip).use { archive ->
            val entries = readEntries(archive)
            val manifestEntry = entries[MANIFEST] ?: throw BackupFailure(AppError.CORRUPT_DATA, "Missing regular manifest")
            val bytes = java.io.ByteArrayOutputStream()
            archive.extract(manifestEntry, bytes, MAX_MANIFEST, verifyActive)
            val json = Json.parseToJsonElement(bytes.toString("UTF-8")) as? JsonObject
                ?: throw BackupFailure(AppError.CORRUPT_DATA, "Invalid manifest")
            val manifest = json.toManifest()
            requireBackup(manifest.app == "Xingbaogu" && manifest.dbVersion in 1..currentVersion,
                AppError.UNSUPPORTED_FORMAT, "Unsupported app or database version")
            corruptUnless(SHA256.matches(manifest.checksum), "Invalid database checksum")
            val imageChecksums = json["imageChecksums"]?.let {
                it as? JsonObject ?: throw BackupFailure(AppError.CORRUPT_DATA, "Invalid attachment checksums")
            }
            val imagePaths = entries.keys.filter { it.startsWith("$IMAGES/") }.map { it.removePrefix("$IMAGES/") }
            if (imageChecksums != null) {
                corruptUnless(imagePaths.toSet() == imageChecksums.keys, "Attachment manifest does not match archive")
            }
            corruptUnless(DATABASE in entries, "Missing database entry")
            var remaining = MAX_EXPANDED - manifestEntry.size
            for ((name, entry) in entries) {
                if (name == MANIFEST) continue
                val file = stage.resolve(name)
                file.parentFile!!.ensureDirectory()
                val limit = minOf(remaining, if (name == DATABASE) MAX_DATABASE else MAX_IMAGE)
                val actual = file.outputStream().use { archive.extract(entry, it, limit, verifyActive) }
                val checksum = if (name == DATABASE) manifest.checksum
                    else imageChecksums?.string(name.removePrefix("$IMAGES/"))
                if (checksum != null) corruptUnless(file.sha256(verifyActive) == checksum, "Archive checksum mismatch")
                remaining -= actual
            }
            manifest
        }
    } catch (failure: ZipException) {
        throw BackupFailure(AppError.CORRUPT_DATA, "Invalid ZIP archive", failure)
    } catch (failure: SerializationException) {
        throw BackupFailure(AppError.CORRUPT_DATA, "Invalid manifest JSON", failure)
    }

    private fun ZipFile.extract(entry: ZipEntry, output: java.io.OutputStream, limit: Long, verifyActive: () -> Unit): Long {
        val crc = CRC32()
        val size = CheckedInputStream(getInputStream(entry), crc).use { it.copyBounded(output, limit, verifyActive) }
        corruptUnless(size == entry.size && crc.value == entry.crc, "ZIP entry failed integrity check")
        return size
    }

    private fun readEntries(archive: ZipFile): Map<String, ZipEntry> {
        corruptUnless(archive.size() <= MAX_ENTRIES, "Too many backup entries")
        // Detect another application's ZIP before applying the Xingbaogu entry allowlist.
        if (archive.getEntry(MANIFEST) == null) throw BackupFailure(AppError.UNSUPPORTED_FORMAT, "Missing Xingbaogu manifest")
        val files = linkedMapOf<String, ZipEntry>()
        val seen = mutableSetOf<String>()
        for (entry in archive.entries()) {
            val name = entry.name.removeSuffix("/")
            corruptUnless(validRelativePath(name) && seen.add(name), "Invalid or duplicate backup path")
            if (entry.isDirectory) {
                corruptUnless(name == "database" || name == IMAGES || name.startsWith("$IMAGES/"), "Invalid ZIP directory")
                continue
            }
            val limit = when {
                name == MANIFEST -> MAX_MANIFEST
                name == DATABASE -> MAX_DATABASE
                name.startsWith("$IMAGES/") -> MAX_IMAGE
                else -> throw BackupFailure(AppError.CORRUPT_DATA, "Unexpected backup entry")
            }
            corruptUnless(entry.size in 0..limit && entry.crc >= 0, "Invalid ZIP entry metadata")
            files[name] = entry
        }
        for (name in seen) {
            var parent = name.substringBeforeLast('/', "")
            while (parent.isNotEmpty()) {
                corruptUnless(parent !in files, "ZIP file and directory overlap")
                parent = parent.substringBeforeLast('/', "")
            }
        }
        return files
    }

    fun attachmentHashes(images: File, verifyActive: () -> Unit): Map<String, String> =
        imageFiles(images).mapValues { (_, file) -> file.sha256(verifyActive) }

    private fun imageFiles(images: File): Map<String, File> {
        val files = linkedMapOf<String, File>()
        corruptUnless(!java.nio.file.Files.isSymbolicLink(images.toPath()), "Invalid attachment root")
        if (!images.exists()) return files
        fun visit(directory: File, prefix: String) {
            for (file in directory.listFiles() ?: throw IOException("Cannot list images")) {
                val name = prefix + file.name
                corruptUnless(validRelativePath("$IMAGES/$name") && !java.nio.file.Files.isSymbolicLink(file.toPath()),
                    "Invalid attachment path")
                if (file.isDirectory) visit(file, "$name/") else {
                    corruptUnless(file.isFile && files.size < MAX_ENTRIES - 2, "Invalid or too many attachments")
                    files[name] = file
                }
            }
        }
        visit(images, "")
        return files
    }

    companion object {
        const val DATABASE = "database/xingbaogu.db"
        const val IMAGES = "images"
        const val MAX_ARCHIVE = 2L * 1024 * 1024 * 1024
        private const val MANIFEST = "manifest.json"
        private const val MAX_MANIFEST = 4L * 1024 * 1024
        private const val MAX_DATABASE = 1024L * 1024 * 1024
        private const val MAX_IMAGE = 128L * 1024 * 1024
        private const val MAX_EXPANDED = MAX_ARCHIVE - 16L * 1024 * 1024
        private const val MAX_ENTRIES = 10_002
        private val SHA256 = Regex("sha256:[0-9a-f]{64}")
    }
}

private fun BackupManifest.toJson(images: Map<String, String>): JsonObject = buildJsonObject {
    put("app", app)
    put("version", version)
    put("dbVersion", dbVersion)
    put("createdAt", createdAt)
    put("deviceName", deviceName)
    put("recordCount", recordCount)
    put("checksum", checksum)
    put("imageChecksums", buildJsonObject { for ((path, hash) in images) put(path, hash) })
}

private fun JsonObject.toManifest(): BackupManifest = BackupManifest(
    app = string("app"), version = string("version"), dbVersion = number("dbVersion").intOrNull ?: invalidManifest(),
    createdAt = number("createdAt").longOrNull ?: invalidManifest(), deviceName = string("deviceName"),
    recordCount = number("recordCount").intOrNull?.takeIf { it >= 0 } ?: invalidManifest(), checksum = string("checksum"),
)

private fun JsonObject.string(key: String): String = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
    ?: invalidManifest()
private fun JsonObject.number(key: String): JsonPrimitive = (get(key) as? JsonPrimitive)?.takeUnless { it.isString }
    ?: invalidManifest()
private fun invalidManifest(): Nothing = throw BackupFailure(AppError.CORRUPT_DATA, "Invalid manifest fields")
