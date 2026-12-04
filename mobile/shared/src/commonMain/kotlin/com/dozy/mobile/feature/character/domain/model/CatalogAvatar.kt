package com.dozy.mobile.feature.character.domain.model

data class CatalogAvatar(
    val avatar: Character.Avatar,
    val category: Category,
    val name: String,
) {
    enum class Category { PERSON, ANIMAL }
}
