package forge.adventure.util;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import forge.StaticData;
import forge.card.CardEdition;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgeConstants;

/**
 * Emerald's Forge cash economy: real TCGplayer market prices, shipped with each update in res/emerald/.
 * Money is counted in cents everywhere (the old "gold" counter: 100 gold = $1).
 * <ul>
 * <li>prices_cards.tsv.gz: every printing, by set and collector number (Scryfall's TCGplayer prices)</li>
 * <li>prices_sealed.tsv: packs, boxes, bundles and other sealed product (tcgcsv's copy of TCGplayer's data)</li>
 * </ul>
 * When a file or a price is missing, callers fall back to Forge's own estimate.
 */
public final class EmeraldPrices {
    private EmeraldPrices() { }

    /** One sealed product for sale in the store. */
    public static final class Sealed {
        public final String setAbbr, group, name, imageUrl;
        public final int productId, cents;

        Sealed(final String setAbbr, final String group, final int productId, final String name, final int cents, final String imageUrl) {
            this.setAbbr = setAbbr;
            this.group = group;
            this.productId = productId;
            this.name = name;
            this.cents = cents;
            this.imageUrl = imageUrl;
        }

        @Override
        public String toString() {
            return name + " " + money(cents);
        }
    }

    private static volatile boolean loaded;
    private static Map<String, int[]> byPrint = Collections.emptyMap(); //"BLB|123" -> {usd, foil, etched} in cents, 0 = none
    private static Map<String, Integer> byName = Collections.emptyMap(); //cheapest regular printing
    private static List<Sealed> sealed = Collections.emptyList();
    private static String cardsStamp = "", sealedStamp = "";

    private static File dir() {
        return new File(ForgeConstants.RES_DIR, "emerald");
    }

