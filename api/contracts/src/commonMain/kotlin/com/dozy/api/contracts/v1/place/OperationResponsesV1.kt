package com.dozy.api.contracts.v1.place

/** Known outcomes of `POST /api/v1/places`. */
sealed interface PlaceCreateResponseV1 {
    data class Created(
        val body: CreatedPlaceResponse,
    ) : PlaceCreateResponseV1

    data class InvalidInput(
        val error: PlacesSaveError.InvalidField,
    ) : PlaceCreateResponseV1

    data object IdempotencyConflict : PlaceCreateResponseV1
}

/** Known outcomes of `GET /api/v1/places`. */
sealed interface PlaceListResponseV1 {
    val etag: String?

    data class Found(
        val body: PlacesResponse,
        override val etag: String?,
    ) : PlaceListResponseV1

    data class NotModified(
        override val etag: String?,
    ) : PlaceListResponseV1
}
