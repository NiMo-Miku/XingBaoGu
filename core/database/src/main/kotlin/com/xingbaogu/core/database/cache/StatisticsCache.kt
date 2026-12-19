package com.xingbaogu.core.database.cache

import android.os.SystemClock
import androidx.room.InvalidationTracker
import com.xingbaogu.core.model.statistics.StatisticsData
import com.xingbaogu.core.model.statistics.StatisticsQuery
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One cache per repository/Room instance. The key is the entire immutable query. */
internal class StatisticsCache(
    tracker: InvalidationTracker,
    private val nowMillis: () -> Long = SystemClock::elapsedRealtime,
) {
    private data class Entry(val data: StatisticsData, val loadedAt: Long)

    private val lock = Any()
    private val entries = LinkedHashMap<StatisticsQuery, Entry>(16, 0.75f, true)
    private val revision = MutableStateFlow(0L)
    val revisions: StateFlow<Long> = revision.asStateFlow()

    // Keep this observer alive with the repository, even when there are no collectors.
    // Room holds it weakly, so replacing the repository can free the cache.
    private val observer = object : InvalidationTracker.Observer(
        "bill", "transfer", "asset", "parent_category", "child_category", "statistics_setting",
    ) {
        override fun onInvalidated(tables: Set<String>) {
            synchronized(lock) {
                entries.clear()
                revision.value += 1
            }
        }
    }

    init {
        tracker.addWeakObserver(observer)
    }

    suspend fun getOrLoad(query: StatisticsQuery, load: suspend () -> StatisticsData): StatisticsData {
        val loadedAt = nowMillis()
        val expectedRevision = synchronized(lock) {
            entries[query]?.let { entry ->
                if (loadedAt - entry.loadedAt < MAX_AGE_MILLIS) return entry.data
                entries.remove(query)
            }
            revision.value
        }
        val data = load()
        synchronized(lock) {
            // An in-flight query must not reinsert a snapshot invalidated by a concurrent write.
            if (revision.value == expectedRevision && nowMillis() - loadedAt < MAX_AGE_MILLIS) {
                entries[query] = Entry(data, loadedAt)
                if (entries.size > MAX_ENTRIES) entries.remove(entries.keys.first())
            }
        }
        return data
    }

    private companion object {
        const val MAX_AGE_MILLIS = 60_000L
        const val MAX_ENTRIES = 64
    }
}
