package com.dozy.mobile.core.data.sync

import com.dozy.mobile.feature.character.data.DefaultCharacterRepository
import com.dozy.mobile.feature.place.data.DefaultPlaceRepository
import com.dozy.mobile.feature.story.data.DefaultGenerationRepository
import org.koin.dsl.module

internal val foregroundSyncModule =
    module {
        single {
            val places = get<DefaultPlaceRepository>()
            val characters = get<DefaultCharacterRepository>()
            val stories = get<DefaultGenerationRepository>()
            ForegroundSync(
                get(),
                listOf(
                    SyncSource(SyncKind.PLACE, places::pendingSyncIds, places::syncEntry),
                    SyncSource(SyncKind.CHARACTER, characters::pendingSyncIds, characters::syncEntry),
                    SyncSource(SyncKind.STORY, stories::pendingSyncIds, stories::syncEntry),
                ),
            )
        }
    }
