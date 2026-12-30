"""Automated verification suite for Blagoslov333 Path A (3-layer dedup, variants, custom fuel, mobile FTS5 bundle)."""

from __future__ import annotations

import gzip
import hashlib
import json
import sqlite3
from pathlib import Path

from fastapi.testclient import TestClient

from blagoslov333.build_site import HTML_PATH, SNAPSHOT_PATH, build_site, load_snapshot_from_db
from blagoslov333.ingest import DB_PATH
from blagoslov333.mobile_bundle import MOBILE_DIR
from blagoslov333.router import VARNA_PRESETS, compute_transport_cost, optimize_basket_route, solve_tsp_order
from blagoslov333.server import app


def test_database_populated_with_real_live_counts():
    assert DB_PATH.exists(), f"Missing DB: {DB_PATH}"
    conn = sqlite3.connect(DB_PATH)
    shops_n = conn.execute("SELECT COUNT(*) FROM shops").fetchone()[0]
    brochures_n = conn.execute("SELECT COUNT(*) FROM brochures").fetchone()[0]
    offers_n = conn.execute("SELECT COUNT(*) FROM offers").fetchone()[0]
    stores_n = conn.execute("SELECT COUNT(*) FROM stores").fetchone()[0]
    variants_n = conn.execute("SELECT COUNT(*) FROM offer_variants").fetchone()[0]
    conn.close()

    assert shops_n >= 15
    assert brochures_n >= 15
    assert offers_n >= 1500
    assert stores_n >= 50
    assert variants_n >= 200


def test_offers_have_required_fields_and_valid_math():
    conn = sqlite3.connect(DB_PATH)
    conn.row_factory = sqlite3.Row
    rows = conn.execute("SELECT * FROM offers").fetchall()
    conn.close()

    assert len(rows) > 0
    discounted = 0
    for r in rows:
        assert r["product_name"].strip() != ""
        assert not r["product_name"].lstrip().startswith("#")
        assert r["shop_name"].strip() != ""
        assert r["promo_price_eur"] > 0
        assert r["valid_from"] != "" and r["valid_until"] != ""
        if r["regular_price_eur"] is not None:
            assert r["regular_price_eur"] > r["promo_price_eur"]
            assert r["savings_eur"] > 0
            assert 0 < r["discount_pct"] < 90
            discounted += 1
    assert discounted >= 1200


def test_no_lemon_or_pork_duplicates_in_kaufland_varna():
    conn = sqlite3.connect(DB_PATH)
    lemons = conn.execute(
        "SELECT id, product_name, promo_price_eur, source_route FROM offers WHERE shop_slug='kaufland' AND city='Варна' AND lower(product_name) LIKE 'лимони%' AND abs(promo_price_eur - 0.99) < 0.01"
    ).fetchall()
    pork = conn.execute(
        "SELECT id, product_name, promo_price_eur, source_route FROM offers WHERE shop_slug='kaufland' AND city='Варна' AND lower(product_name) LIKE '%свинска плешка без кост%' AND abs(promo_price_eur - 2.79) < 0.01"
    ).fetchall()
    conn.close()
    assert len(lemons) <= 1, f"Duplicate Kaufland lemons remain: {lemons}"
    assert len(pork) <= 1, f"Duplicate Kaufland pork shoulder remain: {pork}"


def test_schauma_variants_collapsed_without_losing_skus():
    conn = sqlite3.connect(DB_PATH)
    conn.row_factory = sqlite3.Row
    lilly_schauma = conn.execute(
        "SELECT * FROM offers WHERE shop_slug='lilly' AND city='Варна' AND (lower(brand_canonical)='шаума' OR lower(product_name) LIKE '%schauma%' OR lower(product_name) LIKE '%шаума%') AND abs(promo_price_eur - 1.99) < 0.01"
    ).fetchall()
    assert len(lilly_schauma) == 1, f"Expected 1 collapsed Lilly Schauma card, got {len(lilly_schauma)}: {[r['product_name'] for r in lilly_schauma]}"
    fam_id = lilly_schauma[0]["family_id"]
    assert fam_id != ""
    assert lilly_schauma[0]["variant_count"] >= 8
    children = conn.execute("SELECT * FROM offer_variants WHERE family_id = ?", (fam_id,)).fetchall()
    conn.close()
    assert len(children) == lilly_schauma[0]["variant_count"]


