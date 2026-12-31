package com.camarodiag.gen5.ui

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DiagnosticShutdownTest {
    @Test fun disconnectWaitsForCleanupAndCountsDuplicateJobsOnce() = runBlocking {
        val releaseCleanup = CompletableDeferred<Unit>()
        val disconnected = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                withContext(NonCancellable) { releaseCleanup.await() }
            }
        }
        try {
            cancelDiagnosticJobsBeforeDisconnect(listOf(job, job)) {
                calls.incrementAndGet()
                disconnected.complete(Unit)
            }
            assertFalse(disconnected.isCompleted)
        } finally {
            releaseCleanup.complete(Unit)
        }
        withTimeout(5_000) { disconnected.await() }
        job.join()
        assertEquals(1, calls.get())
    }

    @Test fun emptyReservationsDisconnectImmediately() {
        val calls = AtomicInteger()
        cancelDiagnosticJobsBeforeDisconnect(emptyList()) { calls.incrementAndGet() }
        assertEquals(1, calls.get())
    }
}
