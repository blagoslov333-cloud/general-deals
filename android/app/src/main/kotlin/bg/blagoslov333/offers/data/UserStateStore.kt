package bg.blagoslov333.offers.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import bg.blagoslov333.core.model.BasketEntry
import bg.blagoslov333.core.model.DismissMode
import bg.blagoslov333.core.model.HiddenOfferRule
import bg.blagoslov333.core.model.OfferCard
import bg.blagoslov333.core.model.PersonalProfileStats
import bg.blagoslov333.core.model.PricePoint
import bg.blagoslov333.core.model.ShoppingTripRecord
import bg.blagoslov333.core.model.TransportConfig
import bg.blagoslov333.core.model.WatchlistItem

/**
 * Separate persistent SQLite database for user state (basket, in-store checks,
 * custom fuel/vehicle settings, hidden offers, purchase habit tracking, shopping trips,
 * daily price history observations, watchlist, sync URL).
 * Survives daily catalog swaps untouched.
 */
class UserStateStore(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    companion object {
        private const val DB_NAME = "blagoslov333_user_state.sqlite"
        private const val DB_VERSION = 3

        const val DEFAULT_SYNC_MANIFEST_URL = "https://blagoslov333-cloud.github.io/general-deals-data/manifest.json"
        const val PRIVACY_POLICY_URL = "https://blagoslov333-cloud.github.io/general-deals-data/privacy.html"
        const val SNOOZE_DURATION_MS = 7L * 24L * 60L * 60L * 1000L

        private const val KEY_FUEL_TYPE = "fuel_type"
        private const val KEY_CONSUMPTION = "consumption_per_100"
        private const val KEY_FUEL_PRICE = "fuel_price_eur"
        private const val KEY_PARKING = "parking_eur"
        private const val KEY_RETURN = "return_to_start"
        private const val KEY_PRESET_ID = "location_preset_id"
        private const val KEY_SYNC_URL = "sync_manifest_url"
        private const val KEY_LAST_SYNC_AT = "last_sync_at"
        private const val KEY_LAST_SYNC_MSG = "last_sync_msg"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_AUTO_GPS_PROMPTED = "auto_gps_prompted"
        private const val KEY_LAST_OBSERVED_VER = "last_observed_bundle_version"

        fun offerItemKey(offer: OfferCard): String {
            return offer.familyId.takeIf { it.isNotBlank() }
                ?: offer.productName.trim().lowercase()
        }

        fun conciseProductKeyword(offer: OfferCard): String {
            val brand = offer.brandCanonical.trim()
            val cleaned = offer.productName
                .replace(Regex("\\s+"), " ")
                .trim()
            val words = cleaned.split(" ").filter { it.isNotBlank() }
            val short = words.take(4).joinToString(" ")
            return when {
                brand.isNotBlank() && !short.lowercase().contains(brand.lowercase()) -> "$brand $short".take(40).trim()
                short.isNotBlank() -> short.take(40).trim()
                else -> cleaned.take(40).trim()
            }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS basket (
                offer_id TEXT PRIMARY KEY,
                qty INTEGER NOT NULL DEFAULT 1,
                checked_in_store INTEGER NOT NULL DEFAULT 0,
                added_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS prefs (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS watchlist (
                keyword TEXT PRIMARY KEY,
                max_price_eur REAL,
                created_at INTEGER NOT NULL,
                is_auto INTEGER NOT NULL DEFAULT 0,
                times_bought INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        createV2Tables(db)
        createV3Tables(db)
    }

    private fun createV2Tables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS hidden_offers (
                item_key TEXT PRIMARY KEY,
                product_name TEXT NOT NULL,
                shop_name TEXT NOT NULL,
                mode TEXT NOT NULL,
                expires_at INTEGER NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS purchase_history (
                product_key TEXT PRIMARY KEY,
                display_name TEXT NOT NULL,
                times_bought INTEGER NOT NULL DEFAULT 0,
                last_price_eur REAL NOT NULL DEFAULT 0,
                last_bought_at INTEGER NOT NULL,
                suppressed_from_auto INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS shopping_trips (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                completed_at INTEGER NOT NULL,
                shops_summary TEXT NOT NULL,
                items_count INTEGER NOT NULL,
                promo_total_eur REAL NOT NULL,
                net_savings_eur REAL NOT NULL,
                distance_km REAL NOT NULL
            )
            """.trimIndent(),
        )
    }

    private fun createV3Tables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS price_observations (
                product_key TEXT NOT NULL,
                shop_slug TEXT NOT NULL,
                shop_name TEXT NOT NULL,
                date_iso TEXT NOT NULL,
                promo_price_eur REAL NOT NULL,
                regular_price_eur REAL,
                PRIMARY KEY (product_key, shop_slug, date_iso)
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createV2Tables(db)
            val cols = mutableSetOf<String>()
            db.rawQuery("PRAGMA table_info(watchlist)", null).use { c ->
                while (c.moveToNext()) cols.add(c.getString(1))
            }
            if ("is_auto" !in cols) {
                db.execSQL("ALTER TABLE watchlist ADD COLUMN is_auto INTEGER NOT NULL DEFAULT 0")
            }
            if ("times_bought" !in cols) {
                db.execSQL("ALTER TABLE watchlist ADD COLUMN times_bought INTEGER NOT NULL DEFAULT 0")
            }
        }
        if (oldVersion < 3) {
            createV3Tables(db)
        }
    }

    fun loadBasket(): Map<String, BasketEntry> {
        val out = linkedMapOf<String, BasketEntry>()
        readableDatabase.rawQuery(
            "SELECT offer_id, qty, checked_in_store FROM basket ORDER BY added_at ASC",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                out[id] = BasketEntry(
                    offerId = id,
                    qty = c.getInt(1),
                    checkedInStore = c.getInt(2) == 1,
                )
            }
        }
        return out
    }

    fun toggleBasket(offerId: String): Boolean {
        val db = writableDatabase
        val exists = db.rawQuery("SELECT 1 FROM basket WHERE offer_id = ? LIMIT 1", arrayOf(offerId)).use { it.moveToFirst() }
        return if (exists) {
            db.delete("basket", "offer_id = ?", arrayOf(offerId))
            false
        } else {
            val cv = ContentValues().apply {
                put("offer_id", offerId)
                put("qty", 1)
                put("checked_in_store", 0)
                put("added_at", System.currentTimeMillis())
            }
            db.insertWithOnConflict("basket", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            true
        }
    }

    fun addBasketIds(offerIds: Collection<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val now = System.currentTimeMillis()
            offerIds.forEachIndexed { idx, id ->
                val cv = ContentValues().apply {
                    put("offer_id", id)
                    put("qty", 1)
                    put("checked_in_store", 0)
                    put("added_at", now + idx)
                }
                db.insertWithOnConflict("basket", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun removeBasketIds(offerIds: Collection<String>) {
        if (offerIds.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            offerIds.forEach { id ->
                db.delete("basket", "offer_id = ?", arrayOf(id))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun setCheckedInStore(offerId: String, checked: Boolean) {
        val cv = ContentValues().apply {
            put("checked_in_store", if (checked) 1 else 0)
        }
        writableDatabase.update("basket", cv, "offer_id = ?", arrayOf(offerId))
    }

    fun clearBasket() {
        writableDatabase.delete("basket", null, null)
    }

    // --- Hidden Offers (Swipe Left / Right) ---

    fun hideOffer(offer: OfferCard, mode: DismissMode): HiddenOfferRule {
        val now = System.currentTimeMillis()
        val key = offerItemKey(offer)
        val expiresAt = if (mode == DismissMode.SNOOZE) now + SNOOZE_DURATION_MS else 0L
        val rule = HiddenOfferRule(
            itemKey = key,
            productName = offer.productName,
            shopName = offer.shopName,
            mode = mode,
            expiresAtMs = expiresAt,
            createdAtMs = now,
        )
        val cv = ContentValues().apply {
            put("item_key", rule.itemKey)
            put("product_name", rule.productName)
            put("shop_name", rule.shopName)
            put("mode", rule.mode.name)
            put("expires_at", rule.expiresAtMs)
            put("created_at", rule.createdAtMs)
        }
        writableDatabase.insertWithOnConflict("hidden_offers", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        return rule
    }

    fun unhideOffer(itemKey: String) {
        writableDatabase.delete("hidden_offers", "item_key = ?", arrayOf(itemKey))
    }

    fun clearAllHiddenOffers() {
        writableDatabase.delete("hidden_offers", null, null)
    }

    fun loadActiveHiddenRules(nowMs: Long = System.currentTimeMillis()): List<HiddenOfferRule> {
        val db = writableDatabase
        db.delete("hidden_offers", "mode = ? AND expires_at > 0 AND expires_at <= ?", arrayOf(DismissMode.SNOOZE.name, nowMs.toString()))
        val out = mutableListOf<HiddenOfferRule>()
        db.rawQuery(
            "SELECT item_key, product_name, shop_name, mode, expires_at, created_at FROM hidden_offers ORDER BY created_at DESC",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val mode = runCatching { DismissMode.valueOf(c.getString(3)) }.getOrDefault(DismissMode.PERMANENT)
                out.add(
                    HiddenOfferRule(
                        itemKey = c.getString(0),
                        productName = c.getString(1),
                        shopName = c.getString(2),
                        mode = mode,
                        expiresAtMs = c.getLong(4),
                        createdAtMs = c.getLong(5),
                    ),
                )
            }
        }
        return out
    }

    // --- Price History Observations (accumulated per daily bundle) ---

    fun getLastObservedBundleVersion(): String = getPref(KEY_LAST_OBSERVED_VER) ?: ""

    fun recordPriceObservations(bundleVersion: String, offers: List<OfferCard>, dateIso: String) {
        if (offers.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val stmt = db.compileStatement(
                """
                INSERT OR REPLACE INTO price_observations
                (product_key, shop_slug, shop_name, date_iso, promo_price_eur, regular_price_eur)
                VALUES (?, ?, ?, ?, ?, ?)
                """.trimIndent(),
            )
            offers.forEach { off ->
                val pKey = offerItemKey(off)
                stmt.clearBindings()
                stmt.bindString(1, pKey)
                stmt.bindString(2, off.shopSlug)
                stmt.bindString(3, off.shopName)
                stmt.bindString(4, dateIso)
                stmt.bindDouble(5, off.promoPriceEur)
                val reg = off.regularPriceEur
                if (reg != null) stmt.bindDouble(6, reg) else stmt.bindNull(6)
                stmt.executeInsert()
            }
            val cv = ContentValues().apply {
                put("key", KEY_LAST_OBSERVED_VER)
                put("value", bundleVersion)
            }
            db.insertWithOnConflict("prefs", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun loadPriceHistory(productKey: String, shopSlug: String): List<PricePoint> {
        val out = mutableListOf<PricePoint>()
        readableDatabase.rawQuery(
            """
            SELECT date_iso, shop_name, promo_price_eur, regular_price_eur
            FROM price_observations
            WHERE product_key = ? AND shop_slug = ?
            ORDER BY date_iso DESC
            LIMIT 30
            """.trimIndent(),
            arrayOf(productKey, shopSlug),
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    PricePoint(
                        dateIso = c.getString(0),
                        shopName = c.getString(1),
                        promoPriceEur = c.getDouble(2),
                        regularPriceEur = if (c.isNull(3)) null else c.getDouble(3),
                    ),
                )
            }
        }
        return out
    }

    // --- Purchase History, Auto-Tracked Watchlist & Shopping Trips ---

    fun recordItemBought(offer: OfferCard) {
        val keyword = conciseProductKeyword(offer)
        if (keyword.isBlank()) return
        val productKey = keyword.lowercase()
        val now = System.currentTimeMillis()
        val db = writableDatabase
        db.beginTransaction()
        try {
            recordItemBoughtTx(db, productKey, keyword, offer.promoPriceEur, now)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun recordItemBoughtTx(
        db: SQLiteDatabase,
        productKey: String,
        displayName: String,
        priceEur: Double,
        nowMs: Long,
    ) {
        var existingCount = 0
        var suppressed = 0
        db.rawQuery(
            "SELECT times_bought, suppressed_from_auto FROM purchase_history WHERE product_key = ? LIMIT 1",
            arrayOf(productKey),
        ).use { c ->
            if (c.moveToFirst()) {
                existingCount = c.getInt(0)
                suppressed = c.getInt(1)
            }
        }
        val newCount = existingCount + 1
        val cvHist = ContentValues().apply {
            put("product_key", productKey)
            put("display_name", displayName)
            put("times_bought", newCount)
            put("last_price_eur", priceEur)
            put("last_bought_at", nowMs)
            put("suppressed_from_auto", suppressed)
        }
        db.insertWithOnConflict("purchase_history", null, cvHist, SQLiteDatabase.CONFLICT_REPLACE)

        if (suppressed == 0) {
            var existingKeyword: String? = null
            var existingIsAuto = 1
            db.rawQuery(
                "SELECT keyword, is_auto FROM watchlist WHERE LOWER(keyword) = ? LIMIT 1",
                arrayOf(productKey),
            ).use { c ->
                if (c.moveToFirst()) {
                    existingKeyword = c.getString(0)
                    existingIsAuto = c.getInt(1)
                }
            }
            if (existingKeyword != null) {
                val cvUpd = ContentValues().apply { put("times_bought", newCount) }
                db.update("watchlist", cvUpd, "keyword = ?", arrayOf(existingKeyword))
            } else {
                val cvWatch = ContentValues().apply {
                    put("keyword", displayName)
                    putNull("max_price_eur")
                    put("created_at", nowMs)
                    put("is_auto", existingIsAuto)
                    put("times_bought", newCount)
                }
                db.insertWithOnConflict("watchlist", null, cvWatch, SQLiteDatabase.CONFLICT_REPLACE)
            }
        }
    }

    fun recordCompletedTrip(
        shopsSummary: String,
        items: List<OfferCard>,
        promoTotalEur: Double,
        netSavingsEur: Double,
        distanceKm: Double,
    ) {
        if (items.isEmpty()) return
        val now = System.currentTimeMillis()
        val db = writableDatabase
        db.beginTransaction()
        try {
            val cvTrip = ContentValues().apply {
                put("completed_at", now)
                put("shops_summary", shopsSummary)
                put("items_count", items.size)
                put("promo_total_eur", promoTotalEur)
                put("net_savings_eur", netSavingsEur)
                put("distance_km", distanceKm)
            }
            db.insert("shopping_trips", null, cvTrip)
            items.forEach { offer ->
                val kw = conciseProductKeyword(offer)
                if (kw.isNotBlank()) {
                    recordItemBoughtTx(db, kw.lowercase(), kw, offer.promoPriceEur, now)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun loadTrips(limit: Int = 50): List<ShoppingTripRecord> {
        val out = mutableListOf<ShoppingTripRecord>()
        readableDatabase.rawQuery(
            "SELECT id, completed_at, shops_summary, items_count, promo_total_eur, net_savings_eur, distance_km FROM shopping_trips ORDER BY completed_at DESC LIMIT $limit",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ShoppingTripRecord(
                        id = c.getLong(0),
                        completedAtMs = c.getLong(1),
                        shopsSummary = c.getString(2),
                        itemsCount = c.getInt(3),
                        promoTotalEur = c.getDouble(4),
                        netSavingsEur = c.getDouble(5),
                        distanceKm = c.getDouble(6),
                    ),
                )
            }
        }
        return out
    }

    fun loadProfileStats(): PersonalProfileStats {
        val db = readableDatabase
        val name = loadDisplayName()
        var trips = 0
        var saved = 0.0
        db.rawQuery("SELECT COUNT(*), COALESCE(SUM(net_savings_eur), 0.0) FROM shopping_trips", null).use { c ->
            if (c.moveToFirst()) {
                trips = c.getInt(0)
                saved = c.getDouble(1)
            }
        }
        var itemsBought = 0
        db.rawQuery("SELECT COALESCE(SUM(times_bought), 0) FROM purchase_history", null).use { c ->
            if (c.moveToFirst()) itemsBought = c.getInt(0)
        }
        return PersonalProfileStats(
            displayName = name,
            totalTrips = trips,
            totalItemsBought = itemsBought,
            totalSavedEur = saved,
        )
    }

    // --- Prefs ---

    private fun getPref(key: String): String? =
        readableDatabase.rawQuery("SELECT value FROM prefs WHERE key = ? LIMIT 1", arrayOf(key)).use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    private fun setPref(key: String, value: String?) {
        if (value == null) {
            writableDatabase.delete("prefs", "key = ?", arrayOf(key))
        } else {
            val cv = ContentValues().apply {
                put("key", key)
                put("value", value)
            }
            writableDatabase.insertWithOnConflict("prefs", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun loadDisplayName(): String = getPref(KEY_DISPLAY_NAME)?.takeIf { it.isNotBlank() } ?: "Потребител"
    fun saveDisplayName(name: String) = setPref(KEY_DISPLAY_NAME, name.trim().ifBlank { "Потребител" })

    fun hasAutoPromptedGps(): Boolean = getPref(KEY_AUTO_GPS_PROMPTED) == "true"
    fun markAutoPromptedGps() = setPref(KEY_AUTO_GPS_PROMPTED, "true")

    fun loadTransportConfig(): TransportConfig = TransportConfig(
        fuelType = getPref(KEY_FUEL_TYPE) ?: "a95",
        consumptionPer100 = getPref(KEY_CONSUMPTION)?.toDoubleOrNull(),
        fuelPriceEur = getPref(KEY_FUEL_PRICE)?.toDoubleOrNull(),
        parkingEur = getPref(KEY_PARKING)?.toDoubleOrNull() ?: 0.0,
        returnToStart = getPref(KEY_RETURN)?.toBooleanStrictOrNull() ?: true,
    )

    fun saveTransportConfig(config: TransportConfig) {
        setPref(KEY_FUEL_TYPE, config.fuelType)
        setPref(KEY_CONSUMPTION, config.consumptionPer100?.toString())
        setPref(KEY_FUEL_PRICE, config.fuelPriceEur?.toString())
        setPref(KEY_PARKING, config.parkingEur.toString())
        setPref(KEY_RETURN, config.returnToStart.toString())
    }

    fun loadPresetId(): String = getPref(KEY_PRESET_ID) ?: "varna_center"
    fun savePresetId(presetId: String) = setPref(KEY_PRESET_ID, presetId)

    /** Pre-wired to $0 GitHub Pages feed by default unless explicitly overridden. */
    fun loadSyncUrl(): String = getPref(KEY_SYNC_URL)?.takeIf { it.isNotBlank() } ?: DEFAULT_SYNC_MANIFEST_URL
    fun saveSyncUrl(url: String) = setPref(KEY_SYNC_URL, url.trim())

    fun loadLastSyncAt(): String = getPref(KEY_LAST_SYNC_AT) ?: ""
    fun loadLastSyncMessage(): String = getPref(KEY_LAST_SYNC_MSG) ?: "Автоматично дневно обновяване през GitHub Pages."
    fun saveSyncResult(timestamp: String, message: String) {
        setPref(KEY_LAST_SYNC_AT, timestamp)
        setPref(KEY_LAST_SYNC_MSG, message)
    }

    // --- Watchlist ---

    fun loadWatchlist(): List<WatchlistItem> {
        val out = mutableListOf<WatchlistItem>()
        readableDatabase.rawQuery(
            "SELECT keyword, max_price_eur, is_auto, times_bought FROM watchlist ORDER BY is_auto ASC, times_bought DESC, created_at DESC",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    WatchlistItem(
                        keyword = c.getString(0),
                        maxPriceEur = if (c.isNull(1)) null else c.getDouble(1),
                        isAuto = c.getInt(2) == 1,
                        timesBought = c.getInt(3),
                    ),
                )
            }
        }
        return out
    }

    fun addWatchlist(keyword: String, maxPriceEur: Double? = null) {
        val clean = keyword.trim()
        if (clean.isEmpty()) return
        val db = writableDatabase
        val cv = ContentValues().apply {
            put("keyword", clean)
            if (maxPriceEur != null) put("max_price_eur", maxPriceEur) else putNull("max_price_eur")
            put("created_at", System.currentTimeMillis())
            put("is_auto", 0)
            put("times_bought", 0)
        }
        db.insertWithOnConflict("watchlist", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        val unsuppress = ContentValues().apply { put("suppressed_from_auto", 0) }
        db.update("purchase_history", unsuppress, "product_key = ?", arrayOf(clean.lowercase()))
    }

    fun removeWatchlist(keyword: String) {
        val db = writableDatabase
        db.delete("watchlist", "keyword = ?", arrayOf(keyword))
        val cv = ContentValues().apply { put("suppressed_from_auto", 1) }
        db.update("purchase_history", cv, "product_key = ?", arrayOf(keyword.trim().lowercase()))
    }
}
