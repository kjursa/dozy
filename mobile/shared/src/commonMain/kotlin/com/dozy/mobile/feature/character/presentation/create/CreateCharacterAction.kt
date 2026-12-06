package com.dozy.mobile.feature.character.presentation.create

sealed interface CreateCharacterAction {
    data object RetryLoadClicked : CreateCharacterAction

    data object BackClicked : CreateCharacterAction

    data object SaveClicked : CreateCharacterAction

    data object RetryAvatarsClicked : CreateCharacterAction

    data class AvatarSelected(
        val id: String,
    ) : CreateCharacterAction

    data class TypeSelected(
        val type: String,
    ) : CreateCharacterAction

    data class NameChanged(
        val name: String,
    ) : CreateCharacterAction

    data class PersonalityChanged(
        val personality: String,
    ) : CreateCharacterAction

    data class AppearanceChanged(
        val appearance: String,
    ) : CreateCharacterAction
}
