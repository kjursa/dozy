package com.dozy.mobile

import com.dozy.api.client.DozyClient
import com.dozy.api.client.DozyClientConfig
import com.dozy.api.client.TechnicalError
import com.dozy.api.client.place.PlacesClients
import com.dozy.api.client.place.v1.PlacesClient
import com.dozy.api.client.place.v1.PlacesCreateResult
import com.dozy.api.client.place.v1.PlacesListResult
import com.dozy.api.client.place.v1.PlacesSaveResult
import com.dozy.api.contracts.v1.place.PlaceUpdateResponseV1
import com.dozy.api.contracts.v1.place.PlacesResponse
import com.dozy.api.contracts.v1.place.SavePlaceRequest
import com.dozy.mobile.core.config.ApiConfig
import io.ktor.client.HttpClient

internal fun placesClient(
    http: HttpClient,
    config: ApiConfig,
) = DozyClient(
    http,
    DozyClientConfig(config.baseUrl),
).places.v1

internal fun apiValue(result: PlacesListResult): PlacesResponse =
    when (result) {
        is PlacesListResult.Success -> result.response
        else -> error("Expected success, received $result")
    }

internal fun apiValue(result: PlacesSaveResult) {
    check(result == PlacesSaveResult.Response(PlaceUpdateResponseV1.Updated))
}

internal fun apiFailure(result: PlacesListResult): Any =
    when (result) {
        is PlacesListResult.ApiError -> result.error
        is PlacesListResult.TechnicalError -> result.error
        is PlacesListResult.Success, PlacesListResult.NotModified -> error("Expected failure")
    }

internal fun apiFailure(result: PlacesSaveResult): Any =
    when (result) {
        is PlacesSaveResult.ApiError -> result.error
        is PlacesSaveResult.TechnicalError -> result.error
        is PlacesSaveResult.Response -> result.response.also { check(it != PlaceUpdateResponseV1.Updated) }
    }

internal fun fakePlacesClient(
    create: suspend (SavePlaceRequest) -> PlacesCreateResult = { error("Unexpected place creation") },
    list: suspend (String?) -> PlacesListResult,
): PlacesClient =
    object : PlacesClient {
        override suspend fun list(ifNoneMatch: String?) = list.invoke(ifNoneMatch)

        override suspend fun create(
            request: SavePlaceRequest,
            requestKey: String?,
        ) = create.invoke(request)

        override suspend fun save(
            id: String,
            request: SavePlaceRequest,
        ): PlacesSaveResult = PlacesSaveResult.TechnicalError(TechnicalError.Server(503))
    }

internal fun fakePlacesClients(client: PlacesClient): PlacesClients =
    object : PlacesClients {
        override val v1 = client
    }
