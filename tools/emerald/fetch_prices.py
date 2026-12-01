#!/usr/bin/env python3
"""Emerald's Forge: real TCGplayer prices for the Adventure economy.

Writes two small tab-separated files the game ships in res/emerald/:

  prices_cards.tsv.gz   SET  COLLECTOR_NUMBER  NAME  USD_CENTS  FOIL_CENTS  ETCHED_CENTS
      Single cards, every printing. Source: Scryfall's daily "default cards" bulk file, whose
      prices.usd / usd_foil / usd_etched are TCGplayer market prices.

  prices_sealed.tsv     SET_ABBR  GROUP_NAME  PRODUCT_ID  PRODUCT_NAME  MARKET_CENTS  IMAGE_URL
      Sealed product (packs, boxes, bundles, collector displays, decks). Source: tcgcsv.com, a
      daily public copy of TCGplayer's API data. Rules followed: custom User-Agent, 100 ms between
      requests, about one pull a day (the workflow caches the result by tcgcsv's last-updated stamp).

Usage: fetch_prices.py OUT_DIR [--cards] [--sealed]   (both when neither flag is given)
"""
import gzip
import json
import os
import sys
import time
import urllib.request

UA = "EmeraldsForge/1.0 (+https://github.com/Emeraldarchive-ai/forge; daily price snapshot)"


def get(url, timeout=120):
    req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept": "application/json"})
    for attempt in range(4):
        try:
            with urllib.request.urlopen(req, timeout=timeout) as r:
                return r.read()
        except Exception as e:  # network hiccup: back off and retry
            if attempt == 3:
                raise
            print(f"  retry {url}: {e}", file=sys.stderr)
            time.sleep(5 * (attempt + 1))


def cents(v):
    try:
        return str(int(round(float(v) * 100))) if v not in (None, "") else ""
    except (TypeError, ValueError):
        return ""


def fetch_cards(out_dir):
    meta = json.loads(get("https://api.scryfall.com/bulk-data/default_cards"))
    url = meta.get("download_uri") or meta.get("download_url")
    if not url:  # the field was renamed: take whatever link points at the data file
        url = next((v for v in meta.values() if isinstance(v, str) and v.startswith("http")
                    and (".json" in v or "data.scryfall" in v)), None)
    if not url:
        raise RuntimeError(f"no download link in Scryfall's answer; keys: {sorted(meta.keys())}")
    print(f"Scryfall bulk: {url} ({meta.get('size', 0) // 1_000_000} MB, updated {meta.get('updated_at')})")
    raw = get(url, timeout=900)
    if raw[:2] == b"\x1f\x8b":  # served gzipped
        raw = gzip.decompress(raw)
    text = raw.decode("utf-8")
    del raw
    stripped = text.lstrip()
    if stripped.startswith("["):  # one big JSON list
        cards = json.loads(text)
    else:  # JSON lines: one card per line
        cards = (json.loads(line.strip().rstrip(",")) for line in text.splitlines() if line.strip().startswith("{"))
    rows = 0
    path = os.path.join(out_dir, "prices_cards.tsv.gz")
    with gzip.open(path, "wt", encoding="utf-8", compresslevel=9) as f:
        f.write(f"#scryfall {meta.get('updated_at', '')}\n")
        for c in cards:
            if c.get("lang", "en") != "en" or c.get("digital"):
                continue
            p = c.get("prices") or {}
            usd, foil, etched = cents(p.get("usd")), cents(p.get("usd_foil")), cents(p.get("usd_etched"))
            if not (usd or foil or etched):
                continue
            name = c.get("name", "").replace("\t", " ")
            f.write(f"{c.get('set', '').upper()}\t{c.get('collector_number', '')}\t{name}\t{usd}\t{foil}\t{etched}\n")
            rows += 1
    print(f"Wrote {rows} card prices to {path} ({os.path.getsize(path) // 1024} KB)")


def is_single(product):
    for e in product.get("extendedData") or []:
        if e.get("name") in ("Number", "Rarity"):
            return True
    return False


# Groups that never hold sealed product worth selling in the store
SKIP_GROUP_WORDS = ("Promo", "Art Series", "Tokens", "Oversized", "Prerelease Cards", "Substitute",
                    "Celebration Cards", "Gift Pack Cards", "Judge Gift", "Archenemy Schemes")


def fetch_sealed(out_dir):
    stamp = get("https://tcgcsv.com/last-updated.txt").decode().strip()
    cats = json.loads(get("https://tcgcsv.com/tcgplayer/categories"))
    magic = next(c["categoryId"] for c in cats["results"] if c.get("name") == "Magic")
    groups = json.loads(get(f"https://tcgcsv.com/tcgplayer/{magic}/groups"))["results"]
    print(f"tcgcsv {stamp}: {len(groups)} Magic groups")
    rows = []
    requests = 2
    for g in groups:
        name = g.get("name", "")
        if any(w in name for w in SKIP_GROUP_WORDS):
            continue
        gid = g["groupId"]
        time.sleep(0.1)
        products = json.loads(get(f"https://tcgcsv.com/tcgplayer/{magic}/{gid}/products"))["results"]
        requests += 1
        sealed = {p["productId"]: p for p in products if not is_single(p)}
        if not sealed:
            continue
        time.sleep(0.1)
        prices = json.loads(get(f"https://tcgcsv.com/tcgplayer/{magic}/{gid}/prices"))["results"]
        requests += 1
        for pr in prices:
            p = sealed.get(pr.get("productId"))
            if p is None:
                continue
            market = pr.get("marketPrice") or pr.get("midPrice") or pr.get("lowPrice")
            c = cents(market)
            if not c:
                continue
            pname = (p.get("cleanName") or p.get("name") or "").replace("\t", " ")
            rows.append(f"{g.get('abbreviation') or ''}\t{name}\t{p['productId']}\t{pname}\t{c}\t{p.get('imageUrl') or ''}")
    path = os.path.join(out_dir, "prices_sealed.tsv")
    with open(path, "w", encoding="utf-8") as f:
        f.write(f"#tcgcsv {stamp}\n")
        f.write("\n".join(rows) + "\n")
    print(f"Wrote {len(rows)} sealed prices to {path} with {requests} requests")


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else "."
    flags = set(sys.argv[2:])
    # work in a side folder; the output folder only appears once there is data in it (so a failed
    # run is never cached as today's prices)
    work = out.rstrip("/") + ".partial"
    os.makedirs(work, exist_ok=True)
    failed = False
    for want, fn in (("--cards", fetch_cards), ("--sealed", fetch_sealed)):
        if flags and want not in flags:
            continue
        try:
            fn(work)
        except Exception as e:
            failed = True
            print(f"::warning::{fn.__name__} failed: {e}")
    files = os.listdir(work)
    if files:
        os.makedirs(out, exist_ok=True)
        for f in files:
            os.replace(os.path.join(work, f), os.path.join(out, f))
    os.rmdir(work)
    if failed and not files:
        sys.exit(1)


if __name__ == "__main__":
    main()
