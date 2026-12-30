package bg.blagoslov333.core.model

const val SCHEMA_VERSION = 2
const val EUR_TO_BGN = 1.95583

data class FuelProfile(
    val fuelType: String,
    val label: String,
    val unit: String,
    val priceEur: Double,
    val defaultConsumption: Double,
    val mode: String,
    val fixedCostEur: Double = 0.0,
    val speedKmh: Double = 28.0,
    val source: String = "",
)

val DEFAULT_FUEL_PROFILES: Map<String, FuelProfile> = linkedMapOf(
    "a95" to FuelProfile("a95", "Бензин А95", "л", 1.43, 7.5, "driving", 0.0, 28.0, "fuelo.net Варна (29.12.2026)"),
    "diesel" to FuelProfile("diesel", "Дизел", "л", 1.68, 6.0, "driving", 0.0, 28.0, "fuelo.net Варна (29.12.2026)"),
    "lpg" to FuelProfile("lpg", "Газ (LPG)", "л", 0.76, 9.5, "driving", 0.0, 28.0, "fuelo.net Варна (29.12.2026)"),
    "cng" to FuelProfile("cng", "Метан (CNG)", "кг", 1.90, 4.8, "driving", 0.0, 28.0, "fuelo.net Варна (29.12.2026)"),
    "hybrid" to FuelProfile("hybrid", "Хибрид (А95)", "л", 1.43, 4.8, "driving", 0.0, 28.0, "fuelo.net Варна (29.12.2026)"),
    "ev_home" to FuelProfile("ev_home", "Електромобил (домашен ток)", "kWh", 0.14, 16.0, "driving", 0.0, 28.0, "Ориентир битова тарифа"),
    "ev_public" to FuelProfile("ev_public", "Електромобил (публична станция)", "kWh", 0.40, 16.0, "driving", 0.0, 28.0, "Ориентир DC/AC станция"),
    "transit" to FuelProfile("transit", "Градски транспорт (Варна)", "билет", 1.00, 0.0, "transit", 1.00, 18.0, "Ориентир билет Варна (0 € с карта)"),
    "cycling" to FuelProfile("cycling", "Велосипед", "", 0.0, 0.0, "bicycling", 0.0, 14.0, "Безплатно"),
    "walking" to FuelProfile("walking", "Пеша", "", 0.0, 0.0, "walking", 0.0, 4.8, "Безплатно"),
)

data class LocationPreset(
    val id: String,
    val label: String,
    val shortLabel: String,
    val lat: Double,
    val lon: Double,
)

val VARNA_PRESETS: List<LocationPreset> = listOf(
    LocationPreset("varna_center", "Варна — Център (Катедрала)", "Център", 43.2047, 27.9105),
    LocationPreset("varna_levski", "Варна — кв. Левски", "Левски", 43.2219, 27.9265),
    LocationPreset("varna_chayka", "Варна — кв. Чайка", "Чайка", 43.2195, 27.9408),
    LocationPreset("varna_mladost", "Варна — кв. Младост", "Младост", 43.2238, 27.8835),
    LocationPreset("varna_vladislavovo", "Варна — кв. Владиславово", "Владиславово", 43.2410, 27.8480),
    LocationPreset("varna_asparuhovo", "Варна — кв. Аспарухово", "Аспарухово", 43.1805, 27.8920),
)

data class ShopInfo(
    val slug: String,
    val name: String,
    val sector: String,
    val website: String,
    val inVarna: Boolean,
    val varnaStoresCount: Int,
    val offersCount: Int,
)

data class BrochureInfo(
    val id: String,
    val shopSlug: String,
    val shopName: String,
    val title: String,
    val validFrom: String,
    val validUntil: String,
    val pages: Int,
    val format: String,
    val extractionMethod: String,
    val url: String,
    val offersLinked: Int,
)

data class StoreBranch(
    val id: Long,
    val shopSlug: String,
    val shopName: String,
    val storeName: String,
    val address: String,
    val city: String,
    val lat: Double,
    val lon: Double,
    val source: String,
)

data class OfferCard(
    val id: String,
    val shopSlug: String,
    val shopName: String,
    val productName: String,
    val brandCanonical: String,
    val categoryGroup: String,
    val categoryDetail: String,
    val promoPriceEur: Double,
    val regularPriceEur: Double?,
    val marketBaselineEur: Double?,
    val discountPct: Double,
    val savingsEur: Double,
    val packQty: Double?,
    val packUnit: String,
    val unitPriceEur: Double?,
    val unitPriceLabel: String,
    val familyId: String,
    val variantCount: Int,
    val validFrom: String,
    val validUntil: String,
    val brochureTitle: String,
    val sourceRoute: String,
    val sources: List<String>,
    val productUrl: String,
    val city: String,
    val varnaStoreCount: Int,
    val loyaltyRequired: Boolean,
) {
    val promoPriceBgn: Double get() = promoPriceEur * EUR_TO_BGN
}

