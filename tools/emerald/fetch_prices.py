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

  products.tsv.gz       What is inside every sealed product, and the decklists they contain.
      Source: MTGJSON's AllPrintings (sealedProduct + decks), matched to TCGplayer by product id.
        P  UUID  SET  CATEGORY  SUBTYPE  TCG_ID  NAME  CONTENTS_JSON
        D  SET  DECK_NAME  DECK_TYPE        (a decklist; its cards follow)
        C  SECTION(C/M/S)  COUNT  SET  NUMBER  FOIL(0/1)  NAME
      CONTENTS_JSON: {"sealed":[[count,uuid,name,set]], "deck":[[set,name]], "card":[[set,number,foil,name]],
                      "pack":[[set,code]], "variable":[[[weight,{...same keys...}], ...]], "other":[name]}

Usage: fetch_prices.py OUT_DIR [--cards] [--sealed] [--products]   (all when no flag is given)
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


def _contents(c):
    """MTGJSON sealed-product contents, made compact (see the header)."""
    out = {}
    for x in c.get("sealed") or []:
        out.setdefault("sealed", []).append([int(x.get("count") or 1), x.get("uuid", ""), x.get("name", ""), (x.get("set") or "").upper()])
    for x in c.get("deck") or []:
        out.setdefault("deck", []).append([(x.get("set") or "").upper(), x.get("name", "")])
    for x in c.get("card") or []:
        out.setdefault("card", []).append([(x.get("set") or "").upper(), x.get("number", ""), 1 if x.get("foil") else 0, x.get("name", "")])
    for x in c.get("pack") or []:
        out.setdefault("pack", []).append([(x.get("set") or "").upper(), x.get("code", "")])
    for x in c.get("other") or []:
        out.setdefault("other", []).append(x.get("name", ""))
    for v in c.get("variable") or []:
        group = []
        for cfg in v.get("configs") or []:
            vc = (cfg.get("variable_config") or [{}])[0]
            group.append([float(vc.get("weight") or vc.get("chance") or 1), _contents(cfg)])
        if group:
            out.setdefault("variable", []).append(group)
    return out


def _deck_refs(c, acc):
    for x in c.get("deck") or []:
        acc.add(((x.get("set") or "").upper(), x.get("name", "")))
    for v in c.get("variable") or []:
        for cfg in v.get("configs") or []:
            _deck_refs(cfg, acc)


def fetch_products(out_dir):
    import lzma
    meta = json.loads(get("https://mtgjson.com/api/v5/Meta.json"))
    stamp = (meta.get("meta") or meta.get("data") or {}).get("date", "")
    raw = get("https://mtgjson.com/api/v5/AllPrintings.json.xz", timeout=900)
    data = json.loads(lzma.decompress(raw))["data"]
    del raw
    cards = {}
    for code, s in data.items():
        for c in s.get("cards") or []:
            cards[c["uuid"]] = (code.upper(), c.get("number", ""), c.get("name", "").replace("\t", " "))
    rows, decks_wanted = [], set()
    for code, s in data.items():
        for p in s.get("sealedProduct") or []:
            if p.get("subtype") == "mtgo_redemption" or not p.get("contents"):
                continue
            tcg = (p.get("identifiers") or {}).get("tcgplayerProductId") or ""
            _deck_refs(p["contents"], decks_wanted)
            name = (p.get("name") or "").replace("\t", " ")
            rows.append("\t".join(["P", p["uuid"], (p.get("setCode") or code).upper(), p.get("category") or "", p.get("subtype") or "",
                                   str(tcg), name, json.dumps(_contents(p["contents"]), separators=(",", ":"))]))
    ndecks = 0
    for code, s in data.items():
        for d in s.get("decks") or []:
            key = (code.upper(), d.get("name", ""))
            if key not in decks_wanted:
                continue
            ndecks += 1
            rows.append("\t".join(["D", code.upper(), d.get("name", "").replace("\t", " "), d.get("type") or ""]))
            for sec, board in (("C", "commander"), ("M", "mainBoard"), ("S", "sideBoard")):
                for e in d.get(board) or []:
                    c = cards.get(e.get("uuid"))
                    if c:
                        rows.append("\t".join(["C", sec, str(int(e.get("count") or 1)), c[0], c[1], "1" if e.get("isFoil") else "0", c[2]]))
    path = os.path.join(out_dir, "products.tsv.gz")
    with gzip.open(path, "wt", encoding="utf-8", compresslevel=9) as f:
        f.write(f"#mtgjson {stamp}\n")
        f.write("\n".join(rows) + "\n")
    nprod = sum(1 for r in rows if r.startswith("P\t"))
    print(f"Wrote {nprod} products and {ndecks} decklists to {path} ({os.path.getsize(path) // 1024} KB)")


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else "."
    flags = set(sys.argv[2:])
    # work in a side folder; the output folder only appears once there is data in it (so a failed
    # run is never cached as today's prices)
    work = out.rstrip("/") + ".partial"
    os.makedirs(work, exist_ok=True)
    failed = False
    for want, fn in (("--cards", fetch_cards), ("--sealed", fetch_sealed), ("--products", fetch_products)):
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
