package com.dozy.api.contracts.v1.character

/** Known outcomes of `POST /api/v1/characters`. */
sealed interface CharacterCreateResponseV1 {
    data class Created(
        val body: CreatedCharacterResponse,
    ) : CharacterCreateResponseV1

    data class InvalidInput(
        val error: CharactersSaveError.Validation,
    ) : CharacterCreateResponseV1

    data object ReferenceUnavailable : CharacterCreateResponseV1

    data object IdempotencyConflict : CharacterCreateResponseV1

    data object Conflict : CharacterCreateResponseV1
}

/** Known outcomes of `PUT /api/v1/characters/{id}`. */
sealed interface CharacterUpdateResponseV1 {
    data object Updated : CharacterUpdateResponseV1

    data class InvalidInput(
        val error: CharactersSaveError.Validation,
    ) : CharacterUpdateResponseV1

    data object ReferenceUnavailable : CharacterUpdateResponseV1

    data object NotFound : CharacterUpdateResponseV1

    data object Conflict : CharacterUpdateResponseV1
}

/** Known outcomes of `DELETE /api/v1/characters/{id}`. */
sealed interface CharacterDeleteResponseV1 {
    data object Deleted : CharacterDeleteResponseV1

    data object NotFound : CharacterDeleteResponseV1
}

/** Known outcomes of `GET /api/v1/characters`. */
sealed interface CharacterListResponseV1 {
    val etag: String?

    data class Found(
        val body: List<CharacterDto>,
        override val etag: String?,
    ) : CharacterListResponseV1

    data class NotModified(
        override val etag: String?,
    ) : CharacterListResponseV1
}
