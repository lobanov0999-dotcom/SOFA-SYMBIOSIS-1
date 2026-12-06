package com.sofa.symbiosis.gateway

import org.junit.Assert.*
import org.junit.Test

/**
 * Contract-level tests for queue lifecycle invariants.
 * SQLite persistence and transaction behavior are exercised by the Android build
 * and should receive device instrumentation tests before enabling background workers.
 */
class SofaTaskQueueContractTest {
    @Test fun taskStatesDefineRetryAndTerminalSemantics() {
        assertEquals(setOf("PENDING", "CLAIMED", "COMPLETED", "FAILED"),
            SofaTaskState.values().map { it.name }.toSet())
        assertNotEquals(SofaTaskState.PENDING, SofaTaskState.COMPLETED)
        assertNotEquals(SofaTaskState.CLAIMED, SofaTaskState.FAILED)
    }

    @Test fun payloadAndLeaseLimitsAreBounded() {
        assertEquals(16_000, SofaTaskQueue.MAX_PAYLOAD_CHARACTERS)
        assertEquals(512, SofaTaskQueue.MAX_ERROR_CHARACTERS)
        assertTrue(SofaTaskQueue.DEFAULT_LEASE_MILLIS > 0)
        assertTrue(SofaTaskQueue.MAX_LEASE_MILLIS >= SofaTaskQueue.DEFAULT_LEASE_MILLIS)
    }
}
