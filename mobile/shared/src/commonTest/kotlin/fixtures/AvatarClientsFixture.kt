package fixtures

import com.dozy.api.client.characteravatar.CharacterAvatarsClients
import com.dozy.api.client.characteravatar.v1.AvatarCatalogResult
import com.dozy.api.client.characteravatar.v1.AvatarStartResult
import com.dozy.api.client.characteravatar.v1.AvatarStatusResult
import com.dozy.api.client.characteravatar.v1.CharacterAvatarsClient
import com.dozy.api.contracts.v1.characteravatar.AvatarRequestDto

fun avatarClients(catalog: suspend () -> AvatarCatalogResult): CharacterAvatarsClients =
    object : CharacterAvatarsClients {
        override val v1 =
            object : CharacterAvatarsClient {
                override suspend fun catalog() = catalog()

                override suspend fun start(request: AvatarRequestDto): AvatarStartResult = error("Unexpected start")

                override suspend fun status(jobId: String): AvatarStatusResult = error("Unexpected status")
            }
    }
