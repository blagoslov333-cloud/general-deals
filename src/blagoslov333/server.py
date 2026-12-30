"""Local FastAPI server for Blagoslov333 v2 (live API + mobile sync bundles + PDF intake, $0)."""

from __future__ import annotations

import json
import sqlite3
from pathlib import Path
from typing import Any

from fastapi import FastAPI, File, Form, HTTPException, Query, UploadFile
from fastapi.responses import FileResponse, HTMLResponse
from pydantic import BaseModel

from blagoslov333.build_site import HTML_PATH, build_site, load_snapshot_from_db
from blagoslov333.contracts import FUEL_PRICES_VARNA_EUR, SCHEMA_VERSION
from blagoslov333.ingest import DB_PATH, parse_uploaded_pdf_offers
from blagoslov333.mobile_bundle import MOBILE_DIR, export_mobile_bundle
from blagoslov333.normalize import enrich_offer_layer1
from blagoslov333.router import optimize_basket_route

app = FastAPI(title="Blagoslov333 Weekly Brochure Offers, Route & Mobile Sync API", version="0.2.0")


class RouteRequest(BaseModel):
    lat: float = 43.2047
    lon: float = 27.9105
    offer_ids: list[str]
    mode: str | None = None
    fuel_type: str | None = None
    consumption_per_100: float | None = None
    fuel_price_eur: float | None = None
    parking_eur: float = 0.0
    time_value_eur_per_hour: float = 0.0
    return_to_start: bool = True


@app.get("/", response_class=HTMLResponse)
def index() -> HTMLResponse:
    if not HTML_PATH.exists():
        build_site(DB_PATH)
    return HTMLResponse(HTML_PATH.read_text(encoding="utf-8"))


@app.get("/api/stats")
def api_stats() -> dict[str, Any]:
    snap = load_snapshot_from_db(DB_PATH)
    return {
        "schema_version": SCHEMA_VERSION,
        "meta": snap["meta"],
        "shops": len(snap["shops"]),
        "brochures": len(snap["brochures"]),
        "offers_total_db": snap["offers_total_db_count"],
        "varna_stores": len(snap["stores"]),
        "fuel_prices": FUEL_PRICES_VARNA_EUR,
        "default_route_preview": snap["default_route_preview"],
    }


@app.get("/api/offers")
def api_offers(
    city: str = Query("Варна"),
    category: str | None = Query(None),
    shop: str | None = Query(None),
    q: str | None = Query(None),
    limit: int = Query(50, ge=1, le=500),
) -> dict[str, Any]:
    conn = sqlite3.connect(DB_PATH)
    conn.row_factory = sqlite3.Row
    clauses = []
    params: list[Any] = []
    if city != "ALL":
        clauses.append("city = ?")
        params.append(city)
    if category:
        clauses.append("category_group = ?")
        params.append(category)
    if shop:
        clauses.append("shop_slug = ?")
        params.append(shop)
    if q:
        clauses.append("lower(product_name) LIKE ?")
        params.append(f"%{q.lower()}%")
    where = ("WHERE " + " AND ".join(clauses)) if clauses else ""
    rows = [
        dict(r)
        for r in conn.execute(
            f"SELECT * FROM offers {where} ORDER BY discount_pct DESC, savings_eur DESC LIMIT ?",
            [*params, limit],
        )
    ]
    conn.close()
    return {"count": len(rows), "offers": rows}


@app.get("/api/variants/{family_id}")
def api_variants(family_id: str) -> dict[str, Any]:
    conn = sqlite3.connect(DB_PATH)
    conn.row_factory = sqlite3.Row
    rows = [
        dict(r)
        for r in conn.execute(
            "SELECT * FROM offer_variants WHERE family_id = ? ORDER BY variant_label",
            (family_id,),
        )
    ]
    conn.close()
    if not rows:
        raise HTTPException(status_code=404, detail="Family not found")
    return {"family_id": family_id, "count": len(rows), "variants": rows}


