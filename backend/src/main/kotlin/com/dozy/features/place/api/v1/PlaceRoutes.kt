package com.dozy.features.place.api.v1

import com.dozy.api.contracts.v1.ValidationReason
import com.dozy.api.contracts.v1.place.CreatedPlaceResponse
import com.dozy.api.contracts.v1.place.PlaceCreateResponseV1
import com.dozy.api.contracts.v1.place.PlaceField
import com.dozy.api.contracts.v1.place.PlaceListResponseV1
import com.dozy.api.contracts.v1.place.PlaceUpdateResponseV1
import com.dozy.api.contracts.v1.place.PlacesResponse
import com.dozy.api.contracts.v1.place.PlacesSaveError
import com.dozy.api.contracts.v1.place.SavePlaceRequest
import com.dozy.domain.id.PlaceId
import com.dozy.features.place.application.PlaceService
import com.dozy.features.place.domain.model.ParseResult
import com.dozy.features.place.domain.model.Place
import com.dozy.features.place.domain.model.SavePlace
import com.dozy.features.place.domain.model.SavePlaceResult
import com.dozy.plugins.collectionEtag
import com.dozy.plugins.collectionRevalidation
import com.dozy.plugins.idempotencyKey
import com.dozy.plugins.ownerId
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.http.content.staticResources
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.request.receive
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import java.security.MessageDigest
import java.util.HexFormat

fun Route.placeV1Routes(
    service: PlaceService,
    assetBaseUrl: String,
) {
    val assetVersion =
        HexFormat.of().formatHex(
            MessageDigest.getInstance("SHA-256").digest(assetBaseUrl.trimEnd('/').encodeToByteArray()),
        )
    staticResources("/place-icons", "fixtures/place-icons")
    route("/places") {
        get {
            val isCurrent = call.collectionRevalidation()
            val (version, places) = service.list(call.ownerId()) { isCurrent("$it.$assetVersion") }
            val response = places?.let { PlacesResponse(it.map { place -> place.toResponse(assetBaseUrl) }) }
            val etag = collectionEtag("$version.$assetVersion")
            call.respond(if (response == null) PlaceListResponseV1.NotModified(etag) else PlaceListResponseV1.Found(response, etag))
        }
        post {
            val ownerId = call.ownerId()
            val requestKey = call.idempotencyKey()
            val command =
                call.receive<SavePlaceRequest>().parseCommand { error ->
                    return@post call.respond(PlaceCreateResponseV1.InvalidInput(error))
                }
            call.respond(service.create(ownerId, command, requestKey).toCreateResponseV1(assetBaseUrl))
        }
        put("/{id}") {
            val ownerId = call.ownerId()
            val id = call.requirePlaceId()
            val command =
                call.receive<SavePlaceRequest>().parseCommand { error ->
                    return@put call.respond(PlaceUpdateResponseV1.InvalidInput(error))
                }
            call.respond(service.save(ownerId, id, command).toResponseV1())
        }
    }
}

private fun ApplicationCall.requirePlaceId(): PlaceId = PlaceId.parse(parameters["id"]) ?: throw BadRequestException("Invalid place ID")

private fun SavePlace.Error.toApiError(): PlacesSaveError.InvalidField {
    val (field, reason) =
        when (this) {
            SavePlace.Error.Name.Required -> PlaceField.NAME to ValidationReason.REQUIRED
            SavePlace.Error.Name.TooLong -> PlaceField.NAME to ValidationReason.TOO_LONG
            SavePlace.Error.Description.Required -> PlaceField.DESCRIPTION to ValidationReason.REQUIRED
            SavePlace.Error.Description.TooLong -> PlaceField.DESCRIPTION to ValidationReason.TOO_LONG
            SavePlace.Error.Inhabitants.TooLong -> PlaceField.INHABITANTS to ValidationReason.TOO_LONG
        }
    return PlacesSaveError.invalidField(field, reason)
}

private inline fun SavePlaceRequest.parseCommand(onInvalid: (PlacesSaveError.InvalidField) -> Nothing): SavePlace =
    when (val result = SavePlace.parse(name, description, inhabitants)) {
        is ParseResult.Valid -> result.value
        is ParseResult.Invalid -> onInvalid(result.error.toApiError())
    }

private fun SavePlaceResult.toCreateResponseV1(assetBaseUrl: String): PlaceCreateResponseV1 =
    when (this) {
        is SavePlaceResult.Created ->
            PlaceCreateResponseV1.Created(CreatedPlaceResponse(id.value, Place.Thumbnail.COTTAGE.imageUrl(assetBaseUrl)))
        SavePlaceResult.IdempotencyConflict -> PlaceCreateResponseV1.IdempotencyConflict
        SavePlaceResult.Updated, SavePlaceResult.NotFound, SavePlaceResult.Forbidden, SavePlaceResult.Conflict ->
            error("Unexpected place creation result: $this")
    }
