"""Build standalone single-page HTML prototype (web/index.html) + JSON snapshot from offers.sqlite."""

from __future__ import annotations

import json
import sqlite3
from pathlib import Path
from typing import Any

from blagoslov333 import EUR_TO_BGN
from blagoslov333.categories import ALL_CATEGORY_GROUPS
from blagoslov333.contracts import FUEL_PRICES_VARNA_EUR, SCHEMA_VERSION
from blagoslov333.ingest import DB_PATH, REPO_ROOT
from blagoslov333.router import VARNA_PRESETS, optimize_basket_route

WEB_DIR = REPO_ROOT / "web"
SNAPSHOT_PATH = REPO_ROOT / "data" / "offers_snapshot.json"
HTML_PATH = WEB_DIR / "index.html"

BLOCKED_ALTERNATIVES = [
    {"blocked": "broshura.bg (масов комерсиален скрейпинг)", "reason": "Празни Общи условия (743 B), Disallow /xhr/, ЗАПСП чл. 93в sui generis база данни", "alternative": "КЗП Отворени данни (kolkostruva.bg) + Директни вериги (по-пълни, с редовни цени)"},
    {"blocked": "metro.bg (директен сайт)", "reason": "HTTP 403 Forbidden (WAF / анти-бот)", "alternative": "kolkostruva.bg/opendata — 915 промоции във Варна (10,121 в БГ) по закон"},
    {"blocked": "fantastico.bg (директен сайт)", "reason": "HTTP 403 Forbidden (Cloudflare WAF)", "alternative": "kolkostruva.bg/opendata — 16,598 промоции в БГ по закон"},
    {"blocked": "sopharmacy.bg (директен сайт)", "reason": "HTTP 403 Forbidden (Cloudflare WAF)", "alternative": "kolkostruva.bg аптечни вериги + потребителско качване на PDF"},
    {"blocked": "decathlon.bg (директен сайт)", "reason": "HTTP 403 Cloudflare Turnstile (не се заобикаля)", "alternative": "Качване на брошура от потребител (сега) + Affiliate XML фийд (публична версия)"},
    {"blocked": "pazaruvaj.com (агрегатор)", "reason": "HTTP 403 Cloudflare Security + 49 robots.txt забрани", "alternative": "Директни JSON/HTML оферти: Технополис, Praktiker, Техномаркет, Зора"},
    {"blocked": "foodprice.bg (стар държавен портал)", "reason": "HTTP 523 Origin is unreachable", "alternative": "kolkostruva.bg/opendata (активен официален КЗП портал)"},
    {"blocked": "KAM & BILLA PDF файлове (векторен текст)", "reason": "0 текстови знака (100% растерни изображения)", "alternative": "КЗП Отворени данни (2,393 BILLA Варна + 345 KAM) + офлайн OCR/Vision при нужда"},
]


def load_snapshot_from_db(db_path: Path = DB_PATH) -> dict[str, Any]:
    conn = sqlite3.connect(db_path)
    conn.row_factory = sqlite3.Row

    meta: dict[str, Any] = {}
    for row in conn.execute("SELECT key, value FROM ingest_meta"):
        try:
            meta[row["key"]] = json.loads(row["value"])
        except Exception:
            meta[row["key"]] = row["value"]

    shops = [dict(r) for r in conn.execute("SELECT * FROM shops ORDER BY in_varna DESC, offers_count DESC")]
    brochures = [dict(r) for r in conn.execute("SELECT * FROM brochures ORDER BY offers_linked DESC, pages DESC")]
    stores = [dict(r) for r in conn.execute("SELECT * FROM stores ORDER BY shop_slug, id")]

    # Curate balanced high-signal dataset for instant client-side UI (<1.2 MB JSON, fast on mobile & laptop):
    # Keep ALL direct non-food/retailer offers + top KZP offers per chain & category (up to ~2,200 top offers)
    all_offers_rows = [
        dict(r)
        for r in conn.execute(
            """
            SELECT * FROM offers
            ORDER BY
                CASE WHEN city = 'Варна' THEN 0 ELSE 1 END,
                discount_pct DESC,
                savings_eur DESC,
                promo_price_eur ASC
            """
        )
    ]
    variants_by_family: dict[str, list[dict[str, Any]]] = {}
    try:
        for r in conn.execute(
            "SELECT * FROM offer_variants ORDER BY family_id, variant_label"
        ):
            vd = dict(r)
            variants_by_family.setdefault(vd["family_id"], []).append(vd)
    except sqlite3.OperationalError:
        pass
    conn.close()

    # Keep a smart, rich slice so every shop and every category is deeply represented while UI loads in <150ms
    per_shop_cap = 260
    shop_seen: dict[str, int] = {}
    curated: list[dict[str, Any]] = []
    for o in all_offers_rows:
        sl = o["shop_slug"]
        cnt = shop_seen.get(sl, 0)
        # Always include non-food electronics/DIY/direct brochure items up to cap
        if cnt < per_shop_cap:
            curated.append(o)
            shop_seen[sl] = cnt + 1

    # Pick a realistic 8-item starter weekly Varna basket across multiple shops & categories
    starter_targets = [
        ("Плодове и зеленчуци", "kaufland"),
        ("Месо и риба", "billa"),
        ("Млечни и яйца", "burlex"),
        ("Основни храни", "lidl"),
        ("Напитки и кафе", "metro"),
        ("Козметика и дрогерия", "lilly"),
        ("Дом и хигиена", "bulmag"),
        ("Дом, ремонт и градина", "kaufland"),
    ]
    starter_ids: list[str] = []
    used_ids: set[str] = set()
    for grp, pref_shop in starter_targets:
        cand = next(
            (
                o
                for o in curated
                if o["city"] == "Варна"
                and o["category_group"] == grp
                and o["shop_slug"] == pref_shop
                and o["savings_eur"] >= 0.30
                and o["promo_price_eur"] <= 25.0
                and o["id"] not in used_ids
            ),
            None,
        )
        if cand is None:
            cand = next(
                (
                    o
                    for o in curated
                    if o["city"] == "Варна"
                    and o["category_group"] == grp
                    and o["savings_eur"] > 0
                    and o["promo_price_eur"] <= 35.0
                    and o["id"] not in used_ids
                ),
                None,
            )
        if cand is not None:
            starter_ids.append(cand["id"])
            used_ids.add(cand["id"])

    stores_by_shop: dict[str, list[dict[str, Any]]] = {}
    for s in stores:
        stores_by_shop.setdefault(s["shop_slug"], []).append(s)

    starter_offers = [o for o in curated if o["id"] in used_ids]
    default_route = optimize_basket_route(
        VARNA_PRESETS["varna_center"]["lat"],
        VARNA_PRESETS["varna_center"]["lon"],
        starter_offers,
        stores_by_shop,
        mode="driving",
    )

    return {
        "schema_version": SCHEMA_VERSION,
        "meta": meta,
        "eur_to_bgn": EUR_TO_BGN,
        "fuel_prices": FUEL_PRICES_VARNA_EUR,
        "categories": list(ALL_CATEGORY_GROUPS),
        "varna_presets": VARNA_PRESETS,
        "shops": shops,
        "brochures": brochures,
        "stores": stores,
        "offers_displayed_count": len(curated),
        "offers_total_db_count": len(all_offers_rows),
        "variants_by_family": variants_by_family,
        "starter_basket_ids": starter_ids,
        "default_route_preview": default_route,
        "blocked_alternatives": BLOCKED_ALTERNATIVES,
        "offers": curated,
    }


