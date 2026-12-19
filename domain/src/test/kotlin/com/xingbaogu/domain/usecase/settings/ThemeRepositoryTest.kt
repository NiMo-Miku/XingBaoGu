package com.xingbaogu.domain.usecase.settings

import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.Config
import com.xingbaogu.core.model.Theme
import com.xingbaogu.core.model.theme.ColorScheme
import com.xingbaogu.core.model.theme.ThemeConfig
import com.xingbaogu.core.model.theme.ThemeVariant
import com.xingbaogu.domain.repository.ThemeRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ThemeRepositoryTest {
    @Test
    fun `selection and dark preference update an active observer`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val fixture = Fixture(AppDispatchers(dispatcher, dispatcher))
        val observed = mutableListOf<Result<ObserveCurrentThemeUseCase.CurrentTheme>>()
        backgroundScope.launch(dispatcher) { fixture.observe().collect { observed += it } }
        runCurrent()
        assertEquals(current(DEFAULT, 0), observed.last())

        assertEquals(Result.Success(Unit), fixture.manage.select(CUSTOM.id))
        runCurrent()
        assertEquals(current(CUSTOM, 0), observed.last())

        fixture.config.update { it.copy(darkMode = 2) }
        runCurrent()
        assertEquals(current(CUSTOM, 2), observed.last())
    }

    @Test
    fun `deleting the active theme emits the default and preserves dark preference`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val fixture = Fixture(AppDispatchers(dispatcher, dispatcher), selectedId = CUSTOM.id, darkMode = 1)
        val observed = mutableListOf<Result<ObserveCurrentThemeUseCase.CurrentTheme>>()
        backgroundScope.launch(dispatcher) { fixture.observe().collect { observed += it } }
        runCurrent()
        assertEquals(current(CUSTOM, 1), observed.last())

        assertEquals(Result.Success(Unit), fixture.manage.delete(CUSTOM.id))
        runCurrent()
        assertEquals(current(DEFAULT, 1), observed.last())
        assertEquals(Result.Success(listOf(DEFAULT)), fixture.manage.observe().first())
    }

    @Test
    fun `save updates the list and export encodes the repository document`() = runTest {
        val fixture = Fixture()
        val edited = CUSTOM.copy(name = "Edited")

        assertEquals(Result.Success(edited.id), fixture.manage.save(edited))
        assertEquals(Result.Success(listOf(DEFAULT, edited)), fixture.manage.observe().first())
        assertEquals(Result.Success("document: Edited"), fixture.manage.exportTheme(edited.id))
    }

    @Test
    fun `invalid and future documents never reach the repository`() = runTest {
        val fixture = Fixture()
        assertEquals(Result.Failure(AppError.CORRUPT_DATA), fixture.manage.importTheme("{broken"))
        assertEquals(Result.Failure(AppError.UNSUPPORTED_FORMAT), fixture.manage.importTheme("future"))
        assertEquals(Result.Failure(AppError.UNSUPPORTED_FORMAT), fixture.manage.importTheme(CONFIG.copy(format = "other")))
        assertEquals(Result.Failure(AppError.VALIDATION), fixture.manage.importTheme(CONFIG.copy(name = " ")))
        assertTrue(fixture.repository.imports.isEmpty())
    }

    @Test
    fun `a supported document is saved as a new theme without changing selection`() = runTest {
        val fixture = Fixture()
        assertEquals(Result.Success(3L), fixture.manage.importTheme("supported"))
        assertEquals(listOf(CONFIG), fixture.repository.imports)
        assertEquals(current(DEFAULT, 0), fixture.observe().first())
    }

    private class Fixture(dispatchers: AppDispatchers = AppDispatchers(), selectedId: Long = 1L, darkMode: Int = 0) {
        val config = FakeConfig(Config(themeId = selectedId, darkMode = darkMode, firstLaunchTime = 0, updateTime = 0))
        val repository = FakeThemes(config, selectedId)
        val manage = ManageThemesUseCase(repository, FakeCodec, dispatchers)
        val observe = ObserveCurrentThemeUseCase(repository, config, dispatchers)
    }

    private class FakeThemes(private val config: FakeConfig, selectedId: Long) : ThemeRepository {
        private data class State(val rows: List<Theme>, val selectedId: Long)

        private val state = MutableStateFlow(State(listOf(DEFAULT, CUSTOM), selectedId))
        val imports = mutableListOf<ThemeConfig>()

        override fun observeThemes() = state.map { Result.Success(it.rows) }

        override fun observeSelectedTheme() = state.map { snapshot ->
            Result.Success(snapshot.rows.single { it.id == snapshot.selectedId })
        }

        override suspend fun select(id: Long): Result<Unit> {
            if (state.value.rows.none { it.id == id }) return Result.Failure(AppError.CONFLICT)
            setSelection(id)
            return Result.Success(Unit)
        }

        override suspend fun save(theme: Theme): Result<Long> {
            val rows = state.value.rows
            val saved = if (theme.id == 0L) theme.copy(id = rows.maxOf { it.id } + 1) else theme
            state.value = state.value.copy(rows = rows.filterNot { it.id == saved.id } + saved)
            return Result.Success(saved.id)
        }

        override suspend fun delete(id: Long): Result<Unit> {
            if (state.value.selectedId == id) setSelection(DEFAULT.id)
            state.value = state.value.copy(rows = state.value.rows.filterNot { it.id == id })
            return Result.Success(Unit)
        }

        override suspend fun importTheme(config: ThemeConfig): Result<Long> {
            imports += config
            return save(CUSTOM.copy(id = 0, name = config.name))
        }

        override suspend fun exportTheme(id: Long): Result<ThemeConfig> =
            Result.Success(CONFIG.copy(name = state.value.rows.single { it.id == id }.name))

        private suspend fun setSelection(id: Long) {
            config.update { it.copy(themeId = id) }
            state.value = state.value.copy(selectedId = id)
        }
    }

    private object FakeCodec : ThemeDocumentCodec {
        override fun decode(document: String): Result<ThemeConfig> = when (document) {
            "supported" -> Result.Success(CONFIG)
            "future" -> Result.Success(CONFIG.copy(version = ThemeDocumentCodec.VERSION + 1))
            else -> Result.Failure(AppError.CORRUPT_DATA)
        }

        override fun encode(config: ThemeConfig) = Result.Success("document: ${config.name}")
    }

    private companion object {
        val DEFAULT = Theme(
            id = 1, name = "Default", isBuiltIn = true, colorPrimary = 0, colorSecondary = 0,
            colorBackground = 0, colorSurface = 0, colorTextPrimary = 0, colorTextSecondary = 0,
            colorIncome = 0, colorExpense = 0, colorTransfer = 0, updateTime = 0,
        )
        val CUSTOM = DEFAULT.copy(id = 2, name = "Custom", isBuiltIn = false)
        val VARIANT = ThemeVariant(ColorScheme(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15))
        val CONFIG = ThemeConfig("Imported", VARIANT, VARIANT)

        fun current(theme: Theme, darkMode: Int) = Result.Success(ObserveCurrentThemeUseCase.CurrentTheme(theme, darkMode))
    }
}
