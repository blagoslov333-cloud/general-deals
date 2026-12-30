package bg.blagoslov333.offers.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import bg.blagoslov333.core.model.StopPlan
import bg.blagoslov333.core.model.VARNA_PRESETS
import bg.blagoslov333.offers.R
import bg.blagoslov333.offers.ui.MainUiState
import bg.blagoslov333.offers.ui.formatBgnDirect
import bg.blagoslov333.offers.ui.formatEur
import bg.blagoslov333.offers.ui.formatEurPerKm
import bg.blagoslov333.offers.ui.formatKm
import java.util.Locale

private enum class RoutePickerSheet {
    NONE,
    LOCATION,
    FUEL,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouteScreen(
    state: MainUiState,
    onSelectPreset: (String) -> Unit,
    onRequestGps: () -> Unit,
    onFuelTypeChange: (String) -> Unit,
    onConsumptionChange: (String) -> Unit,
    onFuelPriceChange: (String) -> Unit,
    onParkingChange: (String) -> Unit,
    onReturnToStartChange: (Boolean) -> Unit,
    onLoadSampleBasket: () -> Unit,
    onClearBasket: () -> Unit,
    onPruneUnprofitable: () -> Unit,
    onToggleCheckedInStore: (String) -> Unit,
    onCompleteTrip: () -> Unit,
    onRemoveFromBasket: (String) -> Unit,
    onOpenMaps: (String) -> Unit,
) {
    val activeProfile = state.fuelProfiles[state.transportConfig.fuelType]
        ?: state.fuelProfiles.values.first()

    var activePicker by remember { mutableStateOf(RoutePickerSheet.NONE) }
    var consText by remember(state.transportConfig.fuelType) {
        mutableStateOf(String.format(Locale.US, "%.1f", state.transportConfig.consumptionPer100 ?: activeProfile.defaultConsumption))
    }
    var priceText by remember(state.transportConfig.fuelType) {
        mutableStateOf(String.format(Locale.US, "%.2f", state.transportConfig.fuelPriceEur ?: activeProfile.priceEur))
    }
    var parkingText by remember {
        mutableStateOf(
            if (state.transportConfig.parkingEur > 0.0) String.format(Locale.US, "%.2f", state.transportConfig.parkingEur) else "",
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Маршрут", fontWeight = FontWeight.Medium) },
            actions = {
                if (state.basket.isNotEmpty()) {
                    TextButton(onClick = onClearBasket) {
                        Text("Изчисти")
                    }
                }
            },
        )
        HorizontalDivider()

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            // Section: Start Location (pure stock Android Settings ListItem)
            item(key = "loc_header") {
                Text(
                    text = "Начална точка",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                )
            }
            item(key = "loc_row") {
                ListItem(
                    leadingContent = {
                        Icon(painterResource(R.drawable.ic_gps), contentDescription = null)
                    },
                    headlineContent = { Text(state.locationLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text("Натисни за избор на квартал във Варна") },
                    trailingContent = {
                        if (state.gpsLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        } else {
                            OutlinedButton(
                                onClick = onRequestGps,
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier.heightIn(min = 40.dp),
                            ) {
                                Text("GPS")
                            }
                        }
                    },
                    modifier = Modifier.clickable { activePicker = RoutePickerSheet.LOCATION },
                )
                HorizontalDivider()
            }

            // Section: Transport & Fuel (pure stock Android Settings ListItems)
            item(key = "fuel_header") {
                Text(
                    text = "Транспорт и гориво",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                )
            }
            item(key = "fuel_picker_row") {
                val trans = state.routeResult?.transport
                ListItem(
                    leadingContent = {
                        Icon(painterResource(R.drawable.ic_directions_car), contentDescription = null)
                    },
                    headlineContent = { Text(activeProfile.label) },
                    supportingContent = {
                        Text(
                            if (trans != null) {
                                "${formatEurPerKm(trans.eurPerKm)} · ${activeProfile.source}"
                            } else {
                                activeProfile.source
                            },
                        )
                    },
                    trailingContent = {
                        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null)
                    },
                    modifier = Modifier.clickable { activePicker = RoutePickerSheet.FUEL },
                )
            }
            if (activeProfile.mode == "driving") {
                item(key = "fuel_inputs") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = consText,
                            onValueChange = {
                                consText = it
                                onConsumptionChange(it)
                            },
                            label = { Text("${activeProfile.unit}/100 км") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = priceText,
                            onValueChange = {
                                priceText = it
                                onFuelPriceChange(it)
                            },
                            label = { Text("€/${activeProfile.unit}") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = parkingText,
                            onValueChange = {
                                parkingText = it
                                onParkingChange(it)
                            },
                            label = { Text("Паркинг €") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            item(key = "return_switch") {
                ListItem(
                    headlineContent = { Text("Връщане до началната точка") },
                    supportingContent = { Text("Включва обратния пробег в сметката за гориво") },
                    trailingContent = {
                        Switch(
                            checked = state.transportConfig.returnToStart,
                            onCheckedChange = onReturnToStartChange,
                        )
                    },
                    modifier = Modifier.clickable { onReturnToStartChange(!state.transportConfig.returnToStart) },
                )
                HorizontalDivider()
            }

            val route = state.routeResult
            if (route == null || state.basket.isEmpty()) {
                item(key = "empty_basket") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Няма добавени продукти", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Добавете оферти от раздел „Оферти“ или заредете примерна седмична кошница, за да видите маршрута и спестяванията.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = onLoadSampleBasket,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text("Зареди примерна седмична кошница")
                        }
                    }
                }
                return@LazyColumn
            }

            // Summary block (flat system tonal surface — zero custom hex)
            item(key = "summary") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = "Чисто спестени",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Text(
                                    text = formatEur(route.netSavingsEur),
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Text(
                                    text = "(${formatBgnDirect(route.netSavingsBgn)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("${route.stopsCount} магазина · ${route.itemsCount} стоки", style = MaterialTheme.typography.labelLarge)
                                Text("${formatKm(route.totalDistanceKm)} · ~${route.estMinutes} мин", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.2f))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            SummaryStat("Отстъпки", formatEur(route.grossSavingsEur))
                            SummaryStat("Гориво/път", formatEur(route.tripCostEur))
                            SummaryStat("За плащане", formatEur(route.promoTotalEur))
                        }
                    }
                }
            }

