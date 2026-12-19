package com.xingbaogu.domain.repository

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Theme
import com.xingbaogu.core.model.theme.ThemeConfig
import kotlinx.coroutines.flow.Flow

public interface ThemeRepository {
    public fun observeThemes(): Flow<Result<List<Theme>>>
    public fun observeSelectedTheme(): Flow<Result<Theme>>
    public suspend fun select(id: Long): Result<Unit>
    public suspend fun save(theme: Theme): Result<Long>

    /** Deleting the selected theme selects the built-in fallback in the same transaction. */
    public suspend fun delete(id: Long): Result<Unit>

    /** Imports a supported format, accepting only app-private paths for background images. */
    public suspend fun importTheme(config: ThemeConfig): Result<Long>

    /** Produces a theme document with background image paths omitted. */
    public suspend fun exportTheme(id: Long): Result<ThemeConfig>
}
