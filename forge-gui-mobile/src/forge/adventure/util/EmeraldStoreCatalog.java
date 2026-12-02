package forge.adventure.util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

import forge.StaticData;
import forge.card.CardEdition;
import forge.card.CardRarity;
import forge.deck.Deck;
import forge.item.PaperCard;

/**
 * Emerald's Forge store: every set's real sealed products (packs, boxes, collector boosters, bundles) at their
 * TCGplayer market prices, and what is inside each when it is bought.
 * <p>
 * Packs bought are rolled at purchase and kept in the save's booster list (a Deck per pack, named for the
 * product, comment = set code), so the Packs screen and the inventory both open them.
 */
public final class EmeraldStoreCatalog {
    private EmeraldStoreCatalog() { }

    public enum Kind {
        PACK("Packs"), BOX("Boxes"), COLLECTOR("Collector"), BUNDLE("Bundles"), DECK("Decks"), KIT("Kits"), SECRET_LAIR("Secret Lair");
        public final String tab;
        Kind(final String tab) {
            this.tab = tab;
        }
    }

    /** One thing on the store's shelf. */
    public static final class Product {
        public final CardEdition edition;
        public final Kind kind;
        /** TCGplayer's product name, e.g. "Bloomburrow Play Booster Box". */
        public final String name;
        /** The name on the tile: the product name without the set's name. */
        public final String shortName;
        /** What each pack inside is called, e.g. "Bloomburrow Play Booster". */
        public final String packName;
        public final int packs;
        public final boolean collector;
        public final int cents;
        public final boolean realPrice;
        public final String imageUrl;
        public final int productId;
        /** What is really inside (MTGJSON), or null for a plain pack/box/bundle of the set's boosters. */
        public EmeraldProducts.Prod contents;
        /** The tile's line on what is inside: "36 packs", "100-card deck + 1 pack"... */
        public String summary;

        Product(final CardEdition edition, final Kind kind, final String name, final String packName, final int packs,
                final boolean collector, final int cents, final boolean realPrice, final String imageUrl, final int productId) {
            this.edition = edition;
            this.kind = kind;
            this.name = name;
            this.packName = packName;
            this.packs = packs;
            this.collector = collector;
            this.cents = cents;
            this.realPrice = realPrice;
            this.imageUrl = imageUrl;
            this.productId = productId;
            String s = name;
            final int prefix = setPrefix(name, edition.getName());
            if (prefix > 0) {
                s = s.substring(prefix).trim();
                if (s.startsWith("-") || s.startsWith(":")) {
                    s = s.substring(1).trim();
                }
            }
            if (s.startsWith("Deck ") && s.length() > 5) {
                s = s.substring(5); //"Star Trek Commander Deck Klingon Fury" → "Klingon Fury"
            }
            this.shortName = s.isEmpty() ? name : s;
        }
    }

    private static List<CardEdition> sets;
    private static final Map<String, List<Product>> productsBySet = new HashMap<>();

    /** How much of a product name is the set's name, punctuation aside ("Nauctis The Sunken Realm ..." for
     *  "Nauctis: The Sunken Realm"), or 0. */
    static int setPrefix(final String name, final String set) {
        int i = 0, j = 0;
        while (j < set.length()) {
            final char cs = Character.toLowerCase(set.charAt(j));
            if (!Character.isLetterOrDigit(cs)) {
                j++;
                continue;
            }
            while (i < name.length() && !Character.isLetterOrDigit(name.charAt(i))) {
                i++;
            }
            if (i >= name.length() || Character.toLowerCase(name.charAt(i)) != cs) {
                return 0;
            }
            i++;
            j++;
        }
        return i < name.length() && Character.isLetterOrDigit(name.charAt(i)) ? 0 : i; //whole words only
    }

    /** Sets the store sells, newest first: every set Forge can make boosters for. */
    public static synchronized List<CardEdition> sets() {
        if (sets == null) {
            final List<CardEdition> list = new ArrayList<>();
            for (final CardEdition e : StaticData.instance().getEditions()) {
                //real products only: no digital-only sets (Alchemy, Arena, MTGO)
                if (e != null && e.getDate() != null && e.getType() != CardEdition.Type.ONLINE && !e.getName().startsWith("Alchemy")
                        && (e.hasBoosterTemplate() || hasRealProducts(e))) {
                    list.add(e);
                }
            }
            list.sort(Comparator.comparing(CardEdition::getDate).reversed());
            sets = Collections.unmodifiableList(list);
        }
        return sets;
    }