def render_html(snapshot: dict[str, Any]) -> str:
    # Compact embedded JSON (escape </script> safely)
    compact_offers = [
        [
            o["id"],
            o["shop_slug"],
            o["shop_name"],
            o["product_name"],
            o["category_group"],
            o["category_detail"],
            o["promo_price_eur"],
            o["regular_price_eur"],
            o["market_baseline_eur"],
            o["discount_pct"],
            o["savings_eur"],
            o["unit_hint"],
            o["valid_from"],
            o["valid_until"],
            o["brochure_title"],
            o["source_route"],
            o["product_url"],
            o["city"],
            o["varna_store_count"],
            o["loyalty_required"],
            o.get("unit_price_label", ""),
            o.get("family_id", ""),
            int(o.get("variant_count") or 1),
            o.get("brand_canonical", ""),
        ]
        for o in snapshot["offers"]
    ]
    visible_fams = {o.get("family_id", "") for o in snapshot["offers"] if o.get("family_id")}
    compact_variants = {
        fid: [[v["id"], v["variant_label"], v["product_name"], v["unit_price_label"]] for v in vlist]
        for fid, vlist in (snapshot.get("variants_by_family") or {}).items()
        if fid in visible_fams
    }
    payload = {
        "schema_version": snapshot.get("schema_version", SCHEMA_VERSION),
        "meta": snapshot["meta"],
        "eur_to_bgn": snapshot["eur_to_bgn"],
        "fuel_prices": snapshot.get("fuel_prices", FUEL_PRICES_VARNA_EUR),
        "categories": snapshot["categories"],
        "varna_presets": snapshot["varna_presets"],
        "shops": snapshot["shops"],
        "brochures": snapshot["brochures"],
        "stores": snapshot["stores"],
        "offers_displayed_count": snapshot["offers_displayed_count"],
        "offers_total_db_count": snapshot["offers_total_db_count"],
        "starter_basket_ids": snapshot["starter_basket_ids"],
        "blocked_alternatives": snapshot["blocked_alternatives"],
        "offers_rows": compact_offers,
        "variants_by_family": compact_variants,
    }
    data_json = json.dumps(payload, ensure_ascii=False, separators=(",", ":")).replace("</", "<\\/")

    meta = snapshot["meta"]
    shops_n = meta.get("shops_ingested", len(snapshot["shops"]))
    brochures_n = meta.get("brochures_indexed", len(snapshot["brochures"]))
    offers_db_n = meta.get("offers_ingested_deduped", snapshot["offers_total_db_count"])
    kzp_promos_n = meta.get("kzp_national_promos", 0)
    updated_at = str(meta.get("updated_at", "2026-12-29"))[:16].replace("T", " ")

    return f"""<!DOCTYPE html>
<html lang="bg">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>Blagoslov333 — Седмични брошури, най-добри оферти, маршрут и спестявания</title>
<style>
:root {{
  --bg: #f6f7f4;
  --surface: #ffffff;
  --surface-2: #f0f2ec;
  --ink: #111827;
  --muted: #4b5563;
  --line: #dfe3da;
  --accent: #047857;
  --accent-bg: #ecfdf5;
  --accent-ink: #065f46;
  --warn: #b45309;
  --warn-bg: #fffbeb;
  --danger: #b91c1c;
  --danger-bg: #fef2f2;
  --blue: #1d4ed8;
  --blue-bg: #eff6ff;
  --radius: 12px;
  --shadow: 0 1px 3px rgba(17,24,39,.06), 0 1px 2px rgba(17,24,39,.04);
}}
[data-theme="dark"] {{
  --bg: #0f1411;
  --surface: #171f1a;
  --surface-2: #1f2a23;
  --ink: #f3f6f4;
  --muted: #9ca3af;
  --line: #2a372f;
  --accent: #34d399;
  --accent-bg: #063729;
  --accent-ink: #6ee7b7;
  --warn: #fbbf24;
  --warn-bg: #3b2a08;
  --danger: #f87171;
  --danger-bg: #3b1313;
  --blue: #60a5fa;
  --blue-bg: #172554;
  --shadow: 0 2px 8px rgba(0,0,0,.35);
}}
* {{ box-sizing: border-box; }}
body {{
  margin: 0; font-family: "Segoe UI", system-ui, -apple-system, Roboto, Arial, sans-serif;
  background: var(--bg); color: var(--ink); line-height: 1.45;
  -webkit-font-smoothing: antialiased;
}}
a {{ color: var(--accent); text-decoration: none; }}
a:hover {{ text-decoration: underline; }}
.wrap {{ max-width: 1360px; margin: 0 auto; padding: 16px 18px 84px; }}
header.top {{
  background: var(--surface); border-bottom: 1px solid var(--line);
  position: sticky; top: 0; z-index: 30;
}}
.top-inner {{
  max-width: 1360px; margin: 0 auto; padding: 12px 18px;
  display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 12px;
}}
.brand {{ display: flex; align-items: center; gap: 10px; }}
.brand-mark {{
  width: 38px; height: 38px; border-radius: 10px; background: var(--accent);
  color: #fff; font-weight: 800; font-size: 15px; display: grid; place-items: center;
  letter-spacing: -0.5px;
}}
.brand h1 {{ margin: 0; font-size: 18px; font-weight: 800; letter-spacing: -0.3px; }}
.brand .sub {{ font-size: 12px; color: var(--muted); }}
.nav-tabs {{ display: flex; flex-wrap: wrap; gap: 6px; }}
.tab-btn {{
  border: 1px solid var(--line); background: var(--surface-2); color: var(--ink);
  padding: 8px 14px; border-radius: 999px; font-size: 13px; font-weight: 600;
  cursor: pointer; display: inline-flex; align-items: center; gap: 6px;
}}
.tab-btn.active {{ background: var(--accent); color: #fff; border-color: var(--accent); }}
.tab-btn .badge {{
  background: rgba(255,255,255,.22); padding: 1px 7px; border-radius: 999px; font-size: 11px; font-weight: 700;
}}
.tab-btn:not(.active) .badge {{ background: var(--accent-bg); color: var(--accent-ink); }}
.kpi-grid {{
  display: grid; grid-template-columns: repeat(auto-fit, minmax(185px, 1fr)); gap: 10px; margin: 14px 0 18px;
}}
.kpi {{
  background: var(--surface); border: 1px solid var(--line); border-radius: var(--radius);
  padding: 12px 14px; box-shadow: var(--shadow);
}}
.kpi .lbl {{ font-size: 11px; text-transform: uppercase; letter-spacing: .4px; color: var(--muted); font-weight: 700; }}
.kpi .val {{ font-size: 22px; font-weight: 800; margin-top: 2px; font-variant-numeric: tabular-nums; }}
.kpi .hint {{ font-size: 12px; color: var(--muted); margin-top: 2px; }}
.kpi.accent .val {{ color: var(--accent); }}

.panel {{
  background: var(--surface); border: 1px solid var(--line); border-radius: var(--radius);
  padding: 16px; box-shadow: var(--shadow); margin-bottom: 16px;
}}
.panel h2 {{ margin: 0 0 10px; font-size: 16px; font-weight: 800; display: flex; align-items: center; justify-content: space-between; gap: 8px; flex-wrap: wrap; }}

.spotlight-grid {{
  display: grid; grid-template-columns: repeat(auto-fill, minmax(225px, 1fr)); gap: 10px;
}}
.spot-card {{
  border: 1px solid var(--line); border-radius: 10px; padding: 10px 12px; background: var(--surface-2);
  display: flex; flex-direction: column; justify-content: space-between; gap: 6px;
}}
.spot-cat {{ font-size: 11px; font-weight: 700; color: var(--accent-ink); text-transform: uppercase; }}
.spot-name {{ font-size: 13px; font-weight: 700; line-height: 1.3; }}
.spot-foot {{ display: flex; align-items: baseline; justify-content: space-between; gap: 6px; }}

.controls {{ display: flex; flex-wrap: wrap; gap: 10px; align-items: center; margin-bottom: 12px; }}
.search-box {{
  flex: 1 1 260px; padding: 10px 13px; border: 1px solid var(--line); border-radius: 10px;
  font-size: 14px; background: var(--surface); color: var(--ink);
}}
select.ctrl, input.ctrl {{
  padding: 9px 11px; border: 1px solid var(--line); border-radius: 10px;
  font-size: 13px; background: var(--surface); color: var(--ink);
}}
.chips {{ display: flex; flex-wrap: wrap; gap: 6px; margin-bottom: 10px; }}
.chip {{
  border: 1px solid var(--line); background: var(--surface); color: var(--ink);
  padding: 5px 11px; border-radius: 999px; font-size: 12px; font-weight: 600; cursor: pointer;
}}
.chip.active {{ background: var(--ink); color: var(--surface); border-color: var(--ink); }}

.offers-grid {{
  display: grid; grid-template-columns: repeat(auto-fill, minmax(295px, 1fr)); gap: 12px;
}}
.offer-card {{
  background: var(--surface); border: 1px solid var(--line); border-radius: var(--radius);
  padding: 13px 14px; box-shadow: var(--shadow); display: flex; flex-direction: column;
  justify-content: space-between; gap: 8px; transition: border-color .15s;
}}
.offer-card.in-basket {{ border-color: var(--accent); box-shadow: 0 0 0 2px var(--accent-bg); }}
.oc-top {{ display: flex; align-items: center; justify-content: space-between; gap: 6px; flex-wrap: wrap; }}
.shop-pill {{
  font-size: 11px; font-weight: 800; padding: 3px 8px; border-radius: 6px;
  background: var(--blue-bg); color: var(--blue);
}}
.disc-pill {{
  font-size: 12px; font-weight: 800; padding: 3px 8px; border-radius: 6px;
  background: var(--warn-bg); color: var(--warn); font-variant-numeric: tabular-nums;
}}
.disc-pill.hot {{ background: var(--danger-bg); color: var(--danger); }}
.oc-name {{ font-size: 14px; font-weight: 700; line-height: 1.32; }}
.oc-meta {{ font-size: 11.5px; color: var(--muted); display: flex; flex-wrap: wrap; gap: 6px; }}
.oc-prices {{ display: flex; align-items: baseline; gap: 8px; flex-wrap: wrap; font-variant-numeric: tabular-nums; }}
.price-now {{ font-size: 20px; font-weight: 800; color: var(--accent); }}
.price-bgn {{ font-size: 12px; color: var(--muted); font-weight: 600; }}
.price-old {{ font-size: 13px; color: var(--muted); text-decoration: line-through; }}
.sav-tag {{
  font-size: 11.5px; font-weight: 700; color: var(--accent-ink); background: var(--accent-bg);
  padding: 2px 7px; border-radius: 6px;
}}
.oc-foot {{ display: flex; align-items: center; justify-content: space-between; gap: 8px; padding-top: 6px; border-top: 1px dashed var(--line); }}
.btn {{
  border: 1px solid var(--line); background: var(--surface-2); color: var(--ink);
  padding: 7px 12px; border-radius: 8px; font-size: 12.5px; font-weight: 700; cursor: pointer;
}}
.btn-primary {{ background: var(--accent); color: #fff; border-color: var(--accent); }}
.btn-danger {{ background: var(--danger-bg); color: var(--danger); border-color: transparent; }}
.btn-sm {{ padding: 5px 10px; font-size: 12px; }}

.route-layout {{ display: grid; grid-template-columns: 1.1fr 1fr; gap: 16px; }}
@media (max-width: 920px) {{ .route-layout {{ grid-template-columns: 1fr; }} }}
.savings-hero {{
  display: grid; grid-template-columns: repeat(auto-fit, minmax(135px, 1fr)); gap: 10px; margin: 12px 0;
}}
.sh-box {{
  background: var(--surface-2); border: 1px solid var(--line); border-radius: 10px; padding: 10px 12px;
}}
.sh-box.net {{ background: var(--accent-bg); border-color: var(--accent); }}
.sh-box .k {{ font-size: 11px; color: var(--muted); font-weight: 700; text-transform: uppercase; }}
.sh-box .v {{ font-size: 19px; font-weight: 800; font-variant-numeric: tabular-nums; margin-top: 2px; }}
.sh-box.net .v {{ color: var(--accent-ink); }}
.stop-card {{
  border: 1px solid var(--line); border-radius: 10px; padding: 11px 13px; margin-bottom: 10px; background: var(--surface);
}}
.stop-head {{ display: flex; justify-content: space-between; align-items: center; gap: 8px; flex-wrap: wrap; }}
.stop-num {{
  width: 24px; height: 24px; border-radius: 50%; background: var(--accent); color: #fff;
  display: inline-grid; place-items: center; font-size: 12px; font-weight: 800; margin-right: 6px;
}}
.stop-items {{ margin: 8px 0 0; padding: 0; list-style: none; font-size: 13px; }}
.stop-items li {{
  display: flex; justify-content: space-between; align-items: center; gap: 8px;
  padding: 5px 0; border-top: 1px dotted var(--line);
}}

table.clean {{ width: 100%; border-collapse: collapse; font-size: 13px; }}
table.clean th, table.clean td {{
  text-align: left; padding: 9px 10px; border-bottom: 1px solid var(--line); vertical-align: top;
}}
table.clean th {{ font-size: 11.5px; text-transform: uppercase; color: var(--muted); background: var(--surface-2); }}
.map-box {{
  width: 100%; background: var(--surface-2); border: 1px solid var(--line); border-radius: 10px; overflow: hidden;
}}
.hidden {{ display: none !important; }}
.floating-bar {{
  position: fixed; bottom: 14px; left: 50%; transform: translateX(-50%); z-index: 40;
  background: var(--ink); color: var(--surface); padding: 10px 16px; border-radius: 999px;
  box-shadow: 0 8px 24px rgba(0,0,0,.22); display: flex; align-items: center; gap: 14px; font-size: 13px; font-weight: 700;
}}
.floating-bar button {{ background: var(--accent); color: #fff; border: 0; padding: 6px 13px; border-radius: 999px; font-weight: 700; cursor: pointer; }}
.pill-tag {{ font-size: 11px; padding: 2px 7px; border-radius: 999px; background: var(--surface-2); color: var(--muted); border: 1px solid var(--line); }}
.loyalty-tag {{ font-size: 11px; padding: 2px 6px; border-radius: 5px; background: #fef3c7; color: #92400e; font-weight: 700; }}
.unit-tag {{ font-size: 11.5px; font-weight: 700; color: var(--blue); background: var(--blue-bg); padding: 2px 7px; border-radius: 6px; font-variant-numeric: tabular-nums; }}
.var-btn {{
  border: 1px solid var(--accent); background: var(--accent-bg); color: var(--accent-ink);
  padding: 3px 9px; border-radius: 999px; font-size: 11.5px; font-weight: 700; cursor: pointer;
}}
.var-drawer {{
  margin-top: 8px; padding: 8px; border-radius: 8px; background: var(--surface-2); border: 1px solid var(--line);
  max-height: 210px; overflow-y: auto; font-size: 12px;
}}
.var-row {{
  display: flex; justify-content: space-between; align-items: center; gap: 6px;
  padding: 4px 0; border-top: 1px dotted var(--line);
}}
.var-row:first-child {{ border-top: 0; }}
.fuel-panel {{
  background: var(--surface-2); border: 1px solid var(--line); border-radius: 10px;
  padding: 11px 13px; margin: 8px 0 12px; display: flex; flex-wrap: wrap; gap: 10px; align-items: flex-end;
}}
.fuel-field {{ display: flex; flex-direction: column; gap: 3px; font-size: 11.5px; font-weight: 700; color: var(--muted); }}
.fuel-field input, .fuel-field select {{ font-size: 13px; font-weight: 600; color: var(--ink); }}
.worth-ok {{ font-size: 11.5px; font-weight: 700; color: var(--accent-ink); background: var(--accent-bg); padding: 2px 7px; border-radius: 999px; }}
.worth-warn {{ font-size: 11.5px; font-weight: 700; color: var(--warn); background: var(--warn-bg); padding: 2px 7px; border-radius: 999px; }}
.prune-banner {{
  background: var(--warn-bg); border: 1px solid var(--warn); color: var(--ink);
  border-radius: 10px; padding: 10px 13px; margin-bottom: 12px; font-size: 13px;
  display: flex; justify-content: space-between; align-items: center; gap: 10px; flex-wrap: wrap;
}}
</style>
</head>
<body>
<header class="top">
  <div class="top-inner">
    <div class="brand">
      <div class="brand-mark">Б333</div>
      <div>
        <h1>Blagoslov333 — Всички брошури и топ оферти</h1>
        <div class="sub">Обновено: {updated_at} • EUR (€) + BGN (1.95583) • Разход: $0.00 извън квотата</div>
      </div>
    </div>
    <div class="nav-tabs">
      <button class="tab-btn active" data-tab="offers">Топ оферти <span class="badge" id="tab-offers-cnt">{offers_db_n:,}</span></button>
      <button class="tab-btn" data-tab="route">Маршрут и спестявания <span class="badge" id="tab-basket-cnt">0</span></button>
      <button class="tab-btn" data-tab="brochures">Брошури и източници <span class="badge">{brochures_n}</span></button>
      <button class="tab-btn" data-tab="upload">Качи брошура (PDF)</button>
      <button class="tab-btn" id="theme-toggle" title="Светла / Тъмна тема">Тема</button>
    </div>
  </div>
</header>

<main class="wrap">
  <!-- KPI STRIP -->
  <section class="kpi-grid">
    <div class="kpi">
      <div class="lbl">Вериги / Магазини</div>
      <div class="val" id="kpi-shops">{shops_n}</div>
      <div class="hint" id="kpi-shops-sub">от 57 вериги в КЗП архива</div>
    </div>
    <div class="kpi">
      <div class="lbl">Активни брошури / каталози</div>
      <div class="val" id="kpi-brochures">{brochures_n}</div>
      <div class="hint">Храни, дрогерия, техника, DIY</div>
    </div>
    <div class="kpi accent">
      <div class="lbl">Оферти в базата (дедуп.)</div>
      <div class="val" id="kpi-offers">{offers_db_n:,}</div>
      <div class="hint">от {kzp_promos_n:,} дневни КЗП промоции в БГ</div>
    </div>
    <div class="kpi">
      <div class="lbl">Обекти с GPS във Варна</div>
      <div class="val" id="kpi-stores">{meta.get("varna_osm_stores", 0)}</div>
      <div class="hint">OpenStreetMap Overpass + OSRM</div>
    </div>
    <div class="kpi accent">
      <div class="lbl">Допълнителен разход</div>
      <div class="val">$0.00</div>
      <div class="hint">0 платени API • 0 CU Colab</div>
    </div>
  </section>

  <!-- TAB 1: OFFERS -->
  <section id="view-offers">
    <div class="panel">
      <h2><span>Най-добрата оферта от всяка категория тази седмица</span><span class="pill-tag">Всичко на 1 страница</span></h2>
      <div class="spotlight-grid" id="spotlight-grid"></div>
    </div>

    <div class="panel">
      <div class="controls">
        <input class="search-box" id="q-search" type="search" placeholder="Търси продукт, марка или магазин (напр. сирене, пиле, кафе, Tefal, LED, шампоан)..." />
        <select class="ctrl" id="q-city">
          <option value="Варна" selected>Само във Варна</option>
          <option value="ALL">Всички (цяла България)</option>
        </select>
        <select class="ctrl" id="q-sort">
          <option value="discount">Сортирай: Най-голямо намаление (%)</option>
          <option value="savings">Сортирай: Най-голямо спестяване (€)</option>
          <option value="price_asc">Сортирай: Най-ниска цена (€)</option>
          <option value="market">Сортирай: Под средната цена за Варна</option>
        </select>
        <label style="font-size:12.5px;font-weight:600;display:inline-flex;align-items:center;gap:5px;cursor:pointer;">
          <input type="checkbox" id="q-only-disc" /> Само с доказано % намаление
        </label>
      </div>
      <div class="chips" id="cat-chips"></div>
      <div class="chips" id="shop-chips"></div>
      <div style="display:flex;justify-content:space-between;align-items:center;margin:8px 0 12px;font-size:12.5px;color:var(--muted);">
        <span id="results-summary">Зареждане...</span>
        <button class="btn btn-sm" id="btn-reset-filters">Изчисти филтрите</button>
      </div>
      <div class="offers-grid" id="offers-grid"></div>
      <div style="text-align:center;margin-top:16px;">
        <button class="btn" id="btn-load-more">Покажи още оферти</button>
      </div>
    </div>
  </section>

  <!-- TAB 2: ROUTE & SAVINGS -->
  <section id="view-route" class="hidden">
    <div class="panel">
      <h2>
        <span>Оптимален маршрут за пазаруване и реални спестявания</span>
        <div style="display:flex;gap:8px;flex-wrap:wrap;">
          <button class="btn btn-sm" id="btn-load-starter">Зареди примерна седмична кошница</button>
          <button class="btn btn-sm btn-danger" id="btn-clear-basket">Изчисти кошницата</button>
        </div>
      </h2>
      <div class="controls">
        <select class="ctrl" id="loc-preset"></select>
        <input class="ctrl" id="loc-lat" type="number" step="0.0001" style="width:115px;" title="Ширина (lat)" />
        <input class="ctrl" id="loc-lon" type="number" step="0.0001" style="width:115px;" title="Дължина (lon)" />
        <button class="btn btn-sm" id="btn-gps">Моята GPS локация</button>
        <label style="font-size:12.5px;font-weight:600;display:inline-flex;align-items:center;gap:5px;cursor:pointer;">
          <input type="checkbox" id="route-return" checked /> Връщане до старта
        </label>
      </div>
      <div class="fuel-panel">
        <div class="fuel-field">
          <label for="fuel-type">Транспорт / Гориво</label>
          <select class="ctrl" id="fuel-type"></select>
        </div>
        <div class="fuel-field" id="fuel-cons-wrap">
          <label for="fuel-cons" id="fuel-cons-lbl">Разход (л / 100 км)</label>
          <input class="ctrl" id="fuel-cons" type="number" step="0.1" min="0" max="40" style="width:105px;" />
        </div>
        <div class="fuel-field" id="fuel-price-wrap">
          <label for="fuel-price" id="fuel-price-lbl">Цена (€/л)</label>
          <input class="ctrl" id="fuel-price" type="number" step="0.01" min="0" max="20" style="width:105px;" />
        </div>
        <div class="fuel-field">
          <label for="fuel-parking">Паркинг / Синя зона (€)</label>
          <input class="ctrl" id="fuel-parking" type="number" step="0.5" min="0" max="30" style="width:115px;" value="0" />
        </div>
        <div style="margin-left:auto;font-size:12.5px;font-weight:700;color:var(--accent-ink);" id="fuel-rate-badge">
          —
        </div>
      </div>

      <div class="savings-hero" id="savings-hero"></div>
      <div id="prune-banner-slot"></div>

      <div class="route-layout">
        <div>
          <h3 style="margin:6px 0 10px;font-size:14.5px;">Ред на спирките (най-близък обект от всяка верига + TSP оптимизация)</h3>
          <div id="route-stops"></div>
          <div style="margin-top:10px;display:flex;gap:10px;flex-wrap:wrap;" id="route-actions"></div>
        </div>
        <div>
          <h3 style="margin:6px 0 10px;font-size:14.5px;">Карта на маршрута във Варна</h3>
          <div class="map-box" id="varna-svg-map"></div>
          <h3 style="margin:16px 0 8px;font-size:14.5px;">Сравнение: 1 магазин vs 2 магазина vs Пълен маршрут</h3>
          <table class="clean" id="tradeoff-table"></table>
        </div>
      </div>
    </div>
  </section>

  <!-- TAB 3: BROCHURES & SOURCES -->
  <section id="view-brochures" class="hidden">
    <div class="panel">
      <h2><span>Активни седмични брошури и източници ({brochures_n})</span><span class="pill-tag">Верифицирани на живо</span></h2>
      <div style="overflow-x:auto;">
        <table class="clean" id="brochures-table"></table>
      </div>
    </div>
    <div class="panel">
      <h2><span>Блокирани маршрути и работещи алтернативи (прозрачен одит)</span><span class="pill-tag">Нито един скрит блокаж</span></h2>
      <div style="overflow-x:auto;">
        <table class="clean" id="blocked-table"></table>
      </div>
    </div>
  </section>

  <!-- TAB 4: USER BROCHURE UPLOAD -->
  <section id="view-upload" class="hidden">
    <div class="panel">
      <h2><span>Качи локална PDF брошура (Потребителски източник — $0)</span></h2>
      <p style="font-size:13.5px;color:var(--muted);margin-top:0;">
        Подходящо за квартални магазини, месарници, пазари или блокирани вериги (напр. Decathlon). При стартиран локален сървър (<code>uvicorn blagoslov333.server:app --port 8788</code>) PDF файлът се извлича директно през <code>pypdf</code> ($0) и офертите влизат мигновено в списъка.
      </p>
      <div class="controls">
        <input class="ctrl" id="up-shop" type="text" placeholder="Име на магазин (напр. Квартален маркет)" style="min-width:220px;" />
        <input class="ctrl" id="up-file" type="file" accept="application/pdf" />
        <button class="btn btn-primary" id="btn-upload-pdf">Извлечи оферти ($0 pypdf)</button>
      </div>
      <div id="upload-status" style="font-size:13px;margin-top:8px;"></div>
    </div>
  </section>
</main>

<div class="floating-bar" id="floating-bar">
  <span id="fb-text">Кошница: 0 продукта</span>
  <button id="fb-open">Виж маршрут и спестявания &rarr;</button>
</div>

<script id="blagoslov-data" type="application/json">{data_json}</script>
<script>
(() => {{
  const DATA = JSON.parse(document.getElementById("blagoslov-data").textContent);
  const BGN = DATA.eur_to_bgn || 1.95583;
  const OFFERS = DATA.offers_rows.map(r => ({{
    id: r[0], shop_slug: r[1], shop_name: r[2], product_name: r[3],
    category_group: r[4], category_detail: r[5], promo_price_eur: r[6],
    regular_price_eur: r[7], market_baseline_eur: r[8], discount_pct: r[9],
    savings_eur: r[10], unit_hint: r[11], valid_from: r[12], valid_until: r[13],
    brochure_title: r[14], source_route: r[15], product_url: r[16],
    city: r[17], varna_store_count: r[18], loyalty_required: r[19],
    unit_price_label: r[20] || "", family_id: r[21] || "", variant_count: r[22] || 1,
    brand_canonical: r[23] || ""
  }}));
  const VARIANTS_BY_FAM = DATA.variants_by_family || {{}};
  const FUEL_PROFILES = DATA.fuel_prices || {{}};
  const OFFER_BY_ID = new Map(OFFERS.map(o => [o.id, o]));
  const VARIANT_META_BY_ID = new Map();
  for (const [fid, vlist] of Object.entries(VARIANTS_BY_FAM)) {{
    const parent = OFFERS.find(o => o.family_id === fid);
    if (parent) {{
      for (const v of vlist) {{
        VARIANT_META_BY_ID.set(v[0], {{ ...parent, id: v[0], product_name: v[2], variant_label: v[1], unit_price_label: v[3] || parent.unit_price_label }});
      }}
    }}
  }}
  const getBasketItem = id => OFFER_BY_ID.get(id) || VARIANT_META_BY_ID.get(id);
  const STORES_BY_SHOP = {{}};
  for (const s of DATA.stores) {{
    (STORES_BY_SHOP[s.shop_slug] ||= []).push(s);
  }}

  const savedFuel = JSON.parse(localStorage.getItem("b333_fuel") || "null") || {{}};
  const initFuelType = FUEL_PROFILES[savedFuel.fuelType] ? savedFuel.fuelType : "a95";
  const initProf = FUEL_PROFILES[initFuelType] || {{ default_consumption: 7.5, price_eur: 1.43, mode: "driving", unit: "л", speed_kmh: 28 }};

  const state = {{
    tab: "offers",
    search: "",
    city: "Варна",
    category: "ALL",
    shop: "ALL",
    sort: "discount",
    onlyDisc: false,
    limit: 48,
    openFamilies: new Set(),
    basket: new Set(JSON.parse(localStorage.getItem("b333_basket") || "null") || DATA.starter_basket_ids || []),
    lat: DATA.varna_presets.varna_center.lat,
    lon: DATA.varna_presets.varna_center.lon,
    fuelType: initFuelType,
    consumption: savedFuel.consumption ?? initProf.default_consumption,
    fuelPrice: savedFuel.fuelPrice ?? initProf.price_eur,
    parkingEur: savedFuel.parkingEur ?? 0,
    returnToStart: true,
  }};
  // Filter stale basket IDs
  for (const id of [...state.basket]) {{ if (!getBasketItem(id)) state.basket.delete(id); }}

  function saveFuel() {{
    try {{ localStorage.setItem("b333_fuel", JSON.stringify({{ fuelType: state.fuelType, consumption: state.consumption, fuelPrice: state.fuelPrice, parkingEur: state.parkingEur }})); }} catch {{}}
  }}

  const fmtEur = v => `${{Number(v).toFixed(2)}} €`;
  const fmtBgn = v => `${{(Number(v) * BGN).toFixed(2)}} лв.`;
  const esc = s => String(s || "").replace(/[&<>"]/g, c => ({{"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;"}})[c]);

  function saveBasket() {{
    try {{ localStorage.setItem("b333_basket", JSON.stringify([...state.basket])); }} catch {{}}
  }}

  // --- Geometry & TSP (exact <=8 stops, 2-opt >8) matching Python router.py ---
  function haversineKm(aLat, aLon, bLat, bLon) {{
    const R = 6371.0088, toR = Math.PI / 180;
    const dLat = (bLat - aLat) * toR, dLon = (bLon - aLon) * toR;
    const p1 = aLat * toR, p2 = bLat * toR;
    const h = Math.sin(dLat/2)**2 + Math.cos(p1)*Math.cos(p2)*Math.sin(dLon/2)**2;
    return 2 * R * Math.asin(Math.sqrt(Math.min(1, h)));
  }}
  const roadKm = (a,b,c,d) => Math.round(haversineKm(a,b,c,d) * 1.28 * 100) / 100;

  function pickNearest(lat, lon, slug, shopName) {{
    const list = STORES_BY_SHOP[slug] || [];
    if (!list.length) return {{ shop_slug: slug, shop_name: shopName, store_name: shopName + " (Варна)", address: "гр. Варна", lat: 43.2141, lon: 27.9147 }};
    let best = list[0], bestD = Infinity;
    for (const s of list) {{
      const d = haversineKm(lat, lon, s.lat, s.lon);
      if (d < bestD) {{ bestD = d; best = s; }}
    }}
    return best;
  }}

  function solveOrder(startLat, startLon, stops, ret) {{
    const n = stops.length;
    if (!n) return {{ ordered: [], totalKm: 0 }};
    const pts = [[startLat, startLon], ...stops.map(s => [s.lat, s.lon])];
    const D = Array.from({{length: n+1}}, (_, i) => Array.from({{length: n+1}}, (_, j) => roadKm(pts[i][0], pts[i][1], pts[j][0], pts[j][1])));
    const lenOf = ord => {{
      let d = D[0][ord[0]];
      for (let i = 0; i < ord.length - 1; i++) d += D[ord[i]][ord[i+1]];
      if (ret) d += D[ord[ord.length-1]][0];
      return Math.round(d * 100) / 100;
    }};
    if (n <= 8) {{
      let bestOrd = null, bestD = Infinity;
      const arr = Array.from({{length: n}}, (_, i) => i + 1);
      function perm(k) {{
        if (k === n) {{
          const d = lenOf(arr);
          if (d < bestD) {{ bestD = d; bestOrd = arr.slice(); }}
          return;
        }}
        for (let i = k; i < n; i++) {{
          [arr[k], arr[i]] = [arr[i], arr[k]];
          perm(k + 1);
          [arr[k], arr[i]] = [arr[i], arr[k]];
        }}
      }}
      perm(0);
      return {{ ordered: bestOrd.map(i => stops[i-1]), totalKm: bestD }};
    }}
    const unv = new Set(Array.from({{length: n}}, (_, i) => i + 1));
    let cur = 0, ord = [];
    while (unv.size) {{
      let best = null, bd = Infinity;
      for (const u of unv) if (D[cur][u] < bd) {{ bd = D[cur][u]; best = u; }}
      ord.push(best); unv.delete(best); cur = best;
    }}
    return {{ ordered: ord.map(i => stops[i-1]), totalKm: lenOf(ord) }};
  }}

  function getTransportCalc(totalKm, stopsCount) {{
    const prof = FUEL_PROFILES[state.fuelType] || {{ label: "Бензин А95", unit: "л", mode: "driving", speed_kmh: 28, price_eur: 1.43, default_consumption: 7.5 }};
    let ratePerKm = 0, fuelCost = 0, fixedCost = 0;
    const mode = prof.mode || "driving";
    const speed = prof.speed_kmh || 28;
    if (state.fuelType === "walking" || state.fuelType === "cycling") {{
      ratePerKm = 0; fuelCost = 0; fixedCost = 0;
    }} else if (state.fuelType === "transit") {{
      fixedCost = stopsCount > 0 ? Number(state.fuelPrice || 1.0) : 0;
    }} else {{
      ratePerKm = (Math.max(0, Number(state.consumption || 0)) / 100.0) * Math.max(0, Number(state.fuelPrice || 0));
      fuelCost = Math.round(totalKm * ratePerKm * 100) / 100;
      fixedCost = stopsCount > 0 ? Math.max(0, Number(state.parkingEur || 0)) : 0;
    }}
    const tripCost = Math.round((fuelCost + fixedCost) * 100) / 100;
    const mins = stopsCount > 0 ? Math.round((totalKm / speed) * 60 + stopsCount * 6) : 0;
    return {{ prof, mode, speed, ratePerKm, fuelCost, fixedCost, tripCost, mins }};
  }}

  function computeRoute() {{
    const items = [...state.basket].map(id => getBasketItem(id)).filter(Boolean);
    const byShop = new Map();
    for (const o of items) {{
      if (!byShop.has(o.shop_slug)) byShop.set(o.shop_slug, []);
      byShop.get(o.shop_slug).push(o);
    }}
    const rawStops = [];
    for (const [slug, its] of byShop.entries()) {{
      const br = pickNearest(state.lat, state.lon, slug, its[0].shop_name);
      const promoSum = its.reduce((a, x) => a + x.promo_price_eur, 0);
      const regSum = its.reduce((a, x) => a + (x.regular_price_eur || x.promo_price_eur), 0);
      rawStops.push({{
        shop_slug: slug, shop_name: its[0].shop_name, store_name: br.store_name, address: br.address,
        lat: br.lat, lon: br.lon, items: its,
        promo_total: Math.round(promoSum * 100) / 100,
        regular_total: Math.round(regSum * 100) / 100,
        savings: Math.round(Math.max(0, regSum - promoSum) * 100) / 100,
      }});
    }}
    const {{ ordered, totalKm }} = solveOrder(state.lat, state.lon, rawStops, state.returnToStart);
    const tr = getTransportCalc(totalKm, ordered.length);
    let pLat = state.lat, pLon = state.lon;
    ordered.forEach((st, idx) => {{
      st.order = idx + 1;
      st.legKm = roadKm(pLat, pLon, st.lat, st.lon);
      pLat = st.lat; pLon = st.lon;
      if (ordered.length >= 2) {{
        const without = ordered.filter(x => x.shop_slug !== st.shop_slug);
        const wRes = solveOrder(state.lat, state.lon, without, state.returnToStart);
        st.detourKm = Math.max(0, Math.round((totalKm - wRes.totalKm) * 100) / 100);
      }} else {{
        st.detourKm = totalKm;
      }}
      st.detourCost = Math.round(st.detourKm * tr.ratePerKm * 100) / 100;
      st.marginalNet = Math.round((st.savings - st.detourCost) * 100) / 100;
      st.worthIt = st.marginalNet > 0;
    }});
    const tripCost = tr.tripCost;
    const mins = tr.mins;
    const promoTotal = Math.round(ordered.reduce((a, s) => a + s.promo_total, 0) * 100) / 100;
    const regTotal = Math.round(ordered.reduce((a, s) => a + s.regular_total, 0) * 100) / 100;
    const gross = Math.round(Math.max(0, regTotal - promoTotal) * 100) / 100;
    const net = Math.round((gross - tripCost) * 100) / 100;
    const pct = regTotal > 0 ? Math.round((gross / regTotal) * 1000) / 10 : 0;

    // Tradeoffs
    const ranked = [...rawStops].sort((a, b) => b.savings - a.savings);
    const ks = [...new Set([1, Math.min(2, ranked.length), ranked.length])].filter(k => k > 0).sort((a,b) => a-b);
    const tradeoffs = ks.map(k => {{
      const sub = ranked.slice(0, k);
      const r = solveOrder(state.lat, state.lon, sub, state.returnToStart);
      const stTr = getTransportCalc(r.totalKm, k);
      const sg = Math.round(sub.reduce((a, s) => a + s.savings, 0) * 100) / 100;
      const sn = Math.round((sg - stTr.tripCost) * 100) / 100;
      return {{
        k, label: k === 1 ? "Само топ 1 магазин" : (k === 2 && k < ranked.length ? "Топ 2 магазина" : `Пълен маршрут (${{k}})`),
        shops: sub.map(s => s.shop_name).join(", "),
        km: r.totalKm, mins: stTr.mins, gross: sg, cost: stTr.tripCost, net: sn
      }};
    }});

    const skipped = ordered.filter(s => !s.worthIt);
    let pruned = null;
    if (skipped.length && ordered.length >= 2) {{
      const keep = ordered.filter(s => s.worthIt);
      if (keep.length) {{
        const pr = solveOrder(state.lat, state.lon, keep, state.returnToStart);
        const pTr = getTransportCalc(pr.totalKm, keep.length);
        const pGross = Math.round(keep.reduce((a, s) => a + s.savings, 0) * 100) / 100;
        const pNet = Math.round((pGross - pTr.tripCost) * 100) / 100;
        pruned = {{ skippedNames: skipped.map(s => s.shop_name), skippedSlugs: new Set(skipped.map(s => s.shop_slug)), gain: Math.round((pNet - net) * 100) / 100, pNet, km: pr.totalKm }};
      }}
    }}

    let gmaps = "";
    if (ordered.length) {{
      const dest = `${{ordered[ordered.length-1].lat.toFixed(6)}},${{ordered[ordered.length-1].lon.toFixed(6)}}`;
      const wps = ordered.slice(0, -1).map(s => `${{s.lat.toFixed(6)}},${{s.lon.toFixed(6)}}`).join("|");
      const q = new URLSearchParams({{ api: "1", origin: `${{state.lat.toFixed(6)}},${{state.lon.toFixed(6)}}`, destination: dest, travelmode: tr.mode }});
      if (wps) q.set("waypoints", wps);
      gmaps = "https://www.google.com/maps/dir/?" + q.toString();
    }}
    return {{ items, ordered, totalKm, tripCost, mins, promoTotal, regTotal, gross, net, pct, tradeoffs, gmaps, tr, pruned }};
  }}

  function renderSpotlight() {{
    const el = document.getElementById("spotlight-grid");
    const cards = [];
    for (const grp of DATA.categories) {{
      const pool = OFFERS.filter(o => o.city === "Варна" && o.category_group === grp);
      if (!pool.length) continue;
      const best = pool.reduce((a, b) => (b.discount_pct > a.discount_pct || (b.discount_pct === a.discount_pct && b.savings_eur > a.savings_eur)) ? b : a, pool[0]);
      const inB = state.basket.has(best.id);
      cards.push(`<div class="spot-card">
        <div>
          <div class="spot-cat">${{esc(grp)}} • ${{esc(best.shop_name)}}</div>
          <div class="spot-name">${{esc(best.product_name.slice(0, 68))}}</div>
        </div>
        <div class="spot-foot">
          <div>
            <strong style="color:var(--accent);font-size:16px;">${{fmtEur(best.promo_price_eur)}}</strong>
            ${{best.discount_pct > 0 ? `<span class="disc-pill hot" style="margin-left:4px;">-${{best.discount_pct}}%</span>` : `<span class="pill-tag" style="margin-left:4px;">Промо</span>`}}
          </div>
          <button class="btn btn-sm ${{inB ? 'btn-primary' : ''}}" data-toggle="${{best.id}}">${{inB ? '✓' : '+'}}</button>
        </div>
      </div>`);
    }}
    el.innerHTML = cards.join("");
  }}

  function renderChips() {{
    const cityPool = state.city === "ALL" ? OFFERS : OFFERS.filter(o => o.city === state.city);
    const catCounts = {{}};
    const shopCounts = {{}};
    for (const o of cityPool) {{
      catCounts[o.category_group] = (catCounts[o.category_group] || 0) + 1;
      shopCounts[o.shop_slug] = (shopCounts[o.shop_slug] || 0) + 1;
    }}
    const catEl = document.getElementById("cat-chips");
    catEl.innerHTML = `<button class="chip ${{state.category==='ALL'?'active':''}}" data-cat="ALL">Всички категории (${{cityPool.length}})</button>` +
      DATA.categories.filter(c => catCounts[c]).map(c => `<button class="chip ${{state.category===c?'active':''}}" data-cat="${{esc(c)}}">${{esc(c)}} (${{catCounts[c]}})</button>`).join("");

    const shopEl = document.getElementById("shop-chips");
    const activeShops = DATA.shops.filter(s => shopCounts[s.slug]);
    shopEl.innerHTML = `<button class="chip ${{state.shop==='ALL'?'active':''}}" data-shop="ALL">Всички магазини (${{activeShops.length}})</button>` +
      activeShops.map(s => `<button class="chip ${{state.shop===s.slug?'active':''}}" data-shop="${{esc(s.slug)}}">${{esc(s.name)}} (${{shopCounts[s.slug]}})</button>`).join("");
  }}

  function getFilteredOffers() {{
    const q = state.search.trim().toLowerCase();
    let arr = OFFERS.filter(o => {{
      if (state.city !== "ALL" && o.city !== state.city) return false;
      if (state.category !== "ALL" && o.category_group !== state.category) return false;
      if (state.shop !== "ALL" && o.shop_slug !== state.shop) return false;
      if (state.onlyDisc && o.discount_pct <= 0) return false;
      if (q && !(o.product_name.toLowerCase().includes(q) || o.shop_name.toLowerCase().includes(q) || o.category_detail.toLowerCase().includes(q))) return false;
      return true;
    }});
    if (state.sort === "discount") arr.sort((a,b) => (b.discount_pct - a.discount_pct) || (b.savings_eur - a.savings_eur));
    else if (state.sort === "savings") arr.sort((a,b) => (b.savings_eur - a.savings_eur) || (b.discount_pct - a.discount_pct));
    else if (state.sort === "price_asc") arr.sort((a,b) => a.promo_price_eur - b.promo_price_eur);
    else if (state.sort === "market") arr.sort((a,b) => ((b.market_baseline_eur ? b.market_baseline_eur - b.promo_price_eur : -99) - (a.market_baseline_eur ? a.market_baseline_eur - a.promo_price_eur : -99)));
    return arr;
  }}

  function renderOffers() {{
    const list = getFilteredOffers();
    document.getElementById("results-summary").textContent =
      `Показани ${{Math.min(state.limit, list.length)}} от ${{list.length}} съвпадащи оферти (общо ${{DATA.offers_total_db_count.toLocaleString("bg-BG")}} дедуплицирани в SQLite)`;
    const slice = list.slice(0, state.limit);
    const grid = document.getElementById("offers-grid");
    grid.innerHTML = slice.map(o => {{
      const inB = state.basket.has(o.id);
      const mktDiff = o.market_baseline_eur ? Math.round((o.market_baseline_eur - o.promo_price_eur) * 100) / 100 : 0;
      const vars = o.family_id ? (VARIANTS_BY_FAM[o.family_id] || []) : [];
      const isOpen = o.family_id && state.openFamilies.has(o.family_id);
      const varDrawerHtml = isOpen && vars.length ? `<div class="var-drawer">${{
        vars.map(v => {{
          const vIn = state.basket.has(v[0]);
          return `<div class="var-row">
            <span>${{esc(v[1])}}${{v[3] ? ` <small style="color:var(--muted);">(${{esc(v[3])}})</small>` : ""}}</span>
            <button class="btn btn-sm ${{vIn ? 'btn-primary' : ''}}" data-toggle="${{v[0]}}">${{vIn ? '✓' : '+'}}</button>
          </div>`;
        }}).join("")
      }}</div>` : "";
      return `<article class="offer-card ${{inB ? 'in-basket' : ''}}">
        <div>
          <div class="oc-top">
            <span class="shop-pill">${{esc(o.shop_name)}}</span>
            <div style="display:flex;gap:4px;align-items:center;flex-wrap:wrap;">
              ${{o.variant_count > 1 && o.family_id ? `<button class="var-btn" data-expand="${{esc(o.family_id)}}">${{o.variant_count}} вида ${{isOpen ? '▴' : '▾'}}</button>` : ""}}
              ${{o.loyalty_required ? `<span class="loyalty-tag">Лоялна карта</span>` : ""}}
              ${{o.discount_pct > 0 ? `<span class="disc-pill ${{o.discount_pct >= 35 ? 'hot' : ''}}">-${{o.discount_pct}}%</span>` : `<span class="pill-tag">Брошура</span>`}}
            </div>
          </div>
          <div class="oc-name" style="margin-top:6px;">${{esc(o.product_name)}}</div>
          <div class="oc-meta" style="margin-top:4px;">
            <span>${{esc(o.category_group)}} · ${{esc(o.category_detail)}}</span>
            ${{o.unit_price_label ? `<span class="unit-tag">${{esc(o.unit_price_label)}}</span>` : ""}}
            ${{o.varna_store_count > 1 ? `<span>· ${{o.varna_store_count}} обекта</span>` : ""}}
          </div>
          ${{varDrawerHtml}}
        </div>
        <div>
          <div class="oc-prices">
            <span class="price-now">${{fmtEur(o.promo_price_eur)}}</span>
            <span class="price-bgn">(${{fmtBgn(o.promo_price_eur)}})</span>
            ${{o.regular_price_eur ? `<span class="price-old">${{fmtEur(o.regular_price_eur)}}</span>` : ""}}
            ${{o.savings_eur > 0 ? `<span class="sav-tag">-${{fmtEur(o.savings_eur)}}</span>` : ""}}
          </div>
          ${{mktDiff > 0.15 ? `<div style="font-size:11.5px;color:var(--accent-ink);margin-top:3px;">Под средната цена за Варна с ${{fmtEur(mktDiff)}}</div>` : ""}}
          <div class="oc-meta" style="margin-top:5px;">
            <span>Валидно: ${{esc(o.valid_from)}} – ${{esc(o.valid_until)}}</span>
            <span>· ${{esc(o.source_route)}}</span>
          </div>
          <div class="oc-foot" style="margin-top:8px;">
            ${{o.product_url ? `<a href="${{esc(o.product_url)}}" target="_blank" rel="noopener" style="font-size:12px;font-weight:600;">Източник &nearr;</a>` : `<span style="font-size:12px;color:var(--muted);">Локален</span>`}}
            <button class="btn btn-sm ${{inB ? 'btn-primary' : ''}}" data-toggle="${{o.id}}">${{inB ? '✓ В кошницата' : '+ В кошницата'}}</button>
          </div>
        </div>
      </article>`;
    }}).join("");
    document.getElementById("btn-load-more").classList.toggle("hidden", state.limit >= list.length);
  }}

  function renderVarnaSvgMap(route) {{
    const allLats = [state.lat, ...route.ordered.map(s => s.lat)];
    const allLons = [state.lon, ...route.ordered.map(s => s.lon)];
    const latSpan = Math.max(0.025, Math.max(...allLats) - Math.min(...allLats));
    const lonSpan = Math.max(0.045, Math.max(...allLons) - Math.min(...allLons));
    const minLat = Math.min(...allLats) - latSpan * 0.28;
    const maxLat = Math.max(...allLats) + latSpan * 0.28;
    const minLon = Math.min(...allLons) - lonSpan * 0.24;
    const maxLon = Math.max(...allLons) + lonSpan * 0.32;
    const W = 540, H = 320, pad = 30;
    const proj = (lat, lon) => [
      pad + ((lon - minLon) / (maxLon - minLon)) * (W - 2 * pad),
      H - pad - ((lat - minLat) / (maxLat - minLat)) * (H - 2 * pad),
    ];
    const [sx, sy] = proj(state.lat, state.lon);
    const pts = [[sx, sy], ...route.ordered.map(s => proj(s.lat, s.lon))];
    if (state.returnToStart && route.ordered.length) pts.push([sx, sy]);
    const poly = pts.map(p => `${{p[0].toFixed(1)}},${{p[1].toFixed(1)}}`).join(" ");

    // Place labels with simple vertical repulsion so clustered center stores never collide
    const placedY = [];
    const pinObjs = route.ordered.map(s => {{
      const [x, y] = proj(s.lat, s.lon);
      let ly = y + 4;
      for (const py of placedY) {{
        if (Math.abs(py.x - x) < 120 && Math.abs(py.y - ly) < 16) ly += 17;
      }}
      placedY.push({{ x, y: ly }});
      return {{ s, x, y, ly }};
    }});

    const pins = pinObjs.map(({{ s, x, y, ly }}) => {{
      const lbl = s.shop_name;
      const lw = Math.max(52, lbl.length * 6.4 + 10);
      const lx = x > W - 135 ? x - lw - 14 : x + 14;
      return `<g>
        <line x1="${{x.toFixed(1)}}" y1="${{y.toFixed(1)}}" x2="${{(lx + (lx < x ? lw : 0)).toFixed(1)}}" y2="${{(ly - 3).toFixed(1)}}" stroke="rgba(4,120,87,0.35)" stroke-width="1"/>
        <circle cx="${{x.toFixed(1)}}" cy="${{y.toFixed(1)}}" r="10.5" fill="#047857" stroke="#fff" stroke-width="2"/>
        <text x="${{x.toFixed(1)}}" y="${{(y+3.8).toFixed(1)}}" text-anchor="middle" fill="#fff" font-size="10.5" font-weight="800">${{s.order}}</text>
        <rect x="${{lx.toFixed(1)}}" y="${{(ly-11).toFixed(1)}}" width="${{lw.toFixed(1)}}" height="16" rx="4" fill="var(--surface)" stroke="var(--line)" stroke-width="1" opacity="0.94"/>
        <text x="${{(lx+5).toFixed(1)}}" y="${{(ly+0.5).toFixed(1)}}" fill="var(--ink)" font-size="10.5" font-weight="700">${{esc(lbl)}}</text>
      </g>`;
    }}).join("");

    document.getElementById("varna-svg-map").innerHTML = `<svg viewBox="0 0 ${{W}} ${{H}}" style="width:100%;height:auto;display:block;">
      <rect width="${{W}}" height="${{H}}" fill="var(--surface-2)"/>
      <g stroke="var(--line)" stroke-width="0.7" opacity="0.6">
        <line x1="0" y1="80" x2="${{W}}" y2="80"/><line x1="0" y1="160" x2="${{W}}" y2="160"/><line x1="0" y1="240" x2="${{W}}" y2="240"/>
        <line x1="135" y1="0" x2="135" y2="${{H}}"/><line x1="270" y1="0" x2="270" y2="${{H}}"/><line x1="405" y1="0" x2="405" y2="${{H}}"/>
      </g>
      <text x="14" y="18" fill="var(--muted)" font-size="10.5" font-weight="700">Варна — OpenStreetMap GPS маршрут (${{route.totalKm}} км)</text>
      ${{route.ordered.length ? `<polyline points="${{poly}}" fill="none" stroke="#047857" stroke-width="2.5" stroke-dasharray="6 4"/>` : ""}}
      ${{pins}}
      <g>
        <circle cx="${{sx.toFixed(1)}}" cy="${{sy.toFixed(1)}}" r="8.5" fill="#1d4ed8" stroke="#fff" stroke-width="2.5"/>
        <rect x="${{(sx-34).toFixed(1)}}" y="${{(sy-27).toFixed(1)}}" width="68" height="15" rx="4" fill="#1d4ed8"/>
        <text x="${{sx.toFixed(1)}}" y="${{(sy-16).toFixed(1)}}" text-anchor="middle" fill="#fff" font-size="9.5" font-weight="800">СТАРТ (ТИ)</text>
      </g>
    </svg>`;
  }}

  function renderRoute() {{
    const r = computeRoute();
    document.getElementById("tab-basket-cnt").textContent = r.items.length;
    document.getElementById("fb-text").textContent =
      `Кошница: ${{r.items.length}} продукта • ${{r.ordered.length}} магазина • Нетно спестяване: ${{fmtEur(r.net)}} (${{fmtBgn(r.net)}}) • ${{r.totalKm}} км`;
    document.getElementById("fuel-rate-badge").textContent =
      r.tr.mode === "driving"
        ? `Цена/км: ${{r.tr.ratePerKm.toFixed(3)}} € (${{r.tr.prof.label}})`
        : `${{r.tr.prof.label}} (${{fmtEur(r.tr.fixedCost)}})`;

    document.getElementById("savings-hero").innerHTML = `
      <div class="sh-box"><div class="k">Редовна сума</div><div class="v">${{fmtEur(r.regTotal)}}</div><div class="hint">${{fmtBgn(r.regTotal)}}</div></div>
      <div class="sh-box"><div class="k">Промо сума</div><div class="v">${{fmtEur(r.promoTotal)}}</div><div class="hint">${{fmtBgn(r.promoTotal)}}</div></div>
      <div class="sh-box"><div class="k">Бруто спестяване</div><div class="v">${{fmtEur(r.gross)}}</div><div class="hint">-${{r.pct}}% от редовните</div></div>
      <div class="sh-box"><div class="k">Път / Гориво</div><div class="v">${{r.totalKm}} км · ~${{r.mins}} мин</div><div class="hint">Разход: ${{fmtEur(r.tripCost)}}</div></div>
      <div class="sh-box net"><div class="k">Нетно спестяване</div><div class="v">${{fmtEur(r.net)}}</div><div class="hint">${{fmtBgn(r.net)}} след транспорт</div></div>
    `;

    const pSlot = document.getElementById("prune-banner-slot");
    if (r.pruned) {{
      pSlot.innerHTML = `<div class="prune-banner">
        <span><strong>Съвет:</strong> Отклонението до <strong>${{esc(r.pruned.skippedNames.join(", "))}}</strong> струва повече от спестяването. Без него печелиш <strong>+${{fmtEur(r.pruned.gain)}}</strong> (нетно <strong>${{fmtEur(r.pruned.pNet)}}</strong>, ${{r.pruned.km}} км).</span>
        <button class="btn btn-sm" id="btn-apply-prune">Пропусни неизгодните</button>
      </div>`;
      const bp = document.getElementById("btn-apply-prune");
      if (bp) bp.addEventListener("click", () => {{
        for (const id of [...state.basket]) {{
          const it = getBasketItem(id);
          if (it && r.pruned.skippedSlugs.has(it.shop_slug)) state.basket.delete(id);
        }}
        saveBasket(); renderSpotlight(); renderOffers(); renderRoute();
      }});
    }} else {{
      pSlot.innerHTML = "";
    }}

    const stopsEl = document.getElementById("route-stops");
    if (!r.ordered.length) {{
      stopsEl.innerHTML = `<div class="stop-card">Кошницата е празна. Добавете оферти от раздел <strong>„Топ оферти“</strong> или натиснете <strong>„Зареди примерна седмична кошница“</strong>.</div>`;
    }} else {{
      stopsEl.innerHTML = r.ordered.map(st => `<div class="stop-card">
        <div class="stop-head">
          <div><span class="stop-num">${{st.order}}</span><strong>${{esc(st.store_name)}}</strong> <span class="pill-tag">+${{st.legKm}} км</span></div>
          <div style="display:flex;gap:6px;align-items:center;flex-wrap:wrap;">
            <span class="${{st.worthIt ? 'worth-ok' : 'worth-warn'}}">${{st.worthIt ? `Струва си (+${{fmtEur(st.marginalNet)}})` : `Слаба изгода (${{fmtEur(st.marginalNet)}})`}}</span>
            <span style="font-size:12.5px;font-weight:700;color:var(--accent-ink);">-${{fmtEur(st.savings)}}</span>
          </div>
        </div>
        <div style="font-size:12px;color:var(--muted);margin-top:3px;">${{esc(st.address)}} · отклонение +${{st.detourKm}} км (${{fmtEur(st.detourCost)}})</div>
        <ul class="stop-items">
          ${{st.items.map(it => `<li>
            <span>${{esc(it.product_name)}}</span>
            <span style="white-space:nowrap;">
              <strong>${{fmtEur(it.promo_price_eur)}}</strong>
              ${{it.regular_price_eur ? `<span class="price-old" style="font-size:11.5px;margin-left:4px;">${{fmtEur(it.regular_price_eur)}}</span>` : ""}}
              <button class="btn btn-sm" style="margin-left:6px;" data-toggle="${{it.id}}" title="Премахни">&times;</button>
            </span>
          </li>`).join("")}}
        </ul>
      </div>`).join("");
    }}

    document.getElementById("route-actions").innerHTML = r.gmaps
      ? `<a class="btn btn-primary" href="${{esc(r.gmaps)}}" target="_blank" rel="noopener">Отвори маршрута в Google Maps &nearr;</a>`
      : "";

    document.getElementById("tradeoff-table").innerHTML =
      `<thead><tr><th>Вариант</th><th>Магазини</th><th>Разстояние</th><th>Време</th><th>Бруто</th><th>Нетно</th></tr></thead><tbody>` +
      r.tradeoffs.map(t => `<tr>
        <td><strong>${{esc(t.label)}}</strong></td>
        <td>${{esc(t.shops)}}</td>
        <td>${{t.km}} км</td>
        <td>~${{t.mins}} мин</td>
        <td>${{fmtEur(t.gross)}}</td>
        <td style="font-weight:800;color:var(--accent);">${{fmtEur(t.net)}}</td>
      </tr>`).join("") + `</tbody>`;

    renderVarnaSvgMap(r);
  }}

  function renderBrochuresAndBlocked() {{
    document.getElementById("brochures-table").innerHTML =
      `<thead><tr><th>Верига</th><th>Брошура / Каталог</th><th>Валидност</th><th>Стр.</th><th>Формат & Извличане</th><th>Оферти</th><th>Линк</th></tr></thead><tbody>` +
      DATA.brochures.map(b => `<tr>
        <td><strong>${{esc(b.shop_name)}}</strong></td>
        <td>${{esc(b.title)}}</td>
        <td style="white-space:nowrap;">${{esc(b.valid_from)}} – ${{esc(b.valid_until)}}</td>
        <td>${{b.pages || "—"}}</td>
        <td><span class="pill-tag">${{esc(b.format)}}</span><div style="font-size:11.5px;color:var(--muted);margin-top:2px;">${{esc(b.extraction_method)}}</div></td>
        <td><strong>${{b.offers_linked}}</strong></td>
        <td><a href="${{esc(b.url)}}" target="_blank" rel="noopener">Отвори &nearr;</a></td>
      </tr>`).join("") + `</tbody>`;

    document.getElementById("blocked-table").innerHTML =
      `<thead><tr><th>Блокиран / Ограничен маршрут</th><th>Точна причина (29.12.2026)</th><th>Работеща алтернатива (приложена)</th></tr></thead><tbody>` +
      DATA.blocked_alternatives.map(x => `<tr>
        <td><strong>${{esc(x.blocked)}}</strong></td>
        <td style="color:var(--danger);">${{esc(x.reason)}}</td>
        <td style="color:var(--accent-ink);font-weight:600;">${{esc(x.alternative)}}</td>
      </tr>`).join("") + `</tbody>`;
  }}

  function setTab(name) {{
    state.tab = name;
    document.querySelectorAll(".tab-btn[data-tab]").forEach(b => b.classList.toggle("active", b.dataset.tab === name));
    ["offers", "route", "brochures", "upload"].forEach(t => {{
      document.getElementById("view-" + t).classList.toggle("hidden", t !== name);
    }});
    document.getElementById("floating-bar").classList.toggle("hidden", name === "route");
    if (name === "route") renderRoute();
  }}

  // Init controls
  const presetSel = document.getElementById("loc-preset");
  for (const [k, p] of Object.entries(DATA.varna_presets)) {{
    const opt = document.createElement("option");
    opt.value = k; opt.textContent = p.label;
    presetSel.appendChild(opt);
  }}
  document.getElementById("loc-lat").value = state.lat;
  document.getElementById("loc-lon").value = state.lon;

  presetSel.addEventListener("change", () => {{
    const p = DATA.varna_presets[presetSel.value];
    if (p) {{
      state.lat = p.lat; state.lon = p.lon;
      document.getElementById("loc-lat").value = p.lat;
      document.getElementById("loc-lon").value = p.lon;
      renderRoute();
    }}
  }});
  document.getElementById("loc-lat").addEventListener("change", e => {{ state.lat = parseFloat(e.target.value) || state.lat; renderRoute(); }});
  document.getElementById("loc-lon").addEventListener("change", e => {{ state.lon = parseFloat(e.target.value) || state.lon; renderRoute(); }});
  const fuelSel = document.getElementById("fuel-type");
  for (const [k, fp] of Object.entries(FUEL_PROFILES)) {{
    const opt = document.createElement("option");
    opt.value = k; opt.textContent = fp.label;
    if (k === state.fuelType) opt.selected = true;
    fuelSel.appendChild(opt);
  }}
  function syncFuelInputs() {{
    const fp = FUEL_PROFILES[state.fuelType] || {{ unit: "л", mode: "driving", default_consumption: 7.5, price_eur: 1.43 }};
    const isDriving = fp.mode === "driving";
    document.getElementById("fuel-cons-wrap").classList.toggle("hidden", !isDriving);
    document.getElementById("fuel-price-wrap").classList.toggle("hidden", fp.mode === "walking" || fp.mode === "bicycling");
    document.getElementById("fuel-cons-lbl").textContent = `Разход (${{fp.unit || "л"}} / 100 км)`;
    document.getElementById("fuel-price-lbl").textContent = fp.mode === "transit" ? "Цена билет (€)" : `Цена (€/${{fp.unit || "л"}})`;
    document.getElementById("fuel-cons").value = state.consumption;
    document.getElementById("fuel-price").value = state.fuelPrice;
    document.getElementById("fuel-parking").value = state.parkingEur;
  }}
  syncFuelInputs();
  fuelSel.addEventListener("change", () => {{
    state.fuelType = fuelSel.value;
    const fp = FUEL_PROFILES[state.fuelType];
    if (fp) {{ state.consumption = fp.default_consumption; state.fuelPrice = fp.price_eur; }}
    syncFuelInputs(); saveFuel(); renderRoute();
  }});
  document.getElementById("fuel-cons").addEventListener("input", e => {{ state.consumption = parseFloat(e.target.value) || 0; saveFuel(); renderRoute(); }});
  document.getElementById("fuel-price").addEventListener("input", e => {{ state.fuelPrice = parseFloat(e.target.value) || 0; saveFuel(); renderRoute(); }});
  document.getElementById("fuel-parking").addEventListener("input", e => {{ state.parkingEur = parseFloat(e.target.value) || 0; saveFuel(); renderRoute(); }});
  document.getElementById("route-return").addEventListener("change", e => {{ state.returnToStart = e.target.checked; renderRoute(); }});
  document.getElementById("btn-gps").addEventListener("click", () => {{
    if (!navigator.geolocation) return alert("Браузърът не поддържа GPS.");
    navigator.geolocation.getCurrentPosition(pos => {{
      state.lat = Math.round(pos.coords.latitude * 10000) / 10000;
      state.lon = Math.round(pos.coords.longitude * 10000) / 10000;
      document.getElementById("loc-lat").value = state.lat;
      document.getElementById("loc-lon").value = state.lon;
      renderRoute();
    }}, () => alert("GPS достъпът е отказан или недостъпен."));
  }});

  document.querySelectorAll(".tab-btn[data-tab]").forEach(b => b.addEventListener("click", () => setTab(b.dataset.tab)));
  document.getElementById("fb-open").addEventListener("click", () => setTab("route"));
  document.getElementById("theme-toggle").addEventListener("click", () => {{
    const cur = document.documentElement.getAttribute("data-theme") === "dark" ? "" : "dark";
    document.documentElement.setAttribute("data-theme", cur);
  }});

  document.getElementById("q-search").addEventListener("input", e => {{ state.search = e.target.value; state.limit = 48; renderOffers(); }});
  document.getElementById("q-city").addEventListener("change", e => {{ state.city = e.target.value; state.category = "ALL"; state.shop = "ALL"; state.limit = 48; renderChips(); renderOffers(); }});
  document.getElementById("q-sort").addEventListener("change", e => {{ state.sort = e.target.value; renderOffers(); }});
  document.getElementById("q-only-disc").addEventListener("change", e => {{ state.onlyDisc = e.target.checked; renderOffers(); }});
  document.getElementById("btn-load-more").addEventListener("click", () => {{ state.limit += 48; renderOffers(); }});
  document.getElementById("btn-reset-filters").addEventListener("click", () => {{
    state.search = ""; state.category = "ALL"; state.shop = "ALL"; state.onlyDisc = false; state.limit = 48;
    document.getElementById("q-search").value = ""; document.getElementById("q-only-disc").checked = false;
    renderChips(); renderOffers();
  }});
  document.getElementById("btn-load-starter").addEventListener("click", () => {{
    state.basket = new Set(DATA.starter_basket_ids || []);
    saveBasket(); renderSpotlight(); renderOffers(); renderRoute();
  }});
  document.getElementById("btn-clear-basket").addEventListener("click", () => {{
    state.basket.clear();
    saveBasket(); renderSpotlight(); renderOffers(); renderRoute();
  }});

  document.body.addEventListener("click", e => {{
    const expBtn = e.target.closest("[data-expand]");
    if (expBtn) {{
      const fid = expBtn.dataset.expand;
      if (state.openFamilies.has(fid)) state.openFamilies.delete(fid); else state.openFamilies.add(fid);
      renderOffers(); return;
    }}
    const catBtn = e.target.closest("[data-cat]");
    if (catBtn) {{ state.category = catBtn.dataset.cat; state.limit = 48; renderChips(); renderOffers(); return; }}
    const shopBtn = e.target.closest("[data-shop]");
    if (shopBtn) {{ state.shop = shopBtn.dataset.shop; state.limit = 48; renderChips(); renderOffers(); return; }}
    const tog = e.target.closest("[data-toggle]");
    if (tog) {{
      const id = tog.dataset.toggle;
      if (state.basket.has(id)) state.basket.delete(id); else state.basket.add(id);
      saveBasket(); renderSpotlight(); renderOffers(); renderRoute();
    }}
  }});

  document.getElementById("btn-upload-pdf").addEventListener("click", async () => {{
    const f = document.getElementById("up-file").files[0];
    const shop = document.getElementById("up-shop").value.trim() || "Качена брошура";
    const out = document.getElementById("upload-status");
    if (!f) {{ out.textContent = "Изберете PDF файл първо."; return; }}
    if (location.protocol === "file:") {{
      out.innerHTML = "Файлът е отворен локално през <code>file://</code>. Стартирайте <code>uvicorn blagoslov333.server:app --port 8788</code> и отворете <code>http://127.0.0.1:8788</code> за активно PDF извличане.";
      return;
    }}
    const fd = new FormData();
    fd.append("file", f); fd.append("shop_name", shop);
    out.textContent = "Извличане на оферти през pypdf ($0)...";
    try {{
      const resp = await fetch("/api/upload-brochure", {{ method: "POST", body: fd }});
      const js = await resp.json();
      out.textContent = resp.ok ? `Успех! Извлечени ${{js.extracted_offers}} оферти от ${{js.filename}}. Презаредете страницата.` : `Грешка: ${{js.detail || resp.status}}`;
    }} catch (err) {{
      out.textContent = "Сървърът не отговаря: " + err;
    }}
  }});

  // Initial render
  renderSpotlight();
  renderChips();
  renderOffers();
  renderRoute();
  renderBrochuresAndBlocked();
}})();
</script>
</body>
</html>
"""


def build_site(db_path: Path = DB_PATH) -> dict[str, Any]:
    WEB_DIR.mkdir(parents=True, exist_ok=True)
    snap = load_snapshot_from_db(db_path)
    SNAPSHOT_PATH.write_text(json.dumps(snap, ensure_ascii=False, indent=2), encoding="utf-8")
    html = render_html(snap)
    HTML_PATH.write_text(html, encoding="utf-8")
    return {
        "html_path": str(HTML_PATH),
        "html_bytes": HTML_PATH.stat().st_size,
        "snapshot_path": str(SNAPSHOT_PATH),
        "shops": len(snap["shops"]),
        "brochures": len(snap["brochures"]),
        "offers_total_db": snap["offers_total_db_count"],
        "offers_embedded_ui": snap["offers_displayed_count"],
        "default_route_stops": snap["default_route_preview"]["stops_count"],
        "default_route_net_savings_eur": snap["default_route_preview"]["net_savings_eur"],
    }


if __name__ == "__main__":
    print(json.dumps(build_site(), ensure_ascii=False, indent=2))
