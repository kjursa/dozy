package com.dozy.api.client.place.v1

import com.dozy.api.contracts.v1.place.CreatedPlaceResponse
import com.dozy.api.contracts.v1.place.PlaceUpdateResponseV1
import com.dozy.api.contracts.v1.place.PlacesListError
import com.dozy.api.contracts.v1.place.PlacesResponse
import com.dozy.api.contracts.v1.place.PlacesSaveError
import com.dozy.api.client.TechnicalError as SharedTechnicalError

sealed interface PlacesListResult {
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
