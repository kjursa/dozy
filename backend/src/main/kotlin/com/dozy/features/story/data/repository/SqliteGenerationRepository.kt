package com.dozy.features.story.data.repository

import com.dozy.api.contracts.v1.story.GenerationRequestDto
import com.dozy.config.GenerationConfig
import com.dozy.domain.id.AssetId
import com.dozy.domain.id.GenerationId
import com.dozy.domain.id.IdempotencyKey
import com.dozy.domain.id.JobId
import com.dozy.domain.id.LeaseToken
import com.dozy.domain.id.OwnerId
import com.dozy.domain.id.StoryId
import com.dozy.features.asset.data.database.AssetContents
import com.dozy.features.asset.data.database.Assets
import com.dozy.features.characteravatar.domain.model.AvatarCatalog
import com.dozy.features.story.data.database.Stories
import com.dozy.features.story.data.database.StoryChangesDao
import com.dozy.features.story.data.database.StoryExecutions
import com.dozy.features.story.data.database.StoryJobs
import com.dozy.features.story.data.toDomain
import com.dozy.features.story.data.toDto
import com.dozy.features.story.domain.model.Execution
import com.dozy.features.story.domain.model.Failure
import com.dozy.features.story.domain.model.GeneratedText
import com.dozy.features.story.domain.model.Job
import com.dozy.features.story.domain.model.RetrySubmission
import com.dozy.features.story.domain.model.SavedStory
import com.dozy.features.story.domain.model.Stage
import com.dozy.features.story.domain.model.StartGeneration
import com.dozy.features.story.domain.model.StoryPage
import com.dozy.features.story.domain.model.StorySummary
import com.dozy.features.story.domain.model.StorySync
import com.dozy.features.story.domain.model.Submission
import com.dozy.features.story.domain.model.readingMinutes
import com.dozy.features.story.domain.repository.GenerationRepository
import com.dozy.infrastructure.database.SqliteDatabase
import com.dozy.infrastructure.database.registerOwnerPartition
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.Clock

