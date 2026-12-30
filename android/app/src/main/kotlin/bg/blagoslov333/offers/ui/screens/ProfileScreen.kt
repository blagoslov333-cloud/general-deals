package bg.blagoslov333.offers.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import bg.blagoslov333.core.model.DismissMode
import bg.blagoslov333.offers.R
import bg.blagoslov333.offers.ui.MainUiState
import bg.blagoslov333.offers.ui.formatEur
import bg.blagoslov333.offers.ui.formatKm
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ProfileSheet {
    NONE,
    HIDDEN,
    TRIPS,
    SETTINGS,
    BROCHURES,
    ABOUT,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    state: MainUiState,
    onUpdateDisplayName: (String) -> Unit,
    onOpenRouteTab: () -> Unit,
    onSyncUrlChange: (String) -> Unit,
    onSyncNow: () -> Unit,
    onAddWatchlist: (String, Double?) -> Unit,
    onRemoveWatchlist: (String) -> Unit,
    onAddOfferToBasket: (String) -> Unit,
    onRestoreHidden: (String) -> Unit,
    onRestoreAllHidden: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    var activeSheet by remember { mutableStateOf(ProfileSheet.NONE) }
    var showAddWatchDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var watchKeyword by remember { mutableStateOf("") }
    var watchMaxPrice by remember { mutableStateOf("") }
    var nameDraft by remember(state.profileStats.displayName) { mutableStateOf(state.profileStats.displayName) }
    var showAdvancedSync by remember { mutableStateOf(false) }
    var urlDraft by remember(state.syncUrl) { mutableStateOf(state.syncUrl) }

    val activeProfile = state.fuelProfiles[state.transportConfig.fuelType]
        ?: state.fuelProfiles.values.first()
    val dateFmt = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Профил", fontWeight = FontWeight.Medium) },
        )
        HorizontalDivider()

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            // Personal Header
            item(key = "profile_header") {
                ListItem(
                    leadingContent = {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_nav_profile),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    },
                    headlineContent = {
                        Text(
                            text = state.profileStats.displayName,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Medium,
                        )
                    },
                    supportingContent = {
                        Text("${state.meta?.city ?: "Варна"} · Личен профил (натисни за промяна на име)")
                    },
                    trailingContent = {
                        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null)
                    },
                    modifier = Modifier.clickable {
                        nameDraft = state.profileStats.displayName
                        showRenameDialog = true
                    },
                )
            }

            // Personal Stats Row (flat tonal system surface)
            item(key = "stats_row") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp, horizontal = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        ProfileStatColumn("Спестено", formatEur(state.profileStats.totalSavedEur))
                        ProfileStatColumn("Пазарувания", state.profileStats.totalTrips.toString())
                        ProfileStatColumn("Купени стоки", state.profileStats.totalItemsBought.toString())
                    }
                }
                HorizontalDivider()
            }

            // Transport summary shortcut
            item(key = "transport_shortcut") {
                ListItem(
                    leadingContent = { Icon(painterResource(R.drawable.ic_directions_car), contentDescription = null) },
                    headlineContent = { Text("Моят транспорт") },
                    supportingContent = {
                        Text(
                            if (activeProfile.mode == "driving") {
                                "${activeProfile.label} · ${String.format(Locale.US, "%.1f", state.transportConfig.consumptionPer100 ?: activeProfile.defaultConsumption)} ${activeProfile.unit}/100 км"
                            } else {
                                activeProfile.label
                            },
                        )
                    },
                    trailingContent = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
                    modifier = Modifier.clickable(onClick = onOpenRouteTab),
                )
                HorizontalDivider()
            }

            // Automatic & Manual Watchlist Section (Clean header + "+" IconButton opening AlertDialog!)
            item(key = "watchlist_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Редовни и наблюдавани стоки",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Купените от маршрута се добавят автоматично",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { showAddWatchDialog = true }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_add),
                            contentDescription = "Добави стока за следене",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            if (state.watchlistMatches.isEmpty()) {
                item(key = "watchlist_empty") {
                    ListItem(
                        headlineContent = { Text("Няма проследявани стоки") },
                        supportingContent = {
                            Text("Натисни „+“ за ръчно добавяне или отбележи продукти като „Купено“ в Маршрут.")
                        },
                        trailingContent = {
                            TextButton(onClick = { showAddWatchDialog = true }) {
                                Text("Добави")
                            }
                        },
                    )
                    HorizontalDivider()
                }
            } else {
                items(state.watchlistMatches, key = { "watch_${it.item.keyword.lowercase()}" }) { m ->
                    val originText = if (m.item.isAuto) {
                        "Автоматично · купено ${m.item.timesBought}×"
                    } else if (m.item.timesBought > 0) {
                        "Ръчно · купено ${m.item.timesBought}×"
                    } else {
                        "Добавено ръчно"
                    }
                    val best = m.bestOffer
                    ListItem(
                        headlineContent = { Text(m.item.keyword, fontWeight = FontWeight.Medium) },
                        supportingContent = {
                            Column {
                                Text(originText, style = MaterialTheme.typography.labelSmall)
                                if (best != null) {
                                    Text(
                                        text = "Най-добра цена: ${best.shopName} · ${formatEur(best.promoPriceEur)} (${m.totalMatches})",
                                        color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                } else {
                                    Text("Няма текуща промоция", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (best != null) {
                                    IconButton(onClick = { onAddOfferToBasket(best.id) }) {
                                        Icon(painterResource(R.drawable.ic_add), contentDescription = "Добави в маршрута")
                                    }
                                }
                                IconButton(onClick = { onRemoveWatchlist(m.item.keyword) }) {
                                    Icon(painterResource(R.drawable.ic_close), contentDescription = "Премахни")
                                }
                            }
                        },
                    )
                    HorizontalDivider()
                }
            }

            // Secondary Android Settings List
            item(key = "more_header") {
                Text(
                    text = "Управление",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                )
            }

            item(key = "hidden_row") {
                ListItem(
                    leadingContent = { Icon(painterResource(R.drawable.ic_visibility_off), contentDescription = null) },
                    headlineContent = { Text("Скрити продукти") },
                    supportingContent = {
                        Text(
                            if (state.hiddenRules.isEmpty()) "Няма скрити оферти"
                            else "${state.hiddenRules.size} скрити · натисни за възстановяване",
                        )
                    },
                    trailingContent = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
                    modifier = Modifier.clickable { activeSheet = ProfileSheet.HIDDEN },
                )
                HorizontalDivider()
            }

            item(key = "history_row") {
                ListItem(
                    leadingContent = { Icon(painterResource(R.drawable.ic_history), contentDescription = null) },
                    headlineContent = { Text("История на пазаруванията") },
                    supportingContent = {
                        Text(
                            if (state.trips.isEmpty()) "Няма завършени маршрути"
                            else "${state.trips.size} завършени пазарувания",
                        )
                    },
                    trailingContent = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
                    modifier = Modifier.clickable { activeSheet = ProfileSheet.TRIPS },
                )
                HorizontalDivider()
            }

            item(key = "settings_row") {
                ListItem(
                    leadingContent = { Icon(painterResource(R.drawable.ic_settings), contentDescription = null) },
                    headlineContent = { Text("Настройки и данни") },
                    supportingContent = { Text("Брошури (${state.brochures.size}), обновяване и източници") },
                    trailingContent = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
                    modifier = Modifier.clickable { activeSheet = ProfileSheet.SETTINGS },
                )
                HorizontalDivider()
            }
        }
    }

    // --- Dialogs ---

    if (showAddWatchDialog) {
        AlertDialog(
            onDismissRequest = { showAddWatchDialog = false },
            title = { Text("Следене на продукт") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = watchKeyword,
                        onValueChange = { watchKeyword = it },
                        label = { Text("Продукт или марка") },
                        placeholder = { Text("напр. кафе, олио, сирене") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = watchMaxPrice,
                        onValueChange = { watchMaxPrice = it },
                        label = { Text("Максимална цена € (по избор)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (watchKeyword.isNotBlank()) {
                            val maxP = watchMaxPrice.replace(",", ".").toDoubleOrNull()
                            onAddWatchlist(watchKeyword, maxP)
                            watchKeyword = ""
                            watchMaxPrice = ""
                            showAddWatchDialog = false
                        }
                    },
                ) {
                    Text("Запази")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddWatchDialog = false }) {
                    Text("Отказ")
                }
            },
        )
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Име на профила") },
            text = {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = { Text("Вашето име") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateDisplayName(nameDraft)
                        showRenameDialog = false
                    },
                ) {
                    Text("Запази")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Отказ")
                }
            },
        )
    }

    // --- Sub-Sheets ---

    if (activeSheet == ProfileSheet.HIDDEN) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { activeSheet = ProfileSheet.NONE }, sheetState = sheetState) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Скрити продукти (${state.hiddenRules.size})", style = MaterialTheme.typography.titleMedium)
                    if (state.hiddenRules.isNotEmpty()) {
                        TextButton(onClick = onRestoreAllHidden) { Text("Възстанови всички") }
                    }
                }
                HorizontalDivider()
                if (state.hiddenRules.isEmpty()) {
                    Text(
                        text = "Плъзнете оферта надясно или наляво в „Оферти“, за да я скриете тук.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp),
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                        items(state.hiddenRules, key = { it.itemKey }) { rule ->
                            val modeLabel = if (rule.mode == DismissMode.PERMANENT) {
                                "Скрит постоянно"
                            } else {
                                "Отложен до ${dateFmt.format(Date(rule.expiresAtMs))}"
                            }
                            ListItem(
                                headlineContent = { Text(rule.productName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text("${rule.shopName} · $modeLabel") },
                                trailingContent = {
                                    TextButton(onClick = { onRestoreHidden(rule.itemKey) }) {
                                        Text("Върни")
                                    }
                                },
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    if (activeSheet == ProfileSheet.TRIPS) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { activeSheet = ProfileSheet.NONE }, sheetState = sheetState) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Text(
                    text = "История на пазаруванията",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                HorizontalDivider()
                if (state.trips.isEmpty()) {
                    Text(
                        text = "След като натиснете „Завърши пазаруването“ в раздел Маршрут, тук ще виждате реално спестените суми.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp),
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                        items(state.trips, key = { it.id }) { trip ->
                            ListItem(
                                headlineContent = { Text(trip.shopsSummary, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = {
                                    Text("${dateFmt.format(Date(trip.completedAtMs))} · ${trip.itemsCount} стоки · ${formatKm(trip.distanceKm)}")
                                },
                                trailingContent = {
                                    Text(
                                        text = "+${formatEur(trip.netSavingsEur)}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                },
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    if (activeSheet == ProfileSheet.SETTINGS) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { activeSheet = ProfileSheet.NONE }, sheetState = sheetState) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
                Text(
                    text = "Настройки и данни",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                HorizontalDivider()

                // Brochures tucked cleanly inside Settings
                ListItem(
                    leadingContent = { Icon(painterResource(R.drawable.ic_menu_book), contentDescription = null) },
                    headlineContent = { Text("Активни брошури (${state.brochures.size})") },
                    supportingContent = { Text("Преглед и директни връзки към веригите") },
                    trailingContent = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
                    modifier = Modifier.clickable { activeSheet = ProfileSheet.BROCHURES },
                )
                HorizontalDivider()

                // Plain-Bulgarian Catalog Refresh (no "embedded version" jargon)
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Каталог с оферти", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Автоматично дневно обновяване: Активно (GitHub Pages · 0.00 \$).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Данните са запазени локално на телефона (${state.meta?.offersCount ?: 0} оферти · работят и без интернет).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = state.syncStatus.lastMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.syncStatus.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onSyncNow,
                            enabled = !state.syncStatus.isSyncing,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Text(if (state.syncStatus.isSyncing) "Проверка..." else "Провери за нови оферти")
                        }
                        TextButton(onClick = { showAdvancedSync = !showAdvancedSync }) {
                            Text(if (showAdvancedSync) "Скрий" else "Адрес")
                        }
                    }
                    if (showAdvancedSync) {
                        OutlinedTextField(
                            value = urlDraft,
                            onValueChange = {
                                urlDraft = it
                                onSyncUrlChange(it)
                            },
                            label = { Text("URL към manifest.json") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                HorizontalDivider()

                ListItem(
                    leadingContent = { Icon(painterResource(R.drawable.ic_tune), contentDescription = null) },
                    headlineContent = { Text("За приложението, източници и лицензи") },
                    supportingContent = { Text("КЗП, OpenStreetMap, Fuelo, поверителност (0.00 \$)") },
                    trailingContent = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
                    modifier = Modifier.clickable { activeSheet = ProfileSheet.ABOUT },
                )
            }
        }
    }

    if (activeSheet == ProfileSheet.BROCHURES) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { activeSheet = ProfileSheet.SETTINGS }, sheetState = sheetState) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { activeSheet = ProfileSheet.SETTINGS }) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Активни брошури (${state.brochures.size})", style = MaterialTheme.typography.titleMedium)
                }
                HorizontalDivider()
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                    items(state.brochures, key = { it.id }) { b ->
                        ListItem(
                            overlineContent = { Text(b.shopName) },
                            headlineContent = { Text(b.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text("${b.validFrom} – ${b.validUntil} · ${b.pages} стр. · ${b.offersLinked} оферти") },
                            trailingContent = {
                                if (b.url.isNotBlank()) {
                                    TextButton(onClick = { onOpenUrl(b.url) }) {
                                        Text("Отвори")
                                    }
                                }
                            },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (activeSheet == ProfileSheet.ABOUT) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { activeSheet = ProfileSheet.SETTINGS }, sheetState = sheetState) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { activeSheet = ProfileSheet.SETTINGS }) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Назад")
                    }
                    Text("Източници и поверителност", style = MaterialTheme.typography.titleMedium)
                }
                HorizontalDivider()
                Text("• Ценови данни: КЗП „Колко струва?“ (kolkostruva.bg, отворени данни) и официални брошури на търговските вериги.", style = MaterialTheme.typography.bodySmall)
                Text("• Локации на магазини: OpenStreetMap © contributors (ODbL лиценз).", style = MaterialTheme.typography.bodySmall)
                Text("• Цени на горивата: Ориентировъчни средни цени за Варна от fuelo.net, включени при обновяване на каталога, с възможност за ръчна промяна.", style = MaterialTheme.typography.bodySmall)
                Text("• Поверителност: Без акаунт, без тракери, без платени API. GPS координатите се обработват само локално на устройството.", style = MaterialTheme.typography.bodySmall)
                Text("• Модул за разпознаване на брошури: ${state.ocrEngineName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(4.dp))
                Text("General Deals · Политика и източници", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(
                    onClick = { onOpenUrl(bg.blagoslov333.offers.data.UserStateStore.PRIVACY_POLICY_URL) },
                ) {
                    Text("Политика за поверителност")
                }
                Text("Допълнителен разход: 0.00 \$ / месец", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun ProfileStatColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