            // Unprofitable detour notice (system errorContainer)
            val pruned = route.recommendedPrunedRoute
            if (pruned != null && pruned.netGainVsFullEur > 0.0) {
                item(key = "pruned_hint") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 12.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Неизгодно отклонение: ${pruned.skippedShops.joinToString(", ")}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = "Пропускането спестява още ${formatEur(pruned.netGainVsFullEur)} (${formatKm(pruned.distanceKm)}, ~${pruned.estMinutes} мин).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            OutlinedButton(
                                onClick = onPruneUnprofitable,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Text("Пропусни неизгодните спирки")
                            }
                        }
                    }
                }
            }

            // Primary actions: Google Maps + Complete Shopping Trip
            item(key = "actions") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { onOpenMaps(route.googleMapsUrl) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_nav_route), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Отвори маршрута в Google Maps")
                    }
                    FilledTonalButton(
                        onClick = onCompleteTrip,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        val checkedCount = state.basket.values.count { it.checkedInStore }
                        Text(
                            if (checkedCount > 0) "Завърши пазаруването ($checkedCount отбелязани)" else "Завърши пазаруването",
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider()
            }

            // Ordered Stops (Stock Settings style sections)
            item(key = "stops_header") {
                Text(
                    text = "Ред на спирките",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                )
            }

            items(route.stops, key = { "stop_${it.shopSlug}" }) { stop ->
                StockStopSection(
                    stop = stop,
                    basket = state.basket,
                    onToggleChecked = onToggleCheckedInStore,
                    onRemoveItem = onRemoveFromBasket,
                )
                HorizontalDivider()
            }

            // Pareto Comparison
            if (route.tradeoffs.size >= 2) {
                item(key = "tradeoffs_header") {
                    Text(
                        text = "Сравнение на вариантите",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                    )
                }
                items(route.tradeoffs, key = { "trade_${it.stops}" }) { t ->
                    ListItem(
                        headlineContent = { Text(t.label) },
                        supportingContent = { Text("${formatKm(t.distanceKm)} · ${t.estMinutes} мин · път ${formatEur(t.tripCostEur)}") },
                        trailingContent = {
                            Text(
                                text = formatEur(t.netSavingsEur),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (t.netSavingsEur >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            )
                        },
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    // --- Vertical Pickers ---

    if (activePicker == RoutePickerSheet.LOCATION) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { activePicker = RoutePickerSheet.NONE }, sheetState = sheetState) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Text(
                    text = "Избери квартал (Варна)",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                HorizontalDivider()
                VARNA_PRESETS.forEach { preset ->
                    ListItem(
                        headlineContent = { Text(preset.label) },
                        trailingContent = {
                            if (!state.usingGps && state.selectedPresetId == preset.id) {
                                Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        },
                        modifier = Modifier.clickable {
                            onSelectPreset(preset.id)
                            activePicker = RoutePickerSheet.NONE
                        },
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    if (activePicker == RoutePickerSheet.FUEL) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { activePicker = RoutePickerSheet.NONE }, sheetState = sheetState) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Text(
                    text = "Транспорт и гориво",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                HorizontalDivider()
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                    items(state.fuelProfiles.values.toList(), key = { it.fuelType }) { prof ->
                        ListItem(
                            headlineContent = { Text(prof.label) },
                            supportingContent = {
                                Text(
                                    if (prof.mode == "driving") {
                                        "${String.format(Locale.US, "%.1f", prof.defaultConsumption)} ${prof.unit}/100 км · ${String.format(Locale.US, "%.2f", prof.priceEur)} €/${prof.unit}"
                                    } else {
                                        prof.source
                                    },
                                )
                            },
                            trailingContent = {
                                if (state.transportConfig.fuelType == prof.fuelType) {
                                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            },
                            modifier = Modifier.clickable {
                                onFuelTypeChange(prof.fuelType)
                                activePicker = RoutePickerSheet.NONE
                            },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

@Composable
private fun StockStopSection(
    stop: StopPlan,
    basket: Map<String, bg.blagoslov333.core.model.BasketEntry>,
    onToggleChecked: (String) -> Unit,
    onRemoveItem: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        ListItem(
            overlineContent = {
                Text(
                    text = if (stop.worthIt) "Спирка ${stop.stopOrder} · Изгодна" else "Спирка ${stop.stopOrder} · Неизгодно отклонение",
                    color = if (stop.worthIt) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            },
            headlineContent = { Text(stop.storeName, fontWeight = FontWeight.Medium) },
            supportingContent = {
                Text("${stop.address} · ${formatKm(stop.legKm)} · спестявания ${formatEur(stop.savingsEur)}")
            },
        )
        stop.items.forEach { item ->
            val checked = basket[item.id]?.checkedInStore == true
            ListItem(
                leadingContent = {
                    Checkbox(checked = checked, onCheckedChange = { onToggleChecked(item.id) })
                },
                headlineContent = {
                    Text(
                        text = item.productName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None,
                    )
                },
                supportingContent = {
                    Text("${formatEur(item.promoPriceEur)} · спест. ${formatEur(item.savingsEur)}")
                },
                trailingContent = {
                    IconButton(onClick = { onRemoveItem(item.id) }) {
                        Icon(painterResource(R.drawable.ic_delete), contentDescription = "Премахни")
                    }
                },
                modifier = Modifier.clickable { onToggleChecked(item.id) },
            )
        }
    }
}
