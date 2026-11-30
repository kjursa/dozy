package com.dozy.features.place.api.v1

import com.dozy.api.contracts.v1.place.PlaceCreateResponseV1
import com.dozy.api.contracts.v1.place.PlaceListResponseV1
import com.dozy.api.contracts.v1.place.PlacesResponse
import com.dozy.api.contracts.v1.place.PlacesSaveError
import com.dozy.plugins.conflict
import com.dozy.plugins.created
import com.dozy.plugins.respondCachedCollection
import com.dozy.plugins.unprocessableEntity
import io.ktor.server.application.ApplicationCall

internal suspend fun ApplicationCall.respond(response: PlaceCreateResponseV1) {
    when (response) {
        is PlaceCreateResponseV1.Created -> created(response.body)
        is PlaceCreateResponseV1.InvalidInput -> unprocessableEntity(response.error)
        PlaceCreateResponseV1.IdempotencyConflict -> conflict(PlacesSaveError.IdempotencyConflict)
    }
}

internal suspend fun ApplicationCall.respond(response: PlaceListResponseV1) {
    when (response) {
        is PlaceListResponseV1.Found -> respondCachedCollection(response.etag, response.body)
        is PlaceListResponseV1.NotModified -> respondCachedCollection<PlacesResponse>(response.etag, null)
    }
}
