package com.dozy.api.client.characteravatar.v1

import com.dozy.api.contracts.v1.characteravatar.AvatarCatalogDto
import com.dozy.api.contracts.v1.characteravatar.AvatarCatalogError
import com.dozy.api.contracts.v1.characteravatar.AvatarJobDto
import com.dozy.api.contracts.v1.characteravatar.AvatarStartError
import com.dozy.api.contracts.v1.characteravatar.AvatarStartResponseV1
import com.dozy.api.contracts.v1.characteravatar.AvatarStatusError
import com.dozy.api.contracts.v1.characteravatar.AvatarStatusResponseV1
import com.dozy.api.client.TechnicalError as SharedTechnicalError

sealed interface AvatarStartResult {
    val responseV1: AvatarStartResponseV1?
        get() =
            when (this) {
                is Success -> AvatarStartResponseV1.Accepted(response)
                is ApiError ->
                    when (error) {
                        is AvatarStartError.Validation -> AvatarStartResponseV1.InvalidInput(error)
                        is AvatarStartError.Unknown -> null
                    }
                is TechnicalError -> null
            }

    data class Success(
        val response: AvatarJobDto,
    ) : AvatarStartResult

    data class ApiError(
        val error: AvatarStartError,
    ) : AvatarStartResult

    data class TechnicalError(
        val error: SharedTechnicalError,
    ) : AvatarStartResult
}

sealed interface AvatarStatusResult {
    val responseV1: AvatarStatusResponseV1?
        get() =
            when (this) {
                is Success -> AvatarStatusResponseV1.Found(response)
                is ApiError ->
                    when (error) {
                        AvatarStatusError.NotFound -> AvatarStatusResponseV1.NotFound
                        is AvatarStatusError.Unknown -> null
                    }
                is TechnicalError -> null
            }

    data class Success(
        val response: AvatarJobDto,
    ) : AvatarStatusResult

    data class ApiError(
        val error: AvatarStatusError,
    ) : AvatarStatusResult

    data class TechnicalError(
        val error: SharedTechnicalError,
    ) : AvatarStatusResult
}

sealed interface AvatarCatalogResult {
    data class Success(
        val response: AvatarCatalogDto,
    ) : AvatarCatalogResult

    data class ApiError(
        val error: AvatarCatalogError,
    ) : AvatarCatalogResult

    data class TechnicalError(
        val error: SharedTechnicalError,
    ) : AvatarCatalogResult
}
