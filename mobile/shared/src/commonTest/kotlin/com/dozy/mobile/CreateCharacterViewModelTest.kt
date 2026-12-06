package com.dozy.mobile

import com.dozy.mobile.feature.character.domain.model.CatalogAvatar
import com.dozy.mobile.feature.character.domain.model.Character
import com.dozy.mobile.feature.character.presentation.create.CreateCharacterAction
import com.dozy.mobile.feature.character.presentation.create.CreateCharacterDestination
import com.dozy.mobile.feature.character.presentation.create.SaveStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
internal class CreateCharacterViewModelTest : CreateCharacterViewModelFixture() {
    @Test fun selectionRequiresAListedAvatarAndDoesNotRequireCompletedDescriptions() =
        runTest(dispatcher) {
            val vm = vm()
            runCurrent()
            assertEquals(listOf(boy, dragon), vm.uiState.value.avatars)
            vm.dispatch(CreateCharacterAction.AvatarSelected("unlisted"))
            assertNull(vm.uiState.value.avatarId)
            vm.dispatch(CreateCharacterAction.AvatarSelected("dragon"))
            assertEquals(dragon.avatar.url.value, vm.uiState.value.avatarUrl)
            assertFalse(vm.uiState.value.canSave)
            fill(vm)
            assertTrue(vm.uiState.value.canSave)
            assertEquals(0, stored.saves)
        }

    @Test fun catalogFailureAllowsEditingAndRetryWithoutSaving() =
        runTest(dispatcher) {
            loadCatalog = { error("Offline") }
            val vm = vm()
            assertTrue(vm.uiState.value.avatarsLoading)
            fill(vm)
            runCurrent()
            assertTrue(vm.uiState.value.avatarsFailed)
            assertEquals("Finn", vm.uiState.value.name)
            assertFalse(vm.uiState.value.canSave)

            val gate = CompletableDeferred<List<CatalogAvatar>>()
            loadCatalog = { gate.await() }
            vm.dispatch(CreateCharacterAction.RetryAvatarsClicked)
            vm.dispatch(CreateCharacterAction.RetryAvatarsClicked)
            runCurrent()
            assertTrue(vm.uiState.value.avatarsLoading)
            assertEquals(2, catalogRequests)
            gate.complete(listOf(boy, dragon))
            ready(vm)

            assertTrue(vm.uiState.value.canSave)
            assertFalse(vm.uiState.value.avatarsFailed)
            assertEquals(0, stored.saves)
        }

    @Test fun editingCanReplaceAnExistingAvatarWithAnAnimalFromTheCatalog() =
        runTest(dispatcher) {
            val original = character().copy(avatar = avatar())
            stored.characters.value = listOf(original)
            val vm = vm(id = "1")
            runCurrent()
            vm.dispatch(CreateCharacterAction.AvatarSelected("dragon"))
            assertEquals(original, stored.characters.value.single())
            vm.dispatch(CreateCharacterAction.SaveClicked)
            advanceUntilIdle()
            assertEquals(
                dragon.avatar,
                stored.characters.value
                    .single()
                    .avatar,
            )
            assertEquals(CreateCharacterDestination.Saved(original.id), vm.navigator.commands.first())
        }

    @Test fun changedInputKeepsAvatarAndSaveUsesCurrentInputExactlyOnce() =
        runTest(dispatcher) {
            val vm = vm()
            fill(vm)
            ready(vm)
            vm.dispatch(CreateCharacterAction.NameChanged("  New name  "))
            vm.dispatch(CreateCharacterAction.PersonalityChanged("Kind"))
            vm.dispatch(CreateCharacterAction.AppearanceChanged("Blue coat"))
            vm.dispatch(CreateCharacterAction.TypeSelected("Fantasy"))
            assertTrue(vm.uiState.value.canSave)
            assertEquals("asset", vm.uiState.value.avatarId)
            val gate = CompletableDeferred<Unit>()
            stored.beforeSave = { gate.await() }
            vm.dispatch(CreateCharacterAction.SaveClicked)
            vm.dispatch(CreateCharacterAction.SaveClicked)
            vm.dispatch(CreateCharacterAction.NameChanged("Ignored"))
            runCurrent()
            assertEquals(1, stored.saves)
            gate.complete(Unit)
            advanceUntilIdle()
            val saved = stored.characters.value.last()
            assertEquals("New name", saved.details.name.value)
            assertEquals("Kind", saved.details.personality.value)
            assertEquals("Blue coat", saved.details.appearance.value)
            assertEquals(Character.Type.FANTASY, saved.details.type)
            assertEquals(avatar(), saved.avatar)
            assertEquals(CreateCharacterDestination.Saved(Character.Id("new")), vm.navigator.commands.first())
            vm.dispatch(CreateCharacterAction.SaveClicked)
            advanceUntilIdle()
            assertEquals(1, stored.saves)
            assertEquals(1, catalogRequests)
        }

