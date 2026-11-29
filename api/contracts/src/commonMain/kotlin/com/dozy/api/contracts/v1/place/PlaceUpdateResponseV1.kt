package com.dozy.api.contracts.v1.place

/**
 * Outcomes defined by PUT /api/v1/places/{id} after authentication.
 *
 * Updated has no response body (204). InvalidRequest uses INVALID_REQUEST (400).
 * NotFound (404), Forbidden (403), Conflict (409), and InvalidInput (422) use
 * the existing Places error envelope.
 */
sealed interface PlaceUpdateResponseV1 {
    data object Updated : PlaceUpdateResponseV1

    data object InvalidRequest : PlaceUpdateResponseV1

    data object NotFound : PlaceUpdateResponseV1

    data object Forbidden : PlaceUpdateResponseV1

    data object Conflict : PlaceUpdateResponseV1

    data class InvalidInput(
        val error: PlacesSaveError.InvalidField,
    ) : PlaceUpdateResponseV1
}
