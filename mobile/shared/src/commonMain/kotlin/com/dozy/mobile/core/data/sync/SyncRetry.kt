package com.dozy.mobile.core.data.sync

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import com.dozy.api.client.ApiDisabledException
import com.dozy.api.client.InvalidRequestException
import com.dozy.api.client.TechnicalError

enum class SyncKind { PLACE, CHARACTER, STORY }

data class SyncKey(
    val kind: SyncKind,
    val id: String,
)

enum class SyncAttempt { DONE, POLL, SERVER_FAILURE, OFFLINE, REJECTED }

internal fun TechnicalError.toSyncAttempt(): SyncAttempt =
    when (this) {
        is TechnicalError.Server -> SyncAttempt.SERVER_FAILURE
        is TechnicalError.Communication ->
            if (exception is InvalidRequestException || exception is ApiDisabledException) SyncAttempt.REJECTED else SyncAttempt.OFFLINE
    }

@Entity(tableName = "sync_retries", primaryKeys = ["kind", "entryId"])
data class SyncRetry(
    val kind: String,
    val entryId: String,
    val revision: Long = 0,
    val serverFailures: Int = 0,
    val nextAttemptAt: Long = 0,
    val blocked: Boolean = false,
)

@Dao
interface SyncRetryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(row: SyncRetry)

    @Query("SELECT * FROM sync_retries WHERE kind = :kind AND entryId = :id")
    suspend fun find(
        kind: String,
        id: String,
    ): SyncRetry?

    @Query(
        "UPDATE sync_retries SET revision = revision + 1, serverFailures = 0, nextAttemptAt = 0, blocked = 0 " +
            "WHERE kind = :kind AND entryId = :id",
    )
    suspend fun reset(
        kind: String,
        id: String,
    )

    @Query(
        "UPDATE sync_retries SET serverFailures = :failures, nextAttemptAt = :next, blocked = :blocked " +
            "WHERE kind = :kind AND entryId = :id AND revision = :revision",
    )
    suspend fun record(
        kind: String,
        id: String,
        revision: Long,
        failures: Int,
        next: Long,
        blocked: Boolean,
    ): Int
}

internal val syncRetryMigration =
    object : Migration(2, 3) {
        override suspend fun migrate(connection: SQLiteConnection) {
            connection.execSQL(
                "CREATE TABLE IF NOT EXISTS sync_retries (" +
                    "kind TEXT NOT NULL, entryId TEXT NOT NULL, revision INTEGER NOT NULL, " +
                    "serverFailures INTEGER NOT NULL, nextAttemptAt INTEGER NOT NULL, blocked INTEGER NOT NULL, " +
                    "PRIMARY KEY(kind, entryId))",
            )
        }
    }
