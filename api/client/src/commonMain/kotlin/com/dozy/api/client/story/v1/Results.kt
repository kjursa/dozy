package com.dozy.api.client.story.v1

import com.dozy.api.contracts.v1.story.StoryDto
import com.dozy.api.contracts.v1.story.StoryListError
import com.dozy.api.contracts.v1.story.StoryListResponseV1
import com.dozy.api.contracts.v1.story.StoryPageDto
import com.dozy.api.contracts.v1.story.StoryReadError
import com.dozy.api.contracts.v1.story.StoryReadResponseV1
import com.dozy.api.contracts.v1.story.StorySyncDto
import com.dozy.api.contracts.v1.story.StorySyncError
import com.dozy.api.contracts.v1.story.StorySyncResponseV1
import com.dozy.api.client.TechnicalError as SharedTechnicalError

sealed interface StoryListResult {
    val responseV1: StoryListResponseV1?
        get() =
            when (this) {
                is Success -> StoryListResponseV1.Found(response)
                is ApiError ->
                    when (error) {
                        is StoryListError.Validation -> StoryListResponseV1.InvalidInput(error)
                        StoryListError.InvalidCursor -> StoryListResponseV1.InvalidCursor
                        is StoryListError.Unknown -> null
                    }
                is TechnicalError -> null
            }

    data class Success(
        val response: StoryPageDto,
    ) : StoryListResult

    data class ApiError(
        val error: StoryListError,
    ) : StoryListResult

    data class TechnicalError(
        val error: SharedTechnicalError,
    ) : StoryListResult
}

sealed interface StoryReadResult {
    val responseV1: StoryReadResponseV1?
        get() =
            when (this) {
                is Success -> StoryReadResponseV1.Found(response)
                is ApiError ->
                    when (error) {
                        StoryReadError.NotFound -> StoryReadResponseV1.NotFound
                        is StoryReadError.Unknown -> null
                    }
                is TechnicalError -> null
            }

    data class Success(
        val response: StoryDto,
    ) : StoryReadResult

    data class ApiError(
        val error: StoryReadError,
    ) : StoryReadResult

    data class TechnicalError(
        val error: SharedTechnicalError,
    ) : StoryReadResult
}

sealed interface StorySyncResult {
    val responseV1: StorySyncResponseV1?
        get() =
            when (this) {
                is Success -> StorySyncResponseV1.Synced(response)
                is ApiError ->
                    when (error) {
                        StorySyncError.InvalidRevision -> StorySyncResponseV1.InvalidRevision
                        is StorySyncError.Unknown -> null
                    }
                is TechnicalError -> null
            }

    data class Success(
        val response: StorySyncDto,
    ) : StorySyncResult

    data class ApiError(
        val error: StorySyncError,
    ) : StorySyncResult

    data class TechnicalError(
        val error: SharedTechnicalError,
    ) : StorySyncResult
}
