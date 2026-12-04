package com.dozy.mobile.feature.character.presentation.create

import androidx.lifecycle.viewModelScope
import com.dozy.mobile.core.presentation.CreationDraft
import com.dozy.mobile.core.presentation.newCreationRequestKey
import com.dozy.mobile.feature.character.domain.model.Character
import com.dozy.mobile.feature.character.domain.model.CreateCharacterValidation
import com.dozy.mobile.feature.character.domain.model.EditCharacterInput
import com.dozy.mobile.feature.character.domain.usecase.LoadAvatarCatalog
import com.dozy.mobile.feature.character.domain.usecase.ObserveCharacter
import com.dozy.mobile.feature.character.domain.usecase.SaveCharacter
import com.dozy.mobile.navigation.AppNavigator
import com.dozy.mobile.navigation.NavigationCommand
import com.dozy.mobile.resources.Res
import com.dozy.mobile.resources.character_read_failed
import com.kjursa.foundation.compose.mvi.MviViewModel
import com.kjursa.foundation.compose.mvi.StatePersistence
import com.kjursa.foundation.coroutines.runCatchingSuspend
import com.kjursa.foundation.presentation.text.UiText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class CreateCharacterViewModel(
    val navigator: AppNavigator,
    statePersistence: StatePersistence<CreateCharacterUiState>,
    private val saveCharacter: SaveCharacter,
    private val loadAvatarCatalog: LoadAvatarCatalog,
    private val observeCharacter: ObserveCharacter,
    private val creationDraft: CreationDraft<CreateCharacterUiState>,
    private val initialId: String? = null,
) : MviViewModel<CreateCharacterUiState, CreateCharacterAction, Nothing>(
        initialState = CreateCharacterUiState(),
        statePersistence = statePersistence,
    ) {
    init {
        if (initialId != null) loadCharacter() else restoreCreationDraft(CreateCharacterUiState())
        loadAvatars()
    }

    private fun restoreCreationDraft(emptyForm: CreateCharacterUiState) {
        if (uiState.value != emptyForm) return
        viewModelScope.launch {
            val draft = runCatchingSuspend { creationDraft.load() }.getOrNull()
            if (draft != null) {
                updateState {
                    if (copy(avatars = emptyList(), avatarsLoading = false, avatarsFailed = false) == emptyForm) {
                        draft.copy(avatars = avatars, avatarsLoading = avatarsLoading, avatarsFailed = avatarsFailed)
                    } else {
                        this
                    }
                }
            }
        }
    }

    private fun loadCharacter() {
        val id = initialId ?: return
        val restoreDraft = uiState.value.editingId == id
        updateState { copy(loading = true, loadError = null, unavailable = false) }
        viewModelScope.launch {
            runCatchingSuspend {
                observeCharacter(Character.Id(id)).first()
            }.onSuccess { character ->
                updateState {
                    when {
                        character == null -> copy(loading = false, unavailable = true)
                        restoreDraft -> copy(loading = false)
                        else -> withCharacter(character)
                    }
                }
            }.onFailure {
                updateState { copy(loading = false, loadError = UiText.Resource(Res.string.character_read_failed)) }
            }
        }
    }

    private var abandoned = false
    private var saved = false

    override fun onAction(action: CreateCharacterAction) {
        if (action == CreateCharacterAction.BackClicked) {
            abandon()
            navigateTo(CreateCharacterDestination.NavigateBack)
            return
        }
        if (action == CreateCharacterAction.RetryLoadClicked) {
            if (!abandoned && !uiState.value.busy && uiState.value.loadError != null) loadCharacter()
            return
        }
        if (abandoned || saved || uiState.value.busy || uiState.value.unavailable || uiState.value.loadError != null) return
        when (action) {
            CreateCharacterAction.BackClicked, CreateCharacterAction.RetryLoadClicked -> Unit
            CreateCharacterAction.SaveClicked -> save()
            CreateCharacterAction.RetryAvatarsClicked -> if (uiState.value.avatarsFailed) loadAvatars()
            is CreateCharacterAction.AvatarSelected -> selectAvatar(action.id)
            is CreateCharacterAction.TypeSelected -> updateCharacterState { withType(action.type) }
            is CreateCharacterAction.NameChanged -> updateCharacterState { withName(action.name) }
            is CreateCharacterAction.PersonalityChanged -> updateCharacterState { withPersonality(action.personality) }
            is CreateCharacterAction.AppearanceChanged -> updateCharacterState { withAppearance(action.appearance) }
        }
    }

    fun resume() {
        abandoned = false
    }

    fun abandon() {
        abandoned = true
    }

    private fun validatedInput() =
        when (val validation = uiState.value.validateInput()) {
            is CreateCharacterValidation.Valid -> validation.input.also { updateState { withErrors() } }
            is CreateCharacterValidation.Invalid -> {
                updateState { withValidationErrors(validation.errors) }
                null
            }
        }

    private fun loadAvatars() {
        updateState { copy(avatarsLoading = true, avatarsFailed = false) }
        viewModelScope.launch {
            when (val result = loadAvatarCatalog()) {
                is LoadAvatarCatalog.Result.Success -> updateState { copy(avatars = result.avatars, avatarsLoading = false) }
                LoadAvatarCatalog.Result.Failure -> updateState { copy(avatarsLoading = false, avatarsFailed = true) }
            }
        }
    }

    private fun selectAvatar(id: String) {
        val avatar =
            uiState.value.avatars
                .firstOrNull { it.avatar.id.value == id }
                ?.avatar ?: return
        updateState {
            if (avatarId == id && avatarUrl == avatar.url.value) {
                this
            } else {
                copy(avatarId = id, avatarUrl = avatar.url.value, creationKey = null, saveStatus = SaveStatus.EDITING)
            }
        }
    }

    private fun save() {
        val input = validatedInput() ?: return
        val state = uiState.value
        val avatar =
            Character.Avatar(
                Character.Avatar.Id(state.avatarId ?: return),
                Character.Avatar.Url(state.avatarUrl ?: return),
            )
        val requestKey = if (state.editingId == null) state.creationKey ?: newCreationRequestKey() else null
        updateState { copy(saveStatus = SaveStatus.SAVING, creationKey = requestKey) }
        viewModelScope.launch {
            if (state.editingId == null && runCatchingSuspend { creationDraft.save(state.copy(creationKey = requestKey)) }.isFailure) {
                updateState { copy(saveStatus = SaveStatus.FAILURE) }
                return@launch
            }
            val result =
                state.editingId?.let { saveCharacter(EditCharacterInput.from(Character.Id(it), input), avatar) }
                    ?: saveCharacter(input, avatar, requestKey)
            when (result) {
                is SaveCharacter.Result.Success -> {
                    if (state.editingId == null) runCatchingSuspend { creationDraft.clear() }
                    saved = true
                    if (!abandoned) navigateTo(CreateCharacterDestination.Saved(result.saved.character.id))
                }
                SaveCharacter.Result.Unavailable -> updateState { copy(saveStatus = SaveStatus.EDITING, unavailable = true) }
                SaveCharacter.Result.Failure -> updateState { copy(saveStatus = SaveStatus.FAILURE) }
            }
        }
    }

    private fun updateCharacterState(reducer: CreateCharacterUiState.() -> CreateCharacterUiState) {
        val edited = uiState.value.reducer()
        val validated =
            when (val validation = edited.validateInput()) {
                is CreateCharacterValidation.Valid -> edited.withErrors()
                is CreateCharacterValidation.Invalid -> edited.withValidationErrors(validation.errors)
            }
        updateState { validated.copy(saveStatus = SaveStatus.EDITING, creationKey = null) }
    }

    private fun navigateTo(command: NavigationCommand) {
        viewModelScope.launch { navigator.navigate(command) }
    }
}
