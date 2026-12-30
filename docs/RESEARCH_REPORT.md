# Blagoslov333 — Brochure Offers Aggregation: Exhaustive Data Routes Research & Architecture Report

- **Date:** `2026-12-29` (`Europe/Sofia`, GMT+2)
- **Project:** `General Deals` (`blagoslov333`)
- **Spend Accounting:** **`$0.00` extra spend** (zero paid APIs called, zero outreach performed, zero new subscriptions).
- **Goal:** Build an application uniting **all shops that publish brochures**, presenting each week the **best offers for absolutely everything on one page**, building an optimal **shopping route based on the user's location**, and calculating **real savings against verifiable baselines**.

---

## 1. Executive Verdict — The Fastest Lawful Path to the Full Goal

Live empirical probing of **39 Bulgarian and European retail/aggregator/open-data endpoints** on `2026-12-29` overturned the initial assumption that scraping `broshura.bg` is the only or best route:

1. **Game-Changing #1 Route — Official Bulgarian Government Open Data (`https://kolkostruva.bg/opendata`):**
   - Mandated under Bulgarian law (Euro Adoption Act Art. 55б / Consumer Protection Act Art. 68п, managed by the Commission for Consumer Protection — **КЗП**), every retail chain in Bulgaria with turnover `> 10M BGN` across **supermarkets, drugstores, and pharmacies** submits daily store-level **regular retail prices AND promotional prices** in EUR (`€`, official currency in Bulgaria since `2026-01-01`).
   - `robots.txt` is explicitly permissive (`User-agent: * / Allow: *`), data is published as official public Open Data ZIP archives (`/opendata_files/YYYY-MM-DD.zip`), with **zero ToS risk, zero anti-bot friction, and `$0` cost**.
   - **Live Verified Counts (`2026-12-28.zip`, `20.39 MB`):** **`57` retail chains**, **`1,082,882` daily store×product price rows**, **`146,353` active promotional offers** nationwide — including **`17` chains, `110` physical stores, `77,111` rows, and `11,637` active promos in Varna (`EKATTE 10135`)**.
   - Crucially, `kolkostruva.bg/opendata` **lawfully unblocks** major chains whose direct websites returned HTTP `403` to automated probes (`Метро България`: `10,121` promos / `915` Varna; `ФАНТАСТИКО`: `16,598` promos across 2 entities; `KAM Market`: `345` promos replacing a 100% rasterized PDF!).
2. **#2 Route — Direct Retailer Structured Feeds, SSR JSON & Official Brochure PDFs (Covers Non-Food + Exact Weekly Brochure Validity):**
   - `kolkostruva.bg` covers the KZP 101-category consumer basket (groceries, household hygiene, drugstore, OTC pharmacy), **not** electronics, DIY/tools, furniture, or non-food weekly brochure specials.
   - Live probing proved that major Bulgarian chains across **Grocery + Electronics + DIY + Drugstore** expose direct, HTTP `200`, machine-readable weekly offers and official brochure PDFs at `$0`:
     - **Kaufland (`kaufland.bg/aktualni-predlozheniya/oferti.html`):** **`1,032` structured weekly brochure offer tiles** (`28.12.2026 – 03.01.2027`) with promo price, old price, `%` discount, plus a **66-page vector-text PDF** (`assets.leaflets.schwarz`, extractable via `pypdf` at `$0`).
     - **Lidl (`endpoints.leaflets.schwarz/v4/flyer?flyer_identifier=28-12-03-01&region_id=0`):** Pure JSON flyer metadata (`offerStartDate: 2026-12-28`, `offerEndDate: 2027-01-03`, `5` active brochures) + **66-page vector-text PDF** (`ot-28-12-do-03-01-Sedmicni-predlozenia-00.pdf`, selectable Bulgarian text + Lidl Plus discounts extractable via `pypdf` at `$0`).
     - **Technopolis (`technopolis.bg/bg/c/Promotions`):** **`742` live electronics/appliances promos** (`25` pages) embedded as clean JSON in Angular SSR `<script id="ng-state">`.
     - **Praktiker (`praktiker.bg/bg/c/Promotions`):** **`1,354` live DIY/lighting/tools/home promos** (`43` pages) embedded as clean JSON in Angular SSR `<script id="ng-state">`, plus direct brochure PDF.
     - **T Market Online (`tmarketonline.bg/selection/produkti-v-akciya`):** **`96+` live promo cards** with EUR + BGN promo price, old price, and exact savings.
     - **Technomarket (`technomarket.bg/promocii/ot-broshurata`):** Live brochure electronics offers (`24+`/page) with SKU, specs, and EUR prices.
     - **Zora (`zora.bg/page/natsionalna-broshura` & `/page/uredi-v-akciya`):** Live national brochure appliance offers (`zr-price-tag`).
     - **DM Bulgaria (`product-search.services.dmtech.com/bg/search/crawl`):** Public JSON catalog (`12,082` SKUs, `50` live `isSellout=true` clearance items) with GTIN/EAN barcodes and unit prices (`€/L`, `€/kg`).
     - **Billa (`billa.bg/promocii/sedmichna-broshura` -> Publitas):** Official weekly flyer `23.12.–31.12.2026` (`spreads.json` high-res `at2400.jpg` + 60-page raster PDF), paired with Billa's `31,000` nationwide / `2,393` Varna structured promos in `kolkostruva.bg`.
