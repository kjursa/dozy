package com.dozy.mobile.core.data.sync

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ForegroundSyncTest {
    private val key = SyncKey(SyncKind.PLACE, "garden")

    @Test
    fun `restart respects the stored retry time and offline does not spend the server budget`() =
        runTest {
            val dao = RetryDao()
            val requests = SyncRequests(dao) { testScheduler.currentTime }
            var calls = 0
            val coordinator =
                ForegroundSync(
                    requests,
                    listOf(
                        SyncSource(key.kind, { listOf(key.id) }) { _, row ->
                            requests.process(key, row) {
                                calls++
                                when (calls) {
                                    1 -> SyncAttempt.SERVER_FAILURE
                                    2 -> SyncAttempt.OFFLINE
                                    else -> SyncAttempt.DONE
                                }
                            }
                        },
                    ),
                )
            val initial = backgroundScope.launch { coordinator.run() }
            runCurrent()
            assertEquals(1, calls)
            assertEquals(1, requests.state(key).serverFailures)

            initial.cancel()
            advanceTimeBy(4_000)
            backgroundScope.launch { coordinator.run() }
            runCurrent()
            assertEquals(1, calls)
            advanceTimeBy(6_000)
            runCurrent()
            assertEquals(2, calls)
            assertEquals(1, requests.state(key).serverFailures)
            assertEquals(40_000L, requests.state(key).nextAttemptAt)
            advanceTimeBy(30_000)
            runCurrent()
            assertEquals(3, calls)
            assertTrue(requests.state(key).blocked)
        }

    @Test
    fun `new edit resets the retry state and an old attempt cannot overwrite it`() =
        runTest {
            val requests = SyncRequests(RetryDao()) { 0 }
            val old = requests.prepare(key)
            assertFalse(requests.record(old, SyncAttempt.REJECTED))
            assertTrue(requests.state(key).blocked)

            val latest = requests.prepare(key)
            assertFalse(requests.record(old, SyncAttempt.SERVER_FAILURE))
            assertEquals(latest, requests.state(key))
            assertFalse(latest.blocked)
        }

    private class RetryDao : SyncRetryDao {
        private var row: SyncRetry? = null

        override suspend fun insert(row: SyncRetry) {
            if (this.row == null) this.row = row
        }

        override suspend fun find(
            kind: String,
            id: String,
        ): SyncRetry? = row?.takeIf { it.kind == kind && it.entryId == id }

        override suspend fun reset(
            kind: String,
            id: String,
        ) {
            row = find(kind, id)?.let { SyncRetry(kind, id, it.revision + 1) }
        }

        override suspend fun record(
            kind: String,
            id: String,
            revision: Long,
            failures: Int,
            next: Long,
            blocked: Boolean,
        ): Int {
            val matching = find(kind, id)?.takeIf { it.revision == revision } ?: return 0
            row = matching.copy(serverFailures = failures, nextAttemptAt = next, blocked = blocked)
            return 1
        }
    }
}
