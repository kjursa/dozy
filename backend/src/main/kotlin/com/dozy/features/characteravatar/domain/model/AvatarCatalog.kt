package com.dozy.features.characteravatar.domain.model

import com.dozy.domain.id.AssetId

class AvatarCatalog(
    val entries: List<Entry>,
) {
    private val byId = entries.associateBy { it.id }

    operator fun get(id: AssetId): Entry? = byId[id]

    data class Entry(
        val id: AssetId,
        val url: String,
        val category: Category,
        val name: String,
    )

    enum class Category { PERSON, ANIMAL }
}
