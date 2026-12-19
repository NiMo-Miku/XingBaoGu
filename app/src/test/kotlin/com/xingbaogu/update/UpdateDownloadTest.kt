package com.xingbaogu.update

import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import java.io.File
import java.io.IOException
import java.nio.file.Path
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class UpdateDownloadTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `failed downloads delete partial files`() {
        val file = directory.resolve("failed.apk").toFile()
        assertThrows(IOException::class.java) {
            runTest {
                downloadUpdateFile(file, null) { output ->
                    output.write(byteArrayOf(1, 2))
                    Result.Failure(AppError.NETWORK)
                }
            }
        }
        assertFalse(file.exists())
    }

    @Test
    fun `empty or truncated downloads are rejected`() {
        for (content in listOf(byteArrayOf(), byteArrayOf(1, 2))) {
            val file = directory.resolve("incomplete.apk").toFile()
            assertThrows(IllegalStateException::class.java) {
                runTest { downloadUpdateFile(file, 3) { it.write(content); Result.Success(Unit) } }
            }
            assertFalse(file.exists())
        }
    }

    @Test
    fun `cancelled downloads delete partial files and propagate cancellation`() {
        val file = directory.resolve("cancelled.apk").toFile()
        assertThrows(CancellationException::class.java) {
            runTest {
                downloadUpdateFile(file, null) { output ->
                    output.write(1)
                    throw CancellationException("cancelled")
                }
            }
        }
        assertFalse(file.exists())
    }

    @Test
    fun `complete downloads accept known and unknown sizes`() = runTest {
        for (size in listOf(3L, null)) {
            val file = File(directory.toFile(), "complete.apk")
            assertEquals(file, downloadUpdateFile(file, size) { output ->
                output.write(byteArrayOf(1, 2, 3))
                Result.Success(Unit)
            })
            assertEquals(3L, file.length())
        }
    }
}
