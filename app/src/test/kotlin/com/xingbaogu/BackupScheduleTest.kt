package com.xingbaogu

import com.xingbaogu.backup.automaticBackupInterval
import com.xingbaogu.backup.nextBackupTime
import com.xingbaogu.core.model.Config
import java.time.Duration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class BackupScheduleTest {
    @Test
    fun `default configuration leaves automatic backup disabled`() {
        assertNull(Config(firstLaunchTime = 0, updateTime = 0).automaticBackupInterval())
    }

    @Test
    fun `automatic backup requires both switches and a configured WebDAV identity`() {
        val enabled = Config(
            firstLaunchTime = 0, updateTime = 0, enableNetwork = true, webDavAutoBackup = true,
            webDavUrl = "https://example.invalid/dav/", webDavUser = "tester",
        )
        assertEquals(7, enabled.automaticBackupInterval())
        assertNull(enabled.copy(enableNetwork = false).automaticBackupInterval())
        assertNull(enabled.copy(webDavAutoBackup = false).automaticBackupInterval())
        assertNull(enabled.copy(webDavUrl = " ").automaticBackupInterval())
        assertNull(enabled.copy(webDavUser = null).automaticBackupInterval())
        assertNull(enabled.copy(webDavBackupInterval = 0).automaticBackupInterval())
    }

    @Test
    fun `next alarm adds the configured day interval`() {
        assertEquals(1_000L + Duration.ofDays(7).toMillis(), nextBackupTime(1_000L, 7))
    }

    @Test
    fun `next alarm rejects nonpositive intervals and does not overflow`() {
        assertThrows(IllegalArgumentException::class.java) { nextBackupTime(0, 0) }
        assertThrows(IllegalArgumentException::class.java) { nextBackupTime(0, -1) }
        assertEquals(Long.MAX_VALUE, nextBackupTime(Long.MAX_VALUE - 1, Int.MAX_VALUE))
    }
}
