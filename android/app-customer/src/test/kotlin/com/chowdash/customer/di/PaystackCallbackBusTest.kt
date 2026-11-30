package com.chowdash.customer.di

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PaystackCallbackBusTest {

    @Test
    fun `cold-start emit before collector subscribes is replayed and cleared by consume`() = runTest {
        val bus = PaystackCallbackBus()

        // Cold-start: emitted before any collector subscribes
        bus.emit("   ")
        bus.emit("  ref_cold_start_123  ")

        val received = bus.references.first()
        assertEquals("ref_cold_start_123", received)

        bus.consume()

        // After consume(), a new collector does not receive the consumed reference
        var replayedAfterConsume: String? = null
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            replayedAfterConsume = bus.references.first()
        }
        assertNull(replayedAfterConsume)
        job.cancel()
    }
}