    /** Reads the price files once (a second or two on a phone); safe to call from any thread. */
    public static void load() {
        if (loaded) {
            return;
        }
        synchronized (EmeraldPrices.class) {
            if (loaded) {
                return;
            }
            final Map<String, int[]> prints = new HashMap<>(160_000);
            final Map<String, Integer> names = new HashMap<>(40_000);
            final File cards = new File(dir(), "prices_cards.tsv.gz");
            if (cards.isFile()) {
                try (InputStream in = new GZIPInputStream(new FileInputStream(cards), 1 << 16);
                     BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16)) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        if (line.startsWith("#")) {
                            cardsStamp = line.substring(1).trim();
                            continue;
                        }
                        final String[] f = line.split("\t", -1);
                        if (f.length < 6) {
                            continue;
                        }
                        final int usd = parse(f[3]), foil = parse(f[4]), etched = parse(f[5]);
                        prints.put(f[0] + "|" + f[1], new int[] {usd, foil, etched});
                        final int regular = usd > 0 ? usd : foil > 0 ? foil : etched;
                        if (regular > 0) {
                            final Integer old = names.get(f[2]);
                            if (old == null || regular < old) {
                                names.put(f[2], regular);
                            }
                        }
                    }
                } catch (final Exception e) {
                    System.err.println("Emerald prices: could not read card prices: " + e);
                }
            }
            final List<Sealed> products = new ArrayList<>();
            final File sealedFile = new File(dir(), "prices_sealed.tsv");
            if (sealedFile.isFile()) {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(sealedFile), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        if (line.startsWith("#")) {
                            sealedStamp = line.substring(1).trim();
                            continue;
                        }
                        final String[] f = line.split("\t", -1);
                        if (f.length < 6) {
                            continue;
                        }
                        final int c = parse(f[4]);
                        if (c > 0) {
                            products.add(new Sealed(f[0], f[1], parse(f[2]), f[3], c, f[5]));
                        }
                    }
                } catch (final Exception e) {
                    System.err.println("Emerald prices: could not read sealed prices: " + e);
                }
            }
            byPrint = prints;
            byName = names;
            sealed = Collections.unmodifiableList(products);
            loaded = true;
        }
    }

    private static int parse(final String s) {
        if (s == null || s.isEmpty()) {
            return 0;
        }
        try {
            return Integer.parseInt(s);
        } catch (final NumberFormatException e) {
            return 0;
        }
    }

    public static boolean hasCardPrices() {
        load();
        return !byPrint.isEmpty();
    }

    /** "Scryfall 2026-12-01..." / "tcgcsv ..." stamps, for a "prices as of" line. */
    public static String pricesDate() {
        load();
        final String s = cardsStamp.isEmpty() ? sealedStamp : cardsStamp;
        final int sp = s.indexOf(' ');
        final String d = sp > 0 ? s.substring(sp + 1) : s;
        return d.length() >= 10 ? d.substring(0, 10) : d;
    }

    /** @return the card's TCGplayer market price in cents (foil price for foils), or -1 when unknown */
    public static int cardCents(final PaperCard card) {
        if (card == null) {
            return -1;
        }
        load();
        if (byPrint.isEmpty()) {
            return -1;
        }
        String set = card.getEdition();
        try {
            final CardEdition ed = StaticData.instance().getCardEdition(set);
            if (ed != null && ed.getScryfallCode() != null && !ed.getScryfallCode().isEmpty()) {
                set = ed.getScryfallCode();
            }
        } catch (final RuntimeException ignored) {
            //keep Forge's code
        }
        final int[] p = byPrint.get(set.toUpperCase(Locale.ROOT) + "|" + card.getCollectorNumber());
        if (p != null) {
            final int want = card.isFoil() ? (p[1] > 0 ? p[1] : p[2] > 0 ? p[2] : p[0]) : (p[0] > 0 ? p[0] : p[1] > 0 ? p[1] : p[2]);
            if (want > 0) {
                return want;
            }
        }
        final Integer any = byName.get(card.getName());
        if (any != null) {
            return card.isFoil() ? any * 2 : any; //foil of an unpriced printing: about twice the regular
        }
        return -1;
    }

    /** All sealed products with a price. */
    public static List<Sealed> sealed() {
        load();
        return sealed;
    }

    /** Sealed products of one set, matched by TCGplayer's set abbreviation or name. */
    public static List<Sealed> sealedFor(final CardEdition ed) {
        load();
        final List<Sealed> res = new ArrayList<>();
        if (ed == null) {
            return res;
        }
        final String code = ed.getCode(), sf = ed.getScryfallCode() == null ? "" : ed.getScryfallCode();
        final String name = ed.getName();
        for (final Sealed s : sealed) {
            if (s.setAbbr.equalsIgnoreCase(code) || s.setAbbr.equalsIgnoreCase(sf) || s.group.equalsIgnoreCase(name)) {
                res.add(s);
            }
        }
        return res;
    }

    /** The price of one regular booster pack of a set (play, then draft, then set booster), or -1. */
    public static int boosterPackCents(final String editionCode) {
        CardEdition ed = null;
        try {
            ed = StaticData.instance().getCardEdition(editionCode);
        } catch (final RuntimeException ignored) {
            //unknown set
        }
        if (ed == null) {
            return -1;
        }
        int best = -1, bestRank = 99;
        for (final Sealed s : sealedFor(ed)) {
            final String n = s.name.toLowerCase(Locale.ROOT);
            if (!n.contains("booster pack") || n.contains("collector") || n.contains("box") || n.contains("case")
                    || n.contains("display") || n.contains("bundle") || n.contains("japanese")) {
                continue;
            }
            final int rank = n.contains("play booster") ? 0 : n.contains("draft booster") ? 1 : n.contains("set booster") ? 2 : 3;
            if (rank < bestRank) {
                bestRank = rank;
                best = s.cents;
            }
        }
        return best;
    }

    // ---- money ----

    /** Forge's built-in amounts (enemy gold, inn, events, spell smith...) times this, in cents: weak enemies pay a few dollars. */
    public static final int SCALE = 10;

    /** A Forge gold amount as cents of cash. */
    public static int scaled(final int gold) {
        return gold * scale();
    }

    /** True in the Modern world (dollars and cents); the fantasy Adventure plays in gold. */
    public static boolean cash() {
        return EmeraldMode.modern();
    }

    /** {@link #SCALE} in the Modern world, 1 (plain gold) in the fantasy Adventure. */
    public static int scale() {
        return cash() ? SCALE : 1;
    }

    private static final java.util.Random CHANGE = new java.util.Random();

    /** Winnings: the scaled amount plus some loose change, like real cash ($3.87 rather than $3.50). */
    public static int winnings(final int gold) {
        if (gold <= 0) {
            return 0;
        }
        if (!cash()) {
            return gold; //the fantasy Adventure: plain gold
        }
        return scaled(gold) + CHANGE.nextInt(100);
    }


    private static final DecimalFormat DOLLARS = new DecimalFormat("#,##0");

    /** 123456 cents -> "$1,234.56", always with the cents like a real balance ("$47.00"). */
    public static String money(final long cents) {
        return cash() ? moneyExact(cents) : "[+GoldCoin] " + cents; //gold, with the coin, in the fantasy Adventure
    }

    /** Money in words with no picture: "$12.50", or "1250 gold" in the fantasy Adventure. */
    public static String moneyPlain(final long cents) {
        return cash() ? moneyExact(cents) : cents + " gold";
    }

    /** Money as a bare figure: "$12.50", or "1250" in the fantasy Adventure (next to a coin icon). */
    public static String moneyNumber(final long cents) {
        return cash() ? moneyExact(cents) : String.valueOf(cents);
    }

    /** Always with cents: "$5.00". */
    public static String moneyExact(final long cents) {
        final boolean neg = cents < 0;
        final long c = Math.abs(cents);
        final long rest = c % 100;
        return (neg ? "-$" : "$") + DOLLARS.format(c / 100) + "." + (rest < 10 ? "0" : "") + rest;
    }

    /** US bills and coins, largest first, for paying out winnings like real cash. */
    public static final int[] DENOMINATIONS = {10000, 5000, 2000, 1000, 500, 100, 25, 10, 5, 1};

    /** How a cash amount breaks into bills and coins: counts per DENOMINATIONS entry. */
    public static int[] breakdown(long cents) {
        final int[] n = new int[DENOMINATIONS.length];
        for (int i = 0; i < DENOMINATIONS.length && cents > 0; i++) {
            n[i] = (int) (cents / DENOMINATIONS[i]);
            cents -= (long) n[i] * DENOMINATIONS[i];
        }
        return n;
    }

    /** Store buylist: what a game store pays for a card (cents), like a real shop's buylist. */
    public static int buylistCents(final int marketCents) {
        if (marketCents <= 0) {
            return 0;
        }
        final double pct = marketCents >= 2000 ? 0.65 : marketCents >= 500 ? 0.60 : marketCents >= 100 ? 0.55 : 0.50;
        return Math.max(1, (int) Math.floor(marketCents * pct));
    }
}
