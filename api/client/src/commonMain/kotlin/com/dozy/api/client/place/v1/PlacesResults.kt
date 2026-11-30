package com.dozy.api.client.place.v1

import com.dozy.api.contracts.v1.place.CreatedPlaceResponse
import com.dozy.api.contracts.v1.place.PlaceCreateResponseV1
import com.dozy.api.contracts.v1.place.PlaceListResponseV1
import com.dozy.api.contracts.v1.place.PlaceUpdateResponseV1
import com.dozy.api.contracts.v1.place.PlacesListError
import com.dozy.api.contracts.v1.place.PlacesResponse
import com.dozy.api.contracts.v1.place.PlacesSaveError
import com.dozy.api.client.TechnicalError as SharedTechnicalError

sealed interface PlacesListResult {
    val responseV1: PlaceListResponseV1?
        get() =
            when (this) {
                is Success -> PlaceListResponseV1.Found(response, etag)
                NotModified -> PlaceListResponseV1.NotModified(null)
                is ApiError, is TechnicalError -> null
            }

    data class Success(
        val response: PlacesResponse,
        val etag: String? = null,
    ) : PlacesListResult

    data object NotModified : PlacesListResult

    data class ApiError(
        val error: PlacesListError,
    ) : PlacesListResult

    data class TechnicalError(
        val error: SharedTechnicalError,
    ) : PlacesListResult
}

sealed interface PlacesCreateResult {
    val responseV1: PlaceCreateResponseV1?
        get() =
            when (this) {
                is Success -> PlaceCreateResponseV1.Created(response)
                is ApiError ->
                    when (error) {
                        is PlacesSaveError.InvalidField -> PlaceCreateResponseV1.InvalidInput(error)
                        PlacesSaveError.IdempotencyConflict -> PlaceCreateResponseV1.IdempotencyConflict
                        PlacesSaveError.Forbidden,
                        PlacesSaveError.NotFound,
                        PlacesSaveError.Conflict,
                        is PlacesSaveError.Unknown,
                        -> null
                    }
                is TechnicalError -> null
            }

    data class Success(
        val response: CreatedPlaceResponse,
    ) : PlacesCreateResult

    data class ApiError(
        val error: PlacesSaveError,
    ) : PlacesCreateResult

    data class TechnicalError(
        val error: SharedTechnicalError,
    ) : PlacesCreateResult
}

sealed interface PlacesSaveResult {
    data class Response(
        val response: PlaceUpdateResponseV1,
    ) : PlacesSaveResult

    data class ApiError(
        val error: PlacesSaveError.Unknown,
    ) : PlacesSaveResult

    data class TechnicalError(
        val error: SharedTechnicalError,
    ) : PlacesSaveResult
}
