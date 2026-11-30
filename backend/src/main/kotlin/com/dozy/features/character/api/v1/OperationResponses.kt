package com.dozy.features.character.api.v1

import com.dozy.api.contracts.v1.character.CharacterCreateResponseV1
import com.dozy.api.contracts.v1.character.CharacterDeleteResponseV1
import com.dozy.api.contracts.v1.character.CharacterDto
import com.dozy.api.contracts.v1.character.CharacterListResponseV1
import com.dozy.api.contracts.v1.character.CharacterUpdateResponseV1
import com.dozy.api.contracts.v1.character.CharactersDeleteError
import com.dozy.api.contracts.v1.character.CharactersSaveError
import com.dozy.plugins.conflict
import com.dozy.plugins.created
import com.dozy.plugins.noContent
import com.dozy.plugins.notFound
import com.dozy.plugins.respondCachedCollection
import com.dozy.plugins.unprocessableEntity
import io.ktor.server.application.ApplicationCall

internal suspend fun ApplicationCall.respond(response: CharacterCreateResponseV1) {
    when (response) {
        is CharacterCreateResponseV1.Created -> created(response.body)
        is CharacterCreateResponseV1.InvalidInput -> unprocessableEntity(response.error)
        CharacterCreateResponseV1.ReferenceUnavailable -> unprocessableEntity(CharactersSaveError.ReferenceUnavailable)
        CharacterCreateResponseV1.IdempotencyConflict -> conflict(CharactersSaveError.IdempotencyConflict)
        CharacterCreateResponseV1.Conflict -> conflict(CharactersSaveError.Conflict)
    }
}

internal suspend fun ApplicationCall.respond(response: CharacterUpdateResponseV1) {
    when (response) {
        CharacterUpdateResponseV1.Updated -> noContent()
        is CharacterUpdateResponseV1.InvalidInput -> unprocessableEntity(response.error)
        CharacterUpdateResponseV1.ReferenceUnavailable -> unprocessableEntity(CharactersSaveError.ReferenceUnavailable)
        CharacterUpdateResponseV1.NotFound -> notFound(CharactersSaveError.NotFound)
        CharacterUpdateResponseV1.Conflict -> conflict(CharactersSaveError.Conflict)
    }
}

internal suspend fun ApplicationCall.respond(response: CharacterDeleteResponseV1) {
    when (response) {
        CharacterDeleteResponseV1.Deleted -> noContent()
        CharacterDeleteResponseV1.NotFound -> notFound(CharactersDeleteError.NotFound)
    }
}

internal suspend fun ApplicationCall.respond(response: CharacterListResponseV1) {
    when (response) {
        is CharacterListResponseV1.Found -> respondCachedCollection(response.etag, response.body)
        is CharacterListResponseV1.NotModified -> respondCachedCollection<List<CharacterDto>>(response.etag, null)
    }
}
