package com.dozy.features.characteravatar.api.v1

import com.dozy.api.contracts.v1.characteravatar.AvatarStartResponseV1
import com.dozy.api.contracts.v1.characteravatar.AvatarStatusError
import com.dozy.api.contracts.v1.characteravatar.AvatarStatusResponseV1
import com.dozy.plugins.accepted
import com.dozy.plugins.notFound
import com.dozy.plugins.ok
import com.dozy.plugins.unprocessableEntity
import io.ktor.server.application.ApplicationCall

internal suspend fun ApplicationCall.respond(response: AvatarStartResponseV1) {
    when (response) {
        is AvatarStartResponseV1.Accepted -> accepted(response.body)
        is AvatarStartResponseV1.InvalidInput -> unprocessableEntity(response.error)
    }
}

internal suspend fun ApplicationCall.respond(response: AvatarStatusResponseV1) {
    when (response) {
        is AvatarStatusResponseV1.Found -> ok(response.body)
        AvatarStatusResponseV1.NotFound -> notFound(AvatarStatusError.NotFound)
    }
}
