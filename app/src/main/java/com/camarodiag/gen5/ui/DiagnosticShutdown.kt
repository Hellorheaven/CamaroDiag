package com.camarodiag.gen5.ui

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Job

/** Release the shared transport only after cancelled diagnostics finish cleanup. */
internal fun cancelDiagnosticJobsBeforeDisconnect(jobs: Collection<Job>, disconnect: () -> Unit) {
    val distinctJobs = jobs.distinct()
    if (distinctJobs.isEmpty()) {
        disconnect()
        return
    }
    val remaining = AtomicInteger(distinctJobs.size)
    distinctJobs.forEach { job ->
        job.invokeOnCompletion {
            if (remaining.decrementAndGet() == 0) disconnect()
        }
    }
    distinctJobs.forEach(Job::cancel)
}
