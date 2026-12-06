package com.dozy.mobile.feature.character.domain.usecase

import com.dozy.mobile.feature.character.domain.model.CatalogAvatar
import com.dozy.mobile.feature.character.domain.repository.CharacterRepository
import com.kjursa.foundation.coroutines.runCatchingSuspend

class LoadAvatarCatalog(
    private val repository: CharacterRepository,
) {
    suspend operator fun invoke(): Result =
        runCatchingSuspend { repository.loadAvatarCatalog() }.fold(
            onSuccess = { Result.Success(it) },
            onFailure = { Result.Failure },
        )

    sealed interface Result {
        data class Success(
            val avatars: List<CatalogAvatar>,
        ) : Result

        data object Failure : Result
    }
}
