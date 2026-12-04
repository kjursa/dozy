package com.dozy.api.contracts.v1.character

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

@Serializable
data class AvatarDto(
    val id: String,
    val url: String,
)

@Serializable
data class CharacterDto(
    val id: String,
    val name: String,
    val personality: String,
    val appearance: String,
    val type: String,
    val avatar: AvatarDto? = null,
)

@Serializable
@OptIn(ExperimentalSerializationApi::class)
data class SaveCharacterRequest(
    val name: String,
    val personality: String,
    val appearance: String,
    val type: String,
    val avatar: AvatarDto? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val avatarId: String? = null,
)

enum class CharacterType { CHILD, ANIMAL, FANTASY, OTHER }

@Serializable
data class CreatedCharacterResponse(
    val id: String,
)
