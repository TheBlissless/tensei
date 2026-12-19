package com.blissless.tensei.player.stream

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull

/** Time after which waiting for the answer of an extension is given up. */
const val EXTENSION_CALL_TIMEOUT_MS = 45_000L

// A call into an extension blocks inside the extension until the network timeouts of the
// extension end it. The call therefore runs on its own, so that the caller can stop waiting:
// when the caller gives up, the answer of a call that ends later is dropped.
private val extensionCalls = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/**
 * Runs [call] and returns its result, or null when it takes longer than [timeoutMs].
 * An exception of the call is thrown to the caller as before.
 */
suspend fun <T> extensionCall(
    timeoutMs: Long = EXTENSION_CALL_TIMEOUT_MS,
    call: suspend () -> T,
): T? {
    val pending = extensionCalls.async { call() }
    return try {
        withTimeoutOrNull(timeoutMs) { pending.await() }
    } finally {
        if (!pending.isCompleted) pending.cancel()
    }
}