data class OfferVariant(
    val id: String,
    val familyId: String,
    val shopSlug: String,
    val productName: String,
    val variantLabel: String,
    val promoPriceEur: Double,
    val regularPriceEur: Double?,
    val discountPct: Double,
    val savingsEur: Double,
    val unitPriceLabel: String,
    val productUrl: String,
    val sourceRoute: String,
) {
    val promoPriceBgn: Double get() = promoPriceEur * EUR_TO_BGN
}

data class BundleMeta(
    val schemaVersion: Int,
    val bundleVersion: String,
    val generatedAt: String,
    val city: String,
    val shopsCount: Int,
    val brochuresCount: Int,
    val storesCount: Int,
    val offersCount: Int,
    val variantsCount: Int,
)

data class TransportConfig(
    val fuelType: String = "a95",
    val consumptionPer100: Double? = null,
    val fuelPriceEur: Double? = null,
    val parkingEur: Double = 0.0,
    val timeValueEurPerHour: Double = 0.0,
    val fuelEurPerKmOverride: Double? = null,
    val returnToStart: Boolean = true,
)

data class TransportCostSummary(
    val fuelType: String,
    val fuelLabel: String,
    val fuelUnit: String,
    val mode: String,
    val speedKmh: Double,
    val consumptionPer100: Double,
    val fuelPriceEur: Double,
    val eurPerKm: Double,
    val parkingEur: Double,
    val fuelCostEur: Double,
    val fixedCostEur: Double,
    val tripCostEur: Double,
    val estMinutes: Int,
    val timeValueEurPerHour: Double,
    val source: String,
)

data class StopPlan(
    val stopOrder: Int,
    val shopSlug: String,
    val shopName: String,
    val storeName: String,
    val address: String,
    val lat: Double,
    val lon: Double,
    val itemCount: Int,
    val promoTotalEur: Double,
    val regularTotalEur: Double,
    val savingsEur: Double,
    val legKm: Double,
    val detourKm: Double,
    val detourCostEur: Double,
    val detourMinutes: Int,
    val marginalNetEur: Double,
    val worthIt: Boolean,
    val items: List<OfferCard>,
)

data class PrunedRouteHint(
    val skippedShops: List<String>,
    val keptStops: Int,
    val distanceKm: Double,
    val estMinutes: Int,
    val grossSavingsEur: Double,
    val tripCostEur: Double,
    val netSavingsEur: Double,
    val netGainVsFullEur: Double,
)

data class TradeoffOption(
    val stops: Int,
    val label: String,
    val shops: List<String>,
    val distanceKm: Double,
    val estMinutes: Int,
    val grossSavingsEur: Double,
    val tripCostEur: Double,
    val netSavingsEur: Double,
    val netSavingsBgn: Double,
)

data class RouteResult(
    val startLat: Double,
    val startLon: Double,
    val mode: String,
    val transport: TransportCostSummary,
    val returnToStart: Boolean,
    val stopsCount: Int,
    val itemsCount: Int,
    val totalDistanceKm: Double,
    val returnLegKm: Double,
    val estMinutes: Int,
    val regularTotalEur: Double,
    val promoTotalEur: Double,
    val grossSavingsEur: Double,
    val grossSavingsBgn: Double,
    val tripCostEur: Double,
    val netSavingsEur: Double,
    val netSavingsBgn: Double,
    val savingsPct: Double,
    val googleMapsUrl: String,
    val stops: List<StopPlan>,
    val tradeoffs: List<TradeoffOption>,
    val recommendedPrunedRoute: PrunedRouteHint?,
)

data class BasketEntry(
    val offerId: String,
    val qty: Int = 1,
    val checkedInStore: Boolean = false,
)

enum class DismissMode {
    PERMANENT,
    SNOOZE,
}

data class HiddenOfferRule(
    val itemKey: String,
    val productName: String,
    val shopName: String,
    val mode: DismissMode,
    val expiresAtMs: Long,
    val createdAtMs: Long,
)

data class WatchlistItem(
    val keyword: String,
    val maxPriceEur: Double? = null,
    val isAuto: Boolean = false,
    val timesBought: Int = 0,
)

data class WatchlistMatch(
    val item: WatchlistItem,
    val bestOffer: OfferCard?,
    val totalMatches: Int,
)

data class ShoppingTripRecord(
    val id: Long,
    val completedAtMs: Long,
    val shopsSummary: String,
    val itemsCount: Int,
    val promoTotalEur: Double,
    val netSavingsEur: Double,
    val distanceKm: Double,
)

data class PersonalProfileStats(
    val displayName: String = "Потребител",
    val totalTrips: Int = 0,
    val totalItemsBought: Int = 0,
    val totalSavedEur: Double = 0.0,
)

data class PricePoint(
    val dateIso: String,
    val shopName: String,
    val promoPriceEur: Double,
    val regularPriceEur: Double?,
)

data class PriceHistoryReport(
    val offer: OfferCard,
    val history: List<PricePoint>,
    val storeComparisons: List<OfferCard>,
)

data class SyncStatus(
    val bundleVersion: String = "",
    val lastSyncedAt: String = "",
    val isSyncing: Boolean = false,
    val lastMessage: String = "Локална офлайн база (0.00 \$ разход)",
    val isError: Boolean = false,
)
