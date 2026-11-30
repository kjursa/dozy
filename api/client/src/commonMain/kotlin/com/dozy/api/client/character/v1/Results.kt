package com.dozy.api.client.character.v1

import com.dozy.api.contracts.v1.character.CharacterCreateResponseV1
import com.dozy.api.contracts.v1.character.CharacterDeleteResponseV1
import com.dozy.api.contracts.v1.character.CharacterDto
import com.dozy.api.contracts.v1.character.CharacterListResponseV1
import com.dozy.api.contracts.v1.character.CharacterUpdateResponseV1
import com.dozy.api.contracts.v1.character.CharactersDeleteError
import com.dozy.api.contracts.v1.character.CharactersListError
import com.dozy.api.contracts.v1.character.CharactersSaveError
import com.dozy.api.contracts.v1.character.CreatedCharacterResponse
import com.dozy.api.client.TechnicalError as SharedTechnicalError

sealed interface CharactersListResult {
    val responseV1: CharacterListResponseV1?
        get() =
            when (this) {
                is Success -> CharacterListResponseV1.Found(response, etag)
                NotModified -> CharacterListResponseV1.NotModified(null)
                is ApiError, is TechnicalError -> null
            }

    data class Success(
        val response: List<CharacterDto>,
        val etag: String? = null,
    ) : CharactersListResult

    data object NotModified : CharactersListResult

    data class ApiError(
        val error: CharactersListError,
    ) : CharactersListResult

    data class TechnicalError(
        val error: SharedTechnicalError,
    ) : CharactersListResult
}

sealed interface CharactersCreateResult {
    val responseV1: CharacterCreateResponseV1?
        get() =
            when (this) {
                is Success -> CharacterCreateResponseV1.Created(response)
                is ApiError ->
                    when (error) {
                        is CharactersSaveError.Validation -> CharacterCreateResponseV1.InvalidInput(error)
                        CharactersSaveError.ReferenceUnavailable -> CharacterCreateResponseV1.ReferenceUnavailable
                        CharactersSaveError.IdempotencyConflict -> CharacterCreateResponseV1.IdempotencyConflict
                        CharactersSaveError.Conflict -> CharacterCreateResponseV1.Conflict
                        CharactersSaveError.NotFound,
                        is CharactersSaveError.Unknown,
                        -> null
                    }
                is TechnicalError -> null
            }

    data class Success(
        val response: CreatedCharacterResponse,
    ) : CharactersCreateResult

    data class ApiError(
        val error: CharactersSaveError,
    ) : CharactersCreateResult

    data class TechnicalError(
        val error: SharedTechnicalError,
    ) : CharactersCreateResult
}

sealed interface CharactersSaveResult {
    val responseV1: CharacterUpdateResponseV1?
        get() =
            when (this) {
                Success -> CharacterUpdateResponseV1.Updated
                is ApiError ->
                    when (error) {
                        is CharactersSaveError.Validation -> CharacterUpdateResponseV1.InvalidInput(error)
                        CharactersSaveError.ReferenceUnavailable -> CharacterUpdateResponseV1.ReferenceUnavailable
                        CharactersSaveError.NotFound -> CharacterUpdateResponseV1.NotFound
                        CharactersSaveError.Conflict -> CharacterUpdateResponseV1.Conflict
                        CharactersSaveError.IdempotencyConflict,
                        is CharactersSaveError.Unknown,
                        -> null
                    }
                is TechnicalError -> null
            }

    data object Success : CharactersSaveResult

    data class ApiError(
        val error: CharactersSaveError,
    ) : CharactersSaveResult

    data class TechnicalError(
        val error: SharedTechnicalError,
    ) : CharactersSaveResult
}

sealed interface CharactersDeleteResult {
    val responseV1: CharacterDeleteResponseV1?
        get() =
            when (this) {
                Success -> CharacterDeleteResponseV1.Deleted
                is ApiError ->
                    when (error) {
                        CharactersDeleteError.NotFound -> CharacterDeleteResponseV1.NotFound
                        is CharactersDeleteError.Unknown -> null
                    }
                is TechnicalError -> null
            }

    data object Success : CharactersDeleteResult

    data class ApiError(
        val error: CharactersDeleteError,
    ) : CharactersDeleteResult

    data class TechnicalError(
        val error: SharedTechnicalError,
    ) : CharactersDeleteResult
}
