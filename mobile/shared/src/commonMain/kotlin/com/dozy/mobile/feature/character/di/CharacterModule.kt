package com.dozy.mobile.feature.character.di

import androidx.lifecycle.SavedStateHandle
import com.dozy.mobile.core.data.database.RoomCreationDraft
import com.dozy.mobile.feature.character.domain.model.Character
import com.dozy.mobile.feature.character.presentation.create.CreateCharacterUiState
import com.dozy.mobile.feature.character.presentation.create.CreateCharacterViewModel
import com.dozy.mobile.feature.character.presentation.details.CharacterDetailsViewModel
import com.dozy.mobile.feature.character.presentation.list.CharactersViewModel
import com.dozy.mobile.navigation.navigationModule
import com.kjursa.foundation.compose.mvi.SavedStatePersistence
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** Shared presentation registrations compose the shared character data graph. */
val characterModule =
    module {
        includes(navigationModule)
        includes(characterDataModule)
        viewModel {
            val handle: SavedStateHandle = get()
            CreateCharacterViewModel(
                get(),
                statePersistence = SavedStatePersistence(handle, CreateCharacterUiState.serializer()),
                saveCharacter = get(),
                loadAvatarCatalog = get(),
                observeCharacter = get(),
                creationDraft = RoomCreationDraft(get(), "character", CreateCharacterUiState.serializer()),
                initialId = handle.get<String>("id"),
            )
        }
        viewModelOf(::CharactersViewModel)
        viewModel {
            CharacterDetailsViewModel(
                get(),
                get(),
                get(),
                Character.Id(requireNotNull(get<SavedStateHandle>().get<String>("id"))),
            )
        }
    }