    /** True when TCGplayer sells something for this set whose contents we know (Commander decks, Secret Lairs...). */
    private static boolean hasRealProducts(final CardEdition e) {
        for (final EmeraldPrices.Sealed s : EmeraldPrices.sealedFor(e)) {
            final EmeraldProducts.Prod real = EmeraldProducts.forTcg(s.productId);
            if (real != null && !foreign(s.name.toLowerCase(Locale.ROOT))) {
                final boolean any = !products(e).isEmpty(); //only if something in it can really be made
                if (!any) {
                    System.err.println("EmeraldStore: no products for " + e.getCode() + ": first " + s.name + " -> " + EmeraldProducts.debug(real));
                }
                return any;
            }
        }
        return false;
    }

    /** The products of one set, cheapest first within each kind. */
    public static synchronized List<Product> products(final CardEdition ed) {
        List<Product> list = productsBySet.get(ed.getCode());
        if (list != null) {
            return list;
        }
        list = new ArrayList<>();
        final Map<String, Product> seen = new LinkedHashMap<>();
        for (final EmeraldPrices.Sealed s : EmeraldPrices.sealedFor(ed)) {
            final Product p = classify(ed, s);
            if (p == null) {
                continue;
            }
            final String key = p.kind + "|" + p.shortName.toLowerCase(Locale.ROOT);
            final Product old = seen.get(key);
            if (old == null || p.cents < old.cents) {
                seen.put(key, p);
            }
        }
        list.addAll(seen.values());
        if (list.isEmpty() && ed.hasBoosterTemplate()) {
            list.addAll(estimated(ed)); //no TCGplayer data for this set: Forge's own products at typical prices
        }
        list.sort(Comparator.comparing((Product p) -> p.kind.ordinal()).thenComparingInt(p -> p.cents));
        list = Collections.unmodifiableList(list);
        productsBySet.put(ed.getCode(), list);
        return list;
    }

    private static final String[] LANGUAGES = {"japanese", "chinese", "korean", "german", "french", "italian", "spanish",
            "portuguese", "russian", "phyrexian"};

    private static boolean foreign(final String lowerName) {
        for (final String w : LANGUAGES) {
            if (lowerName.contains(w)) {
                return true;
            }
        }
        return false;
    }

    private static final String[] FOREIGN = {"japanese", "chinese", "korean", "german", "french", "italian", "spanish",
            "portuguese", "russian", "case", "sleeved", "blister", "gift", "starter kit", "commander", "secret lair",
            "prerelease", "theme booster", "jumpstart", "deck", "omega", "mini", "draft night", "beginner", "arena", "sample",
            " tin", "tins ", "pinfinity", " pin ", "playmat", "sleeves", "dice", "token", "topper", "life counter", "display case", "bundle case", "art card", "scene box", "gift box", "build-a-box", "box set", "anthology", "play pack", "2-pack", "3-pack", "blister"};

    /** What a TCGplayer product is, or null for things the store doesn't open (decks, cases, foreign...). */
    private static Product classify(final CardEdition ed, final EmeraldPrices.Sealed s) {
        final String n = s.name.toLowerCase(Locale.ROOT);
        final EmeraldProducts.Prod real = EmeraldProducts.forTcg(s.productId);
        if (real != null && !foreign(n)) {
            return fromContents(ed, s, real);
        }
        for (final String w : FOREIGN) {
            if (n.contains(w)) {
                return null;
            }
        }
        final boolean collector = n.contains("collector");
        final String type = collector ? "Collector Booster" : n.contains("play booster") ? "Play Booster"
                : n.contains("set booster") ? "Set Booster" : n.contains("draft booster") ? "Draft Booster" : "Booster";
        final String packName = ed.getName() + " " + type;
        if (n.contains("bundle") || n.contains("fat pack")) {
            final int packs = ed.getFatPackCount() > 0 ? ed.getFatPackCount() : n.contains("play") || ed.getDate().getYear() + 1900 >= 2024 ? 9 : 10;
            return new Product(ed, Kind.BUNDLE, s.name, ed.getName() + " " + (n.contains("set booster") ? "Set Booster" : ed.getDate().getYear() + 1900 >= 2024 ? "Play Booster" : "Draft Booster"),
                    packs, false, s.cents, true, s.imageUrl, s.productId);
        }
        final boolean box = n.contains("box") || n.contains("display");
        if (!box && !n.contains("pack") && !n.endsWith("booster")) {
            return null;
        }
        if (collector) {
            return new Product(ed, Kind.COLLECTOR, s.name, packName, box ? 12 : 1, true, s.cents, true, s.imageUrl, s.productId);
        }
        final int boxPacks = type.equals("Set Booster") ? 30 : ed.getBoosterBoxCount() > 0 ? ed.getBoosterBoxCount() : 36;
        return new Product(ed, box ? Kind.BOX : Kind.PACK, s.name, packName, box ? boxPacks : 1, false, s.cents, true, s.imageUrl, s.productId);
    }

