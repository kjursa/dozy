package com.dozy.features.character.data.repository

import com.dozy.domain.VersionedCollection
import com.dozy.domain.id.CharacterId
import com.dozy.domain.id.IdempotencyKey
import com.dozy.domain.id.OwnerId
import com.dozy.features.asset.data.database.Assets
import com.dozy.features.character.data.database.CharacterDao
import com.dozy.features.character.data.database.Characters
import com.dozy.features.character.domain.model.Character
import com.dozy.features.character.domain.model.SaveCharacter
import com.dozy.features.character.domain.model.SaveCharacterResult
import com.dozy.features.character.domain.repository.CharacterRepository
import com.dozy.features.characteravatar.domain.model.AvatarCatalog
import com.dozy.infrastructure.database.ResourceCreation
import com.dozy.infrastructure.database.SqliteDatabase
import com.dozy.infrastructure.database.registerOwnerPartition
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

class SqliteCharacterRepository(
    private val database: SqliteDatabase,
    private val dao: CharacterDao,
    private val catalog: AvatarCatalog,
) : CharacterRepository {
    override suspend fun list(
        ownerId: OwnerId,
        isCurrent: (String) -> Boolean,
    ): VersionedCollection<Character> = dao.list(ownerId, isCurrent)

    override suspend fun create(
        ownerId: OwnerId,
        command: SaveCharacter,
        requestKey: IdempotencyKey?,
    ): SaveCharacterResult =
        database.write {
            val avatar = resolveAvatar(ownerId, command)
            val creation =
                requestKey?.let {
                    ResourceCreation(
                        ownerId,
                        "character",
                        it,
                        listOf(
                            command.name,
                            command.personality,
                            command.appearance,
                            command.type.name,
                            command.avatar?.id?.value ?: command.avatarId?.value,
                            command.avatar?.url ?: avatar?.url,
                        ),
                    )
                }
            creation?.previous()?.let {
                if (!it.sameInput) return@write SaveCharacterResult.IdempotencyConflict
                val previous = Characters.selectAll().where { Characters.id eq it.id }.single()
                if (previous[Characters.deleted]) return@write SaveCharacterResult.Conflict
                return@write SaveCharacterResult.Created(requireNotNull(CharacterId.parse(it.id)))
            }
            if (avatar == null && (command.avatar != null || command.avatarId != null)) {
                return@write SaveCharacterResult.ReferenceUnavailable
            }
            val id = CharacterId.generate()
            registerOwnerPartition(ownerId)
            Characters.insert {
                it[Characters.id] = id.value
                it[Characters.ownerId] = ownerId.value
                it.setFields(command, avatar)
            }
            creation?.record(id.value)
            SaveCharacterResult.Created(id)
        }

    override suspend fun save(
        ownerId: OwnerId,
        id: CharacterId,
        command: SaveCharacter,
    ): SaveCharacterResult =
        database.write {
            val existing =
                Characters.selectAll().where { Characters.id eq id.value }.singleOrNull()
                    ?: return@write SaveCharacterResult.NotFound
            if (existing[Characters.ownerId] != ownerId.value ||
                existing[Characters.deleted]
            ) {
                return@write SaveCharacterResult.Conflict
            }
            val avatar = resolveAvatar(ownerId, command)
            if (avatar == null && (command.avatar != null || command.avatarId != null)) {
                return@write SaveCharacterResult.ReferenceUnavailable
            }
            Characters.update({ Characters.id eq id.value }) { it.setFields(command, avatar) }
            SaveCharacterResult.Updated
        }

    private fun JdbcTransaction.resolveAvatar(
        ownerId: OwnerId,
        command: SaveCharacter,
    ): Character.Avatar? {
        val id = command.avatar?.id ?: command.avatarId ?: return null
        val expectedUrl = command.avatar?.url
        val url =
            catalog[id]?.url ?: Assets
                .selectAll()
                .where {
                    (Assets.id eq id.value) and (Assets.ownerId eq ownerId.value) and (Assets.status eq "READY")
                }.singleOrNull()
                ?.get(Assets.url) ?: return null
        return Character.Avatar(id, url).takeIf { expectedUrl == null || url == expectedUrl }
    }

    private fun UpdateBuilder<*>.setFields(
        command: SaveCharacter,
        avatar: Character.Avatar?,
    ) {
        this[Characters.name] = command.name
        this[Characters.personality] = command.personality
        this[Characters.appearance] = command.appearance
        this[Characters.type] = command.type
        val isCatalogAvatar = avatar != null && catalog[avatar.id] != null
        this[Characters.catalogAvatarId] = avatar?.id?.value.takeIf { isCatalogAvatar }
        this[Characters.avatarId] = avatar?.id?.value.takeUnless { isCatalogAvatar }
        this[Characters.avatarUrl] = avatar?.url.takeUnless { isCatalogAvatar }
    }

    override suspend fun delete(
        ownerId: OwnerId,
        id: CharacterId,
    ): Boolean =
        database.write {
            // Keep the row permanently: its ID can never be reused, including by its original owner.
            val existing = Characters.selectAll().where { Characters.id eq id.value }.singleOrNull()
            if (existing == null || existing[Characters.ownerId] != ownerId.value) return@write false
            Characters.update({ Characters.id eq id.value }) { it[deleted] = true }
            true
        }
}
