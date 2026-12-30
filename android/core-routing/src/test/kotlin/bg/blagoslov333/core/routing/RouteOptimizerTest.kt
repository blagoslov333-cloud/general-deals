package bg.blagoslov333.core.routing

import bg.blagoslov333.core.model.OfferCard
import bg.blagoslov333.core.model.StoreBranch
import bg.blagoslov333.core.model.TransportConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteOptimizerTest {

    private fun sampleOffer(id: String, shopSlug: String, shopName: String, promo: Double, regular: Double): OfferCard =
        OfferCard(
            id = id,
            shopSlug = shopSlug,
            shopName = shopName,
            productName = "Тест $id",
            brandCanonical = "",
            categoryGroup = "Храни",
            categoryDetail = "Тест",
            promoPriceEur = promo,
            regularPriceEur = regular,
            marketBaselineEur = regular,
            discountPct = if (regular > 0) ((regular - promo) / regular * 100.0) else 0.0,
            savingsEur = regular - promo,
            packQty = null,
            packUnit = "",
            unitPriceEur = null,
            unitPriceLabel = "",
            familyId = id,
            variantCount = 1,
            validFrom = "2026-12-28",
            validUntil = "2027-01-03",
            brochureTitle = "Тест брошура",
            sourceRoute = "kzp_open_data",
            sources = listOf("kzp_open_data"),
            productUrl = "https://kolkostruva.bg",
            city = "Варна",
            varnaStoreCount = 1,
            loyaltyRequired = false,
        )

    private fun branch(id: Long, slug: String, name: String, lat: Double, lon: Double) =
        StoreBranch(id, slug, name, "$name Варна", "бул. Тест", "Варна", lat, lon, "osm")

    @Test
    fun haversineAndRoadFactorMatchVarnaLandmarks() {
        val d = RouteOptimizer.haversineKm(43.2047, 27.9105, 43.2410, 27.8480)
        assertTrue("Expected ~6.5 km between Center and Vladislavovo, got $d", d in 6.0..7.0)
        val road = RouteOptimizer.estRoadKm(43.2047, 27.9105, 43.2410, 27.8480)
        assertTrue("Expected road factor > straight line", road > d)
    }

    @Test
    fun exactTspFindsOptimalOrderFor4Stops() {
        val stops = listOf(
            RouteOptimizer.CoordStop("far", "Far", "Far", "", 43.245, 27.840, emptyList(), 1.0, 2.0, 1.0),
            RouteOptimizer.CoordStop("near_e", "NearE", "NearE", "", 43.206, 27.915, emptyList(), 1.0, 2.0, 1.0),
            RouteOptimizer.CoordStop("mid_e", "MidE", "MidE", "", 43.215, 27.935, emptyList(), 1.0, 2.0, 1.0),
            RouteOptimizer.CoordStop("near_w", "NearW", "NearW", "", 43.212, 27.895, emptyList(), 1.0, 2.0, 1.0),
        )
        val (ordered, dist) = RouteOptimizer.solveTspOrder(43.2047, 27.9105, stops, returnToStart = true)
        assertEquals(4, ordered.size)
        assertTrue("Distance must be positive", dist > 5.0)
        // Visiting near_e -> mid_e -> near_w -> far or exact reverse must beat criss-crossing
        val naiveDist =
            RouteOptimizer.estRoadKm(43.2047, 27.9105, 43.245, 27.840) +
                RouteOptimizer.estRoadKm(43.245, 27.840, 43.215, 27.935) +
                RouteOptimizer.estRoadKm(43.215, 27.935, 43.212, 27.895) +
                RouteOptimizer.estRoadKm(43.212, 27.895, 43.206, 27.915) +
                RouteOptimizer.estRoadKm(43.206, 27.915, 43.2047, 27.9105)
        assertTrue("TSP ($dist) should be <= naive ($naiveDist)", dist <= naiveDist + 1e-6)
    }

    @Test
    fun twoOptHandles10StopsWithoutLoss() {
        val stops = (0 until 10).map { i ->
            val lat = 43.20 + (i % 5) * 0.012
            val lon = 27.86 + (i / 5) * 0.05
            RouteOptimizer.CoordStop("s$i", "S$i", "S$i", "", lat, lon, emptyList(), 1.0, 2.0, 1.0)
        }
        val (ordered, dist) = RouteOptimizer.solveTspOrder(43.2047, 27.9105, stops, returnToStart = true)
        assertEquals(10, ordered.size)
        assertTrue("10-stop route should be sensible: $dist", dist in 10.0..45.0)
    }

    @Test
    fun customFuelProfilesCalculateExpectedCosts() {
        val lpg = RouteOptimizer.computeTransportCost(10.0, 2, TransportConfig(fuelType = "lpg"))
        assertEquals(0.0722, lpg.eurPerKm, 0.0005)
        assertEquals(0.72, lpg.tripCostEur, 0.01)

        val custom = RouteOptimizer.computeTransportCost(
            10.0,
            2,
            TransportConfig(fuelType = "a95", consumptionPer100 = 10.0, fuelPriceEur = 0.80, parkingEur = 2.0),
        )
        assertEquals(0.08, custom.eurPerKm, 0.0001)
        assertEquals(2.80, custom.tripCostEur, 0.01)

        val ev = RouteOptimizer.computeTransportCost(20.0, 3, TransportConfig(fuelType = "ev_home"))
        assertEquals(0.0224, ev.eurPerKm, 0.0005)
        assertEquals(0.45, ev.tripCostEur, 0.01)

        val transit = RouteOptimizer.computeTransportCost(15.0, 2, TransportConfig(fuelType = "transit"))
        assertEquals(1.00, transit.tripCostEur, 0.01)

        val walk = RouteOptimizer.computeTransportCost(3.0, 1, TransportConfig(fuelType = "walking"))
        assertEquals(0.0, walk.tripCostEur, 0.0)
    }

    @Test
    fun marginalPrunerFlagsUnprofitableDetour() {
        val stores = mapOf(
            "lidl" to listOf(branch(1, "lidl", "Lidl", 43.2060, 27.9120)),
            "farshop" to listOf(branch(2, "farshop", "FarShop", 43.2600, 27.8000)),
        )
        val basket = listOf(
            sampleOffer("o1", "lidl", "Lidl", 10.0, 25.0),     // 15.0 € savings nearby
            sampleOffer("o2", "farshop", "FarShop", 9.5, 10.0), // 0.50 € savings very far away
        )
        val res = RouteOptimizer.optimizeBasketRoute(
            43.2047,
            27.9105,
            basket,
            stores,
            TransportConfig(fuelType = "diesel", consumptionPer100 = 8.0, fuelPriceEur = 1.70),
        )
        val farStop = res.stops.first { it.shopSlug == "farshop" }
        assertFalse("Far 0.50 € stop must not be worth detour", farStop.worthIt)
        assertNotNull("Pruned route hint should be suggested", res.recommendedPrunedRoute)
        assertTrue("Pruning should improve net savings", res.recommendedPrunedRoute!!.netGainVsFullEur > 0.0)
    }

    @Test
    fun googleMapsUrlFormatsOneAndThreeStopsCorrectly() {
        val s1 = listOf(sampleOffer("1", "lidl", "Lidl", 2.0, 4.0))
        val stores = mapOf(
            "lidl" to listOf(branch(1, "lidl", "Lidl", 43.21, 27.91)),
            "kaufland" to listOf(branch(2, "kaufland", "Kaufland", 43.22, 27.90)),
            "billa" to listOf(branch(3, "billa", "Billa", 43.20, 27.92)),
        )
        val one = RouteOptimizer.optimizeBasketRoute(43.2047, 27.9105, s1, stores)
        assertTrue(one.googleMapsUrl.startsWith("https://www.google.com/maps/dir/?api=1"))
        assertFalse("Single stop should not include waypoints", one.googleMapsUrl.contains("waypoints="))

        val three = RouteOptimizer.optimizeBasketRoute(
            43.2047,
            27.9105,
            listOf(
                sampleOffer("1", "lidl", "Lidl", 2.0, 4.0),
                sampleOffer("2", "kaufland", "Kaufland", 3.0, 6.0),
                sampleOffer("3", "billa", "Billa", 4.0, 9.0),
            ),
            stores,
            TransportConfig(fuelType = "cycling"),
        )
        assertTrue("3 stops must encode waypoints", three.googleMapsUrl.contains("waypoints="))
        assertTrue("Travelmode must be bicycling", three.googleMapsUrl.contains("travelmode=bicycling"))
    }
}
