package com.dozy.mobile.core.data.sync

import com.kjursa.foundation.coroutines.runCatchingSuspend
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.time.Clock

private val serverDelays = listOf(10_000L, 30_000L, 60_000L, 300_000L)
private const val MAX_SERVER_FAILURES = 5
private const val NETWORK_RETRY_MS = 30_000L
private const val POLL_MS = 10_000L

class SyncRequests(
    private val dao: SyncRetryDao,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val slots = Semaphore(3)
    internal val requests = MutableSharedFlow<SyncKey>()

    internal suspend fun hasRecord(key: SyncKey): Boolean = dao.find(key.kind.name, key.id) != null

    internal suspend fun state(key: SyncKey): SyncRetry =
        dao.find(key.kind.name, key.id) ?: run {
            dao.insert(SyncRetry(key.kind.name, key.id))
            requireNotNull(dao.find(key.kind.name, key.id))
        }

    internal suspend fun <T> withNetworkSlot(block: suspend () -> T): T = slots.withPermit { block() }

    suspend fun prepare(key: SyncKey): SyncRetry {
        state(key)
        dao.reset(key.kind.name, key.id)
        return state(key)
    }

    suspend fun appendTask(key: SyncKey) {
        requests.emit(key)
    }

    internal fun waitMillis(row: SyncRetry): Long = (row.nextAttemptAt - now()).coerceAtLeast(0)

    internal suspend fun record(
        row: SyncRetry,
        result: SyncAttempt,
    ): Boolean {
        val failures =
            when (result) {
                SyncAttempt.SERVER_FAILURE -> row.serverFailures + 1
                SyncAttempt.POLL, SyncAttempt.DONE -> 0
                else -> row.serverFailures
            }
        val blocked = result in setOf(SyncAttempt.DONE, SyncAttempt.REJECTED) || failures >= MAX_SERVER_FAILURES
        val wait =
            when (result) {
                SyncAttempt.DONE, SyncAttempt.REJECTED -> 0L
                SyncAttempt.POLL -> POLL_MS
                SyncAttempt.OFFLINE -> NETWORK_RETRY_MS
                SyncAttempt.SERVER_FAILURE -> serverDelays[(failures - 1).coerceAtMost(serverDelays.lastIndex)]
            }
        val updated = dao.record(row.kind, row.entryId, row.revision, failures, now() + wait, blocked)
        return updated == 1 && !blocked && result != SyncAttempt.DONE
    }

    internal suspend fun process(
        key: SyncKey,
        expected: SyncRetry,
        attempt: suspend () -> SyncAttempt,
    ): Boolean {
        val current = state(key)
        if (current != expected || waitMillis(current) > 0) return !current.blocked
        if (current.blocked) return false
        return record(current, runCatchingSuspend { attempt() }.getOrDefault(SyncAttempt.OFFLINE))
    }

    suspend fun afterAttempt(
        key: SyncKey,
        row: SyncRetry,
        result: SyncAttempt,
    ) {
        if (record(row, result)) appendTask(key)
    }
}

internal suspend fun <T> SyncRequests?.network(block: suspend () -> T): T = if (this == null) block() else withNetworkSlot(block)

internal class SyncSource(
    val kind: SyncKind,
    val pending: suspend () -> List<String>,
    val attempt: suspend (String, SyncRetry) -> Boolean,
)

internal class ForegroundSync(
    private val requests: SyncRequests,
    sources: List<SyncSource>,
) {
    private val sources = sources.associateBy { it.kind }

    // Cancellation of the foreground scope stops all delays and requests.
    suspend fun run(): Unit =
        coroutineScope {
            val signals = Channel<Signal>(Channel.UNLIMITED)
            val jobs = mutableMapOf<SyncKey, Job>()
            launch(start = CoroutineStart.UNDISPATCHED) {
                requests.requests.collect { signals.send(Signal(it, restart = true)) }
            }
            launch {
                sources.values.forEach { source ->
                    runCatchingSuspend { source.pending() }.getOrDefault(emptyList()).forEach { id ->
                        signals.send(Signal(SyncKey(source.kind, id), restart = false))
                    }
                }
            }
            for ((key, restart) in signals) {
                val source = sources[key.kind] ?: continue
                val current = jobs[key]
                if (current?.isActive == true && !restart) continue
                current?.cancelAndJoin()
                jobs.entries.removeAll { it.value.isCompleted }
                jobs[key] = launch { runEntry(key, source) }
            }
        }

    private suspend fun runEntry(
        key: SyncKey,
        source: SyncSource,
    ) {
        runCatchingSuspend {
            while (true) {
                val row = requests.state(key)
                if (row.blocked) break
                delay(requests.waitMillis(row))
                if (!source.attempt(key.id, row)) break
            }
        }
    }

    private data class Signal(
        val key: SyncKey,
        val restart: Boolean,
    )
}
