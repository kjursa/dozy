package com.dozy.features.characteravatar.data

import com.dozy.domain.id.AssetId
import com.dozy.features.characteravatar.domain.model.AvatarCatalog

internal fun predefinedAvatarCatalog(assetBaseUrl: String): AvatarCatalog {
    fun entry(
        id: String,
        category: AvatarCatalog.Category,
        name: String,
    ) = AvatarCatalog.Entry(
        requireNotNull(AssetId.parse(id)),
        "${assetBaseUrl.trimEnd('/')}/avatar-catalog/$id.png",
        category,
        name,
    )
    return AvatarCatalog(
        listOf(
            entry("asset-01a23f01-d62a-702d-bfbd-ab837732b334", AvatarCatalog.Category.PERSON, "Boy"),
            entry("asset-01a23f01-d62a-75c6-a1c9-aba8af722319", AvatarCatalog.Category.ANIMAL, "Dragon"),
        ),
    )
}
