package com.dozy.api.client.storygeneration.v1

import com.dozy.api.contracts.v1.story.GenerationAcceptedDto
import com.dozy.api.contracts.v1.story.GenerationRetryError
import com.dozy.api.contracts.v1.story.GenerationRetryResponseV1
import com.dozy.api.contracts.v1.story.GenerationStartError
import com.dozy.api.contracts.v1.story.GenerationStartResponseV1
import com.dozy.api.contracts.v1.story.GenerationStatusDto
import com.dozy.api.contracts.v1.story.GenerationStatusError
import com.dozy.api.contracts.v1.story.GenerationStatusResponseV1
import com.dozy.api.client.TechnicalError as SharedTechnicalError

sealed interface GenerationStartResult {
    val responseV1: GenerationStartResponseV1?
        get() =
            when (this) {
                is Success -> GenerationStartResponseV1.Accepted(response)
                is ApiError ->
                    when (error) {
                        is GenerationStartError.Validation -> GenerationStartResponseV1.InvalidInput(error)
                        GenerationStartError.ReferenceUnavailable -> GenerationStartResponseV1.ReferenceUnavailable
                        GenerationStartError.IdempotencyConflict -> GenerationStartResponseV1.IdempotencyConflict
                        GenerationStartError.ActiveJobExists -> GenerationStartResponseV1.ActiveJobExists
                        is GenerationStartError.Unknown -> null
                    }
                is TechnicalError -> null
            }

    data class Success(
        val response: GenerationAcceptedDto,
    ) : GenerationStartResult

    data class ApiError(
        val error: GenerationStartError,
    ) : GenerationStartResult

    data class TechnicalError(
        val error: SharedTechnicalError,
    ) : GenerationStartResult
}

sealed interface GenerationStatusResult {
    val responseV1: GenerationStatusResponseV1?
        get() =
            when (this) {
                is Success -> GenerationStatusResponseV1.Found(response)
                is ApiError ->
                    when (error) {
                        GenerationStatusError.NotFound -> GenerationStatusResponseV1.NotFound
                        is GenerationStatusError.Unknown -> null
                    }
                is TechnicalError -> null
            }

    data class Success(
        val response: GenerationStatusDto,
    ) : GenerationStatusResult

    data class ApiError(
        val error: GenerationStatusError,
    ) : GenerationStatusResult

    data class TechnicalError(
        val error: SharedTechnicalError,
    ) : GenerationStatusResult
}

sealed interface GenerationRetryResult {
    val responseV1: GenerationRetryResponseV1?
        get() =
            when (this) {
                is Success -> GenerationRetryResponseV1.Accepted(response)
                is ApiError ->
                    when (error) {
                        GenerationRetryError.JobNotFound -> GenerationRetryResponseV1.JobNotFound
                        GenerationRetryError.JobNotFailed -> GenerationRetryResponseV1.JobNotFailed
                        GenerationRetryError.ActiveJobExists -> GenerationRetryResponseV1.ActiveJobExists
                        GenerationRetryError.IdempotencyConflict -> GenerationRetryResponseV1.IdempotencyConflict
                        is GenerationRetryError.Unknown -> null
                    }
                is TechnicalError -> null
            }

    data class Success(
        val response: GenerationAcceptedDto,
    ) : GenerationRetryResult

    data class ApiError(
        val error: GenerationRetryError,
    ) : GenerationRetryResult

    data class TechnicalError(
        val error: SharedTechnicalError,
    ) : GenerationRetryResult
}
