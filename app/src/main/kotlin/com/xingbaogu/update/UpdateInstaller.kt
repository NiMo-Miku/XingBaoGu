package com.xingbaogu.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.xingbaogu.core.network.update.AppRelease
import com.xingbaogu.core.network.update.GhProxy
import com.xingbaogu.core.network.update.UpdateApi
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.ui.format.message
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 下载更新包到缓存目录并交给系统安装器；安装包签名必须与已安装版本一致才能覆盖升级。 */
class UpdateInstaller @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: UpdateApi,
) {
    suspend fun download(release: AppRelease, proxy: GhProxy, onProgress: (Long, Long?) -> Unit): File = withContext(Dispatchers.IO) {
        val url = requireNotNull(release.apkUrl) { "该版本没有提供安装包" }
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        // 只保留当前这一个包，旧包启动更新后就没用了
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "xingbaogu-${release.version}.apk")
        downloadUpdateFile(file, release.apkSize) { output ->
            api.download(proxy.wrap(url), output, onProgress)
        }
    }

    fun install(file: File) {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

internal suspend fun downloadUpdateFile(
    file: File,
    expectedSize: Long?,
    transfer: suspend (OutputStream) -> Result<Unit>,
): File = try {
    val result = file.outputStream().use { output -> transfer(output) }
    if (result is Result.Failure) throw IOException(result.error.message())
    check(file.length() > 0L && (expectedSize == null || file.length() == expectedSize)) { "安装包下载不完整，请重试" }
    file
} catch (failure: Exception) {
    file.delete()
    throw failure
}