def test_custom_fuel_calculator_and_marginal_pruner():
    a95 = compute_transport_cost(10.0, 2, fuel_type="a95", consumption_per_100=8.0, fuel_price_eur=1.50, parking_eur=1.0)
    assert a95["fuel_cost_eur"] == 1.20
    assert a95["trip_cost_eur"] == 2.20

    lpg = compute_transport_cost(10.0, 2, fuel_type="lpg", consumption_per_100=10.0, fuel_price_eur=0.76)
    assert lpg["fuel_cost_eur"] == 0.76

    ev = compute_transport_cost(10.0, 2, fuel_type="ev_home", consumption_per_100=15.0, fuel_price_eur=0.14)
    assert ev["fuel_cost_eur"] == 0.21

    transit = compute_transport_cost(10.0, 2, fuel_type="transit", fuel_price_eur=1.0)
    assert transit["trip_cost_eur"] == 1.0

    walk = compute_transport_cost(10.0, 2, fuel_type="walking")
    assert walk["trip_cost_eur"] == 0.0

    # Marginal-stop pruner: far stop with tiny €0.10 saving must be flagged worth_it=False
    fake_stores = {
        "near": [{"shop_slug": "near", "store_name": "Near", "lat": 43.205, "lon": 27.911}],
        "far": [{"shop_slug": "far", "store_name": "Far", "lat": 43.260, "lon": 27.800}],
    }
    fake_basket = [
        {"shop_slug": "near", "shop_name": "Near", "promo_price_eur": 5.0, "regular_price_eur": 10.0},
        {"shop_slug": "far", "shop_name": "Far", "promo_price_eur": 4.90, "regular_price_eur": 5.00},
    ]
    rt = optimize_basket_route(43.2047, 27.9105, fake_basket, fake_stores, fuel_type="a95", consumption_per_100=8.0, fuel_price_eur=1.50)
    far_stop = next(s for s in rt["stops"] if s["shop_slug"] == "far")
    assert far_stop["worth_it"] is False
    assert rt["recommended_pruned_route"] is not None
    assert "Far" in rt["recommended_pruned_route"]["skipped_shops"]


def test_mobile_bundle_fts5_and_size(tmp_path: Path):
    mpath = MOBILE_DIR / "manifest.json"
    sql_gz = MOBILE_DIR / "varna_mobile.sqlite.gz"
    js_gz = MOBILE_DIR / "varna_bundle.json.gz"
    assert mpath.exists() and sql_gz.exists() and js_gz.exists()
    manifest = json.loads(mpath.read_text(encoding="utf-8"))
    assert manifest["schema_version"] == 2
    assert manifest["extra_spend_usd"] == 0.0
    assert js_gz.stat().st_size < 150_000, f"Bundle too large: {js_gz.stat().st_size}"

    # Verify SHA-256 and FTS5 Cyrillic search inside unpacked sqlite
    raw_sql_gz = sql_gz.read_bytes()
    assert hashlib.sha256(raw_sql_gz).hexdigest() == manifest["files"]["sqlite_gz"]["sha256"]
    unpacked = tmp_path / "m.sqlite"
    unpacked.write_bytes(gzip.decompress(raw_sql_gz))
    conn = sqlite3.connect(unpacked)
    hits = conn.execute("SELECT COUNT(*) FROM offers_fts WHERE offers_fts MATCH ?", ("сирене*",)).fetchone()[0]
    conn.close()
    assert hits >= 1, "FTS5 Cyrillic search returned 0 hits for сирене*"


def test_tsp_router_and_savings_calculation():
    stops = [
        {"shop_slug": "a", "lat": 43.210, "lon": 27.910},
        {"shop_slug": "b", "lat": 43.240, "lon": 27.850},
        {"shop_slug": "c", "lat": 43.225, "lon": 27.880},
    ]
    ordered, total_km = solve_tsp_order(43.205, 27.915, stops, return_to_start=True)
    assert len(ordered) == 3 and total_km > 0
    assert [s["shop_slug"] for s in ordered] in (["a", "c", "b"], ["b", "c", "a"])

    snap = load_snapshot_from_db(DB_PATH)
    route = snap["default_route_preview"]
    assert route["stops_count"] >= 3
    assert route["net_savings_eur"] == round(route["gross_savings_eur"] - route["trip_cost_eur"], 2)
    assert route["google_maps_url"].startswith("https://www.google.com/maps/dir/?")


def test_static_prototype_page_and_fastapi_v2():
    info = build_site(DB_PATH)
    assert Path(info["html_path"]).exists()
    assert SNAPSHOT_PATH.exists()
    html = HTML_PATH.read_text(encoding="utf-8")
    assert "Blagoslov333" in html
    assert "fuel-type" in html
    assert "variants_by_family" in html

    client = TestClient(app)
    assert client.get("/").status_code == 200
    man = client.get("/api/mobile/manifest").json()
    assert man["schema_version"] == 2
    assert client.get("/api/mobile/varna.sqlite.gz").status_code == 200
    assert client.get("/api/mobile/varna.json.gz").status_code == 200

    offs = client.get("/api/offers?city=%D0%92%D0%B0%D1%80%D0%BD%D0%B0&limit=10").json()["offers"]
    rt = client.post(
        "/api/route",
        json={
            "lat": VARNA_PRESETS["varna_center"]["lat"],
            "lon": VARNA_PRESETS["varna_center"]["lon"],
            "offer_ids": [o["id"] for o in offs[:5]],
            "fuel_type": "lpg",
            "consumption_per_100": 9.5,
            "fuel_price_eur": 0.76,
        },
    ).json()
    assert rt["transport"]["fuel_type"] == "lpg"

    fam_row = next((o for o in client.get("/api/offers?limit=300").json()["offers"] if o.get("family_id")), None)
    assert fam_row is not None
    vresp = client.get(f"/api/variants/{fam_row['family_id']}").json()
    assert vresp["count"] >= 2
