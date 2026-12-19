package com.xingbaogu.domain.usecase.update

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.settings.DevicePreferences
import com.xingbaogu.domain.repository.DevicePreferencesRepository
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class CheckUpdateUseCaseTest {
    private val sent = mutableListOf<String?>()
    private class FakeDevice(var value: DevicePreferences = DevicePreferences()) : DevicePreferencesRepository {
        override fun observe(): Flow<Result<DevicePreferences>> = flowOf(Result.Success(value))
        override suspend fun get(): Result<DevicePreferences> = Result.Success(value)
        override suspend fun update(transform: (DevicePreferences) -> DevicePreferences): Result<DevicePreferences> {
            value = transform(value)
            return Result.Success(value)
        }
    }

    private fun release(version: String) = ReleaseInfo(version, "日志", "https://example/a.apk", 10L, "https://example")

    private fun <T> Result<T>.success(): T? = (this as? Result.Success)?.value

    @Test fun `compares dotted versions numerically`() {
        assertTrue(compareVersions("0.10.0", "0.9.9") > 0)
        assertTrue(compareVersions("0.2.0", "0.2.0") == 0)
        assertTrue(compareVersions("0.1.9", "0.2") < 0)
    }

    @Test fun `auto check runs once per day and manual check always runs`() = runTest {
        val device = FakeDevice()
        var calls = 0
        var version = "0.2.0"
        val useCase = CheckUpdateUseCase(device, { _ -> calls++; Result.Success(release(version)) }, "0.1.0", today = { LocalDate.of(2026, 12, 19) })

        val first = useCase.check().success()!!
        assertTrue(first.hasNew)
        assertEquals("2026-12-19", device.value.lastUpdateCheckDate)
        assertEquals(first, useCase.check().success())
        assertEquals(1, calls)

        version = "0.1.0"
        val manual = useCase.check(force = true).success()!!
        assertFalse(manual.hasNew)
        assertEquals(2, calls)
    }

    @Test fun `no release yet is reported as null and still counts as today's check`() = runTest {
        val device = FakeDevice()
        val useCase = CheckUpdateUseCase(device, { proxy -> sent += proxy; Result.Success(null) }, "0.1.0", today = { LocalDate.of(2026, 12, 19) })
        assertNull(useCase.check(force = true).success())
        assertEquals("2026-12-19", device.value.lastUpdateCheckDate)
    }

    @Test fun `proxy setting validates https and clears with blank`() = runTest {
        val device = FakeDevice()
        val useCase = CheckUpdateUseCase(device, { _ -> Result.Success(release("0.2.0")) }, "0.1.0")
        useCase.setGhProxy("https://ghproxy.net/").success()
        assertEquals("https://ghproxy.net/", device.value.ghProxy)
        assertEquals(Result.Failure(AppError.VALIDATION), useCase.setGhProxy("http://x/"))
        useCase.setGhProxy("  ").success()
        assertNull(device.value.ghProxy)
    }
}
