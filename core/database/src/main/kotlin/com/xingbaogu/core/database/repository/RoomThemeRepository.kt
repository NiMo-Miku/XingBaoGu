package com.xingbaogu.core.database.repository

import androidx.room.withTransaction
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.common.result.flatMap
import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.entity.ConfigEntity
import com.xingbaogu.core.database.mapper.toConfig
import com.xingbaogu.core.database.mapper.toEntity
import com.xingbaogu.core.database.mapper.toFlatTheme
import com.xingbaogu.core.database.mapper.toModel
import com.xingbaogu.core.database.seed.DefaultDataSeeder
import com.xingbaogu.core.database.theme.BuiltInThemes
import com.xingbaogu.core.database.theme.validateConfigStyles
import com.xingbaogu.core.model.Theme
import com.xingbaogu.core.model.theme.ThemeConfig
import com.xingbaogu.domain.repository.ThemeRepository
import com.xingbaogu.domain.usecase.settings.ThemeDocumentCodec
import java.io.File
import kotlinx.coroutines.flow.onStart

/** [themeImages] is the app-private directory for theme backgrounds. */
internal class RoomThemeRepository(
    private val db: XingbaoguDatabase,
    private val themeImages: File,
    private val now: () -> Long = System::currentTimeMillis,
) : ThemeRepository {
    private val themes = db.themeDao()
    private val config = db.configDao()

    override fun observeThemes() = db.observeRows("theme") {
        themes.list().map { it.toModel() }
    }.onStart { db.withTransaction { ensureBuiltIns() } }

    override fun observeSelectedTheme() = db.observeRows("theme", "config") {
        checkNotNull(themes.getSelectedOrDefault()).toModel()
    }.onStart { db.withTransaction { ensureBuiltIns() } }

    override suspend fun select(id: Long): Result<Unit> = referenceResult {
        require(id > 0)
        db.withTransaction {
            ensureBuiltIns()
            if (themes.getById(id) == null) throw ReferenceConflict()
            val current = config.get()
            if (current?.themeId != id) writeSelection(current, id)
        }
    }

    override suspend fun save(theme: Theme): Result<Long> = referenceResult {
        require(theme.id >= 0 && theme.name.isNotBlank() && !theme.isBuiltIn)
        require(theme.backgroundAlpha in 0f..1f && theme.cornerRadius.isFinite() && theme.cornerRadius >= 0f)
        require(theme.fontScale.isFinite() && theme.fontScale > 0f)
        val image = privateImage(theme.backgroundImage)
        db.withTransaction {
            ensureBuiltIns()
            val row = theme.copy(backgroundImage = image, updateTime = now()).toEntity()
            if (row.id == 0L) {
                themes.insert(row)
            } else {
                val previous = themes.getById(row.id) ?: throw ReferenceConflict()
                require(!previous.isBuiltIn)
                if (themes.update(row) != 1) throw ReferenceConflict()
                row.id
            }
        }
    }

    override suspend fun delete(id: Long): Result<Unit> = referenceResult {
        require(id > 0)
        db.withTransaction {
            ensureBuiltIns()
            val row = themes.getById(id) ?: throw ReferenceConflict()
            require(!row.isBuiltIn)
            val current = config.get()
            if (current?.themeId == id) {
                val fallback = checkNotNull(themes.getDefault())
                writeSelection(current, fallback.id)
            }
            if (themes.deleteById(id) != 1) throw ReferenceConflict()
        }
    }

    override suspend fun importTheme(config: ThemeConfig): Result<Long> {
        if (!ThemeDocumentCodec.supports(config.format, config.version)) {
            return Result.Failure(AppError.UNSUPPORTED_FORMAT)
        }
        return referenceResult {
            config.validateConfigStyles()
            privateImage(config.dark.background.imagePath)
            config.toFlatTheme(updateTime = 0L)
        }.flatMap { save(it) }
    }

    override suspend fun exportTheme(id: Long): Result<ThemeConfig> = referenceResult {
        require(id > 0)
        db.withTransaction {
            ensureBuiltIns()
            val row = themes.getById(id) ?: throw ReferenceConflict()
            row.copy(backgroundImage = null).toModel().toConfig()
        }
    }

    private suspend fun ensureBuiltIns() {
        val timestamp = now()
        // Creating config independently would skip the existing database initializer on a fresh install.
        if (config.get() == null) DefaultDataSeeder(db).seed(timestamp)
        val names = themes.listBuiltInNames().toSet()
        for (seed in BuiltInThemes.seeds(timestamp)) {
            if (seed.name !in names) themes.insert(seed)
        }
    }

    private suspend fun writeSelection(current: ConfigEntity?, id: Long) {
        val timestamp = now()
        val settings = current ?: ConfigEntity(firstLaunchTime = timestamp, updateTime = timestamp)
        config.save(settings.copy(themeId = id, updateTime = timestamp))
    }

    private fun privateImage(path: String?): String? = path?.let {
        require(it.isNotBlank())
        val root = themeImages.canonicalFile.toPath()
        val file = File(it).let { candidate -> if (candidate.isAbsolute) candidate else themeImages.resolve(candidate) }
        val resolved = file.canonicalFile.toPath()
        require(resolved != root && resolved.startsWith(root))
        resolved.toString()
    }
}
