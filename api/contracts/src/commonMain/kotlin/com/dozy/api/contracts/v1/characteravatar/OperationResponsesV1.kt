package com.dozy.api.contracts.v1.characteravatar

/** Known outcomes of `POST /api/v1/character-avatars`. */
sealed interface AvatarStartResponseV1 {
    data class Accepted(
        val body: AvatarJobDto,
    ) : AvatarStartResponseV1

    data class InvalidInput(
        val error: AvatarStartError.Validation,
    ) : AvatarStartResponseV1
}

/** Known outcomes of `GET /api/v1/character-avatars/{jobId}`. */
sealed interface AvatarStatusResponseV1 {
    data class Found(
        val body: AvatarJobDto,
    ) : AvatarStatusResponseV1

    data object NotFound : AvatarStatusResponseV1
}
