package com.ahmed.freellmapi

/**
 * Shared, process-wide view of the Node server lifecycle. The service writes,
 * the activity polls. Deliberately tiny — no IPC needed, same process.
 */
object ServerState {
    enum class Phase { STOPPED, STARTING, READY, FAILED }

    @Volatile
    var phase: Phase = Phase.STOPPED

    @Volatile
    var detail: String = ""

    @Volatile
    var stopRequested: Boolean = false
}
