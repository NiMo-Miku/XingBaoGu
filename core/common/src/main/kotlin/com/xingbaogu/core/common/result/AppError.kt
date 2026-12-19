package com.xingbaogu.core.common.result

/** Stable cross-layer categories with no exception, free-form detail, or credentials. */
public enum class AppError {
    VALIDATION,
    NETWORK_DISABLED,
    PERMISSION_DENIED,
    AUTHENTICATION,
    QUOTA_EXCEEDED,
    TIMEOUT,
    STORAGE,
    CONFLICT,
    UNSUPPORTED_FORMAT,
    CORRUPT_DATA,
    NETWORK,
    UNKNOWN,
}
