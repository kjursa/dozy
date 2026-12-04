package com.dozy.mobile.feature.character.data

import com.dozy.api.contracts.v1.character.AvatarDto
import com.dozy.api.contracts.v1.character.CharacterDto
import com.dozy.api.contracts.v1.character.SaveCharacterRequest
import com.dozy.api.contracts.v1.characteravatar.AvatarCategory
import com.dozy.api.contracts.v1.characteravatar.CatalogAvatarDto
import com.dozy.mobile.core.config.isAllowedAssetUrl
import com.dozy.mobile.feature.character.data.database.CharacterEntity
import com.dozy.mobile.feature.character.domain.model.CatalogAvatar
import com.dozy.mobile.feature.character.domain.model.Character

fun Character.toEntity(pendingSync: Boolean) =
    CharacterEntity(
        id.value,
        details.name.value,
        details.personality.value,
        details.appearance.value,
        requireNotNull(details.type).name,
        pendingSync,
        avatar?.id?.value,
        avatar?.url?.value,
    )

fun CharacterEntity.toDomain() =
    Character(
        Character.Id(id),
        Character.Details(
            Character.Name(name),
            Character.Personality(personality),
            Character.Appearance(appearance),
            Character.Type.valueOf(type),
        ),
        if (avatarId != null &&
            avatarUrl != null
        ) {
            Character.Avatar(Character.Avatar.Id(avatarId), Character.Avatar.Url(avatarUrl))
        } else {
            null
        },
    )

fun Character.toDto() =
    CharacterDto(
        id.value,
        details.name.value,
        details.personality.value,
        details.appearance.value,
        requireNotNull(details.type).name,
        avatar?.let { AvatarDto(it.id.value, it.url.value) },
    )

internal fun CatalogAvatarDto.toDomain(allowLocalHttp: Boolean): CatalogAvatar? {
    val category = AvatarCategory.entries.firstOrNull { it.name == category } ?: return null
    require(name.isNotBlank()) { "Missing catalog avatar name" }
    return CatalogAvatar(AvatarDto(id, url).toDomain(allowLocalHttp), CatalogAvatar.Category.valueOf(category.name), name)
}

fun AvatarDto.toDomain(allowLocalHttp: Boolean = false): Character.Avatar {
    require(id.isNotBlank() && isAllowedAssetUrl(url, allowLocalHttp)) { "Malformed avatar asset" }
    return Character.Avatar(Character.Avatar.Id(id), Character.Avatar.Url(url))
}

fun CharacterDto.toDomain(allowLocalHttp: Boolean = false): Character {
    require(id.isNotBlank()) { "Malformed character" }
    return Character(
        Character.Id(id),
        Character.Details(
            Character.Name(name),
            Character.Personality(personality),
            Character.Appearance(appearance),
            Character.Type.valueOf(type),
        ),
        avatar?.toDomain(allowLocalHttp),
    )
}

fun Character.toSaveRequest() = details.toSaveRequest(avatar)

fun Character.Details.toSaveRequest(avatar: Character.Avatar?) =
    SaveCharacterRequest(
        name.value,
        personality.value,
        appearance.value,
        requireNotNull(type).name,
        avatarId = avatar?.id?.value,
    )
