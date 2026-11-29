package com.dozy.features.place.api.v1

import com.dozy.api.contracts.v1.ApiErrorCode
import com.dozy.api.contracts.v1.ApiErrorResponse
import com.dozy.api.contracts.v1.place.PlaceUpdateResponseV1
import com.dozy.api.contracts.v1.place.PlacesSaveError
import com.dozy.features.place.domain.model.SavePlaceResult
import com.dozy.plugins.badRequest
import com.dozy.plugins.conflict
import com.dozy.plugins.forbidden
import com.dozy.plugins.noContent
import com.dozy.plugins.notFound
import com.dozy.plugins.unprocessableEntity
import io.ktor.server.application.ApplicationCall

internal fun SavePlaceResult.toResponseV1(): PlaceUpdateResponseV1 =
    when (this) {
        SavePlaceResult.Updated -> PlaceUpdateResponseV1.Updated
        SavePlaceResult.NotFound -> PlaceUpdateResponseV1.NotFound
        SavePlaceResult.Forbidden -> PlaceUpdateResponseV1.Forbidden
        SavePlaceResult.Conflict -> PlaceUpdateResponseV1.Conflict
        is SavePlaceResult.Created, SavePlaceResult.IdempotencyConflict -> error("Unexpected place update result: $this")
    }

internal suspend fun ApplicationCall.respond(response: PlaceUpdateResponseV1) {
    when (response) {
        PlaceUpdateResponseV1.Updated -> noContent()
        PlaceUpdateResponseV1.InvalidRequest -> badRequest(ApiErrorResponse(ApiErrorCode.INVALID_REQUEST.value))
        PlaceUpdateResponseV1.NotFound -> notFound(PlacesSaveError.NotFound)
        PlaceUpdateResponseV1.Forbidden -> forbidden(PlacesSaveError.Forbidden)
        PlaceUpdateResponseV1.Conflict -> conflict(PlacesSaveError.Conflict)
        is PlaceUpdateResponseV1.InvalidInput -> unprocessableEntity(response.error)
    }
}
