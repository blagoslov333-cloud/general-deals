package bg.blagoslov333.offers.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import bg.blagoslov333.core.model.BrochureInfo
import bg.blagoslov333.core.model.BundleMeta
import bg.blagoslov333.core.model.CatalogRepository
import bg.blagoslov333.core.model.DEFAULT_FUEL_PROFILES
import bg.blagoslov333.core.model.FuelProfile
import bg.blagoslov333.core.model.OfferCard
import bg.blagoslov333.core.model.OfferSort
import bg.blagoslov333.core.model.OfferVariant
import bg.blagoslov333.core.model.SCHEMA_VERSION
import bg.blagoslov333.core.model.ShopInfo
import bg.blagoslov333.core.model.StoreBranch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.zip.GZIPInputStream

/**
 * Read-only local SQLite + FTS5 catalog backed by varna_mobile.sqlite.gz.
 * Supports atomic database swaps from BundleSyncManager without ever touching UserStateStore.
 */
class CatalogDatabase(private val context: Context) : CatalogRepository {

    companion object {
        const val DB_FILENAME = "blagoslov333_catalog_v2.sqlite"
        const val ASSET_SQLITE = "varna_mobile.sqlite"
        const val ASSET_SQLITE_GZ = "varna_mobile.sqlite.gz"
        const val ASSET_MANIFEST = "manifest.json"
        private val TOKEN_REGEX = Regex("[^\\p{L}\\p{N}]+")
    }

    private val lock = Any()
    private var db: SQLiteDatabase? = null

    private fun dbFile(): File = context.getDatabasePath(DB_FILENAME)

    fun ensureInstalled() {
        synchronized(lock) {
            val target = dbFile()
            target.parentFile?.mkdirs()

            val assetVersion = readAssetBundleVersion()
            val shouldUnpack = if (!target.exists() || target.length() < 10_240L) {
                true
            } else {
                val installedVersion = readVersionFromFile(target)
                assetVersion != null && (installedVersion == null || installedVersion < assetVersion)
            }

            if (shouldUnpack) {
                closeInternal()
                unpackAssetAtomically(target)
            }
            openInternal()
        }
    }

    fun getInstalledBundleVersion(): String? {
        synchronized(lock) {
            val target = dbFile()
            return if (target.exists()) readVersionFromFile(target) else null
        }
    }

    fun replaceDatabaseFile(validatedIncoming: File) {
        synchronized(lock) {
            val target = dbFile()
            target.parentFile?.mkdirs()
            closeInternal()
            val backup = File(target.parentFile, "$DB_FILENAME.bak")
            if (backup.exists()) backup.delete()
            if (target.exists()) target.renameTo(backup)
            val moved = validatedIncoming.renameTo(target)
            if (!moved) {
                validatedIncoming.copyTo(target, overwrite = true)
                validatedIncoming.delete()
            }
            try {
                openInternal()
                if (backup.exists()) backup.delete()
            } catch (e: Exception) {
                closeInternal()
                if (backup.exists()) {
                    target.delete()
                    backup.renameTo(target)
                    openInternal()
                }
                throw e
            }
        }
    }

