package bg.blagoslov333.core.model

enum class AppTab(val route: String, val titleBg: String) {
    OFFERS("offers", "Оферти"),
    ROUTE("route", "Маршрут"),
    PROFILE("profile", "Профил"),
}

enum class OfferSort(val labelBg: String) {
    DISCOUNT_DESC("Отстъпка %"),
    SAVINGS_DESC("Спестяване €"),
    PRICE_ASC("Цена €"),
}

/**
 * Clean read-only contract for the versioned offline catalog database.
 * Allows future backends, Room migrations, or mock repositories in unit tests.
 */
interface CatalogRepository {
    fun loadMeta(): BundleMeta
    fun loadShops(): List<ShopInfo>
    fun loadBrochures(): List<BrochureInfo>
    fun loadStoresByShop(): Map<String, List<StoreBranch>>
    fun loadFuelProfiles(): Map<String, FuelProfile>
    fun loadCategories(): List<String>
    fun queryOffers(
        search: String = "",
        category: String? = null,
        shopSlug: String? = null,
        sortBy: OfferSort = OfferSort.DISCOUNT_DESC,
        limit: Int = 200,
    ): List<OfferCard>
    fun loadTopPerCategory(): List<OfferCard>
    fun loadVariants(familyId: String): List<OfferVariant>
    fun loadOffersByIds(ids: Collection<String>): List<OfferCard>
}

/**
 * Native extension seam for on-device Cyrillic OCR (PaddleOCR cyrillic_PP-OCR via ONNX Runtime).
 * Intentionally decoupled so v1.0 APK stays lightweight and Play-ready while v1.1 plugs in natively.
 */
interface OcrScannerContract {
    val isAvailable: Boolean
    val engineName: String
    suspend fun extractOffersFromImage(imageBytes: ByteArray): List<OfferCard>
}

/**
 * Native extension seam for watchlist / price-drop monitoring against the local catalog.
 */
interface PriceAlertContract {
    fun evaluateWatchlist(items: List<WatchlistItem>): List<WatchlistMatch>
}
