package com.dozy.mobile

import androidx.lifecycle.SavedStateHandle
import com.dozy.mobile.feature.character.presentation.create.CreateCharacterAction
import com.dozy.mobile.feature.character.presentation.create.SaveStatus
import com.kjursa.foundation.compose.mvi.SavedStatePersistence
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class CreateCharacterRestorationTest : CreateCharacterViewModelFixture() {
    @Test fun recreationRestoresInputAndSelectedAvatarThenReloadsCatalog() =
        runTest(dispatcher) {
            val handle = SavedStateHandle()
            val vm = vm(handle)
            fill(vm)
            ready(vm)
            vm.dispatch(CreateCharacterAction.NameChanged(""))
            vm.dispatch(CreateCharacterAction.NameChanged("Draft"))
            val restored =
                vm(SavedStateHandle(mapOf(SavedStatePersistence.DEFAULT_KEY to handle.get<String>(SavedStatePersistence.DEFAULT_KEY))))
            assertEquals("Draft", restored.uiState.value.name)
            assertEquals("asset", restored.uiState.value.avatarId)
            assertTrue(restored.uiState.value.avatarsLoading)
            assertTrue(
                restored.uiState.value.avatars
                    .isEmpty(),
            )
            advanceUntilIdle()
            assertEquals(listOf(boy, dragon), restored.uiState.value.avatars)
            assertNull(restored.uiState.value.nameError)
            assertEquals(SaveStatus.EDITING, restored.uiState.value.saveStatus)
            vm.abandon()
        }

    @Test fun restoredEditKeepsDraftAndRechecksExistenceBeforeSaving() =
        runTest(dispatcher) {
            stored.characters.value = listOf(character().copy(avatar = avatar()))
            val handle = SavedStateHandle()
            val vm = vm(handle, "1")
            advanceUntilIdle()
            vm.dispatch(CreateCharacterAction.PersonalityChanged("Draft"))
            val snapshot = handle.get<String>(SavedStatePersistence.DEFAULT_KEY)

            fun restored() = vm(SavedStateHandle(mapOf(SavedStatePersistence.DEFAULT_KEY to snapshot)), "1")
            val restored = restored()
            assertTrue(restored.uiState.value.loading)
            advanceUntilIdle()
            assertEquals("Draft", restored.uiState.value.personality)
            assertEquals(avatar().id.value, restored.uiState.value.avatarId)
            stored.characters.value = emptyList()
            restored.dispatch(CreateCharacterAction.SaveClicked)
            advanceUntilIdle()
            assertTrue(restored.uiState.value.unavailable)
            assertEquals(0, stored.saves)
            val missing = restored()
            advanceUntilIdle()
            assertTrue(missing.uiState.value.unavailable)
            assertFalse(missing.uiState.value.canSave)
        }
}
