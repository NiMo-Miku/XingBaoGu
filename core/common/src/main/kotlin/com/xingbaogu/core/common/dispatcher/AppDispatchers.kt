package com.xingbaogu.core.common.dispatcher

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** [io] is for database and network calls, and [default] is for JSON and CPU work. */
public class AppDispatchers public constructor(
    public val io: CoroutineDispatcher = Dispatchers.IO,
    public val default: CoroutineDispatcher = Dispatchers.Default,
)
