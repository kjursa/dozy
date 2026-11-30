package com.dozy.features.story.api.v1

import com.dozy.api.contracts.v1.story.GenerationRetryError
import com.dozy.api.contracts.v1.story.GenerationRetryResponseV1
import com.dozy.api.contracts.v1.story.GenerationStartError
import com.dozy.api.contracts.v1.story.GenerationStartResponseV1
import com.dozy.api.contracts.v1.story.GenerationStatusError
import com.dozy.api.contracts.v1.story.GenerationStatusResponseV1
import com.dozy.api.contracts.v1.story.StoryListError
import com.dozy.api.contracts.v1.story.StoryListResponseV1
import com.dozy.api.contracts.v1.story.StoryReadError
import com.dozy.api.contracts.v1.story.StoryReadResponseV1
import com.dozy.api.contracts.v1.story.StorySyncError
import com.dozy.api.contracts.v1.story.StorySyncResponseV1
import com.dozy.plugins.accepted
import com.dozy.plugins.badRequest
import com.dozy.plugins.conflict
import com.dozy.plugins.notFound
import com.dozy.plugins.ok
import com.dozy.plugins.unprocessableEntity
import io.ktor.server.application.ApplicationCall

internal suspend fun ApplicationCall.respond(response: GenerationStartResponseV1) {
    when (response) {
        is GenerationStartResponseV1.Accepted -> accepted(response.body)
        is GenerationStartResponseV1.InvalidInput -> unprocessableEntity(response.error)
        GenerationStartResponseV1.ReferenceUnavailable -> unprocessableEntity(GenerationStartError.ReferenceUnavailable)
        GenerationStartResponseV1.IdempotencyConflict -> conflict(GenerationStartError.IdempotencyConflict)
        GenerationStartResponseV1.ActiveJobExists -> conflict(GenerationStartError.ActiveJobExists)
    }
}

internal suspend fun ApplicationCall.respond(response: GenerationRetryResponseV1) {
    when (response) {
        is GenerationRetryResponseV1.Accepted -> accepted(response.body)
        GenerationRetryResponseV1.JobNotFound -> notFound(GenerationRetryError.JobNotFound)
        GenerationRetryResponseV1.JobNotFailed -> conflict(GenerationRetryError.JobNotFailed)
        GenerationRetryResponseV1.ActiveJobExists -> conflict(GenerationRetryError.ActiveJobExists)
        GenerationRetryResponseV1.IdempotencyConflict -> conflict(GenerationRetryError.IdempotencyConflict)
    }
}

internal suspend fun ApplicationCall.respond(response: GenerationStatusResponseV1) {
    when (response) {
        is GenerationStatusResponseV1.Found -> ok(response.body)
        GenerationStatusResponseV1.NotFound -> notFound(GenerationStatusError.NotFound)
    }
}

internal suspend fun ApplicationCall.respond(response: StoryListResponseV1) {
    when (response) {
        is StoryListResponseV1.Found -> ok(response.body)
        is StoryListResponseV1.InvalidInput -> unprocessableEntity(response.error)
        StoryListResponseV1.InvalidCursor -> badRequest(StoryListError.InvalidCursor)
    }
}

internal suspend fun ApplicationCall.respond(response: StorySyncResponseV1) {
    when (response) {
        is StorySyncResponseV1.Synced -> ok(response.body)
        StorySyncResponseV1.InvalidRevision -> badRequest(StorySyncError.InvalidRevision)
    }
}

internal suspend fun ApplicationCall.respond(response: StoryReadResponseV1) {
    when (response) {
        is StoryReadResponseV1.Found -> ok(response.body)
        StoryReadResponseV1.NotFound -> notFound(StoryReadError.NotFound)
    }
}
