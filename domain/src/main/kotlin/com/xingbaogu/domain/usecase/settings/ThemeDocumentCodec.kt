package com.xingbaogu.domain.usecase.settings

import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.model.theme.ThemeConfig

/** Exchange format used by theme management. The implementation belongs to the data layer. */
public interface ThemeDocumentCodec {
    public fun decode(document: String): Result<ThemeConfig>
    public fun encode(config: ThemeConfig): Result<String>

    public companion object {
        public const val FORMAT: String = "xingbaogu-theme"
        public const val VERSION: Int = 1

        public fun supports(format: String, version: Int): Boolean = format == FORMAT && version == VERSION
    }
}
