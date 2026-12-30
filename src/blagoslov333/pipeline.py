"""Unified single-command Path A pipeline (ingest -> 3-layer clean -> mobile bundle -> web prototype)."""

from __future__ import annotations

import argparse
import json
from typing import Any

from blagoslov333.build_site import build_site
from blagoslov333.ingest import DB_PATH, run_full_ingest
from blagoslov333.mobile_bundle import export_mobile_bundle


def run_pipeline(*, fresh: bool = False) -> dict[str, Any]:
    ingest_res = run_full_ingest(fresh=fresh)
    mobile_res = export_mobile_bundle(DB_PATH)
    site_res = build_site(DB_PATH)
    return {
        "ingest": ingest_res,
        "mobile_bundle": {
            "bundle_version": mobile_res["bundle_version"],
            "counts": mobile_res["counts"],
            "sqlite_gz_bytes": mobile_res["files"]["sqlite_gz"]["gzip_bytes"],
            "json_gz_bytes": mobile_res["files"]["json_gz"]["gzip_bytes"],
        },
        "site": site_res,
    }


def main() -> None:
    parser = argparse.ArgumentParser(description="Run Blagoslov333 Path A unified data pipeline ($0).")
    parser.add_argument("--fresh", action="store_true", help="Re-download all live sources instead of using local cache.")
    args = parser.parse_args()
    summary = run_pipeline(fresh=args.fresh)
    print(json.dumps(summary, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
