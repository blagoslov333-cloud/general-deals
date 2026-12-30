package bg.blagoslov333.offers.ui

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import bg.blagoslov333.core.model.AppTab
import bg.blagoslov333.core.model.BasketEntry
import bg.blagoslov333.core.model.BrochureInfo
import bg.blagoslov333.core.model.BundleMeta
import bg.blagoslov333.core.model.DEFAULT_FUEL_PROFILES
import bg.blagoslov333.core.model.DismissMode
import bg.blagoslov333.core.model.FuelProfile
import bg.blagoslov333.core.model.HiddenOfferRule
import bg.blagoslov333.core.model.OfferCard
import bg.blagoslov333.core.model.OfferSort
import bg.blagoslov333.core.model.OfferVariant
import bg.blagoslov333.core.model.PersonalProfileStats
import bg.blagoslov333.core.model.PriceHistoryReport
import bg.blagoslov333.core.model.RouteResult
import bg.blagoslov333.core.model.ShopInfo
import bg.blagoslov333.core.model.ShoppingTripRecord
import bg.blagoslov333.core.model.StoreBranch
import bg.blagoslov333.core.model.SyncStatus
import bg.blagoslov333.core.model.TransportConfig
import bg.blagoslov333.core.model.VARNA_PRESETS
import bg.blagoslov333.core.model.WatchlistMatch
import bg.blagoslov333.core.routing.RouteOptimizer
import bg.blagoslov333.offers.data.CatalogDatabase
import bg.blagoslov333.offers.data.UserStateStore
import bg.blagoslov333.offers.feature.LocalPriceAlertEngine
import bg.blagoslov333.offers.feature.StubPaddleOcrScanner
import bg.blagoslov333.offers.location.LocationHelper
import bg.blagoslov333.offers.sync.BundleSyncManager
import bg.blagoslov333.offers.sync.CatalogSyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Immutable
data class MainUiState(
    val isLoading: Boolean = true,
    val activeTab: AppTab = AppTab.OFFERS,
    val meta: BundleMeta? = null,
    val shops: List<ShopInfo> = emptyList(),
    val categories: List<String> = emptyList(),
    val categoryCounts: Map<String, Int> = emptyMap(),
    val brochures: List<BrochureInfo> = emptyList(),
    val topPerCategory: List<OfferCard> = emptyList(),
    val offers: List<OfferCard> = emptyList(),
    val fuelProfiles: Map<String, FuelProfile> = DEFAULT_FUEL_PROFILES,
    val searchQuery: String = "",
    val selectedCategory: String? = null,
    val selectedShopSlug: String? = null,
    val sortBy: OfferSort = OfferSort.DISCOUNT_DESC,
    val basket: Map<String, BasketEntry> = emptyMap(),
    val hiddenRules: List<HiddenOfferRule> = emptyList(),
    val hiddenKeys: Set<String> = emptySet(),
    val transportConfig: TransportConfig = TransportConfig(),
    val selectedPresetId: String = "varna_center",
    val usingGps: Boolean = false,
    val gpsLoading: Boolean = false,
    val locationLabel: String = "Варна — Център (Катедрала)",
    val startLat: Double = 43.2047,
    val startLon: Double = 27.9105,
    val routeResult: RouteResult? = null,
    val variantSheetOffer: OfferCard? = null,
    val variantSheetItems: List<OfferVariant> = emptyList(),
    val variantSheetLoading: Boolean = false,
    val priceHistoryReport: PriceHistoryReport? = null,
    val priceHistoryLoading: Boolean = false,
    val syncUrl: String = UserStateStore.DEFAULT_SYNC_MANIFEST_URL,
    val syncStatus: SyncStatus = SyncStatus(),
    val watchlistMatches: List<WatchlistMatch> = emptyList(),
    val profileStats: PersonalProfileStats = PersonalProfileStats(),
    val trips: List<ShoppingTripRecord> = emptyList(),
    val ocrEngineName: String = "",
)

