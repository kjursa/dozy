package com.dozy.mobile.feature.character.domain.repository

import com.dozy.mobile.feature.character.domain.model.CatalogAvatar
import com.dozy.mobile.feature.character.domain.model.Character
import com.dozy.mobile.feature.character.domain.model.CharacterSync
import com.dozy.mobile.feature.character.domain.model.CreateCharacterInput
import com.dozy.mobile.feature.character.domain.model.SavedCharacter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface CharacterRepository {
    suspend fun loadAvatarCatalog(): List<CatalogAvatar>

    /** False means no backend is configured; failures throw without replacing known data. */
    suspend fun refresh(): Boolean = false

    fun observe(id: Character.Id): Flow<Character?> = observe().map { rows -> rows.firstOrNull { it.id == id } }

    suspend fun delete(id: Character.Id): CharacterSync

    /** Null means the record disappeared; editing must never create it again. */
    suspend fun update(character: Character): SavedCharacter?

    suspend fun create(
        input: CreateCharacterInput,
        avatar: Character.Avatar,
        requestKey: String? = null,
    ): SavedCharacter

    fun observe(): Flow<List<Character>>
}
