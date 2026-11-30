package com.chowdash.customer.feature.tracking

import com.chowdash.core.model.FulfillmentMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.maplibre.geojson.LineString

class CampusTrackingMapRouteTest {

    private val vendor = MapPoint(lat = 5.6919, lng = -0.2070)
    private val rider = MapPoint(lat = 5.6925, lng = -0.2065)
    private val destination = MapPoint(lat = 5.6932, lng = -0.2058)

    @Test
    fun deliveryOrderConnectsVendorRiderDestinationInOrder() {
        val points = buildRoutePoints(
            vendorCoordinate = vendor,
            riderCoordinate = rider,
            destinationCoordinate = destination,
            fulfillmentMode = FulfillmentMode.DELIVERY,
        )

        assertEquals(listOf(vendor, rider, destination), points)

        val featureCollection = buildRouteFeatureCollection(points)
        val features = featureCollection.features().orEmpty()
        assertEquals(1, features.size)
        val lineString = features.first().geometry() as LineString
        assertEquals(3, lineString.coordinates().size)
        assertEquals(vendor.lng, lineString.coordinates()[0].longitude(), 0.00001)
        assertEquals(vendor.lat, lineString.coordinates()[0].latitude(), 0.00001)
        assertEquals(rider.lng, lineString.coordinates()[1].longitude(), 0.00001)
        assertEquals(rider.lat, lineString.coordinates()[1].latitude(), 0.00001)
        assertEquals(destination.lng, lineString.coordinates()[2].longitude(), 0.00001)
        assertEquals(destination.lat, lineString.coordinates()[2].latitude(), 0.00001)
    }

    @Test
    fun pickupModeOmitsDestinationCoordinate() {
        val points = buildRoutePoints(
            vendorCoordinate = vendor,
            riderCoordinate = rider,
            destinationCoordinate = destination,
            fulfillmentMode = FulfillmentMode.PICKUP,
        )

        assertEquals(listOf(vendor, rider), points)

        val features = buildRouteFeatureCollection(points).features().orEmpty()
        assertEquals(1, features.size)
        val lineString = features.first().geometry() as LineString
        assertEquals(2, lineString.coordinates().size)
    }

    @Test
    fun fewerThanTwoPointsReturnsEmptyFeatureCollection() {
        val singlePoint = buildRoutePoints(
            vendorCoordinate = vendor,
            riderCoordinate = null,
            destinationCoordinate = destination,
            fulfillmentMode = FulfillmentMode.PICKUP,
        )
        assertEquals(listOf(vendor), singlePoint)
        assertTrue(buildRouteFeatureCollection(singlePoint).features().orEmpty().isEmpty())

        val emptyPoints = buildRoutePoints(
            vendorCoordinate = null,
            riderCoordinate = null,
            destinationCoordinate = null,
            fulfillmentMode = FulfillmentMode.DELIVERY,
        )
        assertTrue(emptyPoints.isEmpty())
        assertTrue(buildRouteFeatureCollection(emptyPoints).features().orEmpty().isEmpty())
    }
}
