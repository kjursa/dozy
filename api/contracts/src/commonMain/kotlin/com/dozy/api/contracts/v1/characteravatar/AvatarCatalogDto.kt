package com.dozy.api.contracts.v1.characteravatar

import kotlinx.serialization.Serializable

@Serializable
data class AvatarCatalogDto(
    val avatars: List<CatalogAvatarDto>,
)

@Serializable
data class CatalogAvatarDto(
    val id: String,
    val url: String,
    val category: String,
    val name: String,
)

enum class AvatarCategory { PERSON, ANIMAL }
