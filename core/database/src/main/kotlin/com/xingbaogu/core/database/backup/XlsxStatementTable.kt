package com.xingbaogu.core.database.backup

import java.io.File
import java.io.FilterInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.ext.DefaultHandler2

/** OOXML values only: formulas, external links and macros are never evaluated. */
internal object XlsxStatementTable {
    private const val MB = 1024L * 1024
    private val mainNs = setOf("http://schemas.openxmlformats.org/spreadsheetml/2006/main", "http://purl.oclc.org/ooxml/spreadsheetml/main")
    private const val relNs = "http://schemas.openxmlformats.org/package/2006/relationships"
    private const val typesNs = "http://schemas.openxmlformats.org/package/2006/content-types"
    private data class Relation(val type: String, val target: String)
    private data class Sheet(val name: String, val relation: String, val visible: Boolean)

    fun rows(file: File, check: () -> Unit): List<CsvRecord> {
        corruptUnless(file.length() in 1..16 * MB, "XLSX 文件大小超限")
        try {
            ZipFile(file).use { zip -> return Archive(zip, check).rows() }
        } catch (e: ZipException) {
            throw BackupFailure(com.xingbaogu.core.common.result.AppError.CORRUPT_DATA, "XLSX 压缩包无效", e)
        } catch (e: SAXException) {
            throw BackupFailure(com.xingbaogu.core.common.result.AppError.CORRUPT_DATA, "XLSX XML 无效或包含不安全内容", e)
        }
    }

    private class Archive(private val zip: ZipFile, private val check: () -> Unit) {
        private val entries = linkedMapOf<String, ZipEntry>()
        private var readBytes = 0L
        private var textChars = 0L
        private val relations = mutableMapOf<String, Map<String, Relation>>()

        init {
            corruptUnless(zip.size() in 1..2048, "XLSX 文件条目过多")
            var expanded = 0L
            for (entry in zip.entries()) {
                check()
                val name = entry.name
                validPath(name.removeSuffix("/"))
                corruptUnless(entries.put(name, entry) == null, "XLSX 文件条目重复")
                corruptUnless(entry.size in 0..16 * MB, "XLSX 条目大小超限")
                expanded += entry.size
                corruptUnless(expanded <= 64 * MB, "XLSX 解压大小超限")
            }
        }

        fun rows(): List<CsvRecord> {
            requireBackup(entries.containsKey("[Content_Types].xml") && entries.containsKey("_rels/.rels"),
                com.xingbaogu.core.common.result.AppError.UNSUPPORTED_FORMAT, "不是 XLSX 工作簿")
            // Relationships are metadata only; external targets are never read.
            for (name in entries.keys.filter { it.endsWith(".rels") }) relations[name] = readRelations(name)
            val office = requiredRelations("_rels/.rels").values.singleOrNull { it.type.endsWith("/officeDocument") }
            corruptUnless(office != null, "不是有效的 XLSX 工作簿")
            val workbook = resolve("", office!!.target)
            var workbookType = false
            xml("[Content_Types].xml", "Types", setOf(typesNs), object : Handler(check) {
                override fun start(name: String, a: Attributes) {
                    if (name == "Override" && a.getValue("PartName") == "/$workbook") {
                        workbookType = a.getValue("ContentType") == "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"
                    }
                }
            })
            corruptUnless(workbookType, "不支持的 XLSX 工作簿类型")
            val sheets = mutableListOf<Sheet>()
            var date1904 = false
            xml(workbook, "workbook", mainNs, object : Handler(check) {
                override fun start(name: String, a: Attributes) {
                    if (name == "workbookPr") date1904 = a.getValue("date1904") in setOf("1", "true")
                    if (name == "sheet" && parent == "sheets") {
                        corruptUnless(sheets.size < 256, "XLSX 工作表过多")
                        val id = (0 until a.length).firstOrNull { a.getLocalName(it) == "id" && a.getURI(it).endsWith("/relationships") }
                        corruptUnless(id != null, "工作表缺少关联")
                        sheets += Sheet(a.getValue("name").orEmpty(), a.getValue(id!!), a.getValue("state") in setOf(null, "visible"))
                    }
                }
            })
            val linked = requiredRelations(partRelations(workbook))
            fun pathFor(sheet: Sheet): String? = linked[sheet.relation]?.takeIf { it.type.endsWith("/worksheet") }
                ?.let { resolve(workbook, it.target) }?.takeIf { entries[it]?.isDirectory == false }
            val visible = sheets.filter { it.visible && pathFor(it) != null }
            val chosen = visible.firstOrNull { it.name.trim() in setOf("账单", "流水", "交易明细") } ?: visible.firstOrNull()
            corruptUnless(chosen != null, "XLSX 没有可读取的工作表")
            fun optional(suffix: String) = linked.values.singleOrNull { it.type.endsWith(suffix) }?.let { resolve(workbook, it.target) }
            val strings = optional("/sharedStrings")?.let(::sharedStrings).orEmpty()
            val styles = optional("/styles")?.let(::styles).orEmpty()
            return sheet(pathFor(chosen!!)!!, strings, styles, date1904)
        }