    @Test fun failedCreateKeepsAnIdlessDraftWithoutAddingACharacter() =
        runTest(dispatcher) {
            val initialCharacters = stored.characters.value
            val form = vm()
            fill(form)
            ready(form)
            stored.failure = IllegalStateException("Offline")
            form.dispatch(CreateCharacterAction.SaveClicked)
            advanceUntilIdle()

            assertEquals(SaveStatus.FAILURE, form.uiState.value.saveStatus)
            assertEquals(initialCharacters, stored.characters.value)
            val key = assertNotNull(form.uiState.value.creationKey)
            val reopened = vm()
            advanceUntilIdle()
            assertEquals(key, reopened.uiState.value.creationKey)
            assertEquals("Finn", reopened.uiState.value.name)
            assertEquals("Curious", reopened.uiState.value.personality)
            assertNull(reopened.uiState.value.editingId)

            stored.failure = null
            reopened.dispatch(CreateCharacterAction.SaveClicked)
            advanceUntilIdle()
            assertEquals(CreateCharacterDestination.Saved(Character.Id("new")), reopened.navigator.commands.first())
            assertNull(draft.load())
        }

    @Test fun saveFailureRetainsAvatarAndCanRetry() =
        runTest(dispatcher) {
            val vm = vm()
            fill(vm)
            ready(vm)
            stored.failure = IllegalStateException("disk full")
            vm.dispatch(CreateCharacterAction.SaveClicked)
            advanceUntilIdle()
            assertEquals(SaveStatus.FAILURE, vm.uiState.value.saveStatus)
            assertEquals("asset", vm.uiState.value.avatarId)
            stored.failure = null
            vm.dispatch(CreateCharacterAction.SaveClicked)
            advanceUntilIdle()
            assertEquals(CreateCharacterDestination.Saved(Character.Id("new")), vm.navigator.commands.first())
        }

    @Test fun editingReusesAvatarAndDoesNotWriteUntilSave() =
        runTest(dispatcher) {
            stored.save(character().copy(avatar = avatar()))
            val vm = vm(id = "1")
            advanceUntilIdle()
            assertEquals("1", vm.uiState.value.editingId)
            vm.dispatch(CreateCharacterAction.NameChanged("Edited"))
            assertTrue(vm.uiState.value.canSave)
            assertEquals(
                "Oliver",
                stored.characters.value
                    .first { it.id.value == "1" }
                    .details.name.value,
            )
            vm.dispatch(CreateCharacterAction.SaveClicked)
            advanceUntilIdle()
            assertEquals(CreateCharacterDestination.Saved(Character.Id("1")), vm.navigator.commands.first())
            assertEquals(
                "Edited",
                stored.characters.value
                    .last()
                    .details.name.value,
            )
            assertEquals(
                boy.avatar,
                vm.uiState.value.avatars
                    .first()
                    .avatar,
            )
        }

    @Test fun missingAndReadFailureHaveDistinctStatesAndRetryReloads() =
        runTest(dispatcher) {
            val missing = vm(id = "absent")
            assertTrue(missing.uiState.value.loading)
            missing.dispatch(CreateCharacterAction.SaveClicked)
            advanceUntilIdle()
            assertTrue(missing.uiState.value.unavailable)
            assertNull(missing.uiState.value.loadError)
            assertEquals(0, stored.saves)
            readFailure = IllegalStateException("disk read")
            val failed = vm(id = "1")
            advanceUntilIdle()
            assertFalse(failed.uiState.value.unavailable)
            assertNotNull(failed.uiState.value.loadError)
            failed.dispatch(CreateCharacterAction.NameChanged("Ignored"))
            assertNull(failed.uiState.value.name)
            readFailure = null
            failed.dispatch(CreateCharacterAction.RetryLoadClicked)
            failed.dispatch(CreateCharacterAction.RetryLoadClicked)
            advanceUntilIdle()
            assertNull(failed.uiState.value.loadError)
            assertEquals("Oliver", failed.uiState.value.name)
        }

    @Test fun legacyInputIsReadableButMustBeCorrectedBeforeSaving() =
        runTest(dispatcher) {
            stored.characters.value = listOf(character(name = "x".repeat(55)).copy(avatar = avatar()))
            val vm = vm(id = "1")
            advanceUntilIdle()
            assertEquals("x".repeat(55), vm.uiState.value.name)
            assertFalse(vm.uiState.value.canSave)
            vm.dispatch(CreateCharacterAction.SaveClicked)
            assertNotNull(vm.uiState.value.nameError)
            assertEquals(0, stored.saves)
            vm.dispatch(CreateCharacterAction.NameChanged("Corrected"))
            vm.dispatch(CreateCharacterAction.SaveClicked)
            advanceUntilIdle()
            assertEquals(
                "1",
                stored.characters.value
                    .single()
                    .id.value,
            )
            assertEquals(
                "Corrected",
                stored.characters.value
                    .single()
                    .details.name.value,
            )
        }
}
