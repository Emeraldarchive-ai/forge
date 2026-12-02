package forge.adventure.util;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.zip.GZIPInputStream;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;

import forge.StaticData;
import forge.card.CardDb;
import forge.card.CardEdition;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgeConstants;

/**
 * Emerald's Forge: what is really inside every sealed product (MTGJSON's product contents and decklists, shipped
 * with each update in res/emerald/products.tsv.gz and matched to TCGplayer by product id).
 * <p>
 * Buying a product turns it into the things you open on the Packs screen: each booster inside it (a box's 36 play
 * boosters, a bundle's 9, a Commander deck's sample pack), each deck (a Commander deck, a bundle's land pack, a
 * Deck Builder's Toolkit's lands, a Secret Lair drop), and the loose cards (promos, gift pack foils) together.
 */
public final class EmeraldProducts {
    private EmeraldProducts() { }

    /** Tag on an item from a product that is a playable deck: opening it also saves it in a free deck slot. */
    public static final String TAG_DECK = "emerald-deck";
    /** Tag prefix: the store picture of the product an item came from. */
    public static final String TAG_IMAGE = "emerald-img:";

    /** One sealed product. */
    public static final class Prod {
        public final String uuid, set, category, subtype, name;
        public final int tcg;
        private final String json;
        private JsonValue contents;

        Prod(final String[] f) {
            uuid = f[1];
            set = f[2];
            category = f[3];
            subtype = f[4];
            tcg = parse(f[5]);
            name = f[6];
            json = f[7];
        }

        JsonValue contents() {
            if (contents == null) {
                try {
                    contents = new JsonReader().parse(json);
                } catch (final Exception e) {
                    contents = new JsonValue(JsonValue.ValueType.object);
                }
            }
            return contents;
        }
    }

    /** One decklist: its cards as {section C/M/S, count, set, number, foil 0/1, name}. */
    public static final class DeckList {
        public final String set, name, type;
        final List<String[]> cards = new ArrayList<>();

        DeckList(final String set, final String name, final String type) {
            this.set = set;
            this.name = name;
            this.type = type;
        }

        int size() {
            int n = 0;
            for (final String[] c : cards) {
                n += parse(c[1]);
            }
            return n;
        }

        /** A deck people play (Commander, theme, intro, planeswalker, challenger...), not lands or a drop of cards. */
        boolean playable() {
            final String t = type.toLowerCase(Locale.ROOT);
            for (final String w : new String[] {"land pack", "toolkit", "secret lair", "box set", "promo", "packet", "planechase", "archenemy", "welcome booster", "addon"}) {
                if (t.contains(w)) {
                    return false;
                }
            }
            return size() >= 40;
        }
    }

    private static volatile boolean loaded;
    private static Map<String, Prod> byUuid = Collections.emptyMap();
    private static Map<Integer, Prod> byTcg = Collections.emptyMap();
    private static Map<String, DeckList> decks = Collections.emptyMap();
    private static Map<String, CardEdition> editions;
    private static final Random RNG = new Random();

    private static int parse(final String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (final RuntimeException e) {
            return 0;
        }
    }

    private static String deckKey(final String set, final String name) {
        return set.toUpperCase(Locale.ROOT) + "|" + name.toLowerCase(Locale.ROOT);
    }

