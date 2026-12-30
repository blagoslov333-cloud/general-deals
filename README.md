# General Deals (`bg.blagoslov333.offers`)

**Offline-first native Android application (Kotlin + Jetpack Compose) and `$0.00` marginal-cost Python data pipeline** that aggregates weekly Bulgarian retail brochures and statutory open price data into a single fast catalog with **location-based multi-stop route optimization** and **verifiable fuel-adjusted net savings**.

- **Target region:** Varna first (`17` retail chains, `105` physical branches, `2,341` deduplicated canonical offers + `852` variants), nationwide Bulgarian KZP Open Data (`60` chains) already ingested by the pipeline.
- **Operating cost:** **`$0.00`/month** (static-edge GitHub Actions + GitHub Pages distribution, zero paid APIs, zero backend servers, zero ads/trackers/accounts).
- **Live public catalog feed & Privacy Policy:** [`blagoslov333-cloud/general-deals-data`](https://github.com/blagoslov333-cloud/general-deals-data) (`https://blagoslov333-cloud.github.io/general-deals-data/manifest.json`)

---

## Table of Contents

1. [System Architecture Overview](#1-system-architecture-overview)
2. [Repository & Module Structure](#2-repository--module-structure)
3. [Data Sources, 3-Layer Cleaning & Daily Sync](#3-data-sources-3-layer-cleaning--daily-sync)
4. [Database Architecture (Dual-SQLite)](#4-database-architecture-dual-sqlite)
5. [Route Optimization & Real Savings Logic](#5-route-optimization--real-savings-logic)
6. [Build, Test & Run Instructions](#6-build-test--run-instructions)
7. [Security, Privacy & Play Store Readiness](#7-security-privacy--play-store-readiness)
8. [Additional Architecture & Research Docs](#8-additional-architecture--research-docs)

---

## 1. System Architecture Overview

General Deals uses a **Static-Edge Push/Pull** design: the Android phone never scrapes retailer websites and never calls paid cloud APIs at runtime. All scraping, parsing, deduplication, variant clustering, and FTS5 indexing run once per day in Python, producing a compressed, SHA-256 verified SQLite bundle (`~536 KB` gzipped) published to GitHub Pages. On-device search, filtering, basket management, price history, and TSP route planning execute **100% offline in `< 5 ms`**.

```mermaid
flowchart LR
    subgraph SOURCES["Public Data Sources ($0)"]
        S1["KZP Open Data ZIP\n(kolkostruva.bg/opendata)\n60 chains BG / 17 Varna"]
        S2["Direct Retailers & PDFs\nKaufland, Lidl, BILLA, T Market,\nTechnopolis, Praktiker, Technomarket, Zora, dm"]
        S3["OpenStreetMap Overpass\n105 Varna store coordinates\n+ fuelo.net fuel benchmarks"]
    end

    subgraph PIPELINE["Python Pipeline (src/blagoslov333/)"]
        P1["ingest.py\nMulti-route adapters + pypdf"]
        P2["normalize.py\n3-Layer Clean, Dedup & Variant Families"]
        P3["mobile_bundle.py\nSQLite FTS5 + gzip + SHA-256 manifest"]
    end

    subgraph EDGE["Static Edge ($0 CDN)"]
        E1["blagoslov333-cloud/general-deals-data\nGitHub Actions 05:30 UTC cron\n+ safety floor (offers>=1500, shops>=10)"]
        E2["GitHub Pages HTTPS\nmanifest.json + varna_mobile.sqlite.gz\n+ privacy.html"]
    end

    subgraph ANDROID["Native Android App (android/)"]
        A1["CatalogSyncWorker (WorkManager 24h)\n+ BundleSyncManager (SHA-256 + quick_check)"]
        A2["CatalogDatabase (Read-Only)\nblagoslov333_catalog_v2.sqlite\nAtomic swap + FTS5 unicode61"]
        A3["UserStateStore (Persistent v3)\nblagoslov333_user_state.sqlite\nBasket, habits, trips, price history"]
        A4["RouteOptimizer (:core-routing)\nExact TSP <=8 / 2-Opt >8\n10 fuel profiles + marginal pruner"]
        A5["Jetpack Compose Material You UI\n3 Tabs: Оферти · Маршрут · Профил"]
        A6["Google Maps Multi-Stop Deep-Link\n($0 URL, up to 9 waypoints)"]
    end

    S1 & S2 & S3 --> P1 --> P2 --> P3 --> E1 --> E2
    E2 -- "~536 KB/day HTTPS" --> A1 --> A2
    A2 & A3 --> A4 --> A5 --> A6
```

---

## 2. Repository & Module Structure

```text
general-deals/
├── android/                                # Multi-module Gradle project (Kotlin 2.3.20, AGP 9.0.1, SDK 36)
│   ├── core-model/                         # Pure JVM Kotlin contracts & immutable domain models
│   │   └── .../core/model/
│   │       ├── Contracts.kt                # OfferCard, OfferVariant, StoreBranch, TransportConfig, RouteResult, FuelProfile, VARNA_PRESETS
│   │       └── FeatureContracts.kt         # CatalogRepository, OcrScannerContract, PriceAlertContract, AppTab, OfferSort
│   ├── core-routing/                       # Pure JVM Kotlin routing & savings engine (1:1 port of router.py)
│   │   └── .../core/routing/
│   │       ├── RouteOptimizer.kt           # Haversine*1.28, exact TSP <=8 / 2-opt >8, 10 fuel profiles, marginal pruner, Pareto, Maps URL
│   │       └── RouteOptimizerTest.kt       # 6 JUnit 4 unit tests (pure JVM, zero Android emulator required)
│   └── app/                                # Stock Android Material You Jetpack Compose application
│       └── src/main/
│           ├── AndroidManifest.xml         # Permissions (INTERNET, ACCESS_NETWORK_STATE, optional COARSE/FINE_LOCATION) + <queries>
│           ├── assets/
│           │   ├── manifest.json           # Pre-bundled catalog metadata & SHA-256 checksums
│           │   └── varna_mobile.sqlite.gz  # Pre-bundled offline Varna FTS5 database (~536 KB) for instant first launch
│           ├── res/                        # Geometric price-tag-"G" adaptive + monochrome icon, 24dp Material vector icons, HTTPS config
│           └── kotlin/bg/blagoslov333/offers/
│               ├── MainActivity.kt         # Edge-to-edge Scaffold, 3-tab NavigationBar, one-shot UI effect handler (Channel)
│               ├── data/
│               │   ├── CatalogDatabase.kt  # Read-only SQLite + FTS5 (unicode61 + Cyrillic lowercase fallback), atomic swap with .bak rollback
│               │   └── UserStateStore.kt   # Schema v3 SQLiteOpenHelper (basket, prefs, watchlist, hidden_offers, habits, trips, price_observations)
│               ├── sync/
│               │   ├── BundleSyncManager.kt # HTTPS manifest fetch, schema/version check, SHA-256 verify, PRAGMA quick_check, atomic swap
│               │   └── CatalogSyncWorker.kt # 24h periodic WorkManager job (CONNECTED + battery-not-low)
│               ├── location/
│               │   └── LocationHelper.kt   # Pure Android LocationManager (zero Play Services dependency)
│               ├── navigation/
│               │   └── GoogleMapsLauncher.kt # Multi-stop Google Maps Intent + browser fallback + ACTION_SEND share sheet
│               ├── feature/
│               │   └── FeatureRegistry.kt  # LocalPriceAlertEngine (FTS5 watchlist evaluator) + StubPaddleOcrScanner (v1.1 ONNX OCR seam)
│               └── ui/
│                   ├── MainViewModel.kt    # Unidirectional state (StateFlow<MainUiState>) + one-shot effects (Channel<MainUiEffect>)
│                   ├── FormatUtils.kt      # EUR + BGN (1.95583) and discount formatting helpers
│                   ├── theme/Theme.kt      # Stock Android 12+ dynamicDarkColorScheme / dynamicLightColorScheme (Material You)
│                   └── screens/
│                       ├── OffersScreen.kt # FTS5 search, collapsible top-per-category strip, vertical filter sheets, swipe-to-dismiss, long-press menu, variant sheet, price history sheet
│                       ├── RouteScreen.kt  # Auto-GPS + 6 Varna presets, 10 fuel profiles + editable params, savings hero, prune banner, in-store checkboxes, Pareto table, Google Maps CTA
│                       └── ProfileScreen.kt # Editable profile & cumulative savings stats, automatic + manual watchlist, hidden offers restore, active brochures, sync & legal attributions
├── src/blagoslov333/                       # Python 3.11+ ingestion, cleaning, routing, bundling & optional local web server
│   ├── __init__.py                         # Fixed EUR_TO_BGN = 1.95583 constant
│   ├── contracts.py                        # SCHEMA_VERSION=2, CAPABILITIES, FUEL_PRICES_VARNA_EUR, TransportConfig, SourceAdapter protocol
│   ├── categories.py                       # KZP 101-category mapper + Bulgarian keyword classifier
│   ├── ingest.py                           # Multi-route ingestors (KZP ZIP, Kaufland, Lidl API+PDF, BILLA, T Market, Technopolis, Praktiker, Technomarket, Zora, dm, OSM Overpass, user PDF)
│   ├── normalize.py                        # 3-layer cleaning: Bulgarian Smart Title Case, pack/unit pricing, Cyrillic<->Latin brand aliases, exact/containment dedup, variant-family clustering
│   ├── router.py                           # Reference Python route & savings optimizer (mirrored 1:1 in Kotlin RouteOptimizer.kt)
│   ├── mobile_bundle.py                    # Builds varna_mobile.sqlite.gz (FTS5), varna_bundle.json.gz, manifest.json & mirrors into android/app/src/main/assets/
│   ├── build_site.py                       # Generates optional zero-CDN standalone offline HTML prototype (web/index.html)
│   ├── pipeline.py                         # Unified CLI: python -m blagoslov333.pipeline [--fresh]
│   └── server.py                           # Optional local FastAPI server (live API, mobile bundle endpoints, POST /api/upload-brochure)
├── tests/
│   └── test_pipeline.py                    # 8 pytest integration & contract tests (dedup, variants, fuel/pruner, FTS5/SHA-256, TSP, FastAPI)
├── scripts/
│   └── publish_gh_pages.ps1                # 1-command local pipeline run + publish to companion general-deals-data repo
├── docs/
│   ├── RESEARCH_REPORT.md                  # Exhaustive audit of 9 data route families & 39 live Bulgarian retail endpoints
│   ├── MOBILE_ARCHITECTURE_AND_DEDUP_REPORT.md # Static-edge mobile design, 3-layer dedup, PaddleOCR Cyrillic finding & fuel model
│   ├── GOOGLE_PLAY_RELEASE_CHECKLIST.md    # Signing, Data Safety, Privacy Policy & Play Store release steps
│   └── icon_general_deals.svg              # Vector source of geometric adaptive launcher icon
└── pyproject.toml                          # Python package metadata & dependencies
```

### Android UI Highlights (Stock Material You, 3 Tabs)
- **`Оферти` (Offers):** Real-time FTS5 Cyrillic search, collapsible `Топ отстъпки по категория` strip, vertical `ModalBottomSheet` filters (Category with counts, Shop with counts, Sort — zero horizontal filter-chip sprawl), collapsed `[N вида ▾]` variant super-cards, **Swipe-to-Dismiss** (`SwipeToDismissBox`: right = hide permanently, left = snooze 7 days, instant `Отмени` Undo Snackbar, basket items protected), and **Long-Press Context Sheet** (Watchlist, Price History + cross-store comparison, Android Share Sheet).
- **`Маршрут` (Route):** Auto-GPS on first visit (pure `LocationManager`) + 6 Varna neighborhood presets, vertical fuel profile picker (`10` profiles) + editable consumption/price/parking/round-trip fields, Savings Hero (`€` + `лв.`), unprofitable-detour prune banner, in-store `Купено` checkboxes + `Завърши пазаруването` (logs trip & updates habit watchlist), Pareto trade-off comparison, and 1-tap **Google Maps** multi-stop navigation button.
- **`Профил` (Profile):** Editable display name, cumulative net savings / completed trips / items bought stats, automatic habit watchlist + manual `+` watchlist dialog, hidden offers restore sheet, `Настройки и данни` (active brochures list, manual sync trigger, configurable sync manifest URL, legal/ODbL attributions, and Privacy Policy link).

---

## 3. Data Sources, 3-Layer Cleaning & Daily Sync

### 3.1 Active Lawful Data Sources (`$0.00`)

General Deals avoids scraping third-party brochure aggregators (which carry `sui generis` database-right and anti-bot fragility risks) and instead fuses **statutory public open data** with **first-party retailer feeds**:

| Route | Source | Coverage | Extraction Method | Role in System |
| :--- | :--- | :--- | :--- | :--- |
| **#1 Statutory Open Data** | **KZP `kolkostruva.bg/opendata`** (daily ZIP, Euro Adoption Act Art. 55б) | `60` chains BG / `17` chains & `115` stores in Varna (`~1.1M` rows, `~149K` promos) | Direct HTTP ZIP + CSV parser | Primary grocery, drugstore & pharmacy backbone + **verifiable same-store regular price & Varna category median baseline**. Lawfully covers METRO, Fantastico, KAM, BILLA, Lilly, Burlex (CBA), BulMag, Trista, Avanti, Douglas, Travel FREE. |
| **#2 Direct Retailers (Food + Non-Food)** | **Kaufland**, **Lidl**, **BILLA**, **T Market**, **Technopolis**, **Praktiker**, **Technomarket**, **Zora**, **dm България** | Weekly brochures across food, electronics, DIY, appliances & drugstore | Structured HTML (`kaufland.bg`, `tmarketonline.bg`, `technomarket.bg`, `zora.bg`), Schwarz Leaflets v4 JSON + 66p vector PDF (`pypdf` for Lidl), Angular SSR `ng-state` JSON (`technopolis.bg`, `praktiker.bg`), `dmtech.com` JSON API | Non-food coverage (electronics/DIY/home) + exact weekly brochure validity dates + direct product URLs + loyalty-card flags (`Lidl Plus` / `K-Card`). |
| **#3 Geo & Fuel** | **OpenStreetMap Overpass API** + **`fuelo.net`** | `105` verified Varna physical stores (cafe/restaurant POIs filtered out) + Varna fuel averages | Overpass JSON query + verified fallback coordinates | Nearest physical branch assignment per chain + realistic default fuel prices (`A95`, `Diesel`, `LPG`, `CNG`, `Hybrid`, `EV`, `Transit`, `Cycling`, `Walking`). |
| **#4 User Brochure Upload** | Local FastAPI `POST /api/upload-brochure` | Arbitrary local PDF flyers | `$0` local `pypdf` extraction | Long-tail neighborhood shops & WAF-blocked retailers. |

### 3.2 3-Layer Normalization, Deduplication & Variant Clustering (`src/blagoslov333/normalize.py`)

Measured on live Varna catalog data (`3,367` raw ingested offers → `2,495` canonical BG / `2,341` Varna offers):

1. **Layer 1 — Text Hygiene, Unit Pricing & Brand Aliasing:**
   - Strips leading punctuation (`#`, `*`, `•`), applies Bulgarian Smart Title Case (`2,207` ALL-CAPS titles normalized while preserving acronyms like `XXL`, `БДС`, `LED`, `5G`, `Q10`, `SPF`).
   - Extracts pack weight/volume (`кг`, `г`, `мл`, `л`, `бр.`) and computes standardized unit prices (`€/кг`, `€/л`, `€/бр.` — `2,582` unit prices computed).
   - Maps bilingual Cyrillic ↔ Latin brands via `BRAND_ALIASES` (e.g., `SCHAUMA` ↔ `шаума`, `COLGATE` ↔ `колгейт`, `DOVE` ↔ `дав`).
2. **Layer 2 — Cross-Source & Intra-Chain Deduplication:**
   - Groups by `(shop_slug, round(promo_price_eur, 2))` and compares unit-stripped core token sets (exact match, Jaccard `>= 0.80`, or strict subset with safe unit/packaging suffix).
   - Merges `190` exact/cross-source duplicates (e.g., KZP `"Лимони кг"` + Kaufland Direct `"Лимони"` → 1 card) using a **Best-of-Both** strategy: keeps readable title, validity dates & product URL from the direct chain while keeping verified store count, regular price & market median from KZP.
3. **Layer 3 — Variant-Family Super-Cards:**
   - Clusters sibling SKUs sharing `(shop_slug, category_detail, brand_canonical, promo_price_eur, regular_price_eur, pack_bucket)` into **1 canonical super-card** with badge `[N вида ▾]` (`335` families collapsing `682` repetitive cards — e.g., `10–14` identical-price Schauma shampoos → `1` card) while preserving **every individual SKU** (`1,017` total / `852` Varna rows) in `offer_variants`.

### 3.3 Automated Daily Sync (`$0` GitHub Actions → GitHub Pages → Android WorkManager)

- **Publisher repo:** [`blagoslov333-cloud/general-deals-data`](https://github.com/blagoslov333-cloud/general-deals-data) runs `.github/workflows/daily-sync.yml` every day at **`05:30 UTC`** (`07:30 EET` / `08:30 EEST`).
- **Safety floor (`run_ci_sync.py`):** Refuses to overwrite `docs/` if `offers_canonical < 1500` or `shops < 10`, preventing transient retailer or network outages from degrading users' catalogs.
- **Local Bulgarian-IP refresh:** Because `3` Bulgarian retail endpoints have weaker reachability from US GitHub Actions datacenters, `scripts/publish_gh_pages.ps1` provides a 1-command local pipeline run + push for full `17`-chain coverage.
- **Android client sync (`BundleSyncManager.kt` + `CatalogSyncWorker.kt`):**
  1. Periodic `WorkManager` job runs every `24h` when `CONNECTED` and battery is not low (plus manual refresh button in `Профил`).
  2. Fetches `manifest.json` (`~3.9 KB`), checks `schema_version <= 2` and compares `bundle_version`.
  3. Streams `varna_mobile.sqlite.gz` (`~536 KB`) while computing **SHA-256** and verifies it strictly matches `manifest.json`.
  4. Decompresses into a temporary `.incoming` SQLite file, runs `PRAGMA quick_check == "ok"` and checks `SELECT COUNT(*) FROM offers > 0`.
  5. Atomically swaps `blagoslov333_catalog_v2.sqlite` (preserving `.bak` rollback on error) without touching `blagoslov333_user_state.sqlite`.
  6. On next load, `MainViewModel` snapshots the new bundle's prices into `price_observations` (once per `bundle_version`), organically accumulating per-item **Price History** on-device with zero server storage.

---

## 4. Database Architecture (Dual-SQLite)

General Deals intentionally separates **immutable catalog data** from **mutable user state** into two independent SQLite databases so daily catalog updates are atomic, safe, and never risk losing user data.

### 4.1 Read-Only Catalog DB (`blagoslov333_catalog_v2.sqlite`, `SCHEMA_VERSION = 2`)
Unpacked from `assets/varna_mobile.sqlite.gz` on first boot (or replaced atomically by `BundleSyncManager`). Note: AAPT2 strips `.gz` inside the APK; `CatalogDatabase.kt` handles both uncompressed `varna_mobile.sqlite` and compressed `varna_mobile.sqlite.gz` assets transparently.

| Table | Purpose & Key Columns |
| :--- | :--- |
| `meta` | Key-value bundle metadata (`schema_version`, `bundle_version`, `generated_at`, `city`, `capabilities`, dedup metrics) |
| `fuel_prices` | `10` transport profiles (`fuel_type`, `label`, `unit`, `price_eur`, `default_consumption`, `mode`, `fixed_cost_eur`, `speed_kmh`, `source`) |
| `shops` | Active chains (`slug`, `name`, `sector`, `website`, `in_varna`, `varna_stores_count`, `offers_count`) |
| `brochures` | Weekly brochure index (`id`, `shop_slug`, `title`, `valid_from`, `valid_until`, `pages`, `format`, `extraction_method`, `url`, `offers_linked`) |
| `stores` | Physical branch coordinates (`id`, `shop_slug`, `store_name`, `address`, `city`, `lat`, `lon`, `source`) |
| `offers` | Canonical deduplicated offer cards (`id`, `shop_slug`, `product_name`, `brand_canonical`, `category_group`, `category_detail`, `promo_price_eur`, `regular_price_eur`, `market_baseline_eur`, `discount_pct`, `savings_eur`, `pack_qty`, `pack_unit`, `unit_price_eur`, `unit_price_label`, `family_id`, `variant_count`, `valid_from`, `valid_until`, `sources_json`, `product_url`, `loyalty_required`) |
| `offer_variants` | All child SKUs inside collapsed super-cards (`id`, `family_id`, `shop_slug`, `product_name`, `variant_label`, `promo_price_eur`, `regular_price_eur`, `discount_pct`, `savings_eur`, `unit_price_label`) |
| `offers_fts` | `FTS5` virtual table (`tokenize='unicode61'`) indexing `product_name`, `shop_name`, `category_group`, `category_detail`, `brand_canonical` (with Kotlin Unicode lowercase fallback if a device lacks FTS5) |

### 4.2 Persistent User State DB (`blagoslov333_user_state.sqlite`, `DB_VERSION = 3`)
Managed by `UserStateStore.kt` (`SQLiteOpenHelper` with clean v1 → v2 → v3 migrations):

| Table | Purpose |
| :--- | :--- |
| `basket` | Selected offers (`offer_id`, `qty`, `checked_in_store`, `added_at`) |
| `prefs` | Transport/fuel overrides, selected Varna preset, display name, sync manifest URL, last sync timestamp/status, `last_observed_bundle_version` |
| `watchlist` | Manual & automatically tracked keywords (`keyword`, `max_price_eur`, `is_auto`, `times_bought`) |
| `hidden_offers` | Swipe-to-dismiss rules (`item_key`, `mode = PERMANENT \| SNOOZE`, `expires_at` = 7 days for snooze) |
| `purchase_history` | Recurring purchase counts powering automatic habit watchlist (with `suppressed_from_auto` opt-out when removed) |
| `shopping_trips` | Completed shopping runs (`completed_at`, `shops_summary`, `items_count`, `promo_total_eur`, `net_savings_eur`, `distance_km`) |
| `price_observations` | Daily per-product/per-shop price snapshots (`PRIMARY KEY (product_key, shop_slug, date_iso)`) powering on-device Price History |

---

## 5. Route Optimization & Real Savings Logic

Implemented identically in Python (`src/blagoslov333/router.py`) and pure-JVM Kotlin (`android/core-routing/.../RouteOptimizer.kt`) with matching unit test suites:

1. **Verifiable Savings Baselines (Anti-Fake-Discount):**
   - **Same-Store Regular Baseline:** `savings_eur = max(0, regular_price_eur - promo_price_eur)` using KZP's statutory regular retail price or the retailer's published prior price.
   - **Cross-Store Varna Category Median (`market_baseline_eur`):** Computed across all Varna chains reporting in that KZP category on the same day, enabling detection of artificially inflated anchor prices.
   - **Dual Currency Display:** All values stored in official EUR (`€`) and rendered alongside BGN (`лв.`) using the fixed peg `1 EUR = 1.95583 BGN`.
2. **Nearest-Branch Selection & Urban Distance Estimation:**
   - Groups basket items by `shop_slug` and assigns the nearest physical branch to `(userLat, userLon)` using great-circle Haversine distance (`R = 6371.0088 km`).
   - Applies an empirical urban road multiplier (`ROAD_FACTOR = 1.28`) for instant offline distance estimation (`estRoadKm`).
3. **Optimal Multi-Stop Ordering (TSP):**
   - **`<= 8` stops:** Exhaustive exact permutation TSP (`<= 40,320` permutations, `< 5 ms` on mobile) returning the provably shortest open or closed (`returnToStart`) loop.
   - **`> 8` stops:** Nearest-Neighbor tour construction followed by iterative **2-Opt** edge-swap local search until convergence.
4. **10 Customizable Fuel & Transport Profiles:**
   - Supports `a95`, `diesel`, `lpg`, `cng`, `hybrid`, `ev_home`, `ev_public`, `transit` (fixed ticket cost), `cycling` (`€0`), and `walking` (`€0`).
   - Computes `eur_per_km = (consumption_per_100 / 100) * fuel_price_eur`, `trip_cost_eur = round(total_km * eur_per_km + parking_eur, 2)`, and `est_minutes = round((total_km / speed_kmh) * 60 + stops_count * 6)`.
   - `net_savings_eur = gross_savings_eur - trip_cost_eur`.
5. **Marginal-Stop Profitability Pruner (`worthIt`):**
   - For every stop `s` in a multi-stop route, recomputes the optimal TSP tour **without `s`** to obtain true marginal detour distance `detour_km = max(0, total_km - without_km)`.
   - Calculates `marginal_net_eur = stop.savings_eur - (detour_km * eur_per_km) - ((detour_minutes / 60) * time_value_eur_per_hour)`.
   - Flags `worthIt = marginal_net_eur > 0`. When any stop loses money on fuel/detour, emits a `PrunedRouteHint` (`recommendedPrunedRoute`) showing which shops to skip and the exact net gain (`netGainVsFullEur`) — actionable with 1 tap in `RouteScreen`.
6. **Pareto Trade-Off Table & `$0` Google Maps Navigation:**
   - Compares **Top 1 store**, **Top 2 stores**, and **Full route** side-by-side (`distance`, `minutes`, `gross savings`, `trip cost`, `net savings`).
   - Generates a standard Google Maps Directions URL (`https://www.google.com/maps/dir/?api=1&origin=...&destination=...&waypoints=...&travelmode=...`, capped at `9` intermediate waypoints = `10` stops) — `$0` cost, zero API keys required.

---

## 6. Build, Test & Run Instructions

### Prerequisites
- **Python Pipeline:** Python `3.11+`
- **Android App:** JDK `17`, Android SDK with `compileSdk = 36` (`ANDROID_HOME` configured or `android/local.properties` pointing to your local SDK)

### 6.1 Python Pipeline, Local Server & Tests

```powershell
# Install dependencies (editable mode)
pip install -e .
pip install pytest

# Run the unified $0 pipeline (live ingest -> 3-layer clean -> mobile FTS5 bundle -> static web page)
$env:PYTHONPATH = "src"
python -m blagoslov333.pipeline --fresh

# Run automated Python test suite (8 tests: DB counts, dedup, variants, fuel/pruner, FTS5/SHA-256, TSP, FastAPI)
pytest tests/test_pipeline.py -v

# Optional: start local FastAPI server (web prototype + mobile bundle endpoints + PDF upload)
uvicorn blagoslov333.server:app --host 127.0.0.1 --port 8788
```

### 6.2 Native Android App Build & Unit Tests

```powershell
cd android

# Run pure-JVM routing & savings unit tests (6 tests, no device/emulator required)
.\gradlew.bat :core-routing:test

# Build debug APK (uses pre-bundled assets/varna_mobile.sqlite.gz out of the box)
.\gradlew.bat :app:assembleDebug

# Build R8-shrunk release APK (~2.0 MB including all 2,341 Varna offers)
.\gradlew.bat :app:assembleRelease
```

On Linux / macOS, use `./gradlew` instead of `.\gradlew.bat`.

#### Optional Signed Play Store `.aab` Release Build
Release signing reads exclusively from environment variables — **never commit keystores or passwords**:

```powershell
$env:BLAGOSLOV_KEYSTORE_PATH     = "<path-to-upload-keystore.jks>"
$env:BLAGOSLOV_KEYSTORE_PASSWORD = "<YOUR_KEYSTORE_PASSWORD>"
$env:BLAGOSLOV_KEY_ALIAS         = "upload"
$env:BLAGOSLOV_KEY_PASSWORD      = "<YOUR_KEY_PASSWORD>"

cd android
.\gradlew.bat :app:bundleRelease
# Output: android/app/build/outputs/bundle/release/app-release.aab
```

---

## 7. Security, Privacy & Play Store Readiness

- **Zero secrets in source control:** Signing credentials are injected strictly via `BLAGOSLOV_KEYSTORE_*` environment variables; `*.jks`, `*.keystore`, `*.p12`, `.env*`, and `android/local.properties` are gitignored.
- **Release HTTPS-only:** `android/app/src/main/res/xml/network_security_config.xml` enforces `cleartextTrafficPermitted="false"` in release builds (debug flavor permits localhost/LAN testing only).
- **Tamper-evident updates:** `BundleSyncManager` verifies SHA-256 checksums and runs `PRAGMA quick_check` before atomically swapping the read-only catalog DB.
- **Zero telemetry / zero accounts:** No Firebase Analytics, no ad SDKs, no Google Play Services location dependency (`LocationHelper` uses Android's native `LocationManager`), and all user state stays locally on-device.
- **Legal attributions:** OpenStreetMap © contributors (ODbL) and KZP Open Data (`kolkostruva.bg`) attributions are displayed in-app (`Профил → Настройки и данни`); retail chain logos are intentionally not bundled in the APK.

---

## 8. Additional Architecture & Research Docs

- [docs/RESEARCH_REPORT.md](docs/RESEARCH_REPORT.md) — Live empirical audit of 9 data route families and 39 Bulgarian retail/aggregator endpoints, legal assessment (ЗАПСП / KZP), route ranking matrix, and blocked-route fallbacks.
- [docs/MOBILE_ARCHITECTURE_AND_DEDUP_REPORT.md](docs/MOBILE_ARCHITECTURE_AND_DEDUP_REPORT.md) — `$0` static-edge mobile architecture, empirical SQLite sizing, 3-layer deduplication & variant grouping design, PaddleOCR Cyrillic ONNX finding (vs ML Kit), and transport cost model.
- [docs/GOOGLE_PLAY_RELEASE_CHECKLIST.md](docs/GOOGLE_PLAY_RELEASE_CHECKLIST.md) — Release build signing, Data Safety disclosures, Privacy Policy template, and Play Store checklist.
- [docs/icon_general_deals.svg](docs/icon_general_deals.svg) — Geometric price-tag-with-`G` adaptive launcher icon source.

### Suggested Topics for Architecture Review & v1.1+ Improvements
1. **Multi-city scaling beyond Varna:** Sharding per-city `.sqlite.gz` bundles (`manifest.json` index of Bulgarian cities via KZP EKATTE codes + OSM per-city store bounding boxes) while keeping per-user downloads `< 600 KB`.
2. **US-datacenter reachability in GitHub Actions:** Improving reliability for the `3` Bulgarian retail endpoints that rate-limit/geo-block US runner IPs without introducing paid proxies.
3. **Cross-chain SKU normalization:** Pairing GTIN/EAN barcodes (DM, Technopolis, Praktiker, Open Food Facts) with bilingual brand + pack-unit normalization for true cross-chain `€/kg` and `€/L` comparison.
4. **On-device Cyrillic OCR (`OcrScannerContract`):** Wiring `StubPaddleOcrScanner` to `PaddleOCR cyrillic_PP-OCR` via `onnxruntime-android` (or Play Feature Delivery dynamic module so base APK stays `~2 MB`).
5. **Android persistence & test coverage:** Evaluating Room vs current lean raw `SQLiteDatabase` + adding Robolectric/instrumented tests for `CatalogDatabase`, `UserStateStore` v1→v3 migrations, and `BundleSyncManager` atomic swap/rollback.