class SqliteGenerationRepository(
    private val database: SqliteDatabase,
    private val config: GenerationConfig,
    private val clock: Clock,
    private val storyChangesDao: StoryChangesDao,
    private val avatarCatalog: AvatarCatalog,
) : GenerationRepository {
    override suspend fun list(ownerId: OwnerId, limit: Int, cursor: StoryId?): StoryPage? = database.write {
        require(limit in 1..100)
        if (cursor != null && !Stories.selectAll().where { (Stories.ownerId eq ownerId.value) and (Stories.id eq cursor.value) }.any()) {
            return@write null
        }
        val rows = Stories.select(Stories.id, Stories.title, Stories.coverUrl, Stories.text, Stories.createdAt)
            .where {
                val owned = Stories.ownerId eq ownerId.value
                if (cursor == null) owned else owned and (Stories.id less cursor.value)
            }
            .orderBy(Stories.id, SortOrder.DESC)
            .limit(limit + 1)
            .toList()
        val stories = rows.take(limit).map {
            StorySummary(
                requireNotNull(StoryId.parse(it[Stories.id])),
                it[Stories.title],
                it[Stories.coverUrl],
                readingMinutes(it[Stories.text]),
                it[Stories.createdAt],
            )
        }
        StoryPage(stories, stories.lastOrNull()?.id?.takeIf { rows.size > limit })
    }

    override suspend fun sync(ownerId: OwnerId, after: Long): StorySync =
        storyChangesDao.sync(ownerId, after)

    override suspend fun start(ownerId: OwnerId, key: IdempotencyKey, canonicalRequest: String, command: StartGeneration): Submission = database.write {
        val existing = StoryJobs.selectAll().where { (StoryJobs.ownerId eq ownerId.value) and (StoryJobs.key eq key.value) }.singleOrNull()
        if (existing != null) {
            return@write if (existing[StoryJobs.operation] == "START_STORY_V1" && existing[StoryJobs.canonical] == canonicalRequest) Submission.Accepted(existing.job())
            else Submission.IdempotencyConflict
        }
        if (StoryExecutions.selectAll().where { (StoryExecutions.ownerId eq ownerId.value) and (StoryExecutions.key eq key.value) }.any()) return@write Submission.IdempotencyConflict
        if (StoryJobs.selectAll().where { (StoryJobs.ownerId eq ownerId.value) and (StoryJobs.stage inList active) }.any()) return@write Submission.ActiveJobExists
        for (hero in command.configuration.cast) {
            val avatar = hero.avatar ?: continue
            if (avatarCatalog[avatar.id]?.url == avatar.url) continue
            if (!Assets.selectAll().where { (Assets.id eq avatar.id.value) and (Assets.ownerId eq ownerId.value) and (Assets.url eq avatar.url) and (Assets.status eq "READY") }.any()) {
                return@write Submission.ReferenceUnavailable
            }
        }
        registerOwnerPartition(ownerId)
        val id = JobId.generate()
        val executionId = GenerationId.generate()
        StoryJobs.insert {
            it[StoryJobs.id] = id.value
            it[StoryJobs.ownerId] = ownerId.value
            it[operation] = "START_STORY_V1"
            it[StoryJobs.key] = key.value
            it[canonical] = canonicalRequest
            it[configuration] = Json.encodeToString(command.configuration.toDto())
            it[stage] = Stage.QUEUED.name
            it[assetId] = AssetId.generate().value
            it[createdAt] = clock.millis()
            it[leaseUntil] = 0
            it[StoryJobs.executionId] = executionId.value
            it[ordinal] = 1
            it[executionCount] = 0
        }
        StoryExecutions.insert {
            it[StoryExecutions.id] = executionId.value
            it[StoryExecutions.ownerId] = ownerId.value
            it[jobId] = id.value
            it[StoryExecutions.key] = key.value
            it[operation] = "START_STORY_V1"
            it[ordinal] = 1
            it[stage] = Stage.QUEUED.name
        }
        Submission.Accepted(Job(id, Stage.QUEUED))
    }
    override suspend fun retry(ownerId: OwnerId, id: JobId, key: IdempotencyKey): RetrySubmission = database.write {
        val binding = StoryExecutions.selectAll().where { (StoryExecutions.ownerId eq ownerId.value) and (StoryExecutions.key eq key.value) }.singleOrNull()
        if (binding != null) {
            return@write if (binding[StoryExecutions.operation] == "RETRY_STORY_V1" && binding[StoryExecutions.jobId] == id.value) {
                RetrySubmission.Accepted(Job(id, Stage.valueOf(binding[StoryExecutions.stage])), isReplay = true)
            } else RetrySubmission.IdempotencyConflict
        }
        val row = StoryJobs.selectAll().where { (StoryJobs.ownerId eq ownerId.value) and (StoryJobs.id eq id.value) }.singleOrNull()
            ?: return@write RetrySubmission.JobNotFound
        if (row[StoryJobs.stage] != Stage.FAILED.name) return@write RetrySubmission.JobNotFailed
        if (StoryJobs.selectAll().where { (StoryJobs.ownerId eq ownerId.value) and (StoryJobs.stage inList active) }.any()) return@write RetrySubmission.ActiveJobExists
        val executionId = GenerationId.generate()
        val ordinal = row[StoryJobs.ordinal] + 1
        StoryExecutions.insert {
            it[StoryExecutions.id] = executionId.value
            it[StoryExecutions.ownerId] = ownerId.value
            it[jobId] = id.value
            it[StoryExecutions.key] = key.value
            it[operation] = "RETRY_STORY_V1"
            it[StoryExecutions.ordinal] = ordinal
            it[stage] = Stage.QUEUED.name
        }
        StoryJobs.update({ StoryJobs.id eq id.value }) {
            it[StoryJobs.executionId] = executionId.value
            it[StoryJobs.ordinal] = ordinal
            it[stage] = Stage.QUEUED.name
            it[title] = null; it[text] = null; it[error] = null
            it[leaseToken] = null; it[leaseUntil] = 0
        }
        RetrySubmission.Accepted(Job(id, Stage.QUEUED))
    }
    private fun recordStage(id: JobId) {
        val row = StoryJobs.selectAll().where { StoryJobs.id eq id.value }.single()
        StoryExecutions.update({ StoryExecutions.id eq row[StoryJobs.executionId] }) { it[stage] = row[StoryJobs.stage] }
    }
    override suspend fun status(ownerId: OwnerId, id: JobId): Job? = database.write {
        StoryJobs.selectAll().where { (StoryJobs.ownerId eq ownerId.value) and (StoryJobs.id eq id.value) }.singleOrNull()?.job()
    }
    override suspend fun read(ownerId: OwnerId, id: StoryId): SavedStory? = database.write {
        Stories.selectAll().where { (Stories.ownerId eq ownerId.value) and (Stories.id eq id.value) }.singleOrNull()?.let {
            SavedStory(requireNotNull(StoryId.parse(it[Stories.id])), requireNotNull(JobId.parse(it[Stories.jobId])), it[Stories.title], it[Stories.text], it[Stories.coverUrl], decodeConfiguration(it[Stories.configuration]), it[Stories.createdAt])
        }
    }
    override suspend fun claim(): Execution? = database.write {
        val now = clock.millis()
        val row = StoryJobs.selectAll().where { (StoryJobs.stage inList active) and (StoryJobs.leaseUntil lessEq now) }.orderBy(StoryJobs.createdAt).limit(1).singleOrNull() ?: return@write null
        val token = LeaseToken.generate()
        val stage = if (row[StoryJobs.stage] == Stage.QUEUED.name) Stage.CREATING_TEXT else Stage.valueOf(row[StoryJobs.stage])
        StoryJobs.update({ StoryJobs.id eq row[StoryJobs.id] }) {
            it[StoryJobs.stage] = stage.name
            it[leaseToken] = token.value
            it[leaseUntil] = now + config.leaseMillis
            it[executionCount] = row[StoryJobs.executionCount] + 1
        }
        val jobId = requireNotNull(JobId.parse(row[StoryJobs.id]))
        recordStage(jobId)
        Execution(
            job = Job(jobId, stage),
            ownerId = requireNotNull(OwnerId.parse(row[StoryJobs.ownerId])),
            token = token,
            configuration = decodeConfiguration(row[StoryJobs.configuration]),
            title = row[StoryJobs.title],
            text = row[StoryJobs.text],
            ordinal = row[StoryJobs.ordinal],
            id = requireNotNull(GenerationId.parse(row[StoryJobs.executionId])),
        )
    }
    override suspend fun renew(execution: Execution): Boolean = database.write {
        StoryJobs.update({ (StoryJobs.id eq execution.job.id.value) and (StoryJobs.executionId eq execution.id.value) and (StoryJobs.leaseToken eq execution.token.value) and (StoryJobs.stage inList active) }) {
            it[leaseUntil] = clock.millis() + config.leaseMillis
        } == 1
    }
    override suspend fun saveText(execution: Execution, text: GeneratedText): Boolean = database.write {
        val changed = StoryJobs.update({ (StoryJobs.id eq execution.job.id.value) and (StoryJobs.executionId eq execution.id.value) and (StoryJobs.leaseToken eq execution.token.value) and (StoryJobs.stage eq Stage.CREATING_TEXT.name) }) {
            it[title] = text.title
            it[StoryJobs.text] = text.text
            it[stage] = Stage.CREATING_COVER.name
        } == 1
        recordStage(execution.job.id)
        changed
    }
    override suspend fun publish(execution: Execution, cover: ByteArray): StoryId? = database.write {
        val row = StoryJobs.selectAll().where { (StoryJobs.id eq execution.job.id.value) and (StoryJobs.executionId eq execution.id.value) and (StoryJobs.leaseToken eq execution.token.value) and (StoryJobs.stage eq Stage.CREATING_COVER.name) }.singleOrNull() ?: return@write null
        val storyId = StoryId.generate()
        val url = "${config.assetBaseUrl.trimEnd('/')}/api/v1/assets/${row[StoryJobs.assetId]}"
        Assets.insert {
            it[id] = row[StoryJobs.assetId]
            it[Assets.ownerId] = row[StoryJobs.ownerId]
            it[Assets.url] = url
            it[status] = "READY"
        }
        AssetContents.insert { it[assetId] = row[StoryJobs.assetId]; it[bytes] = cover }
        Stories.insert {
            it[id] = storyId.value
            it[jobId] = row[StoryJobs.id]
            it[Stories.ownerId] = row[StoryJobs.ownerId]
            it[title] = requireNotNull(row[StoryJobs.title])
            it[text] = requireNotNull(row[StoryJobs.text])
            it[coverUrl] = url
            it[configuration] = row[StoryJobs.configuration]
            it[createdAt] = clock.millis()
        }
        StoryJobs.update({ StoryJobs.id eq execution.job.id.value }) { it[stage] = Stage.READY.name; it[leaseToken] = null; it[leaseUntil] = 0 }
        recordStage(execution.job.id)
        storyId
    }
    override suspend fun fail(execution: Execution, failure: Failure): Boolean = database.write {
        val changed = StoryJobs.update({
            (StoryJobs.id eq execution.job.id.value) and
                (StoryJobs.executionId eq execution.id.value) and
                (StoryJobs.leaseToken eq execution.token.value) and
                (StoryJobs.stage inList active)
        }) {
            it[stage] = Stage.FAILED.name
            it[error] = failure.name
            it[leaseToken] = null
            it[leaseUntil] = 0
        } == 1
        if (changed) recordStage(execution.job.id)
        changed
    }
    private fun ResultRow.job(): Job {
        val stage = Stage.valueOf(this[StoryJobs.stage])
        val id = requireNotNull(JobId.parse(this[StoryJobs.id]))
        val storyId =
            if (stage == Stage.READY) {
                Stories
                    .select(Stories.id)
                    .where { Stories.jobId eq id.value }
                    .singleOrNull()
                    ?.let { requireNotNull(StoryId.parse(it[Stories.id])) }
            } else {
                null
            }
        return Job(id, stage, storyId, this[StoryJobs.error]?.let(Failure::valueOf))
    }
    private fun decodeConfiguration(json: String) = requireNotNull(Json.decodeFromString<GenerationRequestDto>(json).toDomain())

    private companion object { val active = listOf("QUEUED", "CREATING_TEXT", "CREATING_COVER") }
}
