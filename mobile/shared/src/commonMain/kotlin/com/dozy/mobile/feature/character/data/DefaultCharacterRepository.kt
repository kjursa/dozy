package com.dozy.mobile.feature.character.data

import com.dozy.api.client.ApiDisabledException
import com.dozy.api.client.TechnicalError
import com.dozy.api.client.character.CharactersClients
import com.dozy.api.client.character.v1.CharactersDeleteResult
import com.dozy.api.client.character.v1.CharactersSaveResult
import com.dozy.api.client.characteravatar.CharacterAvatarsClients
import com.dozy.api.client.characteravatar.v1.AvatarStartResult
import com.dozy.api.client.characteravatar.v1.AvatarStatusResult
import com.dozy.api.contracts.v1.character.CharacterCreateResponseV1
import com.dozy.api.contracts.v1.character.CharacterListResponseV1
import com.dozy.api.contracts.v1.character.CharacterUpdateResponseV1
import com.dozy.api.contracts.v1.characteravatar.AvatarJobState
import com.dozy.mobile.core.config.ApiConfig
import com.dozy.mobile.core.data.database.SyncState
import com.dozy.mobile.core.data.sync.SyncAttempt
import com.dozy.mobile.core.data.sync.SyncKey
import com.dozy.mobile.core.data.sync.SyncKind
import com.dozy.mobile.core.data.sync.SyncRequests
import com.dozy.mobile.core.data.sync.SyncRetry
import com.dozy.mobile.core.data.sync.network
import com.dozy.mobile.core.data.sync.toSyncAttempt
import com.dozy.mobile.feature.character.data.database.CHARACTERS_SYNC
import com.dozy.mobile.feature.character.data.database.CharacterDao
import com.dozy.mobile.feature.character.data.database.CharacterEntity
import com.dozy.mobile.feature.character.domain.model.Character
import com.dozy.mobile.feature.character.domain.model.CharacterSync
import com.dozy.mobile.feature.character.domain.model.CreateCharacterInput
import com.dozy.mobile.feature.character.domain.model.SavedCharacter
import com.dozy.mobile.feature.character.domain.repository.CharacterRepository
import com.kjursa.foundation.coroutines.runCatchingSuspend
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Mutations, acknowledgements, and refreshes are serialized. */
class DefaultCharacterRepository(
    private val dao: CharacterDao,
    private val characters: CharactersClients,
    private val avatars: CharacterAvatarsClients,
    private val config: ApiConfig = ApiConfig(null),
    private val sync: SyncRequests? = null,
) : CharacterRepository {
    private val mutations = Mutex()

    override suspend fun generateAvatar(input: CreateCharacterInput): Character.Avatar? {
        var job =
            when (val result = sync.network { avatars.v1.start(input.toAvatarDto()) }) {
                is AvatarStartResult.Success -> result.response
                is AvatarStartResult.ApiError -> error("Avatar submission failed")
                is AvatarStartResult.TechnicalError -> {
                    if ((result.error as? TechnicalError.Communication)?.exception is ApiDisabledException) return null
                    error("Avatar submission unavailable")
                }
            }
        val id = job.jobId
        repeat(121) { poll ->
            check(job.jobId == id) { "Mismatched avatar job" }
            when (job.status) {
                AvatarJobState.READY.name -> return requireNotNull(job.asset).toDomain(config.allowLocalAssetHttp)
                AvatarJobState.FAILED.name -> error("Avatar generation failed")
                AvatarJobState.QUEUED.name, AvatarJobState.RUNNING.name -> Unit
                else -> error("Unknown avatar state")
            }
            check(poll < 120) { "Avatar generation timed out" }
            delay(1000)
            job =
                when (val result = sync.network { avatars.v1.status(id) }) {
                    is AvatarStatusResult.Success -> result.response
                    is AvatarStatusResult.ApiError, is AvatarStatusResult.TechnicalError -> error("Avatar status unavailable")
                }
        }
        error("Avatar generation timed out")
    }

    override fun observe() = dao.observe().map { rows -> rows.map { it.toDomain() } }

    override fun observe(id: Character.Id) = dao.observe(id.value).map { it?.toDomain() }

    override suspend fun delete(id: Character.Id): CharacterSync =
        mutations.withLock {
            val key = SyncKey(SyncKind.CHARACTER, id.value)
            val retry = sync?.prepare(key)
            dao.markDeleted(id.value)
            sync?.appendTask(key)
            val result = sendDeletion(id.value)
            if (retry != null) sync.afterAttempt(key, retry, result)
            result.toCharacterSync()
        }

    private suspend fun sendDeletion(id: String): SyncAttempt =
        when (val result = sync.network { characters.v1.delete(id) }) {
            CharactersDeleteResult.Success -> SyncAttempt.DONE
            is CharactersDeleteResult.ApiError -> SyncAttempt.REJECTED
            is CharactersDeleteResult.TechnicalError -> result.error.toSyncAttempt()
        }

    internal suspend fun pendingSyncIds(): List<String> = dao.pendingIds()

    internal suspend fun syncEntry(
        id: String,
        expected: SyncRetry,
    ): Boolean =
        mutations.withLock {
            requireNotNull(sync).process(SyncKey(SyncKind.CHARACTER, id), expected) {
                val row = dao.syncRow(id)
                when {
                    row?.deleted == true -> sendDeletion(id)
                    row?.pendingSync == true -> send(row)
                    else -> SyncAttempt.DONE
                }
            }
        }

    override suspend fun refresh(): Boolean =
        mutations.withLock {
            // Retain tombstones even after acknowledgement to reject stale server snapshots.
            if (sync == null) {
                dao.deletedIds().forEach { sendDeletion(it) }
                dao
                    .observe()
                    .first()
                    .filter { it.pendingSync }
                    .forEach { send(it) }
            }
            val response = characters.v1.list(dao.syncValue(CHARACTERS_SYNC)).responseV1
            when (response) {
                is CharacterListResponseV1.NotModified -> return@withLock true
                null -> return@withLock false
                is CharacterListResponseV1.Found -> Unit
            }
            val snapshot = response.body
            require(snapshot.map { it.id }.distinct().size == snapshot.size) { "Duplicate character IDs" }
            val entities = snapshot.map { it.toDomain(config.allowLocalAssetHttp).toEntity(pendingSync = false) }
            dao.replaceSnapshot(entities, response.etag)
            true
        }

    override suspend fun update(character: Character): SavedCharacter? =
        mutations.withLock {
            val row = character.toEntity(pendingSync = true)
            val key = SyncKey(SyncKind.CHARACTER, row.id)
            val retry = sync?.prepare(key)
            val changed = dao.updateExisting(row.id, row.name, row.personality, row.appearance, row.type, row.avatarId, row.avatarUrl)
            if (changed == 0) return@withLock null
            sync?.appendTask(key)
            val result = send(row)
            if (retry != null) sync.afterAttempt(key, retry, result)
            SavedCharacter(character, result.toCharacterSync())
        }

    override suspend fun create(
        input: CreateCharacterInput,
        avatar: Character.Avatar,
        requestKey: String?,
    ): SavedCharacter =
        mutations.withLock {
            check(!avatar.id.value.startsWith("fake:") && !avatar.url.value.startsWith("bundled-avatar:"))
            val details = Character.Details(input.name, input.personality, input.appearance, input.type)
            val response = characters.v1.create(details.toSaveRequest(avatar), requestKey).responseV1
            check(response is CharacterCreateResponseV1.Created) { "Character creation failed" }
            val character = Character(Character.Id(response.body.id), details, avatar)
            dao.saveSyncValue(SyncState(CHARACTERS_SYNC, null))
            dao.upsert(character.toEntity(pendingSync = false))
            SavedCharacter(character, CharacterSync.SYNCED)
        }

    private suspend fun send(row: CharacterEntity): SyncAttempt {
        // Bundled previews have no server asset metadata and must remain local-only.
        if (row.avatarId?.startsWith("fake:") == true || row.avatarUrl?.startsWith("bundled-avatar:") == true) {
            return SyncAttempt.REJECTED
        }
        when (val result = sync.network { characters.v1.save(row.id, row.toDomain().toSaveRequest()) }) {
            CharactersSaveResult.Success -> check(result.responseV1 == CharacterUpdateResponseV1.Updated)
            is CharactersSaveResult.ApiError -> return SyncAttempt.REJECTED
            is CharactersSaveResult.TechnicalError -> return result.error.toSyncAttempt()
        }
        val updated =
            runCatchingSuspend {
                dao.saveSyncValue(SyncState(CHARACTERS_SYNC, null))
                dao.upsert(row.copy(pendingSync = false))
            }
        return if (updated.isSuccess) SyncAttempt.DONE else SyncAttempt.OFFLINE
    }
}

private fun SyncAttempt.toCharacterSync(): CharacterSync = if (this == SyncAttempt.DONE) CharacterSync.SYNCED else CharacterSync.PENDING
