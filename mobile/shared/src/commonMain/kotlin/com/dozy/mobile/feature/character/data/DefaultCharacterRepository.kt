package com.dozy.mobile.feature.character.data

import com.dozy.api.client.ApiDisabledException
import com.dozy.api.client.TechnicalError
import com.dozy.api.client.character.CharactersClients
import com.dozy.api.client.characteravatar.CharacterAvatarsClients
import com.dozy.api.client.characteravatar.v1.AvatarStartResult
import com.dozy.api.client.characteravatar.v1.AvatarStatusResult
import com.dozy.api.contracts.v1.character.CharacterCreateResponseV1
import com.dozy.api.contracts.v1.character.CharacterDeleteResponseV1
import com.dozy.api.contracts.v1.character.CharacterListResponseV1
import com.dozy.api.contracts.v1.character.CharacterUpdateResponseV1
import com.dozy.api.contracts.v1.characteravatar.AvatarJobState
import com.dozy.mobile.core.config.ApiConfig
import com.dozy.mobile.core.data.database.SyncState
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
) : CharacterRepository {
    private val mutations = Mutex()

    override suspend fun generateAvatar(input: CreateCharacterInput): Character.Avatar? {
        var job =
            when (val result = avatars.v1.start(input.toAvatarDto())) {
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
                when (val result = avatars.v1.status(id)) {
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
            dao.markDeleted(id.value)
            synchronizeDeletion(id.value)
        }

    private suspend fun synchronizeDeletion(id: String): CharacterSync =
        if (characters.v1.delete(id).responseV1 == CharacterDeleteResponseV1.Deleted) {
            CharacterSync.SYNCED
        } else {
            CharacterSync.PENDING
        }

    override suspend fun refresh(): Boolean =
        mutations.withLock {
            // Retain tombstones even after acknowledgement to reject stale server snapshots.
            dao.deletedIds().forEach { synchronizeDeletion(it) }
            dao
                .observe()
                .first()
                .filter { it.pendingSync }
                .forEach { synchronize(it) }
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
            val changed = dao.updateExisting(row.id, row.name, row.personality, row.appearance, row.type, row.avatarId, row.avatarUrl)
            if (changed == 0) return@withLock null
            SavedCharacter(character, synchronize(row))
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

    private suspend fun synchronize(row: CharacterEntity): CharacterSync {
        // Bundled previews have no server asset metadata and must remain local-only.
        if (row.avatarId?.startsWith("fake:") == true || row.avatarUrl?.startsWith("bundled-avatar:") == true) {
            return CharacterSync.PENDING
        }
        val acknowledged = characters.v1.save(row.id, row.toDomain().toSaveRequest()).responseV1 == CharacterUpdateResponseV1.Updated
        if (!acknowledged) return CharacterSync.PENDING
        return if (runCatchingSuspend {
                dao.saveSyncValue(SyncState(CHARACTERS_SYNC, null))
                dao.upsert(row.copy(pendingSync = false))
            }.isSuccess
        ) {
            CharacterSync.SYNCED
        } else {
            CharacterSync.PENDING
        }
    }
}