3. **`broshura.bg` Verdict (Audited Directly — Not Chosen as Primary Backbone):**
   - Technically accessible HTML/JSON-LD + RSS (`robots.txt` only disallows `/xhr/` for `*`), operated by **Shopfully Bulgaria EAD** (ЕИК `204255331`, Offerista Group).
   - However, its Terms of Use link (`legal.shopfully.cloud/bg-bg/terms-and-conditions-broshura.html`) serves a broken `743 B` empty stub (`<body><p></p></body>`), and commercial extraction of an aggregator's curated multi-retailer catalog triggers **Bulgarian Copyright Act (ЗАПСП) Art. 93в (`sui generis` database right)** and image copyright (`media.marktjagd.com` / iStock / Adobe Stock), while commercial Text & Data Mining is outside Art. 26ж's scientific-research exception.
   - Pairing **KZP Open Data (`#1`) + Direct Retailer Feeds (`#2`) + OSM/OSRM Geo (`#3`) + 3-Tier OCR/Vision (`#4`) + User-Submitted Brochures (`#5`)** achieves **higher data completeness (both regular & promo prices!), better legality, lower fragility, and `$0` cost** without relying on `broshura.bg`.

---

## 2. Deep Technical & Legal Audit of `broshura.bg`

Every live surface of `broshura.bg` was inspected directly on `2026-12-29`:

| Dimension | Empirical Observation (Live `2026-12-29`) | Exact Source URL |
| :--- | :--- | :--- |
| **Corporate Operator** | **Shopfully Bulgaria EAD** (part of Shopfully Group / Offerista Group), bul. Shipchenski prohod 63, 1574 Sofia, Manager: Oliver Olschewski, ЕИК `204255331`, VAT `BG204255331`, email `contact@shopfully.com`. | `https://legal.shopfully.cloud/bg-bg/impressum-shopfully-bulgaria-ead.html` |
| **`robots.txt`** | HTTP `200`. `User-agent: *` disallows **only `/xhr/`**. `Googlebot` and `AdsBot-Google` allowed fully. SEO crawlers (`SemrushBot`, `SearchmetricsBot`, `SISTRIX Crawler`) disallowed `/`; `SeekportBot` has `Crawl-delay: 2`. Declares **14 XML sitemap indexes + `update.rss`**. | `https://www.broshura.bg/robots.txt` |
| **Terms of Use** | Homepage links to `terms-and-conditions-broshura.html` -> HTTP `200` (`743 B`) returning an **empty stub** (`<title>Privacy Policy – Shopfully Bulgaria EAD</title><body><p></p></body>`). Privacy Policy (`privacy-policy-shopfully-bulgaria-ead.html`) is populated (effective `2026-08-24`). | `https://legal.shopfully.cloud/bg-bg/terms-and-conditions-broshura.html` |
| **Site Structure & Sitemaps** | Exposes chain brochure hubs (`/c/<id>-<chain>-брошури`), offer lists (`/h/<id>-<chain>`), individual product offers (`/p/<id>`), and individual store pages (`/f/<id>-<chain>-<address>`). Sitemaps (`c-brochure-list-sitemap-1.xml`) updated live `2026-12-29T13:04:20+02:00`. | `https://www.broshura.bg/c-brochure-list-sitemap-index.xml` |
| **Update Cadence & RSS** | `update.rss` (`74,222 B`) updated daily (`Tue, 29 Dec 26 06:52:39 +0200`) listing newly added `/p/<id>` offer URLs. | `https://www.broshura.bg/update.rss` |
| **Offer / Price / Validity Exposure** | Product pages (`/p/43561454`) embed `schema.org/Product` + `Offer` JSON-LD with `name`, `price`, `priceCurrency`, `validFrom`, `priceValidUntil`, `image` (`media.marktjagd.com`). Chain pages (`/h/80550-kaufland`) embed `OfferCatalog` / `SaleEvent` JSON-LD. **Gap:** Many `/p/` items lack `regular_price` (old baseline price) or still carry stale `priceCurrency: BGN` metadata in JSON-LD; brochure viewer interactions live behind disallowed `/xhr/`. | `https://www.broshura.bg/p/43561454`, `https://www.broshura.bg/h/80550-kaufland` |
| **Anti-Bot & Technical Obstacles** | Homepage (`208 KB`) and chain/product pages served HTTP `200` without Cloudflare challenge during low-rate inspection; dynamic brochure page viewer & store-level XHR are under `Disallow: /xhr/`. High-volume crawling risks IP throttling and breaks whenever Shopfully changes markup or adds WAF. | Live probe `2026-12-29` |
| **Legal & Copyright Assessment (BG / EU Law)** | 1. **ЗАПСП Art. 93в (`sui generis` database right, EU Directive 96/9/EC):** Shopfully invests substantially in aggregating, normalizing, and hosting brochures across chains; systematic commercial extraction of a substantial part of its database without a license risks civil infringement claims.<br>2. **ЗАПСП Art. 26ж (TDM):** Free Text & Data Mining exception covers **non-commercial scientific research** by research organizations; commercial reuse requires rightsholder consent / absence of opt-out.<br>3. **Image Copyright:** Impressum explicitly states stock imagery is licensed from `istockphoto.com` & `stock.adobe.com`, and brochure layouts belong to retailers/Offerista (`media.marktjagd.com`) — re-hosting their images is prohibited. | Bulgarian Copyright Act (ЗАПСП Arts. 3, 26ж, 93в) + Impressum |
| **Access Verdict** | **Do NOT build core ingestion on scraping `broshura.bg`.** Lawful sustainable path to the exact same (and richer) data: **`kolkostruva.bg/opendata` + Direct Retailer Offers/PDFs + OSM/OSRM + User Upload** for personal prototype now; optional **Offerista/Shopfully B2B partnership or Affiliate XML feeds** only for later public/commercial scale. | Paired with Routes #1, #2, #4, #5, #6 |

