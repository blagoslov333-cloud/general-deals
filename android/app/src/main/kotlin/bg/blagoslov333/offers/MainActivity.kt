package bg.blagoslov333.offers

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import bg.blagoslov333.core.model.AppTab
import bg.blagoslov333.offers.navigation.GoogleMapsLauncher
import bg.blagoslov333.offers.ui.MainUiEffect
import bg.blagoslov333.offers.ui.MainViewModel
import bg.blagoslov333.offers.ui.screens.OffersScreen
import bg.blagoslov333.offers.ui.screens.ProfileScreen
import bg.blagoslov333.offers.ui.screens.RouteScreen
import bg.blagoslov333.offers.ui.theme.BlagoslovTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BlagoslovTheme {
                val vm: MainViewModel = viewModel()
                val state by vm.uiState.collectAsStateWithLifecycle()
                val snackbarHostState = remember { SnackbarHostState() }

                val locationLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions(),
                ) { grants ->
                    val ok = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                        grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
                    vm.onLocationPermissionResult(ok)
                }

                LaunchedEffect(Unit) {
                    vm.effects.collect { effect ->
                        when (effect) {
                            is MainUiEffect.OpenUrl -> {
                                val opened = GoogleMapsLauncher.openUrl(this@MainActivity, effect.url)
                                if (!opened) {
                                    snackbarHostState.showSnackbar("Няма приложение за отваряне на линка.")
                                }
                            }
                            is MainUiEffect.ShareText -> {
                                val shared = GoogleMapsLauncher.shareOfferText(this@MainActivity, effect.title, effect.text)
                                if (!shared) {
                                    snackbarHostState.showSnackbar("Няма приложение за споделяне.")
                                }
                            }
                            is MainUiEffect.ShowMessage -> {
                                snackbarHostState.showSnackbar(effect.text)
                            }
                            is MainUiEffect.ShowUndoDismiss -> {
                                val res = snackbarHostState.showSnackbar(
                                    message = effect.message,
                                    actionLabel = "Отмени",
                                    duration = SnackbarDuration.Short,
                                )
                                if (res == SnackbarResult.ActionPerformed) {
                                    vm.restoreHiddenOffer(effect.itemKey)
                                }
                            }
                            MainUiEffect.RequestLocationPermission -> {
                                locationLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                    ),
                                )
                            }
                        }
                    }
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        NavigationBar {
                            AppTab.entries.forEach { tab ->
                                val badgeCount = if (tab == AppTab.ROUTE) state.basket.size else 0
                                val iconRes = when (tab) {
                                    AppTab.OFFERS -> R.drawable.ic_nav_offers
                                    AppTab.ROUTE -> R.drawable.ic_nav_route
                                    AppTab.PROFILE -> R.drawable.ic_nav_profile
                                }
                                NavigationBarItem(
                                    selected = state.activeTab == tab,
                                    onClick = { vm.selectTab(tab) },
                                    icon = {
                                        if (badgeCount > 0) {
                                            BadgedBox(badge = { Badge { Text(badgeCount.toString()) } }) {
                                                Icon(painterResource(iconRes), contentDescription = tab.titleBg)
                                            }
                                        } else {
                                            Icon(painterResource(iconRes), contentDescription = tab.titleBg)
                                        }
                                    },
                                    label = { Text(tab.titleBg) },
                                )
                            }
                        }
                    },
                ) { innerPadding ->
                    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        when (state.activeTab) {
                            AppTab.OFFERS -> OffersScreen(
                                state = state,
                                onSearchChange = vm::onSearchChange,
                                onSelectCategory = vm::selectCategory,
                                onSelectShop = vm::selectShop,
                                onSelectSort = vm::selectSort,
                                onClearFilters = vm::clearFilters,
                                onToggleBasket = vm::toggleBasket,
                                onDismissOffer = vm::dismissOffer,
                                onAddOfferToWatchlist = vm::addOfferToWatchlist,
                                onOpenPriceHistory = vm::openPriceHistory,
                                onClosePriceHistory = vm::closePriceHistory,
                                onShareOffer = vm::shareOffer,
                                onOpenVariants = vm::openVariantSheet,
                                onCloseVariants = vm::closeVariantSheet,
                                onOpenUrl = vm::openExternalUrl,
                                onGoToRoute = { vm.selectTab(AppTab.ROUTE) },
                            )
                            AppTab.ROUTE -> RouteScreen(
                                state = state,
                                onSelectPreset = vm::selectPresetLocation,
                                onRequestGps = vm::requestDeviceGps,
                                onFuelTypeChange = vm::updateFuelType,
                                onConsumptionChange = vm::updateConsumption,
                                onFuelPriceChange = vm::updateFuelPrice,
                                onParkingChange = vm::updateParking,
                                onReturnToStartChange = vm::updateReturnToStart,
                                onLoadSampleBasket = vm::loadSampleWeeklyBasket,
                                onClearBasket = vm::clearBasket,
                                onPruneUnprofitable = vm::pruneUnprofitableStops,
                                onToggleCheckedInStore = vm::toggleCheckedInStore,
                                onCompleteTrip = vm::completeShoppingTrip,
                                onRemoveFromBasket = vm::toggleBasket,
                                onOpenMaps = vm::openExternalUrl,
                            )
                            AppTab.PROFILE -> ProfileScreen(
                                state = state,
                                onUpdateDisplayName = vm::updateDisplayName,
                                onOpenRouteTab = { vm.selectTab(AppTab.ROUTE) },
                                onSyncUrlChange = vm::updateSyncUrl,
                                onSyncNow = vm::triggerManualSync,
                                onAddWatchlist = vm::addWatchlistKeyword,
                                onRemoveWatchlist = vm::removeWatchlistKeyword,
                                onAddOfferToBasket = vm::toggleBasket,
                                onRestoreHidden = vm::restoreHiddenOffer,
                                onRestoreAllHidden = vm::restoreAllHiddenOffers,
                                onOpenUrl = vm::openExternalUrl,
                            )
                        }
                    }
                }
            }
        }
    }
}
