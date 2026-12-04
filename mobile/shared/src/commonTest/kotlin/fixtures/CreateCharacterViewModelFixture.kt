package com.dozy.mobile

import androidx.lifecycle.SavedStateHandle
import com.dozy.mobile.feature.character.domain.model.CatalogAvatar
import com.dozy.mobile.feature.character.domain.model.Character
import com.dozy.mobile.feature.character.domain.model.CharacterSync
import com.dozy.mobile.feature.character.domain.repository.CharacterRepository
import com.dozy.mobile.feature.character.domain.usecase.LoadAvatarCatalog
import com.dozy.mobile.feature.character.domain.usecase.ObserveCharacter
import com.dozy.mobile.feature.character.domain.usecase.SaveCharacter
import com.dozy.mobile.feature.character.presentation.create.CreateCharacterAction
import com.dozy.mobile.feature.character.presentation.create.CreateCharacterUiState
import com.dozy.mobile.feature.character.presentation.create.CreateCharacterViewModel
import com.kjursa.foundation.compose.mvi.SavedStatePersistence
import com.kjursa.foundation.presentation.navigation.Navigator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest

@OptIn(ExperimentalCoroutinesApi::class)
internal open class CreateCharacterViewModelFixture {
    protected val dispatcher = StandardTestDispatcher()
    protected val stored = FakeCharacterRepository()
    protected val draft = MemoryCreationDraft<CreateCharacterUiState>()
    protected var readFailure: Exception? = null
    protected val boy = CatalogAvatar(avatar(), CatalogAvatar.Category.PERSON, "Boy")
    protected val dragon = CatalogAvatar(avatar().copy(id = Character.Avatar.Id("dragon")), CatalogAvatar.Category.ANIMAL, "Dragon")
    protected var catalogRequests = 0
    protected var loadCatalog: suspend () -> List<CatalogAvatar> = { listOf(boy, dragon) }
    protected val repository =
        object : CharacterRepository by stored {
            override suspend fun delete(id: Character.Id): CharacterSync = error("Unexpected deletion")

            override fun observe() =
                flow {
                    readFailure?.let { throw it }
                    emitAll(stored.observe())
                }

            override fun observe(id: Character.Id) = observe().map { rows -> rows.firstOrNull { it.id == id } }

            override suspend fun loadAvatarCatalog(): List<CatalogAvatar> {
                catalogRequests++
                return loadCatalog()
            }
        }

    @BeforeTest fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest fun teardown() {
        Dispatchers.resetMain()
    }

    protected fun TestScope.ready(vm: CreateCharacterViewModel) {
        runCurrent()
        vm.dispatch(CreateCharacterAction.AvatarSelected(boy.avatar.id.value))
    }

    protected fun fill(vm: CreateCharacterViewModel) {
        vm.dispatch(CreateCharacterAction.NameChanged("Finn"))
        vm.dispatch(CreateCharacterAction.PersonalityChanged("Curious"))
        vm.dispatch(CreateCharacterAction.AppearanceChanged("Green eyes"))
    }

    protected fun vm(
        handle: SavedStateHandle = SavedStateHandle(),
        id: String? = null,
    ) = CreateCharacterViewModel(
        Navigator(),
        SavedStatePersistence(handle, CreateCharacterUiState.serializer()),
        SaveCharacter(repository),
        LoadAvatarCatalog(repository),
        ObserveCharacter(repository),
        draft,
        id,
    )
}