    /** Reads the contents file once; safe from any thread. */
    public static void load() {
        if (loaded) {
            return;
        }
        synchronized (EmeraldProducts.class) {
            if (loaded) {
                return;
            }
            final Map<String, Prod> uuids = new HashMap<>(6000);
            final Map<Integer, Prod> tcgs = new HashMap<>(5000);
            final Map<String, DeckList> lists = new HashMap<>(3000);
            final File f = new File(new File(ForgeConstants.RES_DIR, "emerald"), "products.tsv.gz");
            if (f.isFile()) {
                try (InputStream in = new GZIPInputStream(new FileInputStream(f), 1 << 16);
                     BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16)) {
                    String line;
                    DeckList current = null;
                    while ((line = r.readLine()) != null) {
                        final String[] p = line.split("\t", -1);
                        if (p[0].equals("C") && p.length >= 7) {
                            if (current != null) {
                                current.cards.add(new String[] {p[1], p[2], p[3], p[4], p[5], p[6]});
                            }
                        } else if (p[0].equals("D") && p.length >= 4) {
                            current = new DeckList(p[1], p[2], p[3]);
                            lists.putIfAbsent(deckKey(p[1], p[2]), current);
                        } else if (p[0].equals("P") && p.length >= 8) {
                            final Prod prod = new Prod(p);
                            uuids.put(prod.uuid, prod);
                            if (prod.tcg > 0) {
                                tcgs.putIfAbsent(prod.tcg, prod);
                            }
                        }
                    }
                } catch (final Exception e) {
                    System.err.println("Emerald products: could not read " + f + ": " + e);
                }
            }
            byUuid = uuids;
            byTcg = tcgs;
            decks = lists;
            loaded = true;
        }
    }

    /** The contents of a TCGplayer product, or null when we don't know what is inside. */
    public static Prod forTcg(final int productId) {
        load();
        return productId > 0 ? byTcg.get(productId) : null;
    }

    // ---- sets and cards ----

    /** A Forge edition from an MTGJSON / Scryfall set code. */
    public static CardEdition edition(final String code) {
        if (code == null || code.isEmpty()) {
            return null;
        }
        Map<String, CardEdition> m = editions;
        if (m == null) {
            m = new HashMap<>();
            for (final CardEdition e : StaticData.instance().getEditions()) {
                if (e.getScryfallCode() != null && !e.getScryfallCode().isEmpty()) {
                    m.put(e.getScryfallCode().toUpperCase(Locale.ROOT), e);
                }
            }
            for (final CardEdition e : StaticData.instance().getEditions()) {
                m.putIfAbsent(e.getCode().toUpperCase(Locale.ROOT), e);
            }
            editions = m;
        }
        return m.get(code.toUpperCase(Locale.ROOT));
    }

    /** The Forge card for a printing: that set and number, else that set, else any printing of the card. */
    public static PaperCard card(final String set, final String number, final String name, final boolean foil) {
        final CardDb db = StaticData.instance().getCommonCards();
        final CardEdition ed = edition(set);
        PaperCard c = null;
        final List<String> names = new ArrayList<>();
        names.add(name);
        if (name.contains(" // ")) {
            names.add(name.substring(0, name.indexOf(" // ")));
        }
        for (final String n : names) {
            //each way of looking it up on its own, so one that fails doesn't skip the others
            if (ed != null) {
                c = lookup(() -> db.getCard(n, ed.getCode(), number));
                if (c == null) {
                    c = lookup(() -> db.getCard(n, ed.getCode()));
                }
            }
            if (c == null) {
                c = lookup(() -> db.getCard(n));
            }
            if (c != null) {
                break;
            }
        }
        if (c == null) {
            return null;
        }
        return foil ? c.getFoiled() : c;
    }

    private static PaperCard lookup(final java.util.function.Supplier<PaperCard> how) {
        try {
            return how.get();
        } catch (final RuntimeException e) {
            return null;
        }
    }

    // ---- what a product holds, in words ----

    private static final class Count {
        int packs, decks, deckCards, lands, cards;
        String deckType = "";
    }

    /** "36 packs", "100-card deck + 1 pack", "9 packs + 40 lands"... */
    public static String summary(final Prod p) {
        final Count n = new Count();
        count(p, n, 0, 1);
        final List<String> parts = new ArrayList<>();
        if (n.decks == 1) {
            parts.add(n.deckCards + "-card deck");
        } else if (n.decks > 1) {
            parts.add(n.decks + " decks");
        }
        if (n.packs > 0) {
            parts.add(n.packs + (n.packs == 1 ? " pack" : " packs"));
        }
        if (n.lands > 0) {
            parts.add(n.lands + " lands");
        }
        if (n.cards > 0) {
            parts.add(n.cards + (n.cards == 1 ? " card" : " cards"));
        }
        return parts.isEmpty() ? "" : String.join(" + ", parts);
    }

    /** One line on how a product was read, for the log. */
    public static String debug(final Prod p) {
        final StringBuilder b = new StringBuilder();
        b.append(p.category).append('/').append(p.subtype).append(" json=").append(p.json.length() > 120 ? p.json.substring(0, 120) : p.json);
        b.append(" decks=").append(decks.size()).append(" uuids=").append(byUuid.size());
        final JsonValue c = p.contents();
        b.append(" keys=");
        for (JsonValue k = c.child; k != null; k = k.next) {
            b.append(k.name).append(',');
        }
        final JsonValue d = child(c, "deck");
        if (d != null) {
            final DeckList dl = decks.get(deckKey(d.getString(0), d.getString(1)));
            b.append(" deck=").append(d.getString(0)).append('|').append(d.getString(1)).append(" found=").append(dl != null);
            if (dl != null) {
                b.append(" size=").append(dl.size()).append(" type=").append(dl.type).append(" playable=").append(dl.playable());
            }
        }
        b.append(" summary='").append(summary(p)).append('\'');
        return b.toString();
    }

    /** How many boosters are inside (for the tile's stack of packs). */
    public static int packCount(final Prod p) {
        final Count n = new Count();
        count(p, n, 0, 1);
        return n.packs;
    }

    private static void count(final Prod p, final Count n, final int depth, final int times) {
        if (p == null || depth > 6) {
            return;
        }
        if (p.category.equals("booster_pack") && onlyPacks(p.contents()) && child(p.contents(), "pack") == null) {
            n.packs += times;
            return;
        }
        countContents(p, p.contents(), n, depth, times);
    }

    private static void countContents(final Prod owner, final JsonValue c, final Count n, final int depth, final int times) {
        if (c == null) {
            return;
        }
        for (JsonValue s = child(c, "sealed"); s != null; s = s.next) {
            final int k = s.getInt(0) * times;
            final Prod t = byUuid.get(s.getString(1));
            if (t == null) {
                if (unknownIsPack(s)) {
                    n.packs += k;
                }
            } else {
                count(t, n, depth + 1, k);
            }
        }
        for (JsonValue d = child(c, "deck"); d != null; d = d.next) {
            final DeckList dl = decks.get(deckKey(d.getString(0), d.getString(1)));
            if (dl == null) {
                continue;
            }
            final String t = dl.type.toLowerCase(Locale.ROOT);
            if (t.contains("land pack")) {
                n.lands += dl.size() * times;
            } else if (dl.playable()) {
                n.decks += times;
                n.deckCards = dl.size();
            } else {
                n.cards += dl.size() * times;
            }
        }
        for (JsonValue x = child(c, "card"); x != null; x = x.next) {
            n.cards += times;
        }
        for (JsonValue x = child(c, "pack"); x != null; x = x.next) {
            if (packKind(x.getString(1)) == 0) {
                n.cards += times;
            } else {
                n.packs += times;
            }
        }
        final JsonValue v = child(c, "variable");
        if (v != null) {
            for (JsonValue group = v; group != null; group = group.next) {
                if (group.child != null && group.child.size >= 2) {
                    countContents(owner, group.child.get(1), n, depth, times); //the first choice, for the words
                }
            }
        }
    }

    private static JsonValue child(final JsonValue c, final String name) {
        final JsonValue v = c.get(name);
        return v == null ? null : v.child;
    }

    /** 2 = collector booster, 1 = regular booster, 0 = a promo card (prerelease promo, box topper...). */
    private static int packKind(final String code) {
        final String c = code == null ? "" : code.toLowerCase(Locale.ROOT);
        if (c.startsWith("collector")) {
            return 2;
        }
        if (c.startsWith("theme") || c.startsWith("play") || c.startsWith("draft") || c.startsWith("set") || c.equals("default")
                || c.equals("arena") || c.startsWith("jumpstart") || c.equals("beginner") || c.equals("six-card")
                || c.equals("advanced") || c.equals("welcome") || c.equals("tournament") || c.equals("starter")) {
            return 1;
        }
        return 0;
    }

    // ---- opening the box ----

    private static final class Unboxing {
        final List<Deck> items = new ArrayList<>();
        final List<PaperCard> loose = new ArrayList<>();
        String image = "";
        String productName = "";
        String productSet = "";
    }

    /**
     * Everything inside a product, as items for the Packs screen: each booster, each deck, and the loose cards
     * together. Empty when nothing inside could be made.
     */
    public static List<Deck> open(final Prod p, final String imageUrl) {
        load();
        final Unboxing u = new Unboxing();
        u.image = imageUrl == null ? "" : imageUrl;
        u.productName = p.name;
        u.productSet = p.set;
        expand(p, u, 0);
        if (!u.loose.isEmpty()) {
            final Deck d = new Deck(p.name + (p.category.equals("box_set") ? "" : " — Cards"));
            final CardEdition ed = edition(p.set);
            d.setComment(ed == null ? p.set : ed.getCode());
            d.getMain().add(u.loose);
            tagImage(d, u.image);
            u.items.add(d);
        }
        return u.items;
    }

    private static void tagImage(final Deck d, final String url) {
        if (url != null && !url.isEmpty()) {
            d.getTags().add(TAG_IMAGE + url);
        }
    }

    private static void expand(final Prod p, final Unboxing u, final int depth) {
        if (p == null || depth > 6) {
            return;
        }
        final JsonValue c = p.contents();
        if (p.category.equals("booster_pack") && onlyPacks(c)) {
            //a booster: the pack the product name says, rolled now and opened later
            boolean made = false;
            for (JsonValue x = child(c, "pack"); x != null; x = x.next) {
                final int kind = packKind(x.getString(1));
                if (kind > 0) {
                    addPack(u, p.set.isEmpty() ? x.getString(0) : p.set, packName(p.name), kind == 2 || p.subtype.contains("collector"));
                    made = true;
                } else {
                    addPromo(u, x.getString(0));
                }
            }
            if (!made && child(c, "pack") == null) {
                addPack(u, p.set, packName(p.name), p.subtype.contains("collector") || p.name.toLowerCase(Locale.ROOT).contains("collector"));
            }
            return;
        }
        expandContents(c, u, depth);
    }

    private static boolean onlyPacks(final JsonValue c) {
        for (JsonValue k = c.child; k != null; k = k.next) {
            if (!k.name.equals("pack") && !k.name.equals("other")) {
                return false;
            }
        }
        return true;
    }

    private static void expandContents(final JsonValue c, final Unboxing u, final int depth) {
        if (c == null) {
            return;
        }
        for (JsonValue s = child(c, "sealed"); s != null; s = s.next) {
            final int k = Math.min(s.getInt(0), 216);
            final Prod t = byUuid.get(s.getString(1));
            for (int i = 0; i < k; i++) {
                if (t != null) {
                    expand(t, u, depth + 1);
                } else if (unknownIsPack(s)) {
                    final String name = s.size > 2 ? s.getString(2) : "";
                    addPack(u, s.size > 3 ? s.getString(3) : u.productSet, packName(name), name.toLowerCase(Locale.ROOT).contains("collector"));
                }
            }
        }
        for (JsonValue d = child(c, "deck"); d != null; d = d.next) {
            final DeckList dl = decks.get(deckKey(d.getString(0), d.getString(1)));
            if (dl != null) {
                final Deck deck = makeDeck(dl);
                if (!deck.isEmpty()) {
                    tagImage(deck, u.image);
                    u.items.add(deck);
                }
            }
        }
        for (JsonValue x = child(c, "card"); x != null; x = x.next) {
            final PaperCard pc = card(x.getString(0), x.getString(1), x.getString(3), x.getInt(2) == 1);
            if (pc != null) {
                u.loose.add(pc);
            }
        }
        for (JsonValue x = child(c, "pack"); x != null; x = x.next) {
            final int kind = packKind(x.getString(1));
            if (kind == 0) {
                addPromo(u, x.getString(0));
            } else {
                final CardEdition ed = edition(x.getString(0));
                addPack(u, x.getString(0), (ed == null ? x.getString(0) : ed.getName()) + (kind == 2 ? " Collector Booster" : " Booster"), kind == 2);
            }
        }
        for (JsonValue group = child(c, "variable"); group != null; group = group.next) {
            //one of several possible contents, by weight (which sample deck, which bonus card...)
            double total = 0;
            for (JsonValue o = group.child; o != null; o = o.next) {
                total += Math.max(0.0, o.getDouble(0));
            }
            double roll = RNG.nextDouble() * total;
            for (JsonValue o = group.child; o != null; o = o.next) {
                roll -= Math.max(0.0, o.getDouble(0));
                if (roll <= 0 || o.next == null) {
                    expandContents(o.get(1), u, depth + 1);
                    break;
                }
            }
        }
    }

    /** A product inside another that we have no entry for: a booster we can make, or something to leave out (a deck we have no list for). */
    private static boolean unknownIsPack(final JsonValue ref) {
        final String name = ref.size > 2 ? ref.getString(2).toLowerCase(Locale.ROOT) : "";
        if (!name.contains("booster") || name.contains("box") || name.contains("case") || name.contains("display")) {
            return false;
        }
        final CardEdition ed = ref.size > 3 ? edition(ref.getString(3)) : null;
        return ed != null && ed.getCards() != null && !ed.getCards().isEmpty();
    }

    /** "Duskmourn: House of Horror Play Booster Pack" → "Duskmourn: House of Horror Play Booster". */
    private static String packName(final String productName) {
        String n = productName == null ? "Booster" : productName.trim();
        if (n.endsWith(" Pack") && n.toLowerCase(Locale.ROOT).contains("booster")) {
            n = n.substring(0, n.length() - 5);
        }
        return n;
    }

    private static void addPack(final Unboxing u, final String set, final String name, final boolean collector) {
        final CardEdition ed = edition(set);
        if (ed == null) {
            return;
        }
        Deck d;
        if (collector) {
            d = EmeraldStoreCatalog.collectorBooster(ed);
        } else {
            d = ed.hasBoosterTemplate() ? CardUtil.generateBoosterPackAsDeck(ed) : null;
            if (d == null || d.isEmpty()) {
                d = EmeraldStoreCatalog.simplePack(ed);
            }
        }
        if (d == null || d.isEmpty()) {
            return;
        }
        d.setName(name);
        d.setComment(ed.getCode());
        u.items.add(d);
    }

    private static void addPromo(final Unboxing u, final String set) {
        final CardEdition ed = edition(set);
        final PaperCard c = ed == null ? null : EmeraldStoreCatalog.promo(ed);
        if (c != null) {
            u.loose.add(c);
        }
    }

    /** A decklist as a deck: commander, main and sideboard, each card the printing the product holds. */
    private static Deck makeDeck(final DeckList dl) {
        final Deck d = new Deck(dl.name);
        final CardEdition ed = edition(dl.set);
        d.setComment(ed == null ? dl.set : ed.getCode());
        for (final String[] c : dl.cards) {
            final PaperCard pc = card(c[2], c[3], c[5], c[4].equals("1"));
            if (pc == null) {
                continue;
            }
            final int n = Math.max(1, parse(c[1]));
            switch (c[0]) {
                case "C":
                    d.getOrCreate(DeckSection.Commander).add(pc, n);
                    break;
                case "S":
                    d.getOrCreate(DeckSection.Sideboard).add(pc, n);
                    break;
                default:
                    d.getMain().add(pc, n);
            }
        }
        if (dl.playable()) {
            d.getTags().add(TAG_DECK);
        }
        return d;
    }

    /**
     * After an item from the Packs screen or the inventory is opened: a playable deck also goes into the first
     * free deck slot, ready to play. Returns the slot used, or -1.
     */
    public static int onOpened(final Deck item) {
        if (item == null || !item.getTags().contains(TAG_DECK) || forge.adventure.player.AdventurePlayer.current() == null) {
            return -1;
        }
        //Adventure decks are a main deck and a sideboard: the commander goes in with the other 99
        final Deck copy = new Deck(item.getName());
        for (final java.util.Map.Entry<DeckSection, forge.deck.CardPool> e : item) {
            final DeckSection sec = e.getKey() == DeckSection.Sideboard ? DeckSection.Sideboard : DeckSection.Main;
            copy.getOrCreate(sec).addAll(e.getValue());
        }
        return forge.adventure.player.AdventurePlayer.current().addDeckToEmptySlot(copy);
    }

    /** The store picture an item came from, or "". */
    public static String imageOf(final Deck item) {
        if (item != null) {
            for (final String t : item.getTags()) {
                if (t.startsWith(TAG_IMAGE)) {
                    return t.substring(TAG_IMAGE.length());
                }
            }
        }
        return "";
    }
}
