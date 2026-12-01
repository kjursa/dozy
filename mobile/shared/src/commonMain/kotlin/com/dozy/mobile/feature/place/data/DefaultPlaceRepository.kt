package com.dozy.mobile.feature.place.data

import com.dozy.api.client.place.PlacesClients
import com.dozy.api.client.place.v1.PlacesSaveResult
import com.dozy.api.contracts.v1.place.PlaceCreateResponseV1
import com.dozy.api.contracts.v1.place.PlaceListResponseV1
import com.dozy.api.contracts.v1.place.PlaceUpdateResponseV1
import com.dozy.mobile.core.data.database.SyncState
import com.dozy.mobile.core.data.sync.SyncAttempt
import com.dozy.mobile.core.data.sync.SyncKey
import com.dozy.mobile.core.data.sync.SyncKind
import com.dozy.mobile.core.data.sync.SyncRequests
import com.dozy.mobile.core.data.sync.SyncRetry
import com.dozy.mobile.core.data.sync.network
import com.dozy.mobile.core.data.sync.toSyncAttempt
import com.dozy.mobile.feature.place.data.database.PLACES_SYNC
import com.dozy.mobile.feature.place.data.database.PlaceDao
import com.dozy.mobile.feature.place.data.database.PlaceEntity
import com.dozy.mobile.feature.place.domain.model.Place
import com.dozy.mobile.feature.place.domain.model.PlaceInput
import com.dozy.mobile.feature.place.domain.model.PlaceSync
import com.dozy.mobile.feature.place.domain.repository.PlaceRepository
import com.kjursa.foundation.coroutines.runCatchingSuspend
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class DefaultPlaceRepository(
    private val dao: PlaceDao,
    private val places: PlacesClients,
    private val bundled: List<Place>,
    private val sync: SyncRequests? = null,
) : PlaceRepository {
    private val mutations = Mutex()

    override fun observe() =
        dao
            .observe()
            .map { rows ->
                val saved = rows.map { it.toDomain() }
                saved + bundled.filterNot { fallback -> saved.any { it.id == fallback.id } }
            }.catch {
                emit(bundled)
                throw it
            }

    override suspend fun find(id: Place.Id) = dao.find(id.value)?.toDomain() ?: bundled.find { it.id == id }

    override suspend fun refresh(): Boolean =
        mutations.withLock {
            if (sync == null) dao.pending().forEach { send(it) }
            val response = places.v1.list(dao.syncValue(PLACES_SYNC)).responseV1
            when (response) {
                is PlaceListResponseV1.NotModified -> return@withLock true
                null -> return@withLock false
                is PlaceListResponseV1.Found -> Unit
            }
            val rows = response.body.places.map { it.toEntity() }
            require(rows.map { it.id }.distinct().size == rows.size)
            dao.replaceRemote(rows, response.etag)
            true
        }

    override suspend fun create(
        input: PlaceInput,
        requestKey: String?,
    ): Place =
        mutations.withLock {
            val response = places.v1.create(input.toSaveRequest(), requestKey).responseV1
            check(response is PlaceCreateResponseV1.Created) { "Place creation failed" }
            val id = Place.Id(response.body.id)
            val place = Place(id, input.name, input.description, input.inhabitants, Place.Origin.USER, true, response.body.imageUrl)
            dao.saveSyncValue(SyncState(PLACES_SYNC, null))
            dao.upsert(place.toEntity().copy(pendingSync = false))
            place
        }

    override suspend fun save(place: Place): PlaceSync =
        mutations.withLock {
            require(place.canEdit)
            // Check the stored authority too: caller-supplied origin cannot grant edit permission.
            val existing = find(place.id)
            require(existing?.canEdit == true)
            val key = SyncKey(SyncKind.PLACE, place.id.value)
            val retry = sync?.prepare(key)
            val row = place.toEntity()
            dao.upsert(row)
            sync?.appendTask(key)
            val result = send(row)
            if (retry != null) sync.afterAttempt(key, retry, result)
            if (result == SyncAttempt.DONE) PlaceSync.SYNCED else PlaceSync.PENDING
        }

    internal suspend fun pendingSyncIds(): List<String> = dao.pending().map { it.id }

    internal suspend fun syncEntry(
        id: String,
        expected: SyncRetry,
    ): Boolean =
        mutations.withLock {
            requireNotNull(sync).process(SyncKey(SyncKind.PLACE, id), expected) {
                val row = dao.find(id)?.takeIf { it.local && it.pendingSync }
                if (row == null) SyncAttempt.DONE else send(row)
            }
        }

    private suspend fun send(row: PlaceEntity): SyncAttempt {
        val result = sync.network { places.v1.save(row.id, row.toDomain().toSaveRequest()) }
        when (result) {
            is PlacesSaveResult.Response ->
                when (result.response) {
                    PlaceUpdateResponseV1.Updated -> Unit
                    PlaceUpdateResponseV1.Conflict,
                    PlaceUpdateResponseV1.Forbidden,
                    PlaceUpdateResponseV1.NotFound,
                    is PlaceUpdateResponseV1.InvalidInput,
                    -> return SyncAttempt.REJECTED
                }
            is PlacesSaveResult.ApiError -> return SyncAttempt.REJECTED
            is PlacesSaveResult.TechnicalError -> return result.error.toSyncAttempt()
        }
        val updated =
            runCatchingSuspend {
                dao.saveSyncValue(SyncState(PLACES_SYNC, null))
                dao.upsert(row.copy(pendingSync = false))
            }
        return if (updated.isSuccess) SyncAttempt.DONE else SyncAttempt.OFFLINE
    }
}
