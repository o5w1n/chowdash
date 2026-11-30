package com.chowdash.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CartCalculatorTest {

    @Test
    fun `validateOptionGroups rejects missing required group and exceeding maxSelect`() {
        val proteinGroup = ItemOptionGroup(
            id = 10L,
            menuItemId = 1L,
            name = "Protein",
            isRequired = true,
            minSelect = 0,
            maxSelect = 1,
        )
        val toppingsGroup = ItemOptionGroup(
            id = 11L,
            menuItemId = 1L,
            name = "Toppings",
            isRequired = false,
            minSelect = 0,
            maxSelect = 2,
        )
        val sidesGroup = ItemOptionGroup(
            id = 12L,
            menuItemId = 1L,
            name = "Sides",
            isRequired = false,
            minSelect = 2,
            maxSelect = 3,
        )

        // Missing required group (proteinGroup) and below minSelect (sidesGroup)
        val missingRequired = validateOptionGroups(
            groups = listOf(proteinGroup, toppingsGroup, sidesGroup),
            selectedOptionIdsByGroup = mapOf(
                11L to setOf(101L),
                12L to setOf(201L),
            ),
        )
        assertFalse(missingRequired.isValid)
        assertEquals(setOf(10L, 12L), missingRequired.invalidGroupIds)
        assertNotNull(missingRequired.message)

        // Exceeding maxSelect on toppingsGroup
        val exceededMax = validateOptionGroups(
            groups = listOf(proteinGroup, toppingsGroup),
            selectedOptionIdsByGroup = mapOf(
                10L to setOf(1L),
                11L to setOf(101L, 102L, 103L),
            ),
        )
        assertFalse(exceededMax.isValid)
        assertEquals(setOf(11L), exceededMax.invalidGroupIds)
        assertNotNull(exceededMax.message)

        // Valid selections
        val valid = validateOptionGroups(
            groups = listOf(proteinGroup, toppingsGroup, sidesGroup),
            selectedOptionIdsByGroup = mapOf(
                10L to setOf(1L),
                11L to setOf(101L, 102L),
                12L to setOf(201L, 202L),
            ),
        )
        assertTrue(valid.isValid)
        assertTrue(valid.invalidGroupIds.isEmpty())
        assertNull(valid.message)
    }

    @Test
    fun `CartLineItem computes unitPricePesewas, lineTotalPesewas, and stable lineKey`() {
        val options = listOf(
            SelectedOptionSnapshot(
                optionId = 20L,
                optionGroupName = "Protein",
                optionName = "Grilled Chicken",
                priceDeltaPesewas = 1500,
            ),
            SelectedOptionSnapshot(
                optionId = 21L,
                optionGroupName = "Extra",
                optionName = "Plantain",
                priceDeltaPesewas = 500,
            ),
        )
        val keyA = CartLineItem.buildLineKey(
            menuItemId = 5L,
            optionIds = listOf(21L, 20L),
            specialInstructions = "  no pepper  ",
        )
        val keyB = CartLineItem.buildLineKey(
            menuItemId = 5L,
            optionIds = listOf(20L, 21L),
            specialInstructions = "no pepper",
        )
        assertEquals(keyA, keyB)

        val lineItem = CartLineItem(
            lineKey = keyA,
            menuItemId = 5L,
            vendorId = 1L,
            vendorName = "Aunty Bee Kitchen",
            itemName = "Jollof Rice",
            basePricePesewas = 2500,
            quantity = 3,
            options = options,
            specialInstructions = "no pepper",
        )
        assertEquals(4500, lineItem.unitPricePesewas)
        assertEquals(13500, lineItem.lineTotalPesewas)
    }

    @Test
    fun `addOrUpdateCartItem enforces single-vendor guard, merges matching lineKey, and rejects non-positive quantity`() {
        val itemV1 = CartLineItem(
            lineKey = CartLineItem.buildLineKey(1L, listOf(10L), null),
            menuItemId = 1L,
            vendorId = 100L,
            vendorName = "Vendor One",
            itemName = "Waakye",
            basePricePesewas = 3000,
            quantity = 1,
        )
        val firstAdd = addOrUpdateCartItem(CartState(), itemV1)
        assertTrue(firstAdd is CartConflictResult.Updated)
        val cart1 = (firstAdd as CartConflictResult.Updated).cart
        assertEquals(100L, cart1.vendorId)
        assertEquals("Vendor One", cart1.vendorName)
        assertEquals(1, cart1.totalItemCount)
        assertEquals(3000, cart1.subtotalPesewas)

        // Non-positive quantity rejected cleanly
        val zeroAdd = addOrUpdateCartItem(cart1, itemV1.copy(quantity = 0))
        assertTrue(zeroAdd is CartConflictResult.Updated)
        assertEquals(cart1, (zeroAdd as CartConflictResult.Updated).cart)

        // Matching lineKey merges quantities
        val mergeResult = addOrUpdateCartItem(cart1, itemV1.copy(quantity = 2))
        assertTrue(mergeResult is CartConflictResult.Updated)
        val mergedCart = (mergeResult as CartConflictResult.Updated).cart
        assertEquals(1, mergedCart.items.size)
        assertEquals(3, mergedCart.totalItemCount)
        assertEquals(9000, mergedCart.subtotalPesewas)

        // Vendor 2 conflict without forceReplaceVendor leaves CartState unchanged
        val itemV2 = CartLineItem(
            lineKey = CartLineItem.buildLineKey(9L, emptyList(), null),
            menuItemId = 9L,
            vendorId = 200L,
            vendorName = "Vendor Two",
            itemName = "Banku & Tilapia",
            basePricePesewas = 4500,
            quantity = 1,
        )
        val conflict = addOrUpdateCartItem(mergedCart, itemV2, forceReplaceVendor = false)
        assertEquals(CartConflictResult.VendorConflict(100L, "Vendor One"), conflict)

        // forceReplaceVendor = true replaces cart with Vendor 2 item
        val replaced = addOrUpdateCartItem(mergedCart, itemV2, forceReplaceVendor = true)
        assertTrue(replaced is CartConflictResult.Updated)
        val replacedCart = (replaced as CartConflictResult.Updated).cart
        assertEquals(200L, replacedCart.vendorId)
        assertEquals("Vendor Two", replacedCart.vendorName)
        assertEquals(listOf(itemV2), replacedCart.items)
    }

    @Test
    fun `updateCartItemQuantity removes item and clears vendor when cart becomes empty`() {
        val item = CartLineItem(
            lineKey = "1||",
            menuItemId = 1L,
            vendorId = 100L,
            vendorName = "Vendor One",
            itemName = "Waakye",
            basePricePesewas = 3000,
            quantity = 2,
        )
        val initial = CartState(vendorId = 100L, vendorName = "Vendor One", items = listOf(item))

        val decremented = updateCartItemQuantity(initial, "1||", 1)
        assertEquals(1, decremented.totalItemCount)
        assertEquals(100L, decremented.vendorId)

        val cleared = updateCartItemQuantity(decremented, "1||", 0)
        assertTrue(cleared.items.isEmpty())
        assertNull(cleared.vendorId)
        assertNull(cleared.vendorName)
        assertEquals(0, cleared.totalItemCount)
        assertEquals(0, cleared.subtotalPesewas)
    }

    @Test
    fun `calculateCartSummary enforces exact COD boundary and pickup to delivery switch`() {
        val item = CartLineItem(
            lineKey = "1||",
            menuItemId = 1L,
            vendorId = 1L,
            vendorName = "Campus Grill",
            itemName = "Rice Bowl",
            basePricePesewas = 9800,
            quantity = 1,
        )
        val cartAt10000 = CartState(vendorId = 1L, vendorName = "Campus Grill", items = listOf(item))

        // Pickup: deliveryFeePesewas argument is 500, but pickup applies 0 -> total = 10000 (COD eligible)
        val pickupSummary = calculateCartSummary(
            cart = cartAt10000,
            deliveryFeePesewas = 500,
            serviceFeePesewas = 200,
            minOrderPesewas = 1500,
            maxCodOrderPesewas = 10000,
            fulfillmentMode = FulfillmentMode.PICKUP,
        )
        assertEquals(9800, pickupSummary.subtotalPesewas)
        assertEquals(0, pickupSummary.deliveryFeePesewas)
        assertEquals(200, pickupSummary.serviceFeePesewas)
        assertEquals(10000, pickupSummary.totalPesewas)
        assertTrue(pickupSummary.isCodEligible)
        assertTrue(pickupSummary.meetsMinOrder)
        assertEquals(0, pickupSummary.minOrderGapPesewas)

        // Switch to Delivery: delivery fee 500 pushes total to 10500 -> COD disabled
        val deliverySummary = calculateCartSummary(
            cart = cartAt10000,
            deliveryFeePesewas = 500,
            serviceFeePesewas = 200,
            minOrderPesewas = 1500,
            maxCodOrderPesewas = 10000,
            fulfillmentMode = FulfillmentMode.DELIVERY,
        )
        assertEquals(500, deliverySummary.deliveryFeePesewas)
        assertEquals(10500, deliverySummary.totalPesewas)
        assertFalse(deliverySummary.isCodEligible)

        // Exact 10001 boundary check
        val cartAt10001 = CartState(
            vendorId = 1L,
            vendorName = "Campus Grill",
            items = listOf(item.copy(basePricePesewas = 9801)),
        )
        val overByOne = calculateCartSummary(
            cart = cartAt10001,
            deliveryFeePesewas = 500,
            serviceFeePesewas = 200,
            minOrderPesewas = 1500,
            maxCodOrderPesewas = 10000,
            fulfillmentMode = FulfillmentMode.PICKUP,
        )
        assertEquals(10001, overByOne.totalPesewas)
        assertFalse(overByOne.isCodEligible)
    }

    @Test
    fun `calculateCartSummary reports minOrderGapPesewas when below minimum order`() {
        val item = CartLineItem(
            lineKey = "1||",
            menuItemId = 1L,
            vendorId = 1L,
            vendorName = "Campus Grill",
            itemName = "Snack Box",
            basePricePesewas = 1500,
            quantity = 1,
        )
        val cart = CartState(vendorId = 1L, vendorName = "Campus Grill", items = listOf(item))

        val summary = calculateCartSummary(
            cart = cart,
            deliveryFeePesewas = 500,
            serviceFeePesewas = 200,
            minOrderPesewas = 2000,
            maxCodOrderPesewas = 10000,
            fulfillmentMode = FulfillmentMode.DELIVERY,
        )
        assertFalse(summary.meetsMinOrder)
        assertEquals(500, summary.minOrderGapPesewas)
    }
}