sealed interface MainUiEffect {
    data class OpenUrl(val url: String) : MainUiEffect
    data class ShareText(val title: String, val text: String) : MainUiEffect
    data class ShowMessage(val text: String) : MainUiEffect
    data class ShowUndoDismiss(val message: String, val itemKey: String) : MainUiEffect
    data object RequestLocationPermission : MainUiEffect
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val catalogDb = CatalogDatabase(application)
    private val userStore = UserStateStore(application)
    private val syncManager = BundleSyncManager(application, catalogDb)
    private val alertEngine = LocalPriceAlertEngine(catalogDb)
    private val ocrScanner = StubPaddleOcrScanner()

    private var storesByShop: Map<String, List<StoreBranch>> = emptyMap()
    private var searchJob: Job? = null
    private var routeJob: Job? = null

    private val _uiState = MutableStateFlow(MainUiState(ocrEngineName = ocrScanner.engineName))
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _effects = Channel<MainUiEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    init {
        loadInitialData()
    }

    private fun isHidden(offer: OfferCard, hiddenKeys: Set<String>, basketIds: Set<String>): Boolean {
        if (offer.id in basketIds) return false
        val key = UserStateStore.offerItemKey(offer)
        return key in hiddenKeys || offer.id in hiddenKeys
    }

    private fun loadInitialData() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                catalogDb.ensureInstalled()
                val meta = catalogDb.loadMeta()
                // Record daily price observations once per catalog bundle version (powers Price History!)
                if (userStore.getLastObservedBundleVersion() != meta.bundleVersion) {
                    val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                    val allOffers = catalogDb.queryOffers(limit = 5000)
                    userStore.recordPriceObservations(meta.bundleVersion, allOffers, todayIso)
                }
                val shops = catalogDb.loadShops()
                val cats = catalogDb.loadCategories()
                val catCounts = catalogDb.loadCategoryCounts()
                val brochures = catalogDb.loadBrochures()
                val fuels = catalogDb.loadFuelProfiles()
                val stores = catalogDb.loadStoresByShop()
                val basket = userStore.loadBasket()
                val hiddenRules = userStore.loadActiveHiddenRules()
                val hiddenKeys = hiddenRules.map { it.itemKey }.toSet()
                val top = catalogDb.loadTopPerCategory().filterNot { isHidden(it, hiddenKeys, basket.keys) }
                val offers = catalogDb.queryOffers(limit = 320).filterNot { isHidden(it, hiddenKeys, basket.keys) }
                val transCfg = userStore.loadTransportConfig()
                val presetId = userStore.loadPresetId()
                val preset = VARNA_PRESETS.firstOrNull { it.id == presetId } ?: VARNA_PRESETS.first()
                val syncUrl = userStore.loadSyncUrl()
                val lastAt = userStore.loadLastSyncAt()
                val lastMsg = userStore.loadLastSyncMessage()
                val watchlist = alertEngine.evaluateWatchlist(userStore.loadWatchlist())
                val stats = userStore.loadProfileStats()
                val trips = userStore.loadTrips()
                CatalogSnapshot(
                    meta, shops, cats, catCounts, brochures, top, fuels, stores, offers,
                    basket, hiddenRules, hiddenKeys, transCfg, preset.id, preset.label,
                    preset.lat, preset.lon, syncUrl, lastAt, lastMsg, watchlist, stats, trips,
                )
            }
            storesByShop = loaded.stores
            _uiState.update {
                it.copy(
                    isLoading = false,
                    meta = loaded.meta,
                    shops = loaded.shops,
                    categories = loaded.cats,
                    categoryCounts = loaded.catCounts,
                    brochures = loaded.brochures,
                    topPerCategory = loaded.top,
                    fuelProfiles = loaded.fuels,
                    offers = loaded.offers,
                    basket = loaded.basket,
                    hiddenRules = loaded.hiddenRules,
                    hiddenKeys = loaded.hiddenKeys,
                    transportConfig = loaded.transCfg,
                    selectedPresetId = loaded.presetId,
                    locationLabel = loaded.presetLabel,
                    startLat = loaded.lat,
                    startLon = loaded.lon,
                    syncUrl = loaded.syncUrl,
                    syncStatus = SyncStatus(
                        bundleVersion = loaded.meta.bundleVersion,
                        lastSyncedAt = loaded.lastSyncAt,
                        lastMessage = loaded.lastSyncMessage,
                    ),
                    watchlistMatches = loaded.watchlist,
                    profileStats = loaded.stats,
                    trips = loaded.trips,
                )
            }
            CatalogSyncWorker.scheduleIfConfigured(getApplication(), loaded.syncUrl)
            recomputeRoute()
            // Auto-fetch GPS silently on startup if permission is already granted
            if (LocationHelper.hasLocationPermission(getApplication())) {
                fetchDeviceGpsInternal(silent = true)
            }
        }
    }

    private data class CatalogSnapshot(
        val meta: BundleMeta,
        val shops: List<ShopInfo>,
        val cats: List<String>,
        val catCounts: Map<String, Int>,
        val brochures: List<BrochureInfo>,
        val top: List<OfferCard>,
        val fuels: Map<String, FuelProfile>,
        val stores: Map<String, List<StoreBranch>>,
        val offers: List<OfferCard>,
        val basket: Map<String, BasketEntry>,
        val hiddenRules: List<HiddenOfferRule>,
        val hiddenKeys: Set<String>,
        val transCfg: TransportConfig,
        val presetId: String,
        val presetLabel: String,
        val lat: Double,
        val lon: Double,
        val syncUrl: String,
        val lastSyncAt: String,
        val lastSyncMessage: String,
        val watchlist: List<WatchlistMatch>,
        val stats: PersonalProfileStats,
        val trips: List<ShoppingTripRecord>,
    )

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == AppTab.ROUTE) {
            autoAcquireGpsIfNeeded()
        }
    }

    private fun autoAcquireGpsIfNeeded() {
        val st = _uiState.value
        if (st.usingGps || st.gpsLoading) return
        val ctx = getApplication<Application>()
        if (LocationHelper.hasLocationPermission(ctx)) {
            viewModelScope.launch { fetchDeviceGpsInternal(silent = true) }
        } else if (!userStore.hasAutoPromptedGps()) {
            viewModelScope.launch {
                withContext(Dispatchers.IO) { userStore.markAutoPromptedGps() }
                _effects.send(MainUiEffect.RequestLocationPermission)
            }
        }
    }

    fun onSearchChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(150)
            refreshOffers()
        }
    }

    fun selectCategory(category: String?) {
        _uiState.update { it.copy(selectedCategory = category) }
        viewModelScope.launch { refreshOffers() }
    }

    fun selectShop(shopSlug: String?) {
        _uiState.update { it.copy(selectedShopSlug = shopSlug) }
        viewModelScope.launch { refreshOffers() }
    }

    fun selectSort(sort: OfferSort) {
        _uiState.update { it.copy(sortBy = sort) }
        viewModelScope.launch { refreshOffers() }
    }

    fun clearFilters() {
        _uiState.update { it.copy(selectedCategory = null, selectedShopSlug = null, searchQuery = "") }
        viewModelScope.launch { refreshOffers() }
    }

    private suspend fun refreshOffers() {
        val st = _uiState.value
        val (filteredOffers, filteredTop) = withContext(Dispatchers.IO) {
            val rules = userStore.loadActiveHiddenRules()
            val hKeys = rules.map { it.itemKey }.toSet()
            val raw = catalogDb.queryOffers(
                search = st.searchQuery,
                category = st.selectedCategory,
                shopSlug = st.selectedShopSlug,
                sortBy = st.sortBy,
                limit = 320,
            )
            val top = catalogDb.loadTopPerCategory().filterNot { isHidden(it, hKeys, st.basket.keys) }
            raw.filterNot { isHidden(it, hKeys, st.basket.keys) } to top
        }
        _uiState.update { it.copy(offers = filteredOffers, topPerCategory = filteredTop) }
    }

    // --- Swipe Left / Right Dismiss & Restore ---

    fun dismissOffer(offer: OfferCard, mode: DismissMode) {
        if (offer.id in _uiState.value.basket) return
        viewModelScope.launch {
            val (rule, updatedRules) = withContext(Dispatchers.IO) {
                val created = userStore.hideOffer(offer, mode)
                created to userStore.loadActiveHiddenRules()
            }
            val newKeys = updatedRules.map { it.itemKey }.toSet()
            _uiState.update { st ->
                st.copy(
                    hiddenRules = updatedRules,
                    hiddenKeys = newKeys,
                    offers = st.offers.filterNot { isHidden(it, newKeys, st.basket.keys) },
                    topPerCategory = st.topPerCategory.filterNot { isHidden(it, newKeys, st.basket.keys) },
                )
            }
            val msg = if (mode == DismissMode.PERMANENT) {
                "Скрито: ${offer.productName.take(36)}"
            } else {
                "Отложено за 7 дни: ${offer.productName.take(32)}"
            }
            _effects.send(MainUiEffect.ShowUndoDismiss(msg, rule.itemKey))
        }
    }

    fun restoreHiddenOffer(itemKey: String) {
        viewModelScope.launch {
            val updatedRules = withContext(Dispatchers.IO) {
                userStore.unhideOffer(itemKey)
                userStore.loadActiveHiddenRules()
            }
            val newKeys = updatedRules.map { it.itemKey }.toSet()
            _uiState.update { it.copy(hiddenRules = updatedRules, hiddenKeys = newKeys) }
            refreshOffers()
        }
    }

    fun restoreAllHiddenOffers() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { userStore.clearAllHiddenOffers() }
            _uiState.update { it.copy(hiddenRules = emptyList(), hiddenKeys = emptySet()) }
            refreshOffers()
            _effects.send(MainUiEffect.ShowMessage("Всички скрити продукти са възстановени."))
        }
    }

    // --- Long-Press Offer Context Menu Actions ---

    fun addOfferToWatchlist(offer: OfferCard) {
        val keyword = UserStateStore.conciseProductKeyword(offer)
        viewModelScope.launch {
            val matches = withContext(Dispatchers.IO) {
                userStore.addWatchlist(keyword, null)
                alertEngine.evaluateWatchlist(userStore.loadWatchlist())
            }
            _uiState.update { it.copy(watchlistMatches = matches) }
            _effects.send(MainUiEffect.ShowMessage("Добавено в наблюдавани: $keyword"))
        }
    }

    fun openPriceHistory(offer: OfferCard) {
        _uiState.update {
            it.copy(
                priceHistoryReport = PriceHistoryReport(offer, emptyList(), emptyList()),
                priceHistoryLoading = true,
            )
        }
        viewModelScope.launch {
            val report = withContext(Dispatchers.IO) {
                val pKey = UserStateStore.offerItemKey(offer)
                val history = userStore.loadPriceHistory(pKey, offer.shopSlug)
                val searchToken = offer.brandCanonical.takeIf { it.length >= 3 }
                    ?: UserStateStore.conciseProductKeyword(offer).split(" ").take(2).joinToString(" ")
                val comparisons = if (searchToken.length >= 2) {
                    catalogDb.queryOffers(search = searchToken, sortBy = OfferSort.PRICE_ASC, limit = 16)
                        .filter { it.id != offer.id }
                        .distinctBy { it.shopSlug }
                        .take(8)
                } else emptyList()
                PriceHistoryReport(offer = offer, history = history, storeComparisons = comparisons)
            }
            _uiState.update { it.copy(priceHistoryReport = report, priceHistoryLoading = false) }
        }
    }

    fun closePriceHistory() {
        _uiState.update { it.copy(priceHistoryReport = null, priceHistoryLoading = false) }
    }

    fun shareOffer(offer: OfferCard) {
        val discountPart = if (offer.discountPct >= 1.0) " (${formatDiscount(offer.discountPct)})" else ""
        val text = buildString {
            appendLine("${offer.productName} — ${offer.shopName}")
            appendLine("Цена: ${formatEur(offer.promoPriceEur)} (${formatBgn(offer.promoPriceEur)})$discountPart")
            if (offer.validUntil.isNotBlank()) appendLine("Валидно до: ${offer.validUntil}")
            if (offer.productUrl.isNotBlank()) appendLine(offer.productUrl)
            append("Споделено от General Deals")
        }
        viewModelScope.launch {
            _effects.send(MainUiEffect.ShareText("General Deals — ${offer.shopName}", text))
        }
    }

    // --- Basket & Automatic Purchase Tracking ---

    fun toggleBasket(offerId: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                userStore.toggleBasket(offerId)
                userStore.loadBasket()
            }
            _uiState.update { it.copy(basket = updated) }
            recomputeRoute()
        }
    }

    fun toggleCheckedInStore(offerId: String) {
        val wasChecked = _uiState.value.basket[offerId]?.checkedInStore ?: false
        val newChecked = !wasChecked
        viewModelScope.launch {
            val (updatedBasket, updatedWatchlist, updatedStats) = withContext(Dispatchers.IO) {
                userStore.setCheckedInStore(offerId, newChecked)
                if (newChecked) {
                    val offer = catalogDb.loadOffersByIds(listOf(offerId)).firstOrNull()
                    if (offer != null) {
                        userStore.recordItemBought(offer)
                    }
                }
                Triple(
                    userStore.loadBasket(),
                    alertEngine.evaluateWatchlist(userStore.loadWatchlist()),
                    userStore.loadProfileStats(),
                )
            }
            _uiState.update {
                it.copy(
                    basket = updatedBasket,
                    watchlistMatches = updatedWatchlist,
                    profileStats = updatedStats,
                )
            }
        }
    }

    fun completeShoppingTrip() {
        val st = _uiState.value
        val route = st.routeResult ?: return
        val allRouteItems = route.stops.flatMap { it.items }
        val checkedItems = allRouteItems.filter { st.basket[it.id]?.checkedInStore == true }
        val boughtItems = if (checkedItems.isNotEmpty()) checkedItems else allRouteItems
        if (boughtItems.isEmpty()) return

        val shopsSummary = route.stops
            .filter { stop -> stop.items.any { item -> boughtItems.any { it.id == item.id } } }
            .joinToString(", ") { it.shopName }
        val promoSum = boughtItems.sumOf { it.promoPriceEur }
        val grossSav = boughtItems.sumOf { it.savingsEur }
        val netSav = (grossSav - route.tripCostEur).coerceAtLeast(0.0)

        viewModelScope.launch {
            val (basketAfter, watchAfter, statsAfter, tripsAfter) = withContext(Dispatchers.IO) {
                userStore.recordCompletedTrip(
                    shopsSummary = shopsSummary,
                    items = boughtItems,
                    promoTotalEur = promoSum,
                    netSavingsEur = netSav,
                    distanceKm = route.totalDistanceKm,
                )
                userStore.removeBasketIds(boughtItems.map { it.id })
                Quad(
                    userStore.loadBasket(),
                    alertEngine.evaluateWatchlist(userStore.loadWatchlist()),
                    userStore.loadProfileStats(),
                    userStore.loadTrips(),
                )
            }
            _uiState.update {
                it.copy(
                    basket = basketAfter,
                    watchlistMatches = watchAfter,
                    profileStats = statsAfter,
                    trips = tripsAfter,
                )
            }
            recomputeRoute()
            _effects.send(
                MainUiEffect.ShowMessage(
                    "Записано: ${boughtItems.size} стоки · спестени ${formatEur(netSav)}. Добавени в „Редовни стоки“.",
                ),
            )
        }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    fun clearBasket() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { userStore.clearBasket() }
            _uiState.update { it.copy(basket = emptyMap(), routeResult = null) }
            _effects.send(MainUiEffect.ShowMessage("Кошницата е изчистена."))
        }
    }

    fun loadSampleWeeklyBasket() {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                val top = catalogDb.queryOffers(sortBy = OfferSort.SAVINGS_DESC, limit = 80)
                val picked = mutableListOf<String>()
                val usedShops = mutableSetOf<String>()
                for (off in top) {
                    if (off.shopSlug !in usedShops && off.savingsEur >= 0.5) {
                        picked.add(off.id)
                        usedShops.add(off.shopSlug)
                    }
                    if (picked.size >= 4) break
                }
                val extra = catalogDb.queryOffers(sortBy = OfferSort.DISCOUNT_DESC, limit = 20)
                    .firstOrNull { it.id !in picked && it.categoryGroup.contains("Плодове", ignoreCase = true) }
                    ?: top.firstOrNull { it.id !in picked }
                extra?.let { picked.add(it.id) }
                userStore.addBasketIds(picked)
                userStore.loadBasket()
            }
            _uiState.update { it.copy(basket = updated) }
            recomputeRoute()
            _effects.send(MainUiEffect.ShowMessage("Добавени са 5 примерни топ оферти."))
        }
    }

    fun pruneUnprofitableStops() {
        val route = _uiState.value.routeResult ?: return
        val idsToRemove = route.stops.filter { !it.worthIt }.flatMap { s -> s.items.map { it.id } }
        if (idsToRemove.isEmpty()) return
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                userStore.removeBasketIds(idsToRemove)
                userStore.loadBasket()
            }
            _uiState.update { it.copy(basket = updated) }
            recomputeRoute()
            _effects.send(MainUiEffect.ShowMessage("Премахнати са неизгодните отклонения."))
        }
    }

    // --- Location & Fuel ---

    fun selectPresetLocation(presetId: String) {
        val preset = VARNA_PRESETS.firstOrNull { it.id == presetId } ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { userStore.savePresetId(preset.id) }
            _uiState.update {
                it.copy(
                    selectedPresetId = preset.id,
                    usingGps = false,
                    gpsLoading = false,
                    locationLabel = preset.label,
                    startLat = preset.lat,
                    startLon = preset.lon,
                )
            }
            recomputeRoute()
        }
    }

    fun requestDeviceGps() {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            if (!LocationHelper.hasLocationPermission(ctx)) {
                _effects.send(MainUiEffect.RequestLocationPermission)
                return@launch
            }
            fetchDeviceGpsInternal(silent = false)
        }
    }

    fun onLocationPermissionResult(granted: Boolean) {
        viewModelScope.launch {
            if (granted) {
                fetchDeviceGpsInternal(silent = false)
            } else {
                _effects.send(MainUiEffect.ShowMessage("Можете да изберете квартал във Варна без GPS."))
            }
        }
    }

    private suspend fun fetchDeviceGpsInternal(silent: Boolean) {
        _uiState.update { it.copy(gpsLoading = true) }
        val coords = withContext(Dispatchers.IO) { LocationHelper.getBestLocation(getApplication()) }
        if (coords != null) {
            val nearest = VARNA_PRESETS.minByOrNull {
                RouteOptimizer.haversineKm(coords.lat, coords.lon, it.lat, it.lon)
            }
            val coordStr = String.format(Locale.US, "%.3f, %.3f", coords.lat, coords.lon)
            val prettyLabel = if (nearest != null) {
                "GPS · близо до ${nearest.shortLabel} ($coordStr)"
            } else {
                "GPS ($coordStr)"
            }
            _uiState.update {
                it.copy(
                    usingGps = true,
                    gpsLoading = false,
                    locationLabel = prettyLabel,
                    startLat = coords.lat,
                    startLon = coords.lon,
                )
            }
            recomputeRoute()
            if (!silent) {
                _effects.send(MainUiEffect.ShowMessage("Локацията е обновена: $prettyLabel"))
            }
        } else {
            _uiState.update { it.copy(gpsLoading = false) }
            if (!silent) {
                _effects.send(MainUiEffect.ShowMessage("Неуспешно определяне на GPS — използва се избраният квартал."))
            }
        }
    }

    fun updateFuelType(fuelType: String) {
        val prof = _uiState.value.fuelProfiles[fuelType] ?: return
        val next = _uiState.value.transportConfig.copy(
            fuelType = fuelType,
            consumptionPer100 = prof.defaultConsumption,
            fuelPriceEur = prof.priceEur,
        )
        saveAndApplyTransport(next)
    }

    fun updateConsumption(raw: String) {
        val value = raw.replace(",", ".").toDoubleOrNull()
        val next = _uiState.value.transportConfig.copy(consumptionPer100 = value)
        saveAndApplyTransport(next)
    }

    fun updateFuelPrice(raw: String) {
        val value = raw.replace(",", ".").toDoubleOrNull()
        val next = _uiState.value.transportConfig.copy(fuelPriceEur = value)
        saveAndApplyTransport(next)
    }

    fun updateParking(raw: String) {
        val value = raw.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
        val next = _uiState.value.transportConfig.copy(parkingEur = value)
        saveAndApplyTransport(next)
    }

    fun updateReturnToStart(enabled: Boolean) {
        val next = _uiState.value.transportConfig.copy(returnToStart = enabled)
        saveAndApplyTransport(next)
    }

    private fun saveAndApplyTransport(config: TransportConfig) {
        _uiState.update { it.copy(transportConfig = config) }
        viewModelScope.launch(Dispatchers.IO) { userStore.saveTransportConfig(config) }
        recomputeRoute()
    }

    private fun recomputeRoute() {
        routeJob?.cancel()
        val st = _uiState.value
        val basketIds = st.basket.keys
        if (basketIds.isEmpty()) {
            _uiState.update { it.copy(routeResult = null) }
            return
        }
        routeJob = viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                val offers = catalogDb.loadOffersByIds(basketIds)
                if (offers.isEmpty()) return@withContext null
                RouteOptimizer.optimizeBasketRoute(
                    userLat = st.startLat,
                    userLon = st.startLon,
                    basketOffers = offers,
                    storesByShop = storesByShop,
                    config = st.transportConfig,
                    fuelProfiles = st.fuelProfiles,
                )
            }
            _uiState.update { it.copy(routeResult = result) }
        }
    }

    fun openVariantSheet(offer: OfferCard) {
        _uiState.update {
            it.copy(variantSheetOffer = offer, variantSheetItems = emptyList(), variantSheetLoading = true)
        }
        viewModelScope.launch {
            val variants = withContext(Dispatchers.IO) {
                catalogDb.loadVariants(offer.familyId)
            }
            _uiState.update {
                it.copy(variantSheetItems = variants, variantSheetLoading = false)
            }
        }
    }

    fun closeVariantSheet() {
        _uiState.update {
            it.copy(variantSheetOffer = null, variantSheetItems = emptyList(), variantSheetLoading = false)
        }
    }

    fun openExternalUrl(url: String) {
        viewModelScope.launch {
            if (url.isNotBlank()) _effects.send(MainUiEffect.OpenUrl(url))
        }
    }

    // --- Profile, Watchlist & Sync ---

    fun updateDisplayName(name: String) {
        viewModelScope.launch {
            val stats = withContext(Dispatchers.IO) {
                userStore.saveDisplayName(name)
                userStore.loadProfileStats()
            }
            _uiState.update { it.copy(profileStats = stats) }
        }
    }

    fun updateSyncUrl(url: String) {
        _uiState.update { it.copy(syncUrl = url) }
        viewModelScope.launch(Dispatchers.IO) {
            userStore.saveSyncUrl(url)
            CatalogSyncWorker.scheduleIfConfigured(getApplication(), userStore.loadSyncUrl())
        }
    }

    fun triggerManualSync() {
        val url = _uiState.value.syncUrl.trim().ifBlank { UserStateStore.DEFAULT_SYNC_MANIFEST_URL }
        if (_uiState.value.syncStatus.isSyncing) return
        _uiState.update {
            it.copy(syncStatus = it.syncStatus.copy(isSyncing = true, lastMessage = "Проверка за нови оферти...", isError = false))
        }
        viewModelScope.launch {
            val outcome = syncManager.syncFromUrl(url)
            withContext(Dispatchers.IO) { userStore.saveSyncResult(outcome.timestamp, outcome.message) }
            if (outcome.updated) {
                loadInitialData()
            }
            _uiState.update {
                it.copy(
                    syncStatus = SyncStatus(
                        bundleVersion = outcome.bundleVersion,
                        lastSyncedAt = outcome.timestamp,
                        isSyncing = false,
                        lastMessage = outcome.message,
                        isError = outcome.isError,
                    ),
                )
            }
            _effects.send(MainUiEffect.ShowMessage(outcome.message))
        }
    }

    fun addWatchlistKeyword(keyword: String, maxPriceEur: Double? = null) {
        val clean = keyword.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val matches = withContext(Dispatchers.IO) {
                userStore.addWatchlist(clean, maxPriceEur)
                alertEngine.evaluateWatchlist(userStore.loadWatchlist())
            }
            _uiState.update { it.copy(watchlistMatches = matches) }
        }
    }

    fun removeWatchlistKeyword(keyword: String) {
        viewModelScope.launch {
            val matches = withContext(Dispatchers.IO) {
                userStore.removeWatchlist(keyword)
                alertEngine.evaluateWatchlist(userStore.loadWatchlist())
            }
            _uiState.update { it.copy(watchlistMatches = matches) }
        }
    }
}
