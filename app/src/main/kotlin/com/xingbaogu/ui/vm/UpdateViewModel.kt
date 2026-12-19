package com.xingbaogu.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.network.update.GhProxy
import com.xingbaogu.domain.usecase.update.UpdateInfo
import com.xingbaogu.update.UpdateInstaller
import com.xingbaogu.domain.usecase.update.CheckUpdateUseCase
import com.xingbaogu.ui.format.message
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 应用内更新：每日首次启动自动检查，关于页可手动检查、看更新日志、选 gh 代理并下载安装。 */
@HiltViewModel
class UpdateViewModel @Inject constructor(
    private val check: CheckUpdateUseCase,
    private val installer: UpdateInstaller,
) : ViewModel() {

    data class UiState(
        val info: UpdateInfo? = null,
        val checking: Boolean = false,
        /** 下载进度 0..1；null 表示没在下载。 */
        val progress: Float? = null,
        val proxy: GhProxy = GhProxy.NONE,
        val error: String? = null,
        val checked: Boolean = false,
        val noticeShown: Boolean = false,
    ) {
        val busy: Boolean get() = checking || progress != null
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            (check.ghProxy() as? Result.Success)?.value?.let { _state.value = _state.value.copy(proxy = GhProxy(it.orEmpty())) }
        }
    }

    fun refreshProxy() {
        viewModelScope.launch {
            (check.ghProxy() as? Result.Success)?.value?.let { _state.value = _state.value.copy(proxy = GhProxy(it.orEmpty())) }
        }
    }

    /** 每天首次启动调用；当天已检查则什么都不做。发现新版本时发一条提示。 */
    fun autoCheck() {
        viewModelScope.launch {
            val info = (check.check() as? Result.Success)?.value ?: return@launch
            if (info.hasNew) _state.value = _state.value.copy(info = info)
        }
    }

    fun checkNow() {
        if (_state.value.busy) return
        _state.value = _state.value.copy(checking = true, error = null)
        viewModelScope.launch {
            try {
                when (val r = check.check(force = true)) {
                    is Result.Success -> {
                        val info = r.value
                        // 查到了但没有发布：单独说明，不要显示成「已是最新版本」。
                        val unpublished = info == null
                        _state.value = _state.value.copy(
                            info = info, checking = false, checked = true,
                            error = if (unpublished) "GitHub 上还没有发布版本" else null,
                        )
                        when {
                            unpublished -> _messages.tryEmit("还没有发布版本")
                            info?.hasNew == true -> _messages.tryEmit("发现新版本 ${info.release.version}")
                            else -> _messages.tryEmit("已是最新版本")
                        }
                    }
                    is Result.Failure -> _state.value = _state.value.copy(checking = false, checked = true, error = describe(r.error))
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                _state.value = _state.value.copy(checking = false, checked = true, error = e.message ?: "检查更新失败")
            }
        }
    }

    fun setProxy(prefix: String) {
        viewModelScope.launch {
            when (val r = check.setGhProxy(prefix)) {
                is Result.Success -> _state.value = _state.value.copy(proxy = GhProxy(prefix.trim()))
                is Result.Failure -> _messages.tryEmit(r.error.message())
            }
        }
    }

    fun downloadAndInstall() {
        val info = _state.value.info ?: return
        if (!info.hasNew || _state.value.busy) return
        _state.value = _state.value.copy(progress = 0f, error = null)
        viewModelScope.launch {
            try {
                val file: File = installer.download(
                    com.xingbaogu.core.network.update.AppRelease(
                        info.release.version, info.release.notes, info.release.apkUrl, info.release.apkSize, info.release.pageUrl,
                    ),
                    _state.value.proxy,
                ) { copied, total ->
                    val ratio = total?.takeIf { it > 0 }?.let { (copied.toDouble() / it).toFloat() }?.coerceIn(0f, 1f)
                    _state.value = _state.value.copy(progress = ratio ?: 0f)
                }
                _state.value = _state.value.copy(progress = null)
                installer.install(file)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                _state.value = _state.value.copy(progress = null, error = e.message ?: "下载失败，请重试或切换代理")
            }
        }
    }

    /** 更新场景下的错误文案：说清是没开联网、超时还是连不上 GitHub。 */
    private fun describe(error: AppError): String = when (error) {
        AppError.TIMEOUT -> "连接 GitHub 超时，请稍后重试"
        AppError.NETWORK ->
            if (_state.value.proxy.enabled) "连接 GitHub 失败，请检查网络或换个代理后重试"
            else "连接 GitHub 失败，请检查网络，或在下方开启代理后重试"
        else -> error.message()
    }
}
