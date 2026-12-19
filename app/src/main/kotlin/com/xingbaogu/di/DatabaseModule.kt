@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.xingbaogu.di

import android.content.Context
import android.os.Build
import com.xingbaogu.BuildConfig
import com.xingbaogu.backup.BackupScheduleController
import com.xingbaogu.core.common.dispatcher.AppDispatchers
import com.xingbaogu.core.common.result.AppError
import com.xingbaogu.core.common.result.Result
import com.xingbaogu.core.database.XingbaoguDatabase
import com.xingbaogu.core.database.backup.DatabaseSnapshot
import com.xingbaogu.core.database.backup.RoomBackupArchiveRepository
import com.xingbaogu.core.database.importer.RoomLegacyImportRepository
import com.xingbaogu.core.database.seed.seedForBuild
import com.xingbaogu.domain.repository.BackupArchiveRepository
import com.xingbaogu.domain.repository.LegacyImportRepository
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.InputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

@Module
@InstallIn(SingletonComponent::class)
internal object DatabaseModule {
    // DatabaseSnapshot opens Room via XingbaoguDatabase.open and can replace it during restore.
    @Provides @Singleton
    fun database(
        @ApplicationContext context: Context,
        schedules: Lazy<BackupScheduleController>,
    ): DatabaseSnapshot {
        val stopScheduling: suspend () -> Unit = {
            if (schedules.get().cancel() is Result.Failure) throw IOException("Failed to cancel backup schedule")
        }
        return DatabaseSnapshot(
            context, "xingbaogu.db", context.filesDir.resolve("images"),
            context.noBackupFilesDir.resolve("restore-journal"), stopScheduling,
        )
    }

    @Provides @Singleton
    fun archives(
        @ApplicationContext context: Context,
        database: DatabaseSnapshot,
        dispatchers: AppDispatchers,
    ): BackupArchiveRepository = RoomBackupArchiveRepository(
        database,
        context.getExternalFilesDir("backup") ?: context.noBackupFilesDir.resolve("backup"),
        context.cacheDir.resolve("backup-staging"),
        BuildConfig.VERSION_NAME,
        Build.MODEL,
        dispatchers.io,
    )

    @Provides @Singleton
    fun legacy(database: DatabaseSnapshot, room: LiveRoom): LegacyImportRepository {
        val importer = RoomLegacyImportRepository(database)
        return object : LegacyImportRepository by importer {
            override suspend fun preview(archiveId: String, source: InputStream) =
                room.seeded { importer.preview(archiveId, source) }
        }
    }
}

/** Repository calls follow the live Room instance. Room's invalidation flows restart after restore. */
@Singleton
internal class LiveRoom @Inject constructor(
    @ApplicationContext private val context: Context,
    private val snapshot: DatabaseSnapshot,
    private val dispatchers: AppDispatchers,
) {
    private var seededDatabase: XingbaoguDatabase? = null

    suspend fun <T> call(block: suspend (XingbaoguDatabase) -> T): T {
        val seedAndCall: suspend (XingbaoguDatabase) -> T = { db ->
            if (seededDatabase !== db) {
                seedForBuild(context, db, System.currentTimeMillis())
                seededDatabase = db
            }
            block(db)
        }
        return snapshot.withDatabase(seedAndCall)
    }

    suspend fun <T> seeded(block: suspend () -> T): T {
        call { Unit }
        return block()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun <T> observe(block: (XingbaoguDatabase) -> Flow<Result<T>>): Flow<Result<T>> =
        snapshot.generation.flatMapLatest { generation ->
            flow { emitAll(call { block(it) }) }.catch { failure ->
                // An observer can see a closing connection before the replacement is published.
                if (failure is CancellationException || failure !is Exception) throw failure
                if (snapshot.generation.value == generation) emit(Result.Failure(AppError.STORAGE))
            }
        }.flowOn(dispatchers.io)
}

internal class LiveRepository<T>(
    private val room: LiveRoom,
    private val create: (XingbaoguDatabase) -> T,
) {
    private var database: XingbaoguDatabase? = null
    private var repository: T? = null

    suspend fun <R> call(block: suspend T.() -> R): R = room.call { db -> get(db).block() }

    fun <R> observe(block: T.() -> Flow<Result<R>>): Flow<Result<R>> = room.observe { db -> get(db).block() }

    // The owner serializes construction and calls to get with restore.
    private fun get(db: XingbaoguDatabase): T {
        if (database !== db) {
            repository = create(db)
            database = db
        }
        return checkNotNull(repository)
    }
}
