package com.dozy.mobile.feature.story.data

import com.dozy.api.client.ApiDisabledException
import com.dozy.api.client.TechnicalError
import com.dozy.api.client.story.StoriesClients
import com.dozy.api.client.story.v1.StorySyncResult
import com.dozy.api.client.storygeneration.StoryGenerationsClients
import com.dozy.api.client.storygeneration.v1.GenerationRetryResult
import com.dozy.api.client.storygeneration.v1.GenerationStartResult
import com.dozy.api.client.storygeneration.v1.GenerationStatusResult
import com.dozy.api.contracts.v1.story.GenerationRequestDto
import com.dozy.api.contracts.v1.story.GenerationRetryError
import com.dozy.api.contracts.v1.story.StoryDto
import com.dozy.api.contracts.v1.story.StoryReadResponseV1
import com.dozy.api.contracts.v1.story.StorySummaryDto
import com.dozy.mobile.core.data.sync.SyncAttempt
import com.dozy.mobile.core.data.sync.SyncKey
import com.dozy.mobile.core.data.sync.SyncKind
import com.dozy.mobile.core.data.sync.SyncRequests
import com.dozy.mobile.core.data.sync.SyncRetry
import com.dozy.mobile.core.data.sync.network
import com.dozy.mobile.core.data.sync.toSyncAttempt
import com.dozy.mobile.feature.story.data.database.GenerationDao
import com.dozy.mobile.feature.story.data.database.GenerationEntity
import com.dozy.mobile.feature.story.data.database.STORIES_SYNC
import com.dozy.mobile.feature.story.data.database.StoryEntity
import com.dozy.mobile.feature.story.domain.model.GenerationConfiguration
import com.dozy.mobile.feature.story.domain.model.GenerationJob
import com.dozy.mobile.feature.story.domain.model.Story
import com.dozy.mobile.feature.story.domain.repository.GenerationRepository
import com.kjursa.foundation.coroutines.runCatchingSuspend
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