        private fun requiredRelations(name: String) = relations[name].also { corruptUnless(it != null, "XLSX 缺少关联文件") }!!

        private fun readRelations(name: String): Map<String, Relation> = linkedMapOf<String, Relation>().also { result ->
            xml(name, "Relationships", setOf(relNs), object : Handler(check) {
                override fun start(name: String, a: Attributes) {
                    if (name != "Relationship" || parent != "Relationships") return
                    if (a.getValue("TargetMode") == "External") return
                    corruptUnless(a.getValue("TargetMode") in setOf(null, "Internal"), "XLSX 关联模式无效")
                    val id = a.getValue("Id").orEmpty()
                    val target = a.getValue("Target").orEmpty()
                    corruptUnless(id.isNotEmpty() && result.put(id, Relation(a.getValue("Type").orEmpty(), target)) == null,
                        "XLSX 关联无效或重复")
                }
            })
        }

        private fun sharedStrings(path: String): List<String> = arrayListOf<String>().also { result ->
            var value: StringBuilder? = null
            var phonetic = false
            xml(path, "sst", mainNs, object : Handler(check) {
                override fun start(name: String, a: Attributes) {
                    if (name == "si") value = StringBuilder()
                    if (name == "rPh") phonetic = true
                }
                override fun text(chars: CharArray, start: Int, length: Int) {
                    if (current == "t" && !phonetic) append(value, chars, start, length)
                }
                override fun end(name: String) {
                    if (name == "rPh") phonetic = false
                    if (name == "si") {
                        corruptUnless(result.size < 1_500_000, "XLSX 共享文本过多")
                        result += value.toString()
                        value = null
                    }
                }
            })
        }

        private fun styles(path: String): List<Boolean> {
            val formats = mutableMapOf<Int, String>()
            val xfs = mutableListOf<Int>()
            xml(path, "styleSheet", mainNs, object : Handler(check) {
                override fun start(name: String, a: Attributes) {
                    if (name == "numFmt" && parent == "numFmts") {
                        corruptUnless(formats.size < 4096, "XLSX 格式过多")
                        formats[index(a.getValue("numFmtId"))] = a.getValue("formatCode").orEmpty()
                    }
                    if (name == "xf" && parent == "cellXfs") {
                        corruptUnless(xfs.size < 65_536, "XLSX 样式过多")
                        xfs += a.getValue("numFmtId")?.let(::index) ?: 0
                    }
                }
            })
            return xfs.map { id -> id in 14..22 || id in 27..36 || id in 45..47 || id in 50..58 ||
                formats[id]?.let(XlsxCellValues::dateStyle) == true }
        }