@app.post("/api/route")
def api_route(req: RouteRequest) -> dict[str, Any]:
    if not req.offer_ids:
        raise HTTPException(status_code=400, detail="offer_ids cannot be empty")
    conn = sqlite3.connect(DB_PATH)
    conn.row_factory = sqlite3.Row
    ph = ",".join("?" for _ in req.offer_ids)
    offers = [dict(r) for r in conn.execute(f"SELECT * FROM offers WHERE id IN ({ph})", req.offer_ids)]
    # Also resolve individual variant IDs added from expanded super-cards
    found_ids = {o["id"] for o in offers}
    missing = [oid for oid in req.offer_ids if oid not in found_ids]
    if missing:
        mph = ",".join("?" for _ in missing)
        for v in conn.execute(f"SELECT * FROM offer_variants WHERE id IN ({mph})", missing):
            vd = dict(v)
            parent = conn.execute("SELECT * FROM offers WHERE family_id = ? LIMIT 1", (vd["family_id"],)).fetchone()
            if parent:
                merged = dict(parent)
                merged.update({"id": vd["id"], "product_name": vd["product_name"], "promo_price_eur": vd["promo_price_eur"], "regular_price_eur": vd["regular_price_eur"]})
                offers.append(merged)
    stores = [dict(r) for r in conn.execute("SELECT * FROM stores")]
    conn.close()
    stores_by_shop: dict[str, list[dict[str, Any]]] = {}
    for s in stores:
        stores_by_shop.setdefault(s["shop_slug"], []).append(s)
    return optimize_basket_route(
        req.lat,
        req.lon,
        offers,
        stores_by_shop,
        mode=req.mode,
        fuel_type=req.fuel_type,
        consumption_per_100=req.consumption_per_100,
        fuel_price_eur=req.fuel_price_eur,
        parking_eur=req.parking_eur,
        time_value_eur_per_hour=req.time_value_eur_per_hour,
        return_to_start=req.return_to_start,
    )


@app.get("/api/mobile/manifest")
def api_mobile_manifest() -> dict[str, Any]:
    mpath = MOBILE_DIR / "manifest.json"
    if not mpath.exists():
        return export_mobile_bundle(DB_PATH)
    return json.loads(mpath.read_text(encoding="utf-8"))


@app.get("/api/mobile/varna.sqlite.gz")
def api_mobile_sqlite_gz() -> FileResponse:
    p = MOBILE_DIR / "varna_mobile.sqlite.gz"
    if not p.exists():
        export_mobile_bundle(DB_PATH)
    return FileResponse(p, media_type="application/gzip", filename="varna_mobile.sqlite.gz")


@app.get("/api/mobile/varna.json.gz")
def api_mobile_json_gz() -> FileResponse:
    p = MOBILE_DIR / "varna_bundle.json.gz"
    if not p.exists():
        export_mobile_bundle(DB_PATH)
    return FileResponse(p, media_type="application/gzip", filename="varna_bundle.json.gz")


@app.post("/api/upload-brochure")
async def api_upload_brochure(
    file: UploadFile = File(...),
    shop_name: str = Form("Качена брошура"),
) -> dict[str, Any]:
    raw = await file.read()
    if not raw.startswith(b"%PDF"):
        raise HTTPException(status_code=400, detail="Файлът не е валиден PDF.")
    extracted = parse_uploaded_pdf_offers(
        raw,
        shop_slug="user_upload",
        shop_name=shop_name.strip() or "Качена брошура",
        brochure_title=f"Потребителска брошура: {file.filename or 'brochure.pdf'}",
    )
    if extracted:
        enriched = []
        for raw_o in extracted:
            e = enrich_offer_layer1(raw_o)
            e["sources_json"] = json.dumps(e.get("sources") or [e.get("source_route", "")], ensure_ascii=False)
            e["family_id"] = ""
            e["variant_count"] = 1
            enriched.append(e)
        conn = sqlite3.connect(DB_PATH)
        conn.executemany(
            """
            INSERT OR REPLACE INTO offers (
                id, shop_slug, shop_name, product_name, normalized_key, brand_canonical,
                category_group, category_detail, promo_price_eur, regular_price_eur,
                market_baseline_eur, discount_pct, savings_eur, pack_qty, pack_unit,
                unit_price_eur, unit_price_label, family_id, variant_count, unit_hint,
                valid_from, valid_until, brochure_title, source_route, sources_json, product_url,
                city, varna_store_count, loyalty_required
            ) VALUES (
                :id, :shop_slug, :shop_name, :product_name, :normalized_key, :brand_canonical,
                :category_group, :category_detail, :promo_price_eur, :regular_price_eur,
                :market_baseline_eur, :discount_pct, :savings_eur, :pack_qty, :pack_unit,
                :unit_price_eur, :unit_price_label, :family_id, :variant_count, :unit_hint,
                :valid_from, :valid_until, :brochure_title, :source_route, :sources_json, :product_url,
                :city, :varna_store_count, :loyalty_required
            )
            """,
            enriched,
        )
        conn.commit()
        conn.close()
        export_mobile_bundle(DB_PATH)
        build_site(DB_PATH)
    return {"filename": file.filename, "shop_name": shop_name, "extracted_offers": len(extracted)}