    /** A product whose real contents we know: its shelf (tab) from what MTGJSON calls it. */
    private static Product fromContents(final CardEdition ed, final EmeraldPrices.Sealed s, final EmeraldProducts.Prod real) {
        final String cat = real.category, sub = real.subtype, n = s.name.toLowerCase(Locale.ROOT);
        final boolean collector = sub.contains("collector") || n.contains("collector booster");
        final Kind kind;
        if (sub.startsWith("secret_lair") || n.contains("secret lair")) {
            kind = Kind.SECRET_LAIR;
        } else if (cat.equals("booster_pack")) {
            kind = collector ? Kind.COLLECTOR : Kind.PACK;
        } else if (cat.equals("booster_box") || cat.endsWith("_case")) {
            kind = collector ? Kind.COLLECTOR : Kind.BOX;
        } else if (cat.equals("bundle")) {
            kind = Kind.BUNDLE;
        } else if (cat.equals("deck") || cat.equals("deck_box") || cat.equals("multiple_decks")
                || (cat.equals("subset") && real.contents().get("deck") != null)
                || (cat.equals("subset") && sub.equals("commander"))) {
            kind = Kind.DECK;
        } else {
            kind = Kind.KIT; //prerelease kits, Deck Builder's Toolkits, gift boxes, starter and beginner boxes, box sets
        }
        final String summary = EmeraldProducts.summary(real);
        if (summary.isEmpty()) {
            return null; //nothing inside we can make yet (decks whose lists or cards aren't out)
        }
        final int packs = EmeraldProducts.packCount(real);
        final Product p = new Product(ed, kind, s.name, s.name, Math.max(packs, 1), collector, s.cents, true, s.imageUrl, s.productId);
        p.contents = real;
        p.summary = summary;
        return p;
    }

    /** Products for a set with no TCGplayer prices: a pack and a box of Forge's booster at typical prices. */
    private static List<Product> estimated(final CardEdition ed) {
        final List<Product> list = new ArrayList<>();
        final int pack = 499;
        final int boxPacks = ed.getBoosterBoxCount() > 0 ? ed.getBoosterBoxCount() : 36;
        final String packName = ed.getName() + " Booster";
        list.add(new Product(ed, Kind.PACK, ed.getName() + " Booster Pack", packName, 1, false, pack, false, "", 0));
        list.add(new Product(ed, Kind.BOX, ed.getName() + " Booster Box", packName, boxPacks, false, pack * boxPacks * 8 / 10, false, "", 0));
        if (ed.getFatPackCount() > 0) {
            list.add(new Product(ed, Kind.BUNDLE, ed.getName() + " Bundle", packName, ed.getFatPackCount(), false, pack * ed.getFatPackCount() + 1000, false, "", 0));
        }
        return list;
    }

    // ---- what's inside ----

    /** Rolls the packs inside a product, ready for the save's booster list. */
    public static List<Deck> open(final Product p) {
        if (p.contents != null) {
            return EmeraldProducts.open(p.contents, p.imageUrl);
        }
        final List<Deck> packs = new ArrayList<>();
        for (int i = 0; i < p.packs; i++) {
            final Deck d = p.collector ? collectorBooster(p.edition) : CardUtil.generateBoosterPackAsDeck(p.edition);
            if (d == null || d.isEmpty()) {
                continue;
            }
            d.setName(p.packName);
            d.setComment(p.edition.getCode());
            packs.add(d);
        }
        return packs;
    }

    private static final Random RNG = new Random();