        private fun sheet(path: String, strings: List<String>, styles: List<Boolean>, date1904: Boolean): List<CsvRecord> {
            val result = arrayListOf<CsvRecord>()
            var line = 0
            var previousLine = 0
            var fields: MutableList<String?>? = null
            var column = -1
            var kind = ""
            var style = 0
            var value: StringBuilder? = null
            var inline: StringBuilder? = null
            var cached = false
            var cells = 0L
            xml(path, "worksheet", mainNs, object : Handler(check) {
                override fun start(name: String, a: Attributes) {
                    when {
                        name == "row" && parent == "sheetData" -> {
                            line = a.getValue("r")?.let(::index) ?: (previousLine + 1)
                            corruptUnless(line in 1..50_000 && line > previousLine, "XLSX 行号超限或重复")
                            fields = arrayListOf(); column = -1
                        }
                        name == "c" && parent == "row" && fields != null -> {
                            val ref = a.getValue("r")
                            val next = if (ref == null) column + 1 else cellColumn(ref, line)
                            corruptUnless(next in 0..127 && next > column, "XLSX 列号超限或重复")
                            column = next
                            while (fields!!.size <= column) fields!!.add(null)
                            kind = a.getValue("t").orEmpty(); style = a.getValue("s")?.let(::index) ?: 0
                            value = StringBuilder(); inline = StringBuilder(); cached = false
                        }
                        name == "v" && parent == "c" -> cached = true
                    }
                }
                override fun text(chars: CharArray, start: Int, length: Int) {
                    if (current == "v" && parent == "c") append(value, chars, start, length)
                    if (current == "t" && "is" in pathNames && "rPh" !in pathNames) append(inline, chars, start, length)
                }
                override fun end(name: String) {
                    if (name == "c" && fields != null && value != null) {
                        val raw = value.toString()
                        val text = when {
                            kind == "inlineStr" -> inline.toString()
                            !cached || raw.isEmpty() || kind == "e" -> ""
                            kind == "s" -> strings.getOrNull(index(raw)).also { corruptUnless(it != null, "共享文本索引无效") }!!
                            kind == "str" -> raw
                            kind == "b" -> if (raw == "1") "true" else "false"
                            kind == "d" -> XlsxCellValues.isoDate(raw)
                            kind.isEmpty() || kind == "n" -> XlsxCellValues.numeric(raw, styles.getOrElse(style) { false }, date1904)
                            else -> ""
                        }
                        textChars += text.length
                        corruptUnless(textChars <= 16_000_000, "XLSX 文本过大")
                        fields!![column] = text.takeUnless(String::isBlank)
                        value = null; inline = null
                    }
                    if (name == "row" && fields != null) {
                        cells += fields!!.size
                        corruptUnless(cells <= 1_500_000, "XLSX 单元格过多")
                        while (fields!!.lastOrNull() == null && fields!!.isNotEmpty()) fields!!.removeAt(fields!!.lastIndex)
                        if (fields!!.isNotEmpty()) result += CsvRecord(line.toLong(), fields!!.toList())
                        fields = null; previousLine = line
                    }
                }
            })
            corruptUnless(result.isNotEmpty(), "XLSX 工作表为空")
            return result
        }

        private fun append(out: StringBuilder?, chars: CharArray, start: Int, length: Int) {
            if (out == null) return
            corruptUnless(out.length + length <= 1_048_576, "XLSX 单元格文本过长")
            textChars += length
            corruptUnless(textChars <= 16_000_000, "XLSX 文本过大")
            out.append(chars, start, length)
        }

