package com.dozy.features.story.api.v1

import com.dozy.api.contracts.v1.ValidationReason
import com.dozy.api.contracts.v1.story.GenerationAcceptedDto
import com.dozy.api.contracts.v1.story.GenerationRetryResponseV1
import com.dozy.api.contracts.v1.story.GenerationStartResponseV1
import com.dozy.api.contracts.v1.story.GenerationStatusResponseV1
import com.dozy.api.contracts.v1.story.StoryListError
import com.dozy.api.contracts.v1.story.StoryListField
import com.dozy.api.contracts.v1.story.StoryListResponseV1
import com.dozy.api.contracts.v1.story.StoryReadResponseV1
import com.dozy.api.contracts.v1.story.StorySyncResponseV1
import com.dozy.domain.id.JobId
import com.dozy.domain.id.StoryId
import com.dozy.features.story.application.StoryService
import com.dozy.features.story.domain.model.RetrySubmission
import com.dozy.features.story.domain.model.StartGeneration
import com.dozy.features.story.domain.model.Submission
import com.dozy.plugins.ownerId
import com.dozy.plugins.requireIdempotencyKey
import io.ktor.server.application.call
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.request.receive
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.serialization.json.JsonObject

fun Route.storyV1Routes(service: StoryService) {
    post("/story-generations") {
        val ownerId = call.ownerId()
        val key = call.requireIdempotencyKey()
        val body = call.receive<JsonObject>()
        val command =
            when (val parsed = body.command()) {
                null -> throw BadRequestException("Invalid story generation request")
                is StartGeneration.Result.Valid -> parsed.command
                is StartGeneration.Result.Invalid ->
                    return@post call.respond(GenerationStartResponseV1.InvalidInput(parsed.toApiError()))
            }
        when (val result = service.start(ownerId, key, canonicalJson(body), command)) {
            is Submission.Accepted ->
                call.respond(GenerationStartResponseV1.Accepted(GenerationAcceptedDto(result.job.id.value, result.job.stage.name)))
            Submission.IdempotencyConflict -> call.respond(GenerationStartResponseV1.IdempotencyConflict)
            Submission.ActiveJobExists -> call.respond(GenerationStartResponseV1.ActiveJobExists)
            Submission.ReferenceUnavailable ->
                call.respond(GenerationStartResponseV1.ReferenceUnavailable)
        }
    }
    post("/story-generations/{id}/retry") {
        val ownerId = call.ownerId()
        val key = call.requireIdempotencyKey()
        val id =
            JobId.parse(call.parameters["id"])
                ?: return@post call.respond(GenerationRetryResponseV1.JobNotFound)
        when (val result = service.retry(ownerId, id, key)) {
            is RetrySubmission.Accepted ->
                call.respond(GenerationRetryResponseV1.Accepted(GenerationAcceptedDto(result.job.id.value, result.job.stage.name)))
            RetrySubmission.JobNotFound -> call.respond(GenerationRetryResponseV1.JobNotFound)
            RetrySubmission.JobNotFailed -> call.respond(GenerationRetryResponseV1.JobNotFailed)
            RetrySubmission.ActiveJobExists -> call.respond(GenerationRetryResponseV1.ActiveJobExists)
            RetrySubmission.IdempotencyConflict -> call.respond(GenerationRetryResponseV1.IdempotencyConflict)
        }
    }
    get("/story-generations/{id}") {
        val status = JobId.parse(call.parameters["id"])?.let { service.status(call.ownerId(), it) }
        if (status == null) {
            return@get call.respond(GenerationStatusResponseV1.NotFound)
        }
        call.respond(GenerationStatusResponseV1.Found(status.toDto()))
    }
    get("/stories") {
        val ownerId = call.ownerId()
        val limits = call.request.queryParameters.getAll("limit")
        val limit = if (limits == null) 100 else limits.singleOrNull()?.takeIf { it.matches(Regex("[0-9]+")) }?.toIntOrNull()
        if (limit == null ||
            limit !in 1..100
        ) {
            return@get call.respond(
                StoryListResponseV1.InvalidInput(StoryListError.Validation(StoryListField.LIMIT, ValidationReason.INVALID_VALUE)),
            )
        }
        val cursors = call.request.queryParameters.getAll("cursor")
        val cursor =
            cursors?.let {
                StoryId.parse(it.singleOrNull()) ?: return@get call.respond(StoryListResponseV1.InvalidCursor)
            }
        val page =
            service.list(ownerId, limit, cursor)
                ?: return@get call.respond(StoryListResponseV1.InvalidCursor)
        call.respond(StoryListResponseV1.Found(page.toDto()))
    }
    get("/stories/sync") {
        val ownerId = call.ownerId()
        val revisions = call.request.queryParameters.getAll("after")
        val after = if (revisions == null) 0L else revisions.singleOrNull()?.toLongOrNull()?.takeIf { it >= 0 }
        if (after == null) return@get call.respond(StorySyncResponseV1.InvalidRevision)
        call.respond(StorySyncResponseV1.Synced(service.sync(ownerId, after).toDto()))
    }
    get("/stories/{id}") {
        val story = StoryId.parse(call.parameters["id"])?.let { service.read(call.ownerId(), it) }
        if (story == null) {
            return@get call.respond(StoryReadResponseV1.NotFound)
        }
        call.respond(StoryReadResponseV1.Found(story.toDto()))
    }
}
