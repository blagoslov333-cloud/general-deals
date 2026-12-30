package bg.blagoslov333.core.routing

import bg.blagoslov333.core.model.DEFAULT_FUEL_PROFILES
import bg.blagoslov333.core.model.EUR_TO_BGN
import bg.blagoslov333.core.model.FuelProfile
import bg.blagoslov333.core.model.OfferCard
import bg.blagoslov333.core.model.PrunedRouteHint
import bg.blagoslov333.core.model.RouteResult
import bg.blagoslov333.core.model.StopPlan
import bg.blagoslov333.core.model.StoreBranch
import bg.blagoslov333.core.model.TradeoffOption
import bg.blagoslov333.core.model.TransportConfig
import bg.blagoslov333.core.model.TransportCostSummary
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin 1:1 port of src/blagoslov333/router.py.
 * Handles nearest-branch selection, exact TSP (<=8 stops) / 2-opt (>8 stops),
 * customizable fuel & transport cost modeling, marginal-stop profitability pruning,
 * Pareto trade-offs, and $0 Google Maps multi-stop deep-links.
 */
object RouteOptimizer {
    const val ROAD_FACTOR = 1.28
    const val URBAN_DRIVE_KMH = 28.0
    const val MAX_MAPS_WAYPOINTS = 9

    private fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0
    private fun round4(value: Double): Double = (value * 10000.0).roundToLong() / 10000.0
    private fun round1(value: Double): Double = (value * 10.0).roundToLong() / 10.0

    fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0088
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dp = Math.toRadians(lat2 - lat1)
        val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2.0).pow(2) + cos(p1) * cos(p2) * sin(dl / 2.0).pow(2)
        return 2.0 * r * asin(sqrt(min(1.0, a)))
    }

    fun estRoadKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        return round2(haversineKm(lat1, lon1, lat2, lon2) * ROAD_FACTOR)
    }

    fun pickNearestStore(
        userLat: Double,
        userLon: Double,
        chainStores: List<StoreBranch>,
    ): StoreBranch? {
        return chainStores.minByOrNull { haversineKm(userLat, userLon, it.lat, it.lon) }
    }

    data class CoordStop(
        val shopSlug: String,
        val shopName: String,
        val storeName: String,
        val address: String,
        val lat: Double,
        val lon: Double,
        val items: List<OfferCard>,
        val promoTotalEur: Double,
        val regularTotalEur: Double,
        val savingsEur: Double,
    )

    fun solveTspOrder(
        startLat: Double,
        startLon: Double,
        stops: List<CoordStop>,
        returnToStart: Boolean = true,
    ): Pair<List<CoordStop>, Double> {
        if (stops.isEmpty()) return emptyList<CoordStop>() to 0.0
        if (stops.size == 1) {
            val leg = estRoadKm(startLat, startLon, stops[0].lat, stops[0].lon)
            val total = round2(leg * if (returnToStart) 2.0 else 1.0)
            return stops to total
        }

        val n = stops.size
        val lats = DoubleArray(n + 1)
        val lons = DoubleArray(n + 1)
        lats[0] = startLat
        lons[0] = startLon
        for (i in 0 until n) {
            lats[i + 1] = stops[i].lat
            lons[i + 1] = stops[i].lon
        }

        val dist = Array(n + 1) { i ->
            DoubleArray(n + 1) { j ->
                estRoadKm(lats[i], lons[i], lats[j], lons[j])
            }
        }

        fun routeLen(order: IntArray): Double {
            var d = dist[0][order[0]]
            for (k in 0 until order.size - 1) {
                d += dist[order[k]][order[k + 1]]
            }
            if (returnToStart) {
                d += dist[order[order.size - 1]][0]
            }
            return d
        }

        if (n <= 8) {
            val current = IntArray(n) { it + 1 }
            var bestOrder = current.copyOf()
            var bestDist = routeLen(current)

            fun permute(idx: Int) {
                if (idx == n) {
                    val d = routeLen(current)
                    if (d < bestDist) {
                        bestDist = d
                        bestOrder = current.copyOf()
                    }
                    return
                }
                for (i in idx until n) {
                    val tmp = current[idx]
                    current[idx] = current[i]
                    current[i] = tmp
                    permute(idx + 1)
                    current[i] = current[idx]
                    current[idx] = tmp
                }
            }

            permute(0)
            return bestOrder.map { stops[it - 1] } to round2(bestDist)
        }

        // Nearest-neighbor + 2-opt for >8 stops
        val unvisited = (1..n).toMutableSet()
        val orderList = ArrayList<Int>(n)
        var cur = 0
        while (unvisited.isNotEmpty()) {
            val nxt = unvisited.minByOrNull { dist[cur][it] }!!
            orderList.add(nxt)
            unvisited.remove(nxt)
            cur = nxt
        }
        val order = orderList.toIntArray()

        var improved = true
        while (improved) {
            improved = false
            var bestD = routeLen(order)
            outer@ for (i in 0 until n - 1) {
                for (j in i + 1 until n) {
                    reverseSlice(order, i, j)
                    val cd = routeLen(order)
                    if (cd + 1e-6 < bestD) {
                        bestD = cd
                        improved = true
                        break@outer
                    } else {
                        reverseSlice(order, i, j)
                    }
                }
            }
        }
        return order.map { stops[it - 1] } to round2(routeLen(order))
    }

    private fun reverseSlice(arr: IntArray, from: Int, to: Int) {
        var l = from
        var r = to
        while (l < r) {
            val t = arr[l]
            arr[l] = arr[r]
            arr[r] = t
            l++
            r--
        }
    }

    fun computeTransportCost(
        totalKm: Double,
        stopsCount: Int,
        config: TransportConfig,
        fuelProfiles: Map<String, FuelProfile> = DEFAULT_FUEL_PROFILES,
    ): TransportCostSummary {
        val resolvedKey = if (config.fuelType in fuelProfiles) config.fuelType else "a95"
        val prof = fuelProfiles[resolvedKey] ?: DEFAULT_FUEL_PROFILES.getValue("a95")
        val mode = prof.mode
        val speedKmh = prof.speedKmh
        val effParking = max(0.0, config.parkingEur)
        val effCons = config.consumptionPer100?.takeIf { it >= 0.0 } ?: prof.defaultConsumption
        val effPrice = config.fuelPriceEur?.takeIf { it >= 0.0 } ?: prof.priceEur

        val eurPerKm: Double
        val fuelCost: Double
        val fixedCost: Double

        when (resolvedKey) {
            "walking", "cycling" -> {
                eurPerKm = 0.0
                fuelCost = 0.0
                fixedCost = 0.0
            }
            "transit" -> {
                eurPerKm = 0.0
                fuelCost = 0.0
                fixedCost = if (stopsCount > 0) round2(effPrice) else 0.0
            }
            else -> {
                eurPerKm = config.fuelEurPerKmOverride?.let { max(0.0, it) }
                    ?: ((effCons / 100.0) * effPrice)
                fuelCost = round2(totalKm * eurPerKm)
                fixedCost = if (stopsCount > 0) effParking else 0.0
            }
        }

        val tripCost = round2(fuelCost + fixedCost)
        val estMinutes = if (stopsCount > 0) {
            ((totalKm / speedKmh) * 60.0 + stopsCount * 6.0).roundToInt()
        } else 0

        return TransportCostSummary(
            fuelType = resolvedKey,
            fuelLabel = prof.label,
            fuelUnit = prof.unit,
            mode = mode,
            speedKmh = speedKmh,
            consumptionPer100 = round2(effCons),
            fuelPriceEur = round2(effPrice),
            eurPerKm = round4(eurPerKm),
            parkingEur = round2(if (mode == "driving") effParking else 0.0),
            fuelCostEur = fuelCost,
            fixedCostEur = round2(fixedCost),
            tripCostEur = tripCost,
            estMinutes = estMinutes,
            timeValueEurPerHour = round2(max(0.0, config.timeValueEurPerHour)),
            source = prof.source,
        )
    }

    fun buildGoogleMapsUrl(
        startLat: Double,
        startLon: Double,
        orderedStops: List<StopPlan>,
        mode: String = "driving",
    ): String {
        if (orderedStops.isEmpty()) return ""
        val validMode = if (mode in setOf("driving", "walking", "bicycling", "transit")) mode else "driving"
        val cappedStops = orderedStops.take(MAX_MAPS_WAYPOINTS + 1)
        val fmt = { lat: Double, lon: Double ->
            String.format(Locale.US, "%.6f,%.6f", lat, lon)
        }
        val origin = fmt(startLat, startLon)
        val dest = fmt(cappedStops.last().lat, cappedStops.last().lon)
        val enc = { s: String -> URLEncoder.encode(s, StandardCharsets.UTF_8.name()) }
        val sb = StringBuilder("https://www.google.com/maps/dir/?api=1")
        sb.append("&origin=").append(enc(origin))
        sb.append("&destination=").append(enc(dest))
        sb.append("&travelmode=").append(enc(validMode))
        if (cappedStops.size > 1) {
            val wps = cappedStops.dropLast(1).joinToString("|") { fmt(it.lat, it.lon) }
            sb.append("&waypoints=").append(enc(wps))
        }
        return sb.toString()
    }

    fun optimizeBasketRoute(
        userLat: Double,
        userLon: Double,
        basketOffers: List<OfferCard>,
        storesByShop: Map<String, List<StoreBranch>>,
        config: TransportConfig = TransportConfig(),
        fuelProfiles: Map<String, FuelProfile> = DEFAULT_FUEL_PROFILES,
    ): RouteResult {
        val grouped = basketOffers.groupBy { it.shopSlug }
        val rawStops = grouped.map { (slug, items) ->
            val branch = pickNearestStore(userLat, userLon, storesByShop[slug].orEmpty())
                ?: StoreBranch(
                    id = -1,
                    shopSlug = slug,
                    shopName = items.first().shopName,
                    storeName = "${items.first().shopName} (Варна)",
                    address = "Варна",
                    city = "Варна",
                    lat = 43.2141,
                    lon = 27.9147,
                    source = "fallback",
                )
            val promoSum = round2(items.sumOf { it.promoPriceEur })
            val regSum = round2(items.sumOf { it.regularPriceEur ?: it.promoPriceEur })
            val savSum = round2(max(0.0, regSum - promoSum))
            CoordStop(
                shopSlug = slug,
                shopName = items.first().shopName,
                storeName = branch.storeName,
                address = branch.address.ifBlank { "Варна" },
                lat = branch.lat,
                lon = branch.lon,
                items = items,
                promoTotalEur = promoSum,
                regularTotalEur = regSum,
                savingsEur = savSum,
            )
        }

        val (orderedRaw, totalKm) = solveTspOrder(userLat, userLon, rawStops, config.returnToStart)
        val transport = computeTransportCost(totalKm, orderedRaw.size, config, fuelProfiles)
        val eurPerKm = transport.eurPerKm
        val speed = transport.speedKmh
        val tvHr = transport.timeValueEurPerHour

        var prevLat = userLat
        var prevLon = userLon
        val stopPlans = orderedRaw.mapIndexed { idx, st ->
            val legKm = estRoadKm(prevLat, prevLon, st.lat, st.lon)
            prevLat = st.lat
            prevLon = st.lon

            val detourKm = if (orderedRaw.size >= 2) {
                val without = orderedRaw.filter { it.shopSlug != st.shopSlug }
                val (_, withoutKm) = solveTspOrder(userLat, userLon, without, config.returnToStart)
                max(0.0, round2(totalKm - withoutKm))
            } else {
                totalKm
            }
            val detourCost = round2(detourKm * eurPerKm)
            val detourMins = ((detourKm / speed) * 60.0 + 6.0).roundToInt()
            val timePenalty = round2((detourMins / 60.0) * tvHr)
            val marginalNet = round2(st.savingsEur - detourCost - timePenalty)

            StopPlan(
                stopOrder = idx + 1,
                shopSlug = st.shopSlug,
                shopName = st.shopName,
                storeName = st.storeName,
                address = st.address,
                lat = st.lat,
                lon = st.lon,
                itemCount = st.items.size,
                promoTotalEur = st.promoTotalEur,
                regularTotalEur = st.regularTotalEur,
                savingsEur = st.savingsEur,
                legKm = legKm,
                detourKm = detourKm,
                detourCostEur = detourCost,
                detourMinutes = detourMins,
                marginalNetEur = marginalNet,
                worthIt = marginalNet > 0.0,
                items = st.items,
            )
        }

        val returnKm = if (orderedRaw.isNotEmpty() && config.returnToStart) {
            estRoadKm(prevLat, prevLon, userLat, userLon)
        } else 0.0

        val promoTotal = round2(stopPlans.sumOf { it.promoTotalEur })
        val regularTotal = round2(stopPlans.sumOf { it.regularTotalEur })
        val grossSavings = round2(max(0.0, regularTotal - promoTotal))
        val tripCost = transport.tripCostEur
        val netSavings = round2(grossSavings - tripCost)
        val savingsPct = if (regularTotal > 0.0) round1(grossSavings / regularTotal * 100.0) else 0.0

        val unprofitable = stopPlans.filter { !it.worthIt }
        val prunedHint = if (unprofitable.isNotEmpty() && stopPlans.size >= 2) {
            val keepSlugs = stopPlans.filter { it.worthIt }.map { it.shopSlug }.toSet()
            val keepRaw = orderedRaw.filter { it.shopSlug in keepSlugs }
            if (keepRaw.isNotEmpty()) {
                val (_, pKm) = solveTspOrder(userLat, userLon, keepRaw, config.returnToStart)
                val pTrans = computeTransportCost(pKm, keepRaw.size, config, fuelProfiles)
                val pGross = round2(keepRaw.sumOf { it.savingsEur })
                val pNet = round2(pGross - pTrans.tripCostEur)
                PrunedRouteHint(
                    skippedShops = unprofitable.map { it.shopName },
                    keptStops = keepRaw.size,
                    distanceKm = pKm,
                    estMinutes = pTrans.estMinutes,
                    grossSavingsEur = pGross,
                    tripCostEur = pTrans.tripCostEur,
                    netSavingsEur = pNet,
                    netGainVsFullEur = round2(pNet - netSavings),
                )
            } else null
        } else null

        val ranked = rawStops.sortedByDescending { it.savingsEur }
        val ks = if (ranked.isEmpty()) emptyList() else {
            linkedSetOf(1, min(2, ranked.size), ranked.size).toList().sorted()
        }
        val tradeoffs = ks.map { k ->
            val subset = ranked.take(k)
            val (_, subKm) = solveTspOrder(userLat, userLon, subset, config.returnToStart)
            val subTrans = computeTransportCost(subKm, k, config, fuelProfiles)
            val subGross = round2(subset.sumOf { it.savingsEur })
            val subNet = round2(subGross - subTrans.tripCostEur)
            val label = when {
                k == 1 -> "Само топ 1 магазин"
                k == 2 && k < ranked.size -> "Топ 2 магазина"
                else -> "Пълен маршрут ($k магазина)"
            }
            TradeoffOption(
                stops = k,
                label = label,
                shops = subset.map { it.shopName },
                distanceKm = subKm,
                estMinutes = subTrans.estMinutes,
                grossSavingsEur = subGross,
                tripCostEur = subTrans.tripCostEur,
                netSavingsEur = subNet,
                netSavingsBgn = round2(subNet * EUR_TO_BGN),
            )
        }

        return RouteResult(
            startLat = userLat,
            startLon = userLon,
            mode = transport.mode,
            transport = transport,
            returnToStart = config.returnToStart,
            stopsCount = stopPlans.size,
            itemsCount = basketOffers.size,
            totalDistanceKm = totalKm,
            returnLegKm = returnKm,
            estMinutes = transport.estMinutes,
            regularTotalEur = regularTotal,
            promoTotalEur = promoTotal,
            grossSavingsEur = grossSavings,
            grossSavingsBgn = round2(grossSavings * EUR_TO_BGN),
            tripCostEur = tripCost,
            netSavingsEur = netSavings,
            netSavingsBgn = round2(netSavings * EUR_TO_BGN),
            savingsPct = savingsPct,
            googleMapsUrl = buildGoogleMapsUrl(userLat, userLon, stopPlans, transport.mode),
            stops = stopPlans,
            tradeoffs = tradeoffs,
            recommendedPrunedRoute = prunedHint,
        )
    }
}