/** Persist before sending so uncertain responses can safely replay the exact same snapshots. */
class DefaultGenerationRepository(
    private val dao: GenerationDao,
    private val generations: StoryGenerationsClients,
    private val reader: StoriesClients,
    private val allowLocalAssetHttp: Boolean = false,
    private val sync: SyncRequests? = null,
) : GenerationRepository {
    private val mutex = Mutex()

    override fun observe() = dao.observeProgress().map { rows -> rows.mapNotNull { it.toJob() } }

    override fun stories() =
        dao.observeStories().map { rows ->
            rows.mapNotNull { it.result?.let { json -> Json.decodeFromString<StoryDto>(json).toDomain(allowLocalAssetHttp) } }
        }

    override fun summaries() =
        dao.observeStories().map { rows ->
            rows.mapNotNull { row ->
                val summary =
                    row.summary?.let { Json.decodeFromString<StorySummaryDto>(it) }
                        ?: row.result?.let { Json.decodeFromString<StoryDto>(it).toSummaryDto() }
                summary?.toDomain(allowDevelopmentHttp = true)
            }
        }

    override suspend fun refreshStories(): Boolean =
        mutex.withLock {
            val revision = dao.syncValue(STORIES_SYNC)?.toLong()
            val after = revision ?: 0L
            val changes =
                when (val response = reader.v1.sync(after)) {
                    is StorySyncResult.Success -> response.response
                    is StorySyncResult.ApiError -> error("Library unavailable")
                    is StorySyncResult.TechnicalError -> {
                        if ((response.error as? TechnicalError.Communication)?.exception is ApiDisabledException) return@withLock false
                        error("Library unavailable")
                    }
                }
            val upserts =
                changes.upserts.map { summary ->
                    summary.toDomain(allowDevelopmentHttp = true)
                    StoryEntity(summary.id, summary = Json.encodeToString(summary))
                }
            if (revision == changes.nextRevision) return@withLock true
            dao.applyStoryChanges(upserts, changes.deletedIds, changes.nextRevision, initialSync = revision == null)
            true
        }

    override suspend fun readStory(id: Story.Id): Story? =
        mutex.withLock {
            dao.findStory(id.value)?.result?.let { return@withLock Json.decodeFromString<StoryDto>(it).toDomain(allowLocalAssetHttp) }
            val dto =
                when (val response = reader.v1.read(id.value).responseV1) {
                    is StoryReadResponseV1.Found -> response.body
                    StoryReadResponseV1.NotFound -> return@withLock null
                    null -> error("Story unavailable")
                }
            require(dto.id == id.value)
            val story = dto.toDomain(allowLocalAssetHttp)
            saveStory(dto, dto.jobId?.let { dao.findJob(it) })
            story
        }

    private suspend fun saveStory(
        dto: StoryDto,
        generation: GenerationEntity?,
    ): StoryEntity {
        val entity =
            StoryEntity(
                id = dto.id,
                jobId = generation?.jobId ?: dto.jobId,
                requestKey = generation?.requestKey,
                result = Json.encodeToString(dto),
                summary = dao.findStory(dto.id)?.summary,
                createdOrder = generation?.createdOrder ?: 0,
            )
        if (generation == null) {
            dao.upsertStory(entity)
        } else {
            dao.completeGeneration(generation.requestKey, entity)
        }
        return entity
    }

    override suspend fun refresh(id: GenerationJob.Id): GenerationJob? =
        mutex.withLock {
            val saved = dao.findJob(id.value) ?: return@withLock dao.findStoryForJob(id.value)?.toCompletedJob()
            if (saved.retryKey != null) return@withLock saved.toJob()
            if (sync == null) {
                poll(saved)
            } else if (saved.statusUnknown || saved.status in activeStatuses) {
                val key = SyncKey(SyncKind.STORY, saved.requestKey)
                sync.process(key, sync.state(key)) { poll(saved) }
            }
            dao.find(saved.requestKey)?.toJob() ?: dao.findStoryForJob(id.value)?.toCompletedJob()
        }

    private suspend fun poll(saved: GenerationEntity): SyncAttempt {
        val id = requireNotNull(saved.jobId)
        val result = sync.network { generations.v1.status(id) }
        when (result) {
            is GenerationStatusResult.ApiError -> {
                dao.upsert(saved.copy(statusUnknown = true))
                return SyncAttempt.REJECTED
            }
            is GenerationStatusResult.TechnicalError -> {
                dao.upsert(saved.copy(statusUnknown = true))
                return result.error.toSyncAttempt()
            }
            is GenerationStatusResult.Success -> Unit
        }
        return runCatchingSuspend {
            val remote = result.response
            require(remote.jobId == id)
            if (remote.status == "READY") {
                val story = requireNotNull(remote.story)
                require(story.id == remote.storyId && story.jobId == id)
                story.toDomain(allowLocalAssetHttp)
                saveStory(story, saved)
                SyncAttempt.DONE
            } else {
                val updated = saved.copy(status = remote.status, errorCode = remote.errorCode, statusUnknown = false)
                updated.toJob()
                dao.upsert(updated)
                if (remote.status == "FAILED") SyncAttempt.DONE else SyncAttempt.POLL
            }
        }.getOrElse {
            dao.upsert(saved.copy(statusUnknown = true))
            SyncAttempt.OFFLINE
        }
    }

    override suspend fun retry(
        id: GenerationJob.Id,
        key: GenerationJob.RequestKey,
    ): GenerationJob? =
        mutex.withLock {
            val saved = dao.findJob(id.value) ?: return@withLock null
            if (saved.status != "FAILED" && saved.retryKey == null) return@withLock saved.toJob()
            check(dao.observe().first().none { it.jobId != id.value && (it.status in activeStatuses || it.retryKey != null) })
            if (saved.statusUnknown && saved.retryKey == null) return@withLock null
            if (sync != null && saved.retryKey != null) {
                val syncKey = SyncKey(SyncKind.STORY, saved.requestKey)
                sync.process(syncKey, sync.state(syncKey)) { sendRetry(saved) }
                return@withLock dao.find(saved.requestKey)?.takeIf { it.retryKey == null }?.toJob()
            }
            val pending = saved.copy(retryKey = saved.retryKey ?: key.value)
            val syncKey = SyncKey(SyncKind.STORY, saved.requestKey)
            val state = sync?.prepare(syncKey)
            dao.upsert(pending)
            sync?.appendTask(syncKey)
            val outcome = sendRetry(pending)
            if (state != null) sync.afterAttempt(syncKey, state, outcome)
            if (outcome == SyncAttempt.POLL) dao.find(saved.requestKey)?.toJob() else null
        }

    private suspend fun sendRetry(pending: GenerationEntity): SyncAttempt {
        val id = requireNotNull(pending.jobId)
        val result = sync.network { generations.v1.retry(id, requireNotNull(pending.retryKey)) }
        when (result) {
            is GenerationRetryResult.TechnicalError -> return result.error.toSyncAttempt()
            is GenerationRetryResult.ApiError -> {
                if (result.error !is GenerationRetryError.Unknown) {
                    dao.upsert(pending.copy(retryKey = null, statusUnknown = true))
                }
                return SyncAttempt.REJECTED
            }
            is GenerationRetryResult.Success -> Unit
        }
        val response = result.response
        require(response.jobId == id)
        val updated =
            pending.copy(
                status = response.status,
                errorCode = pending.errorCode.takeIf { response.status == "FAILED" },
                statusUnknown = response.status in setOf("READY", "FAILED"),
                retryKey = null,
            )
        updated.toJob()
        dao.upsert(updated)
        return SyncAttempt.POLL
    }

    internal suspend fun pendingSyncIds(): List<String> =
        dao
            .observe()
            .first()
            .filter {
                if (it.jobId == null) {
                    // Older drafts may have been rejected or abandoned before retries were tracked.
                    sync?.hasRecord(SyncKey(SyncKind.STORY, it.requestKey)) == true
                } else {
                    it.retryKey != null || it.statusUnknown || it.status in activeStatuses
                }
            }.map { it.requestKey }

    internal suspend fun syncEntry(
        key: String,
        expected: SyncRetry,
    ): Boolean =
        mutex.withLock {
            requireNotNull(sync).process(SyncKey(SyncKind.STORY, key), expected) {
                val row = dao.find(key)
                when {
                    row == null -> SyncAttempt.DONE
                    row.jobId == null -> if (dao.hasOtherActiveJob(row.requestKey)) SyncAttempt.POLL else submit(row)
                    row.retryKey != null -> sendRetry(row)
                    row.statusUnknown || row.status in activeStatuses -> poll(row)
                    else -> SyncAttempt.DONE
                }
            }
        }

    override suspend fun notificationDelivered(id: GenerationJob.Id) =
        mutex.withLock {
            dao.markNotificationDelivered(id.value)
        }

    private val activeStatuses = setOf("QUEUED", "CREATING_TEXT", "CREATING_COVER")

    override suspend fun configuration(key: GenerationJob.RequestKey): GenerationConfiguration? =
        dao.find(key.value)?.let { Json.decodeFromString<GenerationRequestDto>(it.configuration).toDomain(allowLocalAssetHttp) }

    override suspend fun accepted(key: GenerationJob.RequestKey) =
        dao.find(key.value)?.toJob() ?: dao.findStoryForRequest(key.value)?.toCompletedJob()

    override suspend fun start(
        key: GenerationJob.RequestKey,
        configuration: GenerationConfiguration,
    ): GenerationJob? =
        mutex.withLock {
            dao.findStoryForRequest(key.value)?.toCompletedJob()?.let { return@withLock it }
            val existing = dao.find(key.value)
            existing?.toJob()?.let { return@withLock it }
            check(!dao.hasOtherActiveJob(key.value))
            val syncKey = SyncKey(SyncKind.STORY, key.value)
            val state = sync?.prepare(syncKey)
            val row =
                existing ?: GenerationEntity(
                    key.value,
                    Json.encodeToString(configuration.toDto()),
                    createdOrder = (dao.observeProgress().first().maxOfOrNull { it.createdOrder } ?: 0) + 1,
                ).also { dao.upsert(it) }
            sync?.appendTask(syncKey)
            var submissionUnavailable = false
            val outcome =
                submit(row) { error ->
                    submissionUnavailable = (error as? TechnicalError.Communication)?.exception !is ApiDisabledException
                }
            if (state != null) sync.afterAttempt(syncKey, state, outcome)
            check(!submissionUnavailable) { "Story submission unavailable" }
            if (outcome == SyncAttempt.POLL) dao.find(key.value)?.toJob() else null
        }

    private suspend fun submit(
        row: GenerationEntity,
        onTechnicalError: (TechnicalError) -> Unit = {},
    ): SyncAttempt {
        val configuration = Json.decodeFromString<GenerationRequestDto>(row.configuration)
        return when (val result = sync.network { generations.v1.start(row.requestKey, configuration) }) {
            is GenerationStartResult.Success -> {
                val accepted = row.copy(jobId = result.response.jobId, status = result.response.status)
                accepted.toJob()
                dao.upsert(accepted)
                SyncAttempt.POLL
            }
            is GenerationStartResult.ApiError -> SyncAttempt.REJECTED
            is GenerationStartResult.TechnicalError -> {
                onTechnicalError(result.error)
                result.error.toSyncAttempt()
            }
        }
    }
}
