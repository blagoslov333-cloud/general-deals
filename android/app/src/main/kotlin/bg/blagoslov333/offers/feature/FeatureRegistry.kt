package bg.blagoslov333.offers.feature

import bg.blagoslov333.core.model.CatalogRepository
import bg.blagoslov333.core.model.OcrScannerContract
import bg.blagoslov333.core.model.OfferCard
import bg.blagoslov333.core.model.OfferSort
import bg.blagoslov333.core.model.PriceAlertContract
import bg.blagoslov333.core.model.WatchlistItem
import bg.blagoslov333.core.model.WatchlistMatch

/**
 * Native watchlist evaluation engine against local FTS5 catalog (zero server cost).
 */
class LocalPriceAlertEngine(
    private val catalog: CatalogRepository,
) : PriceAlertContract {

    override fun evaluateWatchlist(items: List<WatchlistItem>): List<WatchlistMatch> {
        return items.map { item ->
            val hits = catalog.queryOffers(
                search = item.keyword,
                sortBy = OfferSort.PRICE_ASC,
                limit = 20,
            ).filter { off ->
                item.maxPriceEur == null || off.promoPriceEur <= item.maxPriceEur!!
            }
            WatchlistMatch(
                item = item,
                bestOffer = hits.firstOrNull(),
                totalMatches = hits.size,
            )
        }
    }
}

/**
 * Clean native extension seam for v1.1 on-device Cyrillic OCR (PaddleOCR ONNX Runtime).
 * NOTE: ML Kit on-device lacks Cyrillic support; keeping this contract ready avoids paid Cloud Vision.
 */
class StubPaddleOcrScanner : OcrScannerContract {
    override val isAvailable: Boolean = false
    override val engineName: String = "PaddleOCR cyrillic_PP-OCR (ONNX, планиран за v1.1)"

    override suspend fun extractOffersFromImage(imageBytes: ByteArray): List<OfferCard> = emptyList()
}
