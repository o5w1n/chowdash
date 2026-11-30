package com.chowdash.core.designsystem

import com.chowdash.core.designsystem.components.activeStepIndexForMode
import com.chowdash.core.designsystem.components.stepperLabelsForMode
import com.chowdash.core.model.FulfillmentMode
import com.chowdash.core.model.OrderStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class OrderStatusStepperTest {

    @Test
    fun `stepperLabelsForMode returns 5 delivery labels`() {
        assertEquals(
            listOf("Placed", "Accepted", "Preparing", "On the way", "Delivered"),
            stepperLabelsForMode(FulfillmentMode.DELIVERY),
        )
    }

    @Test
    fun `stepperLabelsForMode returns 5 pickup labels`() {
        assertEquals(
            listOf("Placed", "Accepted", "Preparing", "Ready", "Picked up"),
            stepperLabelsForMode(FulfillmentMode.PICKUP),
        )
    }

    @Test
    fun `activeStepIndexForMode delegates delivery mode to OrderStatus stepper index`() {
        OrderStatus.entries.forEach { status ->
            assertEquals(
                status.toCustomerStepperIndex(),
                activeStepIndexForMode(status, FulfillmentMode.DELIVERY),
            )
        }
    }

    @Test
    fun `activeStepIndexForMode maps pickup ready and completed states accurately`() {
        assertEquals(-1, activeStepIndexForMode(OrderStatus.PENDING_PAYMENT, FulfillmentMode.PICKUP))
        assertEquals(-1, activeStepIndexForMode(OrderStatus.PAYMENT_FAILED, FulfillmentMode.PICKUP))
        assertEquals(0, activeStepIndexForMode(OrderStatus.PLACED, FulfillmentMode.PICKUP))
        assertEquals(1, activeStepIndexForMode(OrderStatus.ACCEPTED, FulfillmentMode.PICKUP))
        assertEquals(2, activeStepIndexForMode(OrderStatus.PREPARING, FulfillmentMode.PICKUP))
        assertEquals(3, activeStepIndexForMode(OrderStatus.READY_FOR_PICKUP, FulfillmentMode.PICKUP))
        assertEquals(4, activeStepIndexForMode(OrderStatus.PICKED_UP, FulfillmentMode.PICKUP))
        assertEquals(4, activeStepIndexForMode(OrderStatus.DELIVERED, FulfillmentMode.PICKUP))
        assertEquals(-1, activeStepIndexForMode(OrderStatus.CANCELLED, FulfillmentMode.PICKUP))
    }
}
