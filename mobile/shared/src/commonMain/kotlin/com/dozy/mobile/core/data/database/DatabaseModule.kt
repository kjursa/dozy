package com.dozy.mobile.core.data.database

import androidx.room3.RoomDatabase
import com.dozy.mobile.core.data.sync.SyncRequests
import com.dozy.mobile.core.data.sync.foregroundSyncModule
import com.dozy.mobile.core.data.sync.syncRetryMigration
import org.koin.dsl.module
import org.koin.dsl.onClose

fun interface DatabaseBuilderFactory {
    fun create(): RoomDatabase.Builder<DozyDatabase>
}

val databaseModule =
    module {
        includes(foregroundSyncModule)
        single {
            get<DatabaseBuilderFactory>()
                .create()
                .addMigrations(syncStateMigration, syncRetryMigration)
                .setDriver(get())
                .build()
        } onClose
            { it?.close() }
        single { SyncRequests(get<DozyDatabase>().syncRetries()) }
        single { get<DozyDatabase>().characters() }
        single { get<DozyDatabase>().places() }
        single { get<DozyDatabase>().generations() }
        single { get<DozyDatabase>().creationDrafts() }
    }
