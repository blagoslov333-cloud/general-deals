package bg.blagoslov333.offers.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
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
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import bg.blagoslov333.core.model.DismissMode
import bg.blagoslov333.core.model.OfferCard
import bg.blagoslov333.core.model.OfferSort
import bg.blagoslov333.offers.R
import bg.blagoslov333.offers.ui.MainUiState
import bg.blagoslov333.offers.ui.formatBgn
import bg.blagoslov333.offers.ui.formatDiscount
import bg.blagoslov333.offers.ui.formatEur
import bg.blagoslov333.offers.ui.humanizeSource

private enum class OfferPickerSheet {
    NONE,
    CATEGORY,
    SHOP,
    SORT,
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun OffersScreen(
    state: MainUiState,
    onSearchChange: (String) -> Unit,
    onSelectCategory: (String?) -> Unit,
    onSelectShop: (String?) -> Unit,
    onSelectSort: (OfferSort) -> Unit,
    onClearFilters: () -> Unit,
    onToggleBasket: (String) -> Unit,
    onDismissOffer: (OfferCard, DismissMode) -> Unit,
    onAddOfferToWatchlist: (OfferCard) -> Unit,
    onOpenPriceHistory: (OfferCard) -> Unit,
    onClosePriceHistory: () -> Unit,
    onShareOffer: (OfferCard) -> Unit,
    onOpenVariants: (OfferCard) -> Unit,
    onCloseVariants: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onGoToRoute: () -> Unit,
) {
    var activePicker by remember { mutableStateOf(OfferPickerSheet.NONE) }
    var showTopStrip by remember { mutableStateOf(true) }
    var menuOffer by remember { mutableStateOf<OfferCard?>(null) }
    val haptics = LocalHapticFeedback.current

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text("General Deals", fontWeight = FontWeight.Medium)
                    val meta = state.meta
                    if (meta != null) {
                        Text(
                            text = "${meta.offersCount} оферти · ${meta.shopsCount} вериги · ${meta.city}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            actions = {
                if (state.basket.isNotEmpty()) {
                    TextButton(onClick = onGoToRoute) {
                        Text("Маршрут (${state.basket.size})")
                    }
                }
            },
        )
        HorizontalDivider()

        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Зареждане на офертите...", style = MaterialTheme.typography.bodyMedium)
                }
            }
            return@Column
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            // Search field
            item(key = "search") {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    singleLine = true,
                    placeholder = { Text("Търси продукт, марка или магазин") },
                    leadingIcon = {
                        Icon(painter = painterResource(R.drawable.ic_search), contentDescription = null)
                    },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(painter = painterResource(R.drawable.ic_close), contentDescription = "Изчисти")
                            }
                        }
                    },
                )
            }

            // Native vertical-picker filter row
            item(key = "filter_bar") {
                val selectedShopName = state.shops.firstOrNull { it.slug == state.selectedShopSlug }?.name
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { activePicker = OfferPickerSheet.CATEGORY },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_filter_list), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = state.selectedCategory ?: "Категория",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    OutlinedButton(
                        onClick = { activePicker = OfferPickerSheet.SHOP },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_store), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = selectedShopName ?: "Магазин",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    OutlinedButton(
                        onClick = { activePicker = OfferPickerSheet.SORT },
                        modifier = Modifier.heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_sort), contentDescription = "Подредба", modifier = Modifier.size(18.dp))
                    }
                }
                if (state.selectedCategory != null || state.selectedShopSlug != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Подредба: ${state.sortBy.labelBg}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = onClearFilters) { Text("Изчисти филтрите") }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                HorizontalDivider()
            }

            // Ultra-compact horizontal strip for „Топ отстъпки по категория“ so offers stay visible below
            if (state.searchQuery.isBlank() && state.selectedCategory == null && state.selectedShopSlug == null && state.topPerCategory.isNotEmpty()) {
                item(key = "top_strip") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 8.dp, top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Топ отстъпки по категория",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            TextButton(
                                onClick = { showTopStrip = !showTopStrip },
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier.heightIn(min = 32.dp),
                            ) {
                                Text(if (showTopStrip) "Скрий" else "Покажи", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (showTopStrip) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(state.topPerCategory.take(10), key = { "top_${it.id}" }) { top ->
                                    Surface(
                                        shape = MaterialTheme.shapes.small,
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        modifier = Modifier
                                            .width(164.dp)
                                            .clickable { onSelectCategory(top.categoryGroup) },
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = top.categoryGroup,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = formatDiscount(top.discountPct),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.error,
                                                )
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = top.productName,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = formatEur(top.promoPriceEur),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                        HorizontalDivider()
                    }
                }
            }

            // Hint line + count
            item(key = "results_meta") {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(
                        text = "Показани: ${state.offers.size} · ${state.sortBy.labelBg}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Плъзни: скрий/отложи · Задръж: наблюдавани, цена, сподели",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()
            }

            if (state.offers.isEmpty()) {
                item(key = "empty") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("Няма намерени оферти", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Опитайте с друга дума или проверете скритите продукти в Профил.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(state.offers, key = { it.id }) { offer ->
                    val inBasket = offer.id in state.basket
                    val dismissState = rememberSwipeToDismissBoxState()

                    LaunchedEffect(dismissState.currentValue) {
                        when (dismissState.currentValue) {
                            SwipeToDismissBoxValue.StartToEnd -> {
                                onDismissOffer(offer, DismissMode.PERMANENT)
                                dismissState.snapTo(SwipeToDismissBoxValue.Settled)
                            }
                            SwipeToDismissBoxValue.EndToStart -> {
                                onDismissOffer(offer, DismissMode.SNOOZE)
                                dismissState.snapTo(SwipeToDismissBoxValue.Settled)
                            }
                            SwipeToDismissBoxValue.Settled -> Unit
                        }
                    }

                    SwipeToDismissBox(
                        state = dismissState,
                        enableDismissFromStartToEnd = !inBasket,
                        enableDismissFromEndToStart = !inBasket,
                        backgroundContent = {
                            val dir = dismissState.dismissDirection
                            val isRight = dir == SwipeToDismissBoxValue.StartToEnd
                            val bgColor = when (dir) {
                                SwipeToDismissBoxValue.StartToEnd -> MaterialTheme.colorScheme.errorContainer
                                SwipeToDismissBoxValue.EndToStart -> MaterialTheme.colorScheme.secondaryContainer
                                SwipeToDismissBoxValue.Settled -> MaterialTheme.colorScheme.surfaceContainerLow
                            }
                            val contentColor = when (dir) {
                                SwipeToDismissBoxValue.StartToEnd -> MaterialTheme.colorScheme.onErrorContainer
                                SwipeToDismissBoxValue.EndToStart -> MaterialTheme.colorScheme.onSecondaryContainer
                                SwipeToDismissBoxValue.Settled -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(bgColor)
                                    .padding(horizontal = 20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = if (isRight) Arrangement.Start else Arrangement.End,
                            ) {
                                if (dir == SwipeToDismissBoxValue.StartToEnd) {
                                    Icon(painterResource(R.drawable.ic_visibility_off), contentDescription = null, tint = contentColor)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Не ме интересува", color = contentColor, style = MaterialTheme.typography.labelLarge)
                                } else if (dir == SwipeToDismissBoxValue.EndToStart) {
                                    Text("За 7 дни", color = contentColor, style = MaterialTheme.typography.labelLarge)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(painterResource(R.drawable.ic_snooze), contentDescription = null, tint = contentColor)
                                }
                            }
                        },
                    ) {
                        StockOfferRow(
                            offer = offer,
                            inBasket = inBasket,
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                menuOffer = offer
                            },
                            onToggleBasket = { onToggleBasket(offer.id) },
                            onOpenVariants = { onOpenVariants(offer) },
                            onOpenSource = { onOpenUrl(offer.productUrl) },
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
    }

    // --- Long-Press Context Menu: EXACTLY 3 options (zero duplication with swipe!) ---
    val ctxOffer = menuOffer
    if (ctxOffer != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { menuOffer = null }, sheetState = sheetState) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Text(ctxOffer.productName, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "${ctxOffer.shopName} · ${formatEur(ctxOffer.promoPriceEur)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()
                ListItem(
                    leadingContent = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    headlineContent = { Text("Добавяне към наблюдавани") },
                    supportingContent = { Text("Следи цената автоматично в Профил") },
                    modifier = Modifier.clickable {
                        onAddOfferToWatchlist(ctxOffer)
                        menuOffer = null
                    },
                )
                HorizontalDivider()
                ListItem(
                    leadingContent = { Icon(painterResource(R.drawable.ic_history), contentDescription = null) },
                    headlineContent = { Text("История на цената") },
                    supportingContent = { Text("Хронология и сравнение в други магазини") },
                    modifier = Modifier.clickable {
                        val selected = ctxOffer
                        menuOffer = null
                        onOpenPriceHistory(selected)
                    },
                )
                HorizontalDivider()
                ListItem(
                    leadingContent = { Icon(painterResource(R.drawable.ic_share), contentDescription = null) },
                    headlineContent = { Text("Споделяне на офертата") },
                    supportingContent = { Text("Изпрати по Telegram, Viber, SMS и др.") },
                    modifier = Modifier.clickable {
                        onShareOffer(ctxOffer)
                        menuOffer = null
                    },
                )
            }
        }
    }

    // --- Price History ModalBottomSheet ---
    val report = state.priceHistoryReport
    if (report != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = onClosePriceHistory, sheetState = sheetState) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Text("История на цената", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(report.offer.productName, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(report.offer.shopName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider()
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text("Промо", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatEur(report.offer.promoPriceEur), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        report.offer.regularPriceEur?.let { reg ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Стандартна", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(formatEur(reg), style = MaterialTheme.typography.titleMedium, textDecoration = TextDecoration.LineThrough)
                            }
                        }
                        report.offer.marketBaselineEur?.let { avg ->
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Средна Варна", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(formatEur(avg), style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
                if (state.priceHistoryLoading) {
                    Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                        item(key = "hist_hdr") {
                            Text(
                                text = "Хронология по дати",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        }
                        if (report.history.isEmpty()) {
                            item(key = "hist_empty") {
                                Text(
                                    text = "Днешната цена е записана. При всяко дневно обновяване историята ще се попълва автоматично.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                )
                            }
                        } else {
                            items(report.history, key = { "${it.dateIso}_${it.shopName}" }) { pt ->
                                ListItem(
                                    headlineContent = { Text(pt.dateIso) },
                                    supportingContent = { pt.regularPriceEur?.let { Text("Стандартна: ${formatEur(it)}") } },
                                    trailingContent = {
                                        Text(formatEur(pt.promoPriceEur), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    },
                                )
                                HorizontalDivider()
                            }
                            if (report.history.size == 1) {
                                item(key = "hist_note") {
                                    Text(
                                        text = "Дневните промени се натрупват автоматично след всяко обновяване от GitHub Pages.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }

                        if (report.storeComparisons.isNotEmpty()) {
                            item(key = "cmp_hdr") {
                                Text(
                                    text = "Подобни оферти в други магазини днес",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                                )
                            }
                            items(report.storeComparisons, key = { "cmp_${it.id}" }) { other ->
                                ListItem(
                                    headlineContent = { Text(other.productName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    supportingContent = { Text(other.shopName) },
                                    trailingContent = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(formatEur(other.promoPriceEur), fontWeight = FontWeight.Bold)
                                            IconButton(onClick = { onToggleBasket(other.id) }) {
                                                Icon(painterResource(R.drawable.ic_add), contentDescription = "Добави")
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
        }
    }

    // --- Vertical ModalBottomSheet Pickers ---

    if (activePicker == OfferPickerSheet.CATEGORY) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { activePicker = OfferPickerSheet.NONE }, sheetState = sheetState) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Text("Категория", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                HorizontalDivider()
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                    item(key = "cat_all") {
                        ListItem(
                            headlineContent = { Text("Всички категории") },
                            supportingContent = { Text("${state.meta?.offersCount ?: 0} оферти") },
                            trailingContent = {
                                if (state.selectedCategory == null) {
                                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            },
                            modifier = Modifier.clickable {
                                onSelectCategory(null)
                                activePicker = OfferPickerSheet.NONE
                            },
                        )
                        HorizontalDivider()
                    }
                    items(state.categories, key = { it }) { cat ->
                        val count = state.categoryCounts[cat] ?: 0
                        ListItem(
                            headlineContent = { Text(cat) },
                            supportingContent = { Text("$count оферти") },
                            trailingContent = {
                                if (state.selectedCategory == cat) {
                                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            },
                            modifier = Modifier.clickable {
                                onSelectCategory(cat)
                                activePicker = OfferPickerSheet.NONE
                            },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (activePicker == OfferPickerSheet.SHOP) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { activePicker = OfferPickerSheet.NONE }, sheetState = sheetState) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Text("Магазин / Верига", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                HorizontalDivider()
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                    item(key = "shop_all") {
                        ListItem(
                            headlineContent = { Text("Всички вериги") },
                            supportingContent = { Text("${state.shops.size} вериги във Варна") },
                            trailingContent = {
                                if (state.selectedShopSlug == null) {
                                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            },
                            modifier = Modifier.clickable {
                                onSelectShop(null)
                                activePicker = OfferPickerSheet.NONE
                            },
                        )
                        HorizontalDivider()
                    }
                    items(state.shops, key = { it.slug }) { shop ->
                        ListItem(
                            headlineContent = { Text(shop.name) },
                            supportingContent = { Text("${shop.offersCount} оферти · ${shop.varnaStoresCount} обекта") },
                            trailingContent = {
                                if (state.selectedShopSlug == shop.slug) {
                                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            },
                            modifier = Modifier.clickable {
                                onSelectShop(shop.slug)
                                activePicker = OfferPickerSheet.NONE
                            },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (activePicker == OfferPickerSheet.SORT) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { activePicker = OfferPickerSheet.NONE }, sheetState = sheetState) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Text("Подредба", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                HorizontalDivider()
                OfferSort.entries.forEach { sort ->
                    ListItem(
                        headlineContent = { Text(sort.labelBg) },
                        trailingContent = {
                            if (state.sortBy == sort) {
                                Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        },
                        modifier = Modifier.clickable {
                            onSelectSort(sort)
                            activePicker = OfferPickerSheet.NONE
                        },
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    // Variant family bottom sheet
    val sheetOffer = state.variantSheetOffer
    if (sheetOffer != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = onCloseVariants, sheetState = sheetState) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Text(sheetOffer.productName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                    Text(
                        text = "${sheetOffer.shopName} · ${sheetOffer.variantCount} варианта",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()
                if (state.variantSheetLoading) {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                        items(state.variantSheetItems, key = { it.id }) { v ->
                            ListItem(
                                headlineContent = { Text(v.variantLabel.ifBlank { v.productName }) },
                                supportingContent = { if (v.unitPriceLabel.isNotBlank()) Text(v.unitPriceLabel) },
                                trailingContent = {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(formatEur(v.promoPriceEur), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        if (v.discountPct > 0.0) {
                                            Text(formatDiscount(v.discountPct), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                },
                            )
                            HorizontalDivider()
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        onToggleBasket(sheetOffer.id)
                        onCloseVariants()
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 48.dp),
                ) {
                    Text(if (sheetOffer.id in state.basket) "Премахни от маршрута" else "Добави в маршрута")
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StockOfferRow(
    offer: OfferCard,
    inBasket: Boolean,
    onLongClick: () -> Unit,
    onToggleBasket: () -> Unit,
    onOpenVariants: () -> Unit,
    onOpenSource: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .combinedClickable(
                onClick = {},
                onLongClick = onLongClick,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = buildString {
                    append(offer.shopName)
                    if (offer.categoryGroup.isNotBlank()) append(" · ${offer.categoryGroup}")
                    if (offer.loyaltyRequired) append(" · с карта")
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (offer.discountPct >= 1.0) {
                Text(
                    text = formatDiscount(offer.discountPct),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        Text(
            text = offer.productName,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = formatEur(offer.promoPriceEur),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "(${formatBgn(offer.promoPriceEur)})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            offer.regularPriceEur?.takeIf { it > offer.promoPriceEur + 0.01 }?.let { reg ->
                Text(
                    text = formatEur(reg),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textDecoration = TextDecoration.LineThrough,
                )
            }
            if (offer.unitPriceLabel.isNotBlank()) {
                Text(
                    text = "· ${offer.unitPriceLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        val srcLabels = if (offer.sources.isNotEmpty()) {
            offer.sources.joinToString(" + ") { humanizeSource(it) }
        } else {
            humanizeSource(offer.sourceRoute)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "${offer.validFrom} – ${offer.validUntil} · $srcLabels",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (offer.variantCount > 1 && offer.familyId.isNotBlank()) {
                TextButton(
                    onClick = onOpenVariants,
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    modifier = Modifier.heightIn(min = 40.dp),
                ) {
                    Text("${offer.variantCount} вида", style = MaterialTheme.typography.labelMedium)
                }
            }
            TextButton(
                onClick = onOpenSource,
                contentPadding = PaddingValues(horizontal = 6.dp),
                modifier = Modifier.heightIn(min = 40.dp),
            ) {
                Text("Линк", style = MaterialTheme.typography.labelMedium)
            }
            if (inBasket) {
                FilledTonalButton(
                    onClick = onToggleBasket,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.heightIn(min = 40.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Добавено", style = MaterialTheme.typography.labelMedium)
                }
            } else {
                OutlinedButton(
                    onClick = onToggleBasket,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.heightIn(min = 40.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Добави", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