    /**
     * A collector booster, built like the real ones from the set's own lists: foil commons and uncommons,
     * a foil rare or mythic, cards with special treatments (showcase, borderless, extended art), treatment
     * rares and mythics, a foil treatment rare or mythic, and a foil land. Sets without those lists get the
     * foil slots only, from the main set.
     */
    public static Deck collectorBooster(final CardEdition ed) {
        final Deck d = new Deck(ed.getName() + " Collector Booster");
        d.setComment(ed.getCode());
        final List<PaperCard> cards = new ArrayList<>();
        final List<CardEdition.EditionEntry> main = ed.getCards() == null ? new ArrayList<>() : ed.getCards();
        final List<CardEdition.EditionEntry> treated = new ArrayList<>();
        for (final String sec : new String[] {"showcase", "borderless", "extended art", "full art", "alternate art", "retro frame", "etched"}) {
            final List<CardEdition.EditionEntry> l = ed.getCardsInSection(sec);
            if (l != null) {
                treated.addAll(l);
            }
        }
        add(cards, ed, pick(main, CardRarity.Common), 5, true);
        add(cards, ed, pick(main, CardRarity.Uncommon), 3, true);
        add(cards, ed, rareOrMythic(main), 1, true);
        if (!treated.isEmpty()) {
            final List<CardEdition.EditionEntry> treatedLow = new ArrayList<>(pick(treated, CardRarity.Common));
            treatedLow.addAll(pick(treated, CardRarity.Uncommon));
            add(cards, ed, treatedLow.isEmpty() ? treated : treatedLow, 2, false);
            final List<CardEdition.EditionEntry> treatedHigh = rareOrMythic(treated);
            add(cards, ed, treatedHigh.isEmpty() ? treated : treatedHigh, 2, false);
            add(cards, ed, treatedHigh.isEmpty() ? treated : treatedHigh, 1, true);
        } else {
            add(cards, ed, rareOrMythic(main), 2, false);
            add(cards, ed, pick(main, CardRarity.Uncommon), 2, true);
        }
        final List<CardEdition.EditionEntry> lands = pick(main, CardRarity.BasicLand);
        add(cards, ed, lands.isEmpty() ? pick(main, CardRarity.Common) : lands, 1, true);
        d.getMain().add(cards);
        return d;
    }

    /** A plain booster for a set Forge has no booster recipe for: ten commons, three uncommons, a rare or mythic, a land. */
    public static Deck simplePack(final CardEdition ed) {
        final Deck d = new Deck(ed.getName() + " Booster");
        d.setComment(ed.getCode());
        final List<PaperCard> cards = new ArrayList<>();
        final List<CardEdition.EditionEntry> main = ed.getCards() == null ? new ArrayList<>() : ed.getCards();
        if (main.isEmpty()) {
            return d;
        }
        final List<CardEdition.EditionEntry> commons = pick(main, CardRarity.Common);
        final List<CardEdition.EditionEntry> uncommons = pick(main, CardRarity.Uncommon);
        final List<CardEdition.EditionEntry> high = rareOrMythic(main);
        add(cards, ed, commons.isEmpty() ? main : commons, 10, false);
        add(cards, ed, uncommons.isEmpty() ? main : uncommons, 3, false);
        add(cards, ed, high.isEmpty() ? main : high, 1, false);
        final List<CardEdition.EditionEntry> lands = pick(main, CardRarity.BasicLand);
        add(cards, ed, lands, 1, false);
        d.getMain().add(cards);
        return d;
    }

    /** One foil rare or mythic from a set: a prerelease promo, a box topper's card. */
    public static PaperCard promo(final CardEdition ed) {
        final List<CardEdition.EditionEntry> main = ed.getCards() == null ? new ArrayList<>() : ed.getCards();
        final List<CardEdition.EditionEntry> high = rareOrMythic(main);
        final List<PaperCard> out = new ArrayList<>();
        add(out, ed, high.isEmpty() ? main : high, 1, true);
        return out.isEmpty() ? null : out.get(0);
    }

    private static List<CardEdition.EditionEntry> pick(final List<CardEdition.EditionEntry> from, final CardRarity r) {
        final List<CardEdition.EditionEntry> l = new ArrayList<>();
        for (final CardEdition.EditionEntry e : from) {
            if (e.rarity() == r) {
                l.add(e);
            }
        }
        return l;
    }

    /** Rares, with mythics about 1 in 7.4 like real boosters. */
    private static List<CardEdition.EditionEntry> rareOrMythic(final List<CardEdition.EditionEntry> from) {
        final List<CardEdition.EditionEntry> mythic = pick(from, CardRarity.MythicRare);
        final List<CardEdition.EditionEntry> rare = pick(from, CardRarity.Rare);
        if (!mythic.isEmpty() && (rare.isEmpty() || RNG.nextInt(74) < 10)) {
            return mythic;
        }
        return rare.isEmpty() ? mythic : rare;
    }

    private static void add(final List<PaperCard> out, final CardEdition ed, final List<CardEdition.EditionEntry> from, final int n, final boolean foil) {
        if (from == null || from.isEmpty()) {
            return;
        }
        for (int i = 0, tries = 0; i < n && tries < n * 6; tries++) {
            final CardEdition.EditionEntry e = from.get(RNG.nextInt(from.size()));
            PaperCard c = StaticData.instance().getCommonCards().getCard(e.name(), ed.getCode(), e.collectorNumber());
            if (c == null) {
                c = StaticData.instance().getCommonCards().getCard(e.name(), ed.getCode());
            }
            if (c == null) {
                continue;
            }
            out.add(foil ? c.getFoiled() : c);
            i++;
        }
    }
}