    private fun readAssetBundleVersion(): String? {
        return try {
            val raw = context.assets.open(ASSET_MANIFEST).bufferedReader().use { it.readText() }
            JSONObject(raw).optString("bundle_version").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    private fun readVersionFromFile(file: File): String? {
        return try {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { ro ->
                ro.rawQuery("SELECT value FROM meta WHERE key = 'bundle_version' LIMIT 1", null).use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun unpackAssetAtomically(target: File) {
        val tmp = File(target.parentFile, "$DB_FILENAME.unpack.tmp")
        if (tmp.exists()) tmp.delete()
        // AAPT2 strips .gz and stores assets/varna_mobile.sqlite already gunzipped inside the APK.
        val assetsList = context.assets.list("").orEmpty().toSet()
        when {
            ASSET_SQLITE in assetsList -> {
                context.assets.open(ASSET_SQLITE).use { raw ->
                    FileOutputStream(tmp).use { out ->
                        raw.copyTo(out, bufferSize = 32 * 1024)
                    }
                }
            }
            ASSET_SQLITE_GZ in assetsList -> {
                context.assets.open(ASSET_SQLITE_GZ).use { raw ->
                    GZIPInputStream(raw).use { gz ->
                        FileOutputStream(tmp).use { out ->
                            gz.copyTo(out, bufferSize = 32 * 1024)
                        }
                    }
                }
            }
            else -> throw IllegalStateException("Липсва вградената база данни ($ASSET_SQLITE / $ASSET_SQLITE_GZ) в assets/.")
        }
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    private fun openInternal() {
        if (db?.isOpen == true) return
        db = SQLiteDatabase.openDatabase(dbFile().path, null, SQLiteDatabase.OPEN_READONLY)
    }

    private fun closeInternal() {
        try {
            db?.close()
        } catch (_: Exception) {
        } finally {
            db = null
        }
    }

    private fun <T> withDb(block: (SQLiteDatabase) -> T): T {
        synchronized(lock) {
            if (db == null || db?.isOpen != true) {
                ensureInstalled()
            }
            return block(requireNotNull(db))
        }
    }

    override fun loadMeta(): BundleMeta = withDb { database ->
        val map = mutableMapOf<String, String>()
        database.rawQuery("SELECT key, value FROM meta", null).use { c ->
            while (c.moveToNext()) map[c.getString(0)] = c.getString(1)
        }
        fun count(table: String): Int =
            database.rawQuery("SELECT COUNT(*) FROM $table", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }

        BundleMeta(
            schemaVersion = map["schema_version"]?.toIntOrNull() ?: SCHEMA_VERSION,
            bundleVersion = map["bundle_version"] ?: "offline",
            generatedAt = map["generated_at"] ?: "",
            city = map["city"] ?: "Варна",
            shopsCount = count("shops"),
            brochuresCount = count("brochures"),
            storesCount = count("stores"),
            offersCount = count("offers"),
            variantsCount = count("offer_variants"),
        )
    }

    override fun loadShops(): List<ShopInfo> = withDb { database ->
        val out = mutableListOf<ShopInfo>()
        database.rawQuery(
            "SELECT slug, name, sector, website, in_varna, varna_stores_count, offers_count FROM shops ORDER BY offers_count DESC",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ShopInfo(
                        slug = c.getString(0),
                        name = c.getString(1),
                        sector = c.getString(2),
                        website = c.getString(3),
                        inVarna = c.getInt(4) == 1,
                        varnaStoresCount = c.getInt(5),
                        offersCount = c.getInt(6),
                    ),
                )
            }
        }
        out
    }

    override fun loadBrochures(): List<BrochureInfo> = withDb { database ->
        val out = mutableListOf<BrochureInfo>()
        database.rawQuery(
            "SELECT id, shop_slug, shop_name, title, valid_from, valid_until, pages, format, extraction_method, url, offers_linked FROM brochures ORDER BY offers_linked DESC, pages DESC",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    BrochureInfo(
                        id = c.getString(0),
                        shopSlug = c.getString(1),
                        shopName = c.getString(2),
                        title = c.getString(3),
                        validFrom = c.getString(4),
                        validUntil = c.getString(5),
                        pages = c.getInt(6),
                        format = c.getString(7),
                        extractionMethod = c.getString(8),
                        url = c.getString(9),
                        offersLinked = c.getInt(10),
                    ),
                )
            }
        }
        out
    }

    override fun loadStoresByShop(): Map<String, List<StoreBranch>> = withDb { database ->
        val grouped = linkedMapOf<String, MutableList<StoreBranch>>()
        database.rawQuery(
            "SELECT id, shop_slug, shop_name, store_name, address, city, lat, lon, source FROM stores ORDER BY shop_slug, id",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val branch = StoreBranch(
                    id = c.getLong(0),
                    shopSlug = c.getString(1),
                    shopName = c.getString(2),
                    storeName = c.getString(3),
                    address = c.getString(4),
                    city = c.getString(5),
                    lat = c.getDouble(6),
                    lon = c.getDouble(7),
                    source = c.getString(8),
                )
                grouped.getOrPut(branch.shopSlug) { mutableListOf() }.add(branch)
            }
        }
        grouped
    }

    override fun loadFuelProfiles(): Map<String, FuelProfile> = withDb { database ->
        val out = linkedMapOf<String, FuelProfile>()
        try {
            database.rawQuery(
                "SELECT fuel_type, label, unit, price_eur, default_consumption, mode, fixed_cost_eur, speed_kmh, source FROM fuel_prices",
                null,
            ).use { c ->
                while (c.moveToNext()) {
                    val key = c.getString(0)
                    out[key] = FuelProfile(
                        fuelType = key,
                        label = c.getString(1),
                        unit = c.getString(2),
                        priceEur = c.getDouble(3),
                        defaultConsumption = c.getDouble(4),
                        mode = c.getString(5),
                        fixedCostEur = c.getDouble(6),
                        speedKmh = c.getDouble(7),
                        source = c.getString(8),
                    )
                }
            }
        } catch (_: SQLiteException) {
            return@withDb DEFAULT_FUEL_PROFILES
        }
        if (out.isEmpty()) DEFAULT_FUEL_PROFILES else out
    }

    override fun loadCategories(): List<String> = withDb { database ->
        val out = mutableListOf<String>()
        database.rawQuery(
            "SELECT DISTINCT category_group FROM offers ORDER BY category_group ASC",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val cat = c.getString(0)
                if (!cat.isNullOrBlank()) out.add(cat)
            }
        }
        out
    }

