package com.dozy.features.character.api.v1

import com.dozy.api.contracts.v1.ValidationReason
import com.dozy.api.contracts.v1.character.AvatarDto
import com.dozy.api.contracts.v1.character.CharacterCreateResponseV1
import com.dozy.api.contracts.v1.character.CharacterDeleteResponseV1
import com.dozy.api.contracts.v1.character.CharacterDto
import com.dozy.api.contracts.v1.character.CharacterField
import com.dozy.api.contracts.v1.character.CharacterListResponseV1
import com.dozy.api.contracts.v1.character.CharacterType
import com.dozy.api.contracts.v1.character.CharacterUpdateResponseV1
import com.dozy.api.contracts.v1.character.CharactersSaveError
import com.dozy.api.contracts.v1.character.CreatedCharacterResponse
import com.dozy.api.contracts.v1.character.SaveCharacterRequest
import com.dozy.domain.id.AssetId
import com.dozy.domain.id.CharacterId
import com.dozy.features.character.application.CharacterService
import com.dozy.features.character.domain.model.Character
import com.dozy.features.character.domain.model.SaveCharacter
import com.dozy.features.character.domain.model.SaveCharacterResult
import com.dozy.plugins.collectionEtag
import com.dozy.plugins.collectionRevalidation
import com.dozy.plugins.idempotencyKey
import com.dozy.plugins.ownerId
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.request.receive
import io.ktor.server.routing.Route
import io.ktor.server.routing.application
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route

fun Route.characterV1Routes() {
    val service: CharacterService by application.dependencies
    route("/characters") {
        get {
            val (version, characters) = service.list(call.ownerId(), call.collectionRevalidation())
            val etag = collectionEtag(version)
            val response = characters?.sortedBy { it.id.value }?.map { it.toDto() }
            call.respond(if (response == null) CharacterListResponseV1.NotModified(etag) else CharacterListResponseV1.Found(response, etag))
        }
        post {
            val ownerId = call.ownerId()
            val requestKey = call.idempotencyKey()
            val command =
                call.receive<SaveCharacterRequest>().parseCommand { error ->
                    return@post call.respond(error.toCreateResponseV1())
                }
            call.respond(service.create(ownerId, command, requestKey).toCreateResponseV1())
        }
        put("/{id}") {
            val ownerId = call.ownerId()
            val id = call.requireCharacterId()
            val command =
                call.receive<SaveCharacterRequest>().parseCommand { error ->
                    return@put call.respond(error.toUpdateResponseV1())
                }
            call.respond(service.save(ownerId, id, command).toUpdateResponseV1())
        }
        delete("/{id}") {
            val ownerId = call.ownerId()
            val id = call.requireCharacterId()
            if (!service.delete(ownerId, id)) {
                return@delete call.respond(CharacterDeleteResponseV1.NotFound)
            }
            call.respond(CharacterDeleteResponseV1.Deleted)
        }
    }
}

private inline fun SaveCharacterRequest.parseCommand(onInvalid: (CharactersSaveError) -> Nothing): SaveCharacter {
    if (avatarId != null && avatar != null) onInvalid(CharactersSaveError.ReferenceUnavailable)
    val idOnly = avatarId?.let { AssetId.parse(it) ?: onInvalid(CharactersSaveError.ReferenceUnavailable) }
    val avatar =
        avatar?.let {
            val id = AssetId.parse(it.id) ?: onInvalid(CharactersSaveError.ReferenceUnavailable)
            Character.Avatar(id, it.url)
        }
    return when (val parsed = SaveCharacter.parse(name, personality, appearance, type, avatar, idOnly)) {
        is SaveCharacter.Result.Valid -> parsed.command
        is SaveCharacter.Result.Invalid -> onInvalid(parsed.toApiError())
    }
}

private fun ApplicationCall.requireCharacterId(): CharacterId =
    CharacterId.parse(parameters["id"]) ?: throw BadRequestException("Invalid character ID")

private fun CharactersSaveError.toCreateResponseV1(): CharacterCreateResponseV1 =
    when (this) {
        is CharactersSaveError.Validation -> CharacterCreateResponseV1.InvalidInput(this)
        CharactersSaveError.ReferenceUnavailable -> CharacterCreateResponseV1.ReferenceUnavailable
        else -> error("Unexpected character creation validation error: $code")
    }

private fun CharactersSaveError.toUpdateResponseV1(): CharacterUpdateResponseV1 =
    when (this) {
        is CharactersSaveError.Validation -> CharacterUpdateResponseV1.InvalidInput(this)
        CharactersSaveError.ReferenceUnavailable -> CharacterUpdateResponseV1.ReferenceUnavailable
        else -> error("Unexpected character update validation error: $code")
    }

private fun SaveCharacterResult.toCreateResponseV1(): CharacterCreateResponseV1 =
    when (this) {
        is SaveCharacterResult.Created -> CharacterCreateResponseV1.Created(CreatedCharacterResponse(id.value))
        SaveCharacterResult.IdempotencyConflict -> CharacterCreateResponseV1.IdempotencyConflict
        SaveCharacterResult.ReferenceUnavailable -> CharacterCreateResponseV1.ReferenceUnavailable
        SaveCharacterResult.Conflict -> CharacterCreateResponseV1.Conflict
        SaveCharacterResult.Updated, SaveCharacterResult.NotFound ->
            error("Unexpected character creation result: $this")
    }

private fun SaveCharacterResult.toUpdateResponseV1(): CharacterUpdateResponseV1 =
    when (this) {
        SaveCharacterResult.Updated -> CharacterUpdateResponseV1.Updated
        SaveCharacterResult.NotFound -> CharacterUpdateResponseV1.NotFound
        SaveCharacterResult.Conflict -> CharacterUpdateResponseV1.Conflict
        SaveCharacterResult.ReferenceUnavailable -> CharacterUpdateResponseV1.ReferenceUnavailable
        is SaveCharacterResult.Created, SaveCharacterResult.IdempotencyConflict ->
            error("Unexpected character update result: $this")
    }

private fun SaveCharacter.Result.Invalid.toApiError(): CharactersSaveError.Validation {
    val field = CharacterField.valueOf(field.name)
    val reason = ValidationReason.valueOf(reason.name)
    check(reason in field.reasons)
    return CharactersSaveError.Validation(field, reason)
}

private fun Character.toDto() =
    CharacterDto(
        id.value,
        name,
        personality,
        appearance,
        CharacterType.valueOf(type.name).name,
        avatar?.let {
            AvatarDto(it.id.value, it.url)
        },
    )