        private fun xml(name: String, root: String, namespaces: Set<String>, handler: Handler) {
            check()
            val entry = entries[name]
            corruptUnless(entry != null && !entry.isDirectory, "XLSX 缺少必要文件")
            val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = true }
            val reader = factory.newSAXParser().xmlReader
            // Android SAX providers differ in supported feature names. LexicalHandler rejects every DTD;
            // EntityResolver additionally prevents any external input even on a permissive provider.
            for (feature in listOf("http://xml.org/sax/features/external-general-entities", "http://xml.org/sax/features/external-parameter-entities",
                "http://apache.org/xml/features/nonvalidating/load-external-dtd")) runCatching { reader.setFeature(feature, false) }
            reader.contentHandler = handler; reader.errorHandler = handler; reader.entityResolver = handler
            reader.setProperty("http://xml.org/sax/properties/lexical-handler", handler)
            handler.root = root; handler.namespaces = namespaces
            zip.getInputStream(entry!!).use { stream ->
                var entryBytes = 0L
                val bounded = object : FilterInputStream(stream) {
                    private fun count(n: Int): Int {
                        check()
                        if (n > 0) { entryBytes += n; readBytes += n }
                        corruptUnless(entryBytes <= 16 * MB && readBytes <= 64 * MB, "XLSX 实际解压大小超限")
                        return n
                    }
                    override fun read() = super.read().also { count(if (it < 0) -1 else 1) }
                    override fun read(b: ByteArray, off: Int, len: Int) = count(`in`.read(b, off, len))
                }
                reader.parse(InputSource(bounded))
            }
        }
    }

    private abstract class Handler(private val check: () -> Unit) : DefaultHandler2() {
        var root = ""
        var namespaces: Set<String> = emptySet()
        val pathNames = ArrayList<String>()
        private var ignored = 0
        val current get() = pathNames.lastOrNull()
        val parent get() = pathNames.getOrNull(pathNames.size - 2)
        final override fun startElement(uri: String, localName: String, qName: String, attributes: Attributes) {
            check()
            corruptUnless(pathNames.size < 64, "XLSX XML 层级超限")
            if (pathNames.isEmpty()) corruptUnless(localName == root && uri in namespaces, "XLSX XML 根元素无效")
            pathNames += localName
            if (ignored > 0 || uri !in namespaces) ignored++ else start(localName, attributes)
        }
        final override fun endElement(uri: String, localName: String, qName: String) {
            if (ignored > 0) ignored-- else end(localName)
            pathNames.removeAt(pathNames.lastIndex)
        }
        final override fun characters(ch: CharArray, start: Int, length: Int) { check(); if (ignored == 0) text(ch, start, length) }
        override fun startDTD(name: String?, publicId: String?, systemId: String?) { throw SAXException("不允许 DTD") }
        override fun resolveEntity(publicId: String?, systemId: String?): InputSource = throw SAXException("不允许外部实体")
        override fun resolveEntity(name: String?, publicId: String?, baseURI: String?, systemId: String?): InputSource = throw SAXException("不允许外部实体")
        override fun error(e: org.xml.sax.SAXParseException) { throw e }
        override fun fatalError(e: org.xml.sax.SAXParseException) { throw e }
        open fun start(name: String, a: Attributes) = Unit
        open fun end(name: String) = Unit
        open fun text(chars: CharArray, start: Int, length: Int) = Unit
    }

    private fun validPath(path: String) {
        corruptUnless(path.isNotEmpty() && path.length <= 512 && !path.startsWith('/') &&
            path.none { it == '\\' || it == ':' || it == '?' || it == '#' || it == '%' || it.code < 32 } &&
            path.split('/').none { it.isEmpty() || it == "." || it == ".." }, "XLSX 路径不安全")
    }
    private fun resolve(source: String, target: String): String {
        val path = if (target.startsWith('/')) target.drop(1) else source.substringBeforeLast('/', "").let {
            if (it.isEmpty()) target else "$it/$target"
        }
        val parts = arrayListOf<String>()
        for (part in path.split('/')) when (part) {
            "." -> Unit
            ".." -> { corruptUnless(parts.isNotEmpty(), "XLSX 关联越出根目录"); parts.removeAt(parts.lastIndex) }
            else -> parts += part
        }
        return parts.joinToString("/").also(::validPath)
    }
    private fun partRelations(part: String) = part.substringBeforeLast('/', "").let {
        (if (it.isEmpty()) "" else "$it/") + "_rels/" + part.substringAfterLast('/') + ".rels"
    }
    private fun index(text: String): Int = text.toIntOrNull().also { corruptUnless(it != null && it >= 0, "XLSX 索引无效") }!!
    private fun cellColumn(ref: String, row: Int): Int {
        val letters = ref.takeWhile { it in 'A'..'Z' }
        corruptUnless(letters.length in 1..3 && ref.drop(letters.length).toIntOrNull() == row, "XLSX 单元格位置无效")
        return letters.fold(0) { acc, c -> acc * 26 + c.code - 'A'.code + 1 } - 1
    }
}