    fun loadCategoryCounts(): Map<String, Int> = withDb { database ->
        val out = linkedMapOf<String, Int>()
        database.rawQuery(
            "SELECT category_group, COUNT(*) FROM offers GROUP BY category_group ORDER BY category_group ASC",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val cat = c.getString(0)
                if (!cat.isNullOrBlank()) out[cat] = c.getInt(1)
            }
        }
        out
    }

    override fun queryOffers(
        search: String,
        category: String?,
        shopSlug: String?,
        sortBy: OfferSort,
        limit: Int,
    ): List<OfferCard> = withDb { database ->
        val orderSql = when (sortBy) {
            OfferSort.DISCOUNT_DESC -> "o.discount_pct DESC, o.savings_eur DESC, o.promo_price_eur ASC"
            OfferSort.SAVINGS_DESC -> "o.savings_eur DESC, o.discount_pct DESC, o.promo_price_eur ASC"
            OfferSort.PRICE_ASC -> "o.promo_price_eur ASC, o.discount_pct DESC"
        }
        val whereParts = mutableListOf<String>()
        val args = mutableListOf<String>()

        if (!category.isNullOrBlank()) {
            whereParts.add("o.category_group = ?")
            args.add(category)
        }
        if (!shopSlug.isNullOrBlank()) {
            whereParts.add("o.shop_slug = ?")
            args.add(shopSlug)
        }

        val cleanQuery = search.trim()
        if (cleanQuery.isNotEmpty()) {
            val tokens = cleanQuery.split(TOKEN_REGEX).filter { it.isNotBlank() }
            if (tokens.isNotEmpty()) {
                val ftsMatch = tokens.joinToString(" ") { "\"$it\"*" }
                val ftsWhere = (listOf("offers_fts MATCH ?") + whereParts).joinToString(" AND ")
                val ftsArgs = (listOf(ftsMatch) + args).toTypedArray()
                val ftsSql = """
                    SELECT o.* FROM offers o
                    JOIN offers_fts f ON o.id = f.id
                    WHERE $ftsWhere
                    ORDER BY $orderSql
                    LIMIT $limit
                """.trimIndent()
                try {
                    return@withDb readOffers(database.rawQuery(ftsSql, ftsArgs))
                } catch (_: SQLiteException) {
                    // Fallback for devices/builds without FTS5: filter in Kotlin (Unicode-safe Cyrillic lowercase!)
                }
            }
            val whereSql = if (whereParts.isNotEmpty()) "WHERE " + whereParts.joinToString(" AND ") else ""
            val fallbackRows = readOffers(database.rawQuery("SELECT o.* FROM offers o $whereSql ORDER BY $orderSql", args.toTypedArray()))
            val qLow = cleanQuery.lowercase()
            return@withDb fallbackRows.filter { off ->
                off.productName.lowercase().contains(qLow) ||
                    off.shopName.lowercase().contains(qLow) ||
                    off.categoryGroup.lowercase().contains(qLow) ||
                    off.categoryDetail.lowercase().contains(qLow) ||
                    off.brandCanonical.lowercase().contains(qLow)
            }.take(limit)
        }

        val whereSql = if (whereParts.isNotEmpty()) "WHERE " + whereParts.joinToString(" AND ") else ""
        readOffers(database.rawQuery("SELECT o.* FROM offers o $whereSql ORDER BY $orderSql LIMIT $limit", args.toTypedArray()))
    }

    override fun loadTopPerCategory(): List<OfferCard> = withDb { database ->
        val seen = mutableSetOf<String>()
        val winners = mutableListOf<OfferCard>()
        database.rawQuery(
            "SELECT * FROM offers ORDER BY discount_pct DESC, savings_eur DESC, promo_price_eur ASC",
            null,
        ).use { c ->
            val cols = columnIndices(c)
            while (c.moveToNext()) {
                val cat = c.getString(cols.categoryGroup)
                if (seen.add(cat)) {
                    winners.add(mapOffer(c, cols))
                }
            }
        }
        winners
    }

    override fun loadVariants(familyId: String): List<OfferVariant> = withDb { database ->
        val out = mutableListOf<OfferVariant>()
        database.rawQuery(
            """
            SELECT id, family_id, shop_slug, product_name, variant_label,
                   promo_price_eur, regular_price_eur, discount_pct, savings_eur,
                   unit_price_label, product_url, source_route
            FROM offer_variants
            WHERE family_id = ?
            ORDER BY promo_price_eur ASC, variant_label ASC
            """.trimIndent(),
            arrayOf(familyId),
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    OfferVariant(
                        id = c.getString(0),
                        familyId = c.getString(1),
                        shopSlug = c.getString(2),
                        productName = c.getString(3),
                        variantLabel = c.getString(4),
                        promoPriceEur = c.getDouble(5),
                        regularPriceEur = if (c.isNull(6)) null else c.getDouble(6),
                        discountPct = c.getDouble(7),
                        savingsEur = c.getDouble(8),
                        unitPriceLabel = c.getString(9),
                        productUrl = c.getString(10),
                        sourceRoute = c.getString(11),
                    ),
                )
            }
        }
        out
    }

    override fun loadOffersByIds(ids: Collection<String>): List<OfferCard> = withDb { database ->
        if (ids.isEmpty()) return@withDb emptyList()
        val idList = ids.toList()
        val results = mutableListOf<OfferCard>()
        idList.chunked(400).forEach { chunk ->
            val ph = chunk.joinToString(",") { "?" }
            results.addAll(
                readOffers(
                    database.rawQuery("SELECT * FROM offers WHERE id IN ($ph)", chunk.toTypedArray()),
                ),
            )
        }
        results
    }

    private fun readOffers(cursor: Cursor): List<OfferCard> {
        cursor.use { c ->
            val out = mutableListOf<OfferCard>()
            val cols = columnIndices(c)
            while (c.moveToNext()) {
                out.add(mapOffer(c, cols))
            }
            return out
        }
    }

    private data class OfferCols(
        val id: Int,
        val shopSlug: Int,
        val shopName: Int,
        val productName: Int,
        val brandCanonical: Int,
        val categoryGroup: Int,
        val categoryDetail: Int,
        val promoPriceEur: Int,
        val regularPriceEur: Int,
        val marketBaselineEur: Int,
        val discountPct: Int,
        val savingsEur: Int,
        val packQty: Int,
        val packUnit: Int,
        val unitPriceEur: Int,
        val unitPriceLabel: Int,
        val familyId: Int,
        val variantCount: Int,
        val validFrom: Int,
        val validUntil: Int,
        val brochureTitle: Int,
        val sourceRoute: Int,
        val sourcesJson: Int,
        val productUrl: Int,
        val city: Int,
        val varnaStoreCount: Int,
        val loyaltyRequired: Int,
    )

    private fun columnIndices(c: Cursor) = OfferCols(
        id = c.getColumnIndexOrThrow("id"),
        shopSlug = c.getColumnIndexOrThrow("shop_slug"),
        shopName = c.getColumnIndexOrThrow("shop_name"),
        productName = c.getColumnIndexOrThrow("product_name"),
        brandCanonical = c.getColumnIndexOrThrow("brand_canonical"),
        categoryGroup = c.getColumnIndexOrThrow("category_group"),
        categoryDetail = c.getColumnIndexOrThrow("category_detail"),
        promoPriceEur = c.getColumnIndexOrThrow("promo_price_eur"),
        regularPriceEur = c.getColumnIndexOrThrow("regular_price_eur"),
        marketBaselineEur = c.getColumnIndexOrThrow("market_baseline_eur"),
        discountPct = c.getColumnIndexOrThrow("discount_pct"),
        savingsEur = c.getColumnIndexOrThrow("savings_eur"),
        packQty = c.getColumnIndexOrThrow("pack_qty"),
        packUnit = c.getColumnIndexOrThrow("pack_unit"),
        unitPriceEur = c.getColumnIndexOrThrow("unit_price_eur"),
        unitPriceLabel = c.getColumnIndexOrThrow("unit_price_label"),
        familyId = c.getColumnIndexOrThrow("family_id"),
        variantCount = c.getColumnIndexOrThrow("variant_count"),
        validFrom = c.getColumnIndexOrThrow("valid_from"),
        validUntil = c.getColumnIndexOrThrow("valid_until"),
        brochureTitle = c.getColumnIndexOrThrow("brochure_title"),
        sourceRoute = c.getColumnIndexOrThrow("source_route"),
        sourcesJson = c.getColumnIndexOrThrow("sources_json"),
        productUrl = c.getColumnIndexOrThrow("product_url"),
        city = c.getColumnIndexOrThrow("city"),
        varnaStoreCount = c.getColumnIndexOrThrow("varna_store_count"),
        loyaltyRequired = c.getColumnIndexOrThrow("loyalty_required"),
    )

    private fun mapOffer(c: Cursor, cols: OfferCols): OfferCard {
        val sources = parseSources(c.getString(cols.sourcesJson))
        return OfferCard(
            id = c.getString(cols.id),
            shopSlug = c.getString(cols.shopSlug),
            shopName = c.getString(cols.shopName),
            productName = c.getString(cols.productName),
            brandCanonical = c.getString(cols.brandCanonical) ?: "",
            categoryGroup = c.getString(cols.categoryGroup) ?: "",
            categoryDetail = c.getString(cols.categoryDetail) ?: "",
            promoPriceEur = c.getDouble(cols.promoPriceEur),
            regularPriceEur = if (c.isNull(cols.regularPriceEur)) null else c.getDouble(cols.regularPriceEur),
            marketBaselineEur = if (c.isNull(cols.marketBaselineEur)) null else c.getDouble(cols.marketBaselineEur),
            discountPct = c.getDouble(cols.discountPct),
            savingsEur = c.getDouble(cols.savingsEur),
            packQty = if (c.isNull(cols.packQty)) null else c.getDouble(cols.packQty),
            packUnit = c.getString(cols.packUnit) ?: "",
            unitPriceEur = if (c.isNull(cols.unitPriceEur)) null else c.getDouble(cols.unitPriceEur),
            unitPriceLabel = c.getString(cols.unitPriceLabel) ?: "",
            familyId = c.getString(cols.familyId) ?: "",
            variantCount = c.getInt(cols.variantCount).coerceAtLeast(1),
            validFrom = c.getString(cols.validFrom) ?: "",
            validUntil = c.getString(cols.validUntil) ?: "",
            brochureTitle = c.getString(cols.brochureTitle) ?: "",
            sourceRoute = c.getString(cols.sourceRoute) ?: "",
            sources = sources,
            productUrl = c.getString(cols.productUrl) ?: "",
            city = c.getString(cols.city) ?: "Варна",
            varnaStoreCount = c.getInt(cols.varnaStoreCount),
            loyaltyRequired = c.getInt(cols.loyaltyRequired) == 1,
        )
    }

    private fun parseSources(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { idx ->
                val raw = arr.optString(idx)
                raw.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
