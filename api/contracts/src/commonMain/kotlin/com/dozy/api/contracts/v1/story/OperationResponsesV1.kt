package com.dozy.api.contracts.v1.story

/** Known outcomes of `POST /api/v1/story-generations`. */
sealed interface GenerationStartResponseV1 {
    data class Accepted(
        val body: GenerationAcceptedDto,
    ) : GenerationStartResponseV1

    data class InvalidInput(
        val error: GenerationStartError.Validation,
    ) : GenerationStartResponseV1

    data object ReferenceUnavailable : GenerationStartResponseV1

    data object IdempotencyConflict : GenerationStartResponseV1

    data object ActiveJobExists : GenerationStartResponseV1
}

/** Known outcomes of `POST /api/v1/story-generations/{id}/retry`. */
sealed interface GenerationRetryResponseV1 {
    data class Accepted(
        val body: GenerationAcceptedDto,
    ) : GenerationRetryResponseV1

    data object JobNotFound : GenerationRetryResponseV1

    data object JobNotFailed : GenerationRetryResponseV1

    data object ActiveJobExists : GenerationRetryResponseV1

    data object IdempotencyConflict : GenerationRetryResponseV1
}

/** Known outcomes of `GET /api/v1/story-generations/{id}`. */
sealed interface GenerationStatusResponseV1 {
    data class Found(
        val body: GenerationStatusDto,
    ) : GenerationStatusResponseV1

    data object NotFound : GenerationStatusResponseV1
}

/** Known outcomes of `GET /api/v1/stories`. */
sealed interface StoryListResponseV1 {
    data class Found(
        val body: StoryPageDto,
    ) : StoryListResponseV1

    data class InvalidInput(
        val error: StoryListError.Validation,
    ) : StoryListResponseV1

    data object InvalidCursor : StoryListResponseV1
}

/** Known outcomes of `GET /api/v1/stories/sync`. */
sealed interface StorySyncResponseV1 {
    data class Synced(
        val body: StorySyncDto,
    ) : StorySyncResponseV1

    data object InvalidRevision : StorySyncResponseV1
}

/** Known outcomes of `GET /api/v1/stories/{id}`. */
sealed interface StoryReadResponseV1 {
    data class Found(
        val body: StoryDto,
    ) : StoryReadResponseV1

    data object NotFound : StoryReadResponseV1
}