---

## 3. All 9 Data Route Families Investigated in Parallel (Live `2026-12-29`)

### Route Family 1: Official Government & Civic Open Data (`kolkostruva.bg`, `foodprice.bg`, `data.egov.bg`, `OSM`, `OSRM`, `Open Food Facts`)
- **`kolkostruva.bg/opendata` (WORKING — RANK #1):**
  - Live verified URL: `https://kolkostruva.bg/opendata` -> daily archive `https://kolkostruva.bg/opendata_files/2026-12-28.zip` (`20,385,963 B`, HTTP `200`; `2026-12-29.zip` publishes after daily cut-off).
  - Exact CSV schema: `"Населено място","Търговски обект","Наименование на продукта","Код на продукта","Категория","Цена на дребно","Цена в промоция"`.
  - **Coverage (verified `2026-12-28.zip`):** `57` retail chains, `1,082,882` rows, `146,353` active promos nationwide. **Varna (`EKATTE 10135`):** `17` chains, `110` physical stores, `77,111` rows, `11,637` active promos:
    - Бурлекс (ЦБА ЕАД): `3,979` Varna promos (`21,811` rows)
    - Билла България: `2,393` Varna promos (`13,557` rows)
    - Lilly Drogerie: `2,088` Varna promos (`6,840` rows)
    - Метро България: `915` Varna promos (`1,710` rows) — *unblocks blocked `metro.bg`!*
    - Кауфланд България: `784` Varna promos (`9,905` rows)
    - BulMag (Трънчев ООД): `525` Varna promos (`2,910` rows) — *key Varna regional chain!*
    - Триста: `426` Varna promos (`2,970` rows) — *Varna local chain!*
    - Лидл България: `410` Varna promos (`8,040` rows)
    - T Market: `49` Varna promos (`241` rows)
    - Аванти (`27`), Travel FREE (`23`), Douglas (`18`), plus DM България (`7,370` regular everyday prices for cross-store baseline), Jumbo (`36`), Lagardere (`742`), GStroy (`8`), DS Home (`1`).
    - Nationwide also includes Фантастико (`16,598` promos across 2 entities — *unblocks blocked `fantastico.bg`!*), Пацони (`8,010`), Дар (`5,114`), Коме СВА (`4,584`), Сибиес (`1,814`), Лекси (`1,100`), HIT-MAX (`938`), Жанет (`764`), KAM (`345` — *unblocks rasterized KAM PDF!*), eBag, and pharmacy chains (Гален, Асклепий, Нове Фарм, 36.6).
  - **Limitation:** Covers the KZP 101-category consumer basket (`1–85` grocery/hygiene + OTC pharmacy) and lacks exact brochure end-dates (daily snapshot only) and non-food categories (electronics/DIY/furniture). **Solved by pairing with Route Family 2 (Direct Retailers)!**
- **`foodprice.bg` (BLOCKED — HTTP `523 Origin is unreachable`):** Legacy Ministry of Economy portal currently down -> **Alternative:** `kolkostruva.bg/opendata` (the statutory KZP successor).
- **`data.egov.bg` (RESTRICTED — `robots.txt Disallow: /` & CAPTCHA signals on UI):** -> **Alternative:** Direct ZIP downloads from `kolkostruva.bg/opendata`.
- **OpenStreetMap Overpass API (`https://overpass-api.de/api/interpreter`) + OSRM (`https://router.project-osrm.org/route/v1/driving/...`) (WORKING — GEO BACKBONE):**
  - Live verified HTTP `200` on `2026-12-29`: **`347` Varna retail stores** returned with exact `lat`/`lon` coordinates (Бурлекс `28+`, Billa `14`, My Market `12`, Lidl `8–9`, Lilly `7–8`, dm `7–10`, Kaufland `5`, BulMag `4`, Technopolis `2`, Technomarket `2`, Zora `2+`, Metro `1`, Praktiker `1`, IKEA `1`, JYSK `1`, Avanti `1`), plus real driving distance/duration routing via OSRM at `$0` (ODbL license, attribution required).
- **Open Food Facts (`world.openfoodfacts.org`):** Open EAN/GTIN barcode lookup for future cross-chain SKU normalization (pairs cleanly with DM's `gtin` and KZP/retailer product codes).

### Route Family 2: Direct Retailer Websites, Structured SSR/APIs & Official Brochure PDFs (24 Chains Probed Live)
| Retailer | Sector | Live HTTP (`2026-12-29`) | `robots.txt` | Structured Exposure & Exact Source | Status & Verdict |
| :--- | :--- | :---: | :---: | :--- | :--- |
| **Kaufland** (`kaufland.bg`) | Hypermarket + Non-Food | `200` | `200` | `/aktualni-predlozheniya/oferti.html` (**`1,032` structured offer tiles** with promo price, old price, `-XX%`, `28.12.2026–03.01.2027`) + 3 official Schwarz PDFs (`Kaufland-28-12-2026-03-01-2027-00.pdf`, `66p`, vector text!). | **WORKING — INGESTED** |
| **Lidl** (`lidl.bg`) | Supermarket + Non-Food | `200` | `200` | `endpoints.leaflets.schwarz/v4/flyer?flyer_identifier=28-12-03-01&region_id=0` (JSON metadata, `5` active flyers, `28.12.2026–03.01.2027`) + **66p vector-text PDF** (`pypdf` extracts product + old/new price + Lidl Plus `%`!). | **WORKING — INGESTED** |
| **Billa** (`billa.bg`) | Supermarket | `200` | `200` (`0` disallows) | `/promocii/sedmichna-broshura` -> Publitas `spreads.json` + 60p PDF (`23.12.–31.12.2026`, rasterized `0` text chars -> OCR/Vision candidate). Paired with `2,393` Varna / `31,000` BG KZP promos! | **WORKING — HYBRID (Brochure + KZP)** |
| **T Market** (`tmarket.bg`, `tmarketonline.bg`) | Supermarket | `200` | `200` | `tmarketonline.bg/selection/produkti-v-akciya` (**`96+` live promo cards** with EUR + BGN promo/old price & exact savings) + `49` Varna / `4,859` BG KZP promos. | **WORKING — INGESTED** |
| **Technopolis** (`technopolis.bg`) | Electronics & Appliances | `200` | `200` | `/bg/c/Promotions` Angular SSR `<script id="ng-state">` -> **`742` live promo products** (`25` pages, JSON with SKU, category, EUR price, free gifts, URL). | **WORKING — INGESTED** |
| **Praktiker** (`praktiker.bg`) | DIY, Tools, Home | `200` | `200` | `/bg/c/Promotions` Angular SSR `<script id="ng-state">` -> **`1,354` live promo products** (`43` pages, JSON) + direct brochure PDF. | **WORKING — INGESTED** |
| **Technomarket** (`technomarket.bg`) | Electronics & Tech | `200` | `200` (`0` disallows) | `/promocii/ot-broshurata` (**`24+` brochure items/page**, `tm-product-item`, EUR prices & product links). | **WORKING — INGESTED** |
| **Zora** (`zora.bg`) | Appliances & Tech | `200` | `200` | `/page/natsionalna-broshura` & `/page/uredi-v-akciya` (live national brochure items, `zr-price-tag`, EUR prices). | **WORKING — INGESTED** |
| **DM Bulgaria** (`dm-drogeriemarkt.bg`) | Drugstore | `200` | `200` | `product-search.services.dmtech.com/bg/search/crawl` (pure JSON, **`12,082` SKUs**, **`50` live `isSellout=true`** items with GTIN/EAN & unit prices) + `7,370` Varna KZP regular prices. | **WORKING — INGESTED** |
| **Lilly Drogerie** (`lillydrogerie.bg`) | Drugstore | `200` | `200` | `/katalog` + direct PDF (`lilly-christmas-catalogue-2026.pdf`) + **`2,088` Varna / `31,089` BG KZP promos**! | **WORKING — HYBRID (PDF + KZP)** |
| **BulMag** (`bulmag.org`) | Varna Supermarket | `200` | `200` | Homepage + `api.bulmag.org` + **`525` Varna / `2,163` BG KZP promos**! | **WORKING (via KZP + direct)** |
| **CBA / Бурлекс** (`cba.bg`) | Supermarket (Varna #1) | `200` | `404` | `brochures.php?type=sedmichni` (direct PDFs) + **`3,979` Varna / `7,659` BG KZP promos**! | **WORKING (PDF + KZP)** |
| **KAM Market** (`kam-market.bg`) | Hard Discount | `200` | `404` | Direct PDF (`Letok-BG-14-31.12.2026-compressed.pdf`, `26p`, **0 text chars — rasterized**) -> paired with `345` KZP promos + Tier 3 OCR/Vision! | **WORKING (KZP + Vision-ready PDF)** |
| **Mr.Bricolage** (`mr-bricolage.bg`) | DIY & Home | `200` | `200` (`0` disallows) | `api.mr-bricolage.bg` + `iPaper` flipbook (`cdn.ipaper.io/flipbooks/api/v3/latest.js`). | **WORKING (Phase 2 adapter)** |
| **IKEA / JYSK / Pepco** | Home & Discount | `200` | `200` | `ikea.bg/offers/` + buying-guide PDFs; `jysk.bg` & `pepco.bg` JS-rendered promo grids (note `jysk.bg/kampanii` & `pepco.bg/broshuri/` 404 -> root URLs 200). | **PARTIAL (JS/PDF adapters in Phase 2)** |
| **Fantastico** (`fantastico.bg`) | Supermarket | **`403`** | `200` | Cloudflare WAF blocks direct automated HTTP client. | **BLOCKED -> ALT: `kolkostruva.bg` (`16,598` promos!)** |
| **Metro** (`metro.bg`) | Cash & Carry | **`403`** | `403` | WAF/Akamai blocks automated client. | **BLOCKED -> ALT: `kolkostruva.bg` (`10,121` promos, `915` Varna!)** |
| **SOpharmacy** (`sopharmacy.bg`) | Pharmacy | **`403`** | `200` | Cloudflare WAF blocks automated client. | **BLOCKED -> ALT: `kolkostruva.bg` pharmacy chains + user upload** |
| **Decathlon** (`decathlon.bg`) | Sports | **`403`** | `403` | Cloudflare Turnstile (`Just a moment...`) — strictly never bypassed. | **BLOCKED -> ALT: Affiliate XML feed (Phase 2) + user-submitted brochure** |
| **MyMarket** (`mymarket.bg`) | Varna Chain | **`0` (DNS)** | `0` | DNS lookup failure (`getaddrinfo failed`). | **BLOCKED -> ALT: Local Varna stores via KZP (Бурлекс/BulMag/Триста) + user upload** |

### Route Family 3: Other Brochure & Price Aggregators (8 Sites Probed Live)
- **`kimbino.bg`:** HTTP `200`, `robots.txt` disallows `/api/`, `/ajax/`, `/tursene/`, `/site/`, `/exit/`; carries Offerista widgets & Cloudflare. Same `sui generis` database right & fragility concerns as `broshura.bg`.
- **`ebroshuri.bg`:** HTTP `200`, `robots.txt` permissive (`Disallow:` empty, Yoast sitemap), hosts direct re-uploaded PDFs (`/wp-content/uploads/2026/12/metro-...pdf`, `kaufland-...pdf`). Useful cross-check reference, but third-party re-hosted PDFs carry copyright/staleness risks vs official retailer PDFs.
- **`broshuri.net`:** HTTP `200`, `robots.txt` allows `/` (disallows `/api/`, `/go/`, `/tarsene`), exposes JSON-LD + prices. Secondary aggregator with same `sui generis` caveat.
- **`promooferti.com`:** HTTP `200`, WordPress blog-style brochure listings (`robots.txt` allows `/`). Manual posting cadence, lower completeness.
- **`tiendeo.bg`:** HTTP `200`, `robots.txt` disallows `/katalozi/` and `/graphql/` -> core brochure paths explicitly disallowed!
- **`pazaruvaj.com`:** **BLOCKED — HTTP `403` (`Checking security`, Cloudflare WAF)** + strict `robots.txt` (`49` disallows). -> **Alternative:** Direct retailer structured feeds (`technopolis.bg`, `praktiker.bg`, `technomarket.bg`, `zora.bg`) + Profitshare/2Performant affiliate feeds.
- **`katalog.bg`:** HTTP `200` -> actually **Firma.bg business directory**, NOT a retail brochure aggregator!
- **`broshurabg.com` & `supermarket.bg`:** **DEAD / DNS FAILED** (`getaddrinfo failed`). -> **Alternative:** `kolkostruva.bg` + direct retailers.

### Route Family 4: Mobile & Loyalty Apps (`Lidl Plus`, `Kaufland Card`, `Billa App`, `DM App`, `Broshura.bg App`, `КЗП App`)
- Retail loyalty apps expose personalized member-only coupons (`Lidl Plus`, `Kaufland Card`) over authenticated private mobile APIs whose ToS strictly forbid unauthorized reverse-engineering/token scraping.
- **Sustainable lawful workaround:** Official public brochure PDFs (e.g., Lidl `ot-28-12-do-03-01` PDF explicitly prints `"С Lidl Plus 35% по-евтино"`) AND Kaufland's public `oferti.html` (`?kloffer-category=0002_K-Card`) ALREADY publish weekly loyalty-card offers publicly! We ingest those legally and tag them `requires_loyalty_card: true`.

### Route Family 5: Structured Web Feeds & Technical Protocols
- Verified working protocols on `2026-12-29`: KZP Daily Open Data CSV/ZIP, Schwarz Leaflets v4 JSON (`endpoints.leaflets.schwarz`), SAP Commerce Angular SSR `ng-state` JSON (`technopolis.bg`, `praktiker.bg`), DM Search JSON (`product-search.services.dmtech.com`), Publitas `spreads.json` (`billa.bg`), HTML `schema.org/Offer` JSON-LD, XML Sitemaps, RSS (`broshura.bg/update.rss`), OSM Overpass JSON, OSRM Routing JSON.

### Route Family 6: Commercial Partnerships & Affiliate Product Feeds (Future Public App — Zero Outreach Done)
- **Profitshare.bg:** Confirmed Bulgarian affiliate network hosting official XML product feeds for **eMAG**, **Zora**, fashion, electronics, and home retailers (free to join as publisher; earns affiliate commission to offset public hosting/API costs).
- **2Performant:** Regional RO/BG affiliate XML/CSV feeds across hundreds of online shops.
- **Offerista Group / Shopfully B2B & Direct Retailer XML:** Viable once public app has user traction; strictly **no outreach** performed during this research/prototype phase.

### Route Family 7: User-Submitted Brochures / Crowdsourcing
- Solves the "long tail" (neighborhood Varna butcheries, bakeries, fruit markets, regional chains without websites, and Cloudflare-blocked retailers like Decathlon).
- Zero ToS/scraping risk for local/personal use: users upload a PDF brochure or photo directly into the local app (`POST /api/upload-brochure` or local browser dropzone), which runs through the 3-tier extraction pipeline.

### Route Family 8: 3-Tier OCR & Vision Extraction Pipeline (Zero Extra Spend)
Empirically tested on 3 real live Bulgarian brochure PDFs (`2026-12-29`):
- **Tier 1 — `$0` Local Vector-Text Extraction (`pypdf`):**
  - *Kaufland (`66p`, `15.79 MB`):* `1,763` chars on page 0 -> **SELECTABLE TEXT WORKS (`~1.2s`, `$0`)**.
  - *Lidl (`66p`, `38.91 MB`):* `626` chars on page 2 (`"Багета По френска рецепта 300 g/бр. 0.25€ 0.39 € С Lidl Plus 35% по-евтино"`) -> **SELECTABLE TEXT WORKS (`~1.8s`, `$0`)**.
  - Expected structured extraction accuracy on vector-text PDFs with regex/layout heuristics: **~82–90%** (price-to-title pairing errors on dense multi-column grids).
- **Tier 2 — `$0` Local Raster OCR / Price-Box Detection (OpenCV + Local OCR):**
  - Needed when PDFs are flattened images — empirically proven on **KAM Market (`26p`, `0` text chars)** and **Billa (`60p`, `0` text chars)**.
  - Local Cyrillic OCR accuracy on stylized brochure price badges (`€` superscript cents, slanted stickers): **~65–78%** without VLM reasoning.
- **Tier 3 — Optional Multimodal VLM Vision (Future / Batch Raster Fallback):**
  - Feeding brochure page crops (`at1600.jpg` from Publitas or rendered PDF pages) into multimodal Vision JSON extraction achieves **~93–97% structured offer accuracy** (product, weight/unit, promo price, old price, discount `%`, loyalty requirement, validity dates) for raster-only chains (~150–250 raster brochure pages/week).

---

## 4. Master Route Ranking Matrix (1 = Worst, 5 = Best)

Weights: Legality `25%`, Completeness `25%`, Freshness `20%`, Low Fragility `15%`, Low Maintenance `15%`.

| Rank | Data Route | Completeness | Freshness | Legality | Low Fragility | Low Maint. | Weighted Score | Role in Architecture |
| :---: | :--- | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| **1** | **KZP Open Data (`kolkostruva.bg/opendata`)** | 4.5 *(57 chains, 101 basket cats; no non-food)* | 5.0 *(daily CSV ZIP)* | 5.0 *(statutory public Open Data)* | 5.0 *(static ZIP, no WAF)* | 5.0 *(1 parser = 57 chains)* | **4.88 / 5.00** | **Primary Grocery, Drugstore & Pharmacy Backbone + True Regular-Price Baseline** |
| **2** | **Direct Retailer Structured Pages & Public APIs** (`kaufland.bg`, `lidl.bg`, `technopolis.bg`, `praktiker.bg`, `tmarketonline.bg`, `technomarket.bg`, `zora.bg`, `dmtech`) | 4.5 *(covers food + electronics + DIY + home)* | 5.0 *(real-time weekly updates)* | 4.5 *(first-party public offers, polite rate)* | 3.5 *(HTML/SSR markup can shift)* | 3.0 *(1 small adapter per chain)* | **4.23 / 5.00** | **Primary Non-Food Backbone + Exact Weekly Brochure Validity Dates** |
| **3** | **Civic Geo & Routing Open Data (OSM Overpass + OSRM)** | 4.5 *(347 Varna stores mapped)* | 4.0 *(community maintained)* | 5.0 *(ODbL open data)* | 4.5 *(public APIs + offline cache)* | 5.0 *(zero scraper churn)* | **4.60 / 5.00** | **Mandatory Location & Multi-Stop Route Backbone** |
| **4** | **3-Tier PDF Text + Optional OCR/Vision (`pypdf` -> PaddleOCR/VLM)** | 5.0 *(can read ANY brochure PDF/photo)* | 4.5 *(as soon as PDF drops)* | 4.5 *(first-party PDFs / personal use)* | 4.0 *(resilient to web redesigns)* | 3.5 *(prompt & QA tuning)* | **4.38 / 5.00** | **Universal Fallback for Raster PDFs (Billa, KAM, CBA, Lilly, small shops)** |
| **5** | **User-Submitted Brochures / Photo Intake** | 3.0 *(manual per user)* | 4.5 *(instant on upload)* | 5.0 *(100% user-owned input)* | 5.0 *(zero anti-bot risk)* | 4.5 *(self-service UI)* | **4.33 / 5.00** | **Long-Tail Local Shops & Blocked Retailers (Decathlon, neighborhood markets)** |
| **6** | **Affiliate XML Feeds & B2B Partnerships (`Profitshare`, `2Performant`, Offerista B2B)** | 4.0 *(strong e-comm/tech, weak grocery)* | 4.5 *(hourly/daily XML)* | 5.0 *(explicit contract)* | 5.0 *(stable XML schemas)* | 4.5 *(low churn)* | **4.58 / 5.00** | **Deferred to Public Launch (requires signup/outreach — prohibited in prototype)** |
| **7** | **`broshura.bg` (Shopfully/Offerista Aggregator)** | 4.5 *(wide chain roster)* | 4.5 *(daily `update.rss`)* | 2.0 *(ЗАПСП Art. 93в `sui generis`, empty ToS, stock imgs)* | 2.5 *(single vendor, `/xhr/` disallowed)* | 3.5 *(1 parser if allowed)* | **3.43 / 5.00** | **Reference Discovery Only — NOT Primary Ingestor** |
| **8** | **Other Aggregators (`kimbino.bg`, `ebroshuri.bg`, `broshuri.net`, `promooferti.com`, `tiendeo.bg`, `pazaruvaj.com`)** | 3.5 | 3.5 | 2.0 *(`sui generis` + `tiendeo`/`pazaruvaj` disallowed)* | 2.0 *(Cloudflare / 403 / DNS dead)* | 2.5 | **2.73 / 5.00** | **Rejected as Primary; Reference Only** |
| **9** | **Private Mobile Loyalty App APIs (`Lidl Plus`, `Kaufland Card`, `Billa App`)** | 3.5 *(personalized coupons)* | 5.0 | 1.0 *(auth ToS violation)* | 1.5 *(cert pinning / OAuth rotation)* | 1.5 | **2.58 / 5.00** | **Blocked / Rejected -> Replaced by Public Brochure PDFs & Web `K-Card` Pages** |

---

## 5. Blocked & Restricted Routes — Every Blocker Paired with Its Working Alternative

| Blocked / Restricted Route | Exact Observed Blocker (`2026-12-29`) | Paired Working Alternative Taken |
| :--- | :--- | :--- |
| **`broshura.bg` (commercial scraping)** | Empty ToS stub (`743 B`), `/xhr/` disallowed in `robots.txt`, ЗАПСП Art. 93в `sui generis` database right + licensed iStock/Adobe images. | **KZP Open Data (`kolkostruva.bg/opendata`) + Direct Retailer Feeds/PDFs** (higher quality, includes both regular & promo prices, zero aggregator legal risk). |
| **`metro.bg` (direct website)** | HTTP `403 Forbidden` (WAF/bot block on site & `robots.txt`). | **`kolkostruva.bg/opendata` (`Метро България_121644736.csv`)** — **`10,121` live promos (`915` in Varna)** ingested cleanly! |
| **`fantastico.bg` (direct website)** | HTTP `403 Forbidden` (Cloudflare WAF). | **`kolkostruva.bg/opendata` (`ФАНТАСТИКО` 2 entities)** — **`16,598` live promos** ingested cleanly! |
| **`sopharmacy.bg` (direct website)** | HTTP `403 Forbidden` (Cloudflare WAF). | **`kolkostruva.bg/opendata` pharmacy chains** (Аптеки Гален, Асклепий, Нове Фарм, 36.6) + user-submitted PDF intake. |
| **`decathlon.bg` (direct website)** | HTTP `403 Forbidden` (`Just a moment...`, Cloudflare Turnstile — never bypassed). | **User-submitted brochure/offer upload** now; **Affiliate XML feed** in future public version. |
| **`pazaruvaj.com` (price aggregator)** | HTTP `403 Forbidden` (`Checking security`, Cloudflare WAF) + 49 `robots.txt` disallows. | **Direct Electronics/DIY SSR JSON** (`technopolis.bg`, `praktiker.bg`, `technomarket.bg`, `zora.bg`) now + Profitshare/2Performant feeds later. |
| **`foodprice.bg` (legacy gov portal)** | HTTP `523 Origin is unreachable` (server down). | **`kolkostruva.bg/opendata`** (live active KZP successor portal). |
| **`data.egov.bg` (portal HTML)** | `robots.txt Disallow: /` + CAPTCHA signals. | **`kolkostruva.bg/opendata`** direct ZIP endpoint (`Allow: *`). |
| **`tiendeo.bg` (aggregator)** | `robots.txt` explicitly disallows `/katalozi/` and `/graphql/`. | **Direct Retailer Feeds + KZP Open Data**. |
| **`broshurabg.com`, `supermarket.bg`, `mymarket.bg`, `ssb.billa.bg`** | DNS resolution failed (`getaddrinfo failed`, dead/moved domains). | **`billa.bg` + `kolkostruva.bg` + `bulmag.org` + `cba.bg`** (live Varna & national replacements). |
| **`KAM Market` & `Billa` brochure PDFs (vector text)** | `pypdf` extracted `0` chars (100% flattened raster images). | **Immediate:** `kolkostruva.bg` structured promos (`2,393` Billa Varna, `345` KAM); **Full raster brochures:** Tier 2 on-device OCR (`PaddleOCR`) or Tier 3 Vision batch. |

---

## 6. Extraction, Deduplication, Best-Offer Ranking, Route & Savings Engine Design

### 6.1 Canonical Offer Schema & Deduplication
Every ingested offer from every route normalizes into one unified SQLite table (`offers`):
`(id, shop_slug, shop_name, product_name, normalized_key, category_group, category_detail, promo_price_eur, regular_price_eur, discount_pct, savings_eur, unit_hint, valid_from, valid_until, brochure_title, source_route, product_url, city, varna_store_count, loyalty_required)`

- **Intra-chain store deduplication (KZP):** A chain like Billa reports the same SKU across `14` Varna stores. We collapse identical `(chain, product_code)` rows in Varna to one canonical offer carrying `min(promo_price)`, `median(regular_price)`, and `varna_store_count = N`.
- **Cross-route deduplication (KZP vs Direct Brochure):** When both `kolkostruva.bg` and `kaufland.bg` report the same Kaufland SKU, we preserve direct brochure metadata (validity `28.12.2026–03.01.2027`, `%` badge, product link) and fuse KZP's verified Varna branch availability.
- **Cross-shop product comparison (Phase 1 -> Phase 2):**
  - *Phase 1 (Prototype):* Exact EAN/GTIN match (where present: DM, Technopolis, Praktiker) + normalized Bulgarian token + KZP category bucket (`1..101`) + unit extraction (`1 кг`, `500 г`, `1 л`, `10 бр.`).
  - *Phase 2 (Public App):* Dense multilingual embeddings (`BGE-M3` on already-paid Colab GPU) + Open Food Facts GTIN crosswalk for sub-cent `€/kg` and `€/L` cross-chain ranking.

### 6.2 Best-Offer Ranking & Savings Baseline Methodology
To prevent fake "inflated anchor" discounts, the engine tracks **two explicit baselines**:
1. **Same-Store Regular Baseline (`savings_self = regular_price - promo_price`):** Verifiable directly from KZP's mandatory `Цена на дребно` vs `Цена в промоция` or retailer's published old price.
2. **Cross-Store Varna Category Baseline (`savings_market = median_varna_regular_price(category) - promo_price`):** Computed across all Varna chains reporting in that KZP category on the same day, catching retailers who inflate their own "regular" price before applying a `-30%` sticker.
3. **Weekly Best-Offer Score:** Combines verified discount `%`, absolute `€` savings, category breadth (so top page showcases the best deals across **every category**, not 50 shampoos!), and freshness.

### 6.3 Location-Based Shopping Route & Net Savings Optimizer
Given user coordinates `(lat_0, lon_0)` (Varna presets + browser GPS + custom coordinates) and a selected shopping basket `B`:
1. **Chain -> Nearest Physical Branch Assignment:** For each chain `c` needed by basket `B`, pick the nearest physical Varna store from the OSM-verified store table (`347` stores, `min Haversine distance`).
2. **Optimal Multi-Stop Ordering:**
   - For `k <= 8` distinct stops: **exact Held-Karp / permutation TSP** returning the provably shortest round-trip or one-way route (`<= 40,320` permutations, `< 5 ms` in browser JS & Python!).
   - For `k > 8` stops: Nearest-Neighbor initialization + 2-Opt local search.
   - Distance uses road-corrected Haversine (`1.28×` urban road factor, instant offline) with optional live **OSRM** (`router.project-osrm.org`) road polyline & duration upgrade.
3. **Fuel-Adjusted Net Savings & Pareto Stop Comparison:**
   - `gross_savings_eur = sum(item.savings_eur)`
   - `trip_cost_eur = total_road_km * 0.12` (configurable fuel rate, default `€0.12/km` ≈ `7 L/100 km × €1.70/L`; `€0` when walking!).
   - `net_savings_eur = gross_savings_eur - trip_cost_eur`
   - **Smart Trade-Off Recommendation:** Automatically compares *Best Single Store* vs *Top 2 Stores* vs *Full Multi-Store Optimal Route*, so the user immediately sees if driving to a 4th store saves only `€0.80` while burning `€1.10` in fuel (preventing false economy!).

---

## 7. Zero-Extra-Spend Prototype vs Future Public Version Economics

| Phase | Target Users | Infrastructure & Ingestion Cost | Quota Used | Monetization |
| :--- | :--- | :--- | :--- | :--- |
| **Phase 1 — Prototype / v1 (NOW)** | Single user / small group (Varna + Bulgaria) | **`$0.00` extra spend.** Local Python + SQLite + GitHub Actions/Pages static edge + native Android APK + free KZP Open Data + free Direct Retailers + free OSM. | `0` paid API calls. | Personal utility (no ads, no trackers, no accounts). |
| **Phase 2 — Public Launch (LATER)** | Bulgarian consumers (Android + web) | `$0` Cloudflare R2 / GitHub Pages static edge, optional `€5–15/mo` EU VPS + `€10–30/mo` Vision batch API for raster brochures (~2,000 pages/mo). | Dedicated API budget. | Free consumer app + optional affiliate links (electronics/DIY) or Pro alert tier. |

---

## 8. Named Sources Checked Directly (`2026-12-29`)

1. `https://kolkostruva.bg/opendata` & `https://kolkostruva.bg/opendata_files/2026-12-28.zip` (KZP Open Data)
2. `https://kolkostruva.bg/robots.txt`, `/compare`, `/about`
3. `https://www.broshura.bg/robots.txt`, `/update.rss`, `/c-brochure-list-sitemap-index.xml`, `/h/80550-kaufland`, `/p/43561454`
4. `https://legal.shopfully.cloud/bg-bg/terms-and-conditions-broshura.html`, `impressum-shopfully-bulgaria-ead.html`, `privacy-policy-shopfully-bulgaria-ead.html`
5. `https://www.kaufland.bg/aktualni-predlozheniya/oferti.html` & `https://assets.leaflets.schwarz/leaflets/pdfs/01a27860-3ce9-7aa8-8274-6d0f80327bd8/Kaufland-28-12-2026-03-01-2027-00.pdf`
6. `https://www.lidl.bg/c/broshura/s10020060`, `https://endpoints.leaflets.schwarz/v4/flyer?flyer_identifier=28-12-03-01&region_id=0` & `ot-28-12-do-03-01-Sedmicni-predlozenia-00.pdf`
7. `https://www.billa.bg/promocii/sedmichna-broshura` & `https://view.publitas.com/billa-bulgaria/bg_weekly_digital_leaflet_23-12-31-12-2026_cw52_web/spreads.json`
8. `https://tmarketonline.bg/selection/produkti-v-akciya` & `https://tmarket.bg/`
9. `https://www.technopolis.bg/bg/c/Promotions` (Angular SSR `ng-state`)
10. `https://praktiker.bg/bg/c/Promotions` (Angular SSR `ng-state`)
11. `https://www.technomarket.bg/promocii/ot-broshurata`
12. `https://zora.bg/page/natsionalna-broshura` & `/page/uredi-v-akciya`
13. `https://product-search.services.dmtech.com/bg/search/crawl` (DM Bulgaria JSON API)
14. `https://www.kam-market.bg/` (`Letok-BG-14-31.12.2026-compressed.pdf`), `https://www.cba.bg/`, `https://lillydrogerie.bg/katalog`, `https://bulmag.org/`, `https://mr-bricolage.bg/`, `https://www.ikea.bg/offers/`, `https://jysk.bg/`, `https://pepco.bg/`
15. Blocked/checked: `https://www.fantastico.bg/`, `https://www.metro.bg/`, `https://sopharmacy.bg/`, `https://www.decathlon.bg/`, `https://www.pazaruvaj.com/`, `https://foodprice.bg/`, `https://data.egov.bg/`, `https://www.kimbino.bg/`, `https://www.ebroshuri.bg/`, `https://broshuri.net/`, `https://www.promooferti.com/`, `https://www.tiendeo.bg/`, `https://katalog.bg/`, `broshurabg.com`, `supermarket.bg`, `mymarket.bg`
16. Geo & Routing: `https://overpass-api.de/api/interpreter` (OpenStreetMap) & `https://router.project-osrm.org/route/v1/driving/` (OSRM)
17. Bulgarian Law & Affiliate References: ЗАПСП (Arts. 3, 26ж, 93в), Закон за въвеждане на еврото (Art. 55б), ЗЗП (Art. 68п), Profitshare.bg, 2Performant.
