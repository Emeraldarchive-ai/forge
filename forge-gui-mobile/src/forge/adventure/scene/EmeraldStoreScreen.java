package forge.adventure.scene;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Align;

import forge.Forge;
import forge.Graphics;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.util.EmeraldPackOpening;
import forge.adventure.util.EmeraldPrices;
import forge.adventure.util.EmeraldStoreCatalog;
import forge.adventure.util.EmeraldStoreCatalog.Kind;
import forge.adventure.util.EmeraldStoreCatalog.Product;
import forge.adventure.util.EmeraldWebImages;
import forge.assets.FSkinFont;
import forge.card.CardEdition;
import forge.deck.Deck;
import forge.item.PaperCard;
import forge.screens.FScreen;
import forge.screens.match.EmeraldArenaBoard;

/**
 * Emerald's Forge: Arena's Store and Packs screens for the Adventure cash economy.
 * <ul>
 * <li>Store: a set picker at the top, the set's real products in a row (packs, boxes, collector boosters,
 * bundles) with their TCGplayer price, tabs along the bottom. Tap one to buy it with your cash.</li>
 * <li>Packs: your unopened packs, one kind at a time, big in the middle with how many you have and Open All.
 * Tap the pack to open it (the pack-opening animation and reveal), "You have no packs to open" with Get Packs
 * when there are none.</li>
 * </ul>
 */
public class EmeraldStoreScreen extends FScreen {
    enum Mode { STORE, PACKS }

    private static final Color BG_TOP = new Color(0.05f, 0.07f, 0.12f, 1f), BG_BOTTOM = new Color(0.02f, 0.02f, 0.04f, 1f);
    private static final Color TEXT = new Color(0.95f, 0.95f, 0.92f, 1f), DIM = new Color(0.68f, 0.72f, 0.78f, 1f);
    private static final Color GOLD = new Color(0.98f, 0.82f, 0.42f, 1f), TILE = new Color(0.10f, 0.12f, 0.18f, 0.95f);
    private static final Color ORANGE = new Color(0.96f, 0.46f, 0.13f, 1f), BLUE = new Color(0.25f, 0.45f, 0.95f, 1f);
    private static final Color GREY = new Color(0.30f, 0.32f, 0.36f, 1f), GREEN = new Color(0.35f, 0.85f, 0.5f, 1f);
    private static final Color SHADE = new Color(0f, 0f, 0f, 0.72f);
    private static final Kind[] TABS = {null, Kind.PACK, Kind.BOX, Kind.COLLECTOR, Kind.BUNDLE, Kind.DECK, Kind.KIT, Kind.SECRET_LAIR};
    private static final String[] TAB_NAMES = {"All", "Packs", "Boxes", "Collector", "Bundles", "Decks", "Kits", "Secret Lair"};

    Mode mode = Mode.STORE;
    private CardEdition set;
    private int tab;
    private float rowScroll, listScroll;
    private boolean pickingSet;
    private Product confirming;
    private String toast;
    private long toastAt;
    private String packGroup; //the kind of pack on the Packs screen
    private boolean panning;

    //hit areas, rebuilt every frame
    private Rectangle backRect, storeTabRect, packsTabRect, setRect, buyRect, cancelRect, openAllRect, packRect, prevRect, nextRect, getPacksRect, openNowRect;
    private final List<Rectangle> tileRects = new ArrayList<>(), tabRects = new ArrayList<>(), setRects = new ArrayList<>();
    private final List<Product> shown = new ArrayList<>();
    private final List<CardEdition> setsShown = new ArrayList<>();
    private float sw, sh;

    public EmeraldStoreScreen() {
        super((Header) null);
    }

    @Override
    protected void doLayout(final float startY, final float width, final float height) {
    }

    /** Full screen in landscape: no home-screen menu beside it. */
    @Override
    public FScreen getLandscapeBackdropScreen() {
        return null;
    }

    @Override
    public void onActivate() {
        super.onActivate();
        if (set == null) {
            final List<CardEdition> sets = EmeraldStoreCatalog.sets();
            set = sets.isEmpty() ? null : sets.get(0);
        }
        confirming = null;
        pickingSet = false;
    }

    private static AdventurePlayer player() {
        return AdventurePlayer.current();
    }

    private static int cash() {
        return player() == null ? 0 : player().getGold();
    }

    // ---- drawing ----

    @Override
    protected void drawBackground(final Graphics g) {
        //on screen means taps belong here: a reward screen that closed itself can leave input pointing at it
        if (com.badlogic.gdx.Gdx.input.getInputProcessor() != Forge.getInputProcessor()) {
            com.badlogic.gdx.Gdx.input.setInputProcessor(Forge.getInputProcessor());
        }
        sw = getWidth();
        sh = getHeight();
        g.fillGradientRect(BG_TOP, BG_BOTTOM, true, 0, 0, sw, sh);
    }

    @Override
    protected void drawOverlay(final Graphics g) {
        sw = getWidth();
        sh = getHeight();
        tileRects.clear();
        tabRects.clear();
        setRects.clear();
        buyRect = cancelRect = openAllRect = packRect = prevRect = nextRect = getPacksRect = openNowRect = null;
        drawTopBar(g);
        if (mode == Mode.STORE) {
            drawStore(g);
        } else {
            drawPacks(g);
        }
        if (pickingSet) {
            drawSetList(g);
        }
        if (confirming != null) {
            drawConfirm(g);
        }
        drawToast(g);
        Gdx.graphics.requestRendering();
    }

    /** The shorter side of the screen: sizes go by it, so portrait phones get sensible widths. */
    private float u() {
        return Math.min(sw, sh);
    }

    private boolean portrait() {
        return sh > sw;
    }

    private void drawTopBar(final Graphics g) {
        final float bh = u() * 0.085f;
        g.fillRect(new Color(0f, 0f, 0f, 0.45f), 0, 0, sw, bh);
        final float m = u() * 0.015f;
        backRect = new Rectangle(m, m, u() * 0.16f, bh - m * 2f);
        pill(g, backRect, new Color(0.12f, 0.14f, 0.2f, 1f), "‹ Back", TEXT);
        //Arena's top tabs: Store and Packs
        final float tw = u() * 0.22f;
        storeTabRect = new Rectangle(sw / 2f - tw - m, m, tw, bh - m * 2f);
        packsTabRect = new Rectangle(sw / 2f + m, m, tw, bh - m * 2f);
        final int owned = player() == null ? 0 : player().getBoostersOwned().size;
        topTab(g, storeTabRect, "Store", mode == Mode.STORE);
        topTab(g, packsTabRect, owned > 0 ? "Packs (" + owned + ")" : "Packs", mode == Mode.PACKS);
        //cash
        final String money = EmeraldPrices.moneyExact(cash());
        final FSkinFont f = FSkinFont.forHeight(bh * 0.42f);
        final float cw = f.getBounds(money).width + bh * 1.2f;
        final Rectangle cr = new Rectangle(sw - m - cw, m, cw, bh - m * 2f);
        EmeraldArenaBoard.pill(g, false, 0.06f, 0.18f, 0.10f, 0.95f, cr.x, cr.y, cr.width, cr.height);
        EmeraldArenaBoard.pill(g, true, GREEN.r, GREEN.g, GREEN.b, 0.8f, cr.x, cr.y, cr.width, cr.height);
        g.drawText(money, f, GREEN, cr.x, cr.y, cr.width, cr.height, false, Align.center, true);
    }

    private void topTab(final Graphics g, final Rectangle r, final String text, final boolean on) {
        g.drawText(text, FSkinFont.forHeight(r.height * 0.5f), on ? GOLD : DIM, r.x, r.y, r.width, r.height, false, Align.center, true);
        if (on) {
            g.fillRect(GOLD, r.x + r.width * 0.2f, r.y + r.height - 3f, r.width * 0.6f, 3f);
        }
    }

    // ---- store ----

    private void drawStore(final Graphics g) {
        if (set == null) {
            g.drawText("No sets to sell.", FSkinFont.get(16), DIM, 0, 0, sw, sh, false, Align.center, true);
            return;
        }
        //the set picker, like Arena's logo dropdown
        final float pw = portrait() ? sw * 0.9f : Math.min(sw * 0.5f, sh * 0.9f), ph = u() * 0.09f;
        setRect = new Rectangle(sw / 2f - pw / 2f, u() * 0.105f, pw, ph);
        EmeraldArenaBoard.pill(g, false, 0.08f, 0.09f, 0.13f, 0.95f, setRect.x, setRect.y, pw, ph);
        EmeraldArenaBoard.pill(g, true, GOLD.r, GOLD.g, GOLD.b, 0.7f, setRect.x, setRect.y, pw, ph);
        final String year = new SimpleDateFormat("yyyy", Locale.ROOT).format(set.getDate());
        g.drawOutlinedText(set.getName() + "  ▾", FSkinFont.forHeight(ph * 0.42f), GOLD, Color.BLACK, setRect.x, setRect.y, pw, ph * 0.78f, false, Align.center, true);
        g.drawText(set.getCode() + " · " + year, FSkinFont.forHeight(ph * 0.2f), DIM, setRect.x, setRect.y + ph * 0.62f, pw, ph * 0.34f, false, Align.center, true);

        //the products in a row
        shown.clear();
        for (final Product p : EmeraldStoreCatalog.products(set)) {
            if (TABS[tab] == null || p.kind == TABS[tab]) {
                shown.add(p);
            }
        }
        final float tw = portrait() ? sw * 0.44f : Math.min(sh * 0.36f, sw * 0.16f), th = portrait() ? Math.min(sh * 0.55f, tw * 1.65f) : sh * 0.58f;
        final float top = portrait() ? sh * 0.2f : sh * 0.23f, gap = u() * 0.025f;
        final float total = shown.size() * tw + Math.max(0, shown.size() - 1) * gap;
        final float maxScroll = Math.max(0f, total - sw * 0.94f);
        rowScroll = Math.max(0f, Math.min(rowScroll, maxScroll));
        float x = total < sw * 0.94f ? sw / 2f - total / 2f : sw * 0.03f - rowScroll;
        for (final Product p : shown) {
            final Rectangle r = new Rectangle(x, top, tw, th);
            tileRects.add(r);
            if (x + tw > 0 && x < sw) {
                drawTile(g, p, r);
            }
            x += tw + gap;
        }
        if (shown.isEmpty()) {
            g.drawText("Nothing in this tab for " + set.getName() + ".", FSkinFont.get(14), DIM, 0, top, sw, th, false, Align.center, true);
        }

        //bottom tabs
        final int perRow = portrait() ? 4 : TABS.length;
        final float bh = u() * 0.07f, bw = Math.min(sw * 0.94f / perRow, sh * 0.3f);
        final float by = portrait() ? sh * 0.94f - bh * 2f : sh * 0.88f;
        final float bx0 = sw / 2f - (perRow * bw) / 2f;
        for (int i = 0; i < TABS.length; i++) {
            final Rectangle r = new Rectangle(bx0 + (i % perRow) * bw, by + (i / perRow) * bh, bw, bh);
            tabRects.add(r);
            g.drawText(TAB_NAMES[i], FSkinFont.forHeight(bh * 0.42f), i == tab ? TEXT : DIM, r.x, r.y, r.width, r.height, false, Align.center, true);
            if (i == tab) {
                g.fillRect(BLUE, r.x + r.width * 0.18f, r.y - 2f, r.width * 0.64f, 4f);
            }
        }
        final String date = EmeraldPrices.pricesDate();
        g.drawText("Prices: TCGplayer market" + (date.isEmpty() ? " (estimated)" : ", " + date), FSkinFont.forHeight(sh * 0.022f), DIM,
                sw * 0.02f, sh * 0.955f, sw * 0.96f, u() * 0.04f, false, Align.right, true);
    }

    private void drawTile(final Graphics g, final Product p, final Rectangle r) {
        g.fillRoundRect(new Color(0f, 0f, 0f, 0.4f), r.x + r.width * 0.02f, r.y + r.width * 0.03f, r.width, r.height, r.width * 0.06f);
        g.fillRoundRect(TILE, r.x, r.y, r.width, r.height, r.width * 0.06f);
        g.drawRoundRect(1.5f, new Color(1f, 1f, 1f, 0.12f), r.x, r.y, r.width, r.height, r.width * 0.06f);
        //picture
        final float ih = r.height * 0.6f, iw = r.width * 0.86f;
        drawProductPicture(g, p, r.x + (r.width - iw) / 2f, r.y + r.height * 0.04f, iw, ih);
        //what it is
        final String count = p.summary != null && !p.summary.isEmpty() ? p.summary
                : p.packs > 1 ? p.packs + " " + (p.collector ? "Collector " : "") + "Packs" : p.collector ? "1 Collector Pack" : "1 Pack";
        g.drawText(p.shortName, FSkinFont.forHeight(r.height * 0.042f), TEXT, r.x + r.width * 0.06f, r.y + r.height * 0.65f, r.width * 0.88f, r.height * 0.1f, true, Align.center, true);
        g.drawText(count, FSkinFont.forHeight(r.height * 0.034f), DIM, r.x, r.y + r.height * 0.75f, r.width, r.height * 0.06f, false, Align.center, true);
        //price, Arena's pill button
        final Rectangle pr = new Rectangle(r.x + r.width * 0.08f, r.y + r.height * 0.835f, r.width * 0.84f, r.height * 0.12f);
        final boolean afford = cash() >= p.cents;
        priceButton(g, pr, EmeraldPrices.moneyExact(p.cents), afford ? ORANGE : GREY);
    }

    private void drawProductPicture(final Graphics g, final Product p, final float x, final float y, final float w, final float h) {
        final Texture t = EmeraldWebImages.get(p.imageUrl);
        if (t != null) {
            final float ar = (float) t.getWidth() / t.getHeight();
            float dw = w, dh = w / ar;
            if (dh > h) {
                dh = h;
                dw = h * ar;
            }
            g.drawImage(t, x + (w - dw) / 2f, y + (h - dh) / 2f, dw, dh);
            return;
        }
        drawPackArt(g, p.edition.getCode(), p.packs, p.collector, x, y, w, h);
    }

    /** Forge's pack picture, or a drawn pack in the set's name when there is none yet. */
    private void drawPackArt(final Graphics g, final String code, final int packs, final boolean collector, final float x, final float y, final float w, final float h) {
        final Texture art = packTexture(code);
        final float ph = h * (packs > 1 ? 0.8f : 1f), pw = Math.min(w * (packs > 1 ? 0.6f : 0.75f), ph * 0.56f);
        final int layers = Math.min(packs, 4);
        for (int i = layers - 1; i >= 0; i--) {
            final float ox = x + w / 2f - pw / 2f + (i - (layers - 1) / 2f) * pw * 0.22f;
            final float oy = y + (h - ph) / 2f + i * h * 0.02f;
            if (art != null) {
                g.drawImage(art, ox, oy, pw, ph);
            } else {
                g.fillRoundRect(collector ? new Color(0.35f, 0.12f, 0.45f, 1f) : new Color(0.12f, 0.2f, 0.4f, 1f), ox, oy, pw, ph, pw * 0.06f);
                g.drawRoundRect(2f, GOLD, ox, oy, pw, ph, pw * 0.06f);
                g.drawText(code, FSkinFont.forHeight(ph * 0.12f), GOLD, ox, oy, pw, ph, false, Align.center, true);
            }
        }
    }

    private final Map<String, Texture> packTextures = new LinkedHashMap<>();

    private Texture packTexture(final String code) {
        if (packTextures.containsKey(code)) {
            return packTextures.get(code);
        }
        Texture t = null;
        try {
            final File f = EmeraldPackOpening.packArtFile(code);
            if (f != null) {
                t = new Texture(Gdx.files.absolute(f.getPath()));
                t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            }
        } catch (final Exception ignored) {
            t = null;
        }
        packTextures.put(code, t);
        return t;
    }

    private void drawSetList(final Graphics g) {
        g.fillRect(SHADE, 0, 0, sw, sh);
        final float lw = portrait() ? sw * 0.92f : Math.min(sw * 0.5f, sh * 0.9f), rowH = u() * 0.075f, top = sh * 0.1f, bottom = sh * 0.95f;
        final float x = sw / 2f - lw / 2f;
        g.fillRoundRect(new Color(0.06f, 0.07f, 0.1f, 0.98f), x, top, lw, bottom - top, sh * 0.02f);
        g.drawRoundRect(2f, new Color(GOLD.r, GOLD.g, GOLD.b, 0.6f), x, top, lw, bottom - top, sh * 0.02f);
        final List<CardEdition> sets = EmeraldStoreCatalog.sets();
        final float total = sets.size() * rowH;
        listScroll = Math.max(0f, Math.min(listScroll, Math.max(0f, total - (bottom - top - sh * 0.02f))));
        setsShown.clear();
        final boolean clipped = g.startClip(x, top + sh * 0.01f, lw, bottom - top - sh * 0.02f);
        float y = top + sh * 0.01f - listScroll;
        for (final CardEdition e : sets) {
            final Rectangle r = new Rectangle(x, y, lw, rowH);
            setRects.add(r);
            setsShown.add(e);
            if (y + rowH > top && y < bottom) {
                final boolean on = e == set;
                if (on) {
                    g.fillRect(new Color(GOLD.r, GOLD.g, GOLD.b, 0.15f), x, y, lw, rowH);
                }
                g.drawText(e.getName(), FSkinFont.forHeight(rowH * 0.4f), on ? GOLD : TEXT, x + sh * 0.03f, y, lw * 0.7f, rowH, false, Align.left, true);
                g.drawText(e.getCode() + "  " + new SimpleDateFormat("yyyy", Locale.ROOT).format(e.getDate()), FSkinFont.forHeight(rowH * 0.3f), DIM,
                        x, y, lw - sh * 0.03f, rowH, false, Align.right, true);
                g.fillRect(new Color(1f, 1f, 1f, 0.06f), x + sh * 0.02f, y + rowH - 1f, lw - sh * 0.04f, 1f);
            }
            y += rowH;
        }
        if (clipped) {
            g.endClip();
        }
    }

    private void drawConfirm(final Graphics g) {
        final Product p = confirming;
        g.fillRect(SHADE, 0, 0, sw, sh);
        final float pw = portrait() ? sw * 0.94f : Math.min(sw * 0.62f, sh * 1.25f), ph = portrait() ? pw * 0.75f : sh * 0.66f;
        final float px = sw / 2f - pw / 2f, py = sh / 2f - ph / 2f;
        g.fillRoundRect(new Color(0.07f, 0.08f, 0.12f, 0.98f), px, py, pw, ph, sh * 0.025f);
        g.drawRoundRect(2f, new Color(GOLD.r, GOLD.g, GOLD.b, 0.7f), px, py, pw, ph, sh * 0.025f);
        drawProductPicture(g, p, px + ph * 0.06f, py + ph * 0.08f, pw * 0.36f, ph * 0.7f);
        final float tx = px + pw * 0.42f, tw = pw * 0.54f;
        g.drawText(p.name, FSkinFont.forHeight(ph * 0.065f), TEXT, tx, py + ph * 0.08f, tw, ph * 0.2f, true, Align.left, true);
        final String inside = p.summary != null && !p.summary.isEmpty() ? p.summary
                : p.packs + " " + p.packName.substring(Math.min(p.packName.length(), p.edition.getName().length())).trim() + (p.packs > 1 ? "s" : "");
        g.drawText("Contains " + inside, FSkinFont.forHeight(ph * 0.045f), DIM, tx, py + ph * 0.3f, tw, ph * 0.08f, true, Align.left, true);
        g.drawText(EmeraldPrices.moneyExact(p.cents), FSkinFont.forHeight(ph * 0.1f), GREEN, tx, py + ph * 0.4f, tw, ph * 0.14f, false, Align.left, true);
        g.drawText((p.realPrice ? "TCGplayer market price" : "Estimated price") + "  ·  You have " + EmeraldPrices.moneyExact(cash()),
                FSkinFont.forHeight(ph * 0.035f), DIM, tx, py + ph * 0.55f, tw, ph * 0.07f, false, Align.left, true);
        final float bw = pw * 0.25f, bh = ph * 0.12f, by = py + ph * 0.78f;
        cancelRect = new Rectangle(tx, by, bw, bh);
        buyRect = new Rectangle(tx + bw + pw * 0.03f, by, bw, bh);
        priceButton(g, cancelRect, "Cancel", BLUE);
        final boolean afford = cash() >= p.cents;
        priceButton(g, buyRect, afford ? "Buy" : "Not enough cash", afford ? ORANGE : GREY);
    }

    // ---- packs ----

    /** Your unopened packs, grouped by what they are. */
    private Map<String, List<Deck>> packGroups() {
        final Map<String, List<Deck>> groups = new LinkedHashMap<>();
        if (player() == null) {
            return groups;
        }
        for (final Deck d : player().getBoostersOwned()) {
            if (d == null || d.isEmpty()) {
                continue;
            }
            groups.computeIfAbsent(d.getName() == null ? "Booster pack" : d.getName(), k -> new ArrayList<>()).add(d);
        }
        return groups;
    }

    private void drawPacks(final Graphics g) {
        final Map<String, List<Deck>> groups = packGroups();
        if (groups.isEmpty()) {
            g.drawText("You have nothing to open.", FSkinFont.forHeight(sh * 0.04f), TEXT, 0, sh * 0.68f, sw, sh * 0.06f, false, Align.center, true);
            final float bw = u() * 0.4f, bh = u() * 0.086f;
            getPacksRect = new Rectangle(sw / 2f - bw / 2f, sh * 0.78f, bw, bh);
            priceButton(g, getPacksRect, "Get Packs", ORANGE);
            return;
        }
        final List<String> names = new ArrayList<>(groups.keySet());
        if (packGroup == null || !groups.containsKey(packGroup)) {
            packGroup = names.get(0);
        }
        final List<Deck> packs = groups.get(packGroup);
        final String code = packs.get(0).getComment();
        final boolean collector = packGroup.toLowerCase(Locale.ROOT).contains("collector");
        //the pack, big in the middle
        final float ph = portrait() ? sh * 0.42f : sh * 0.56f, pw = ph * 0.6f;
        packRect = new Rectangle(sw / 2f - pw / 2f, sh * 0.14f, pw, ph);
        final float bob = (float) Math.sin(System.currentTimeMillis() / 700.0) * sh * 0.006f;
        final String img = forge.adventure.util.EmeraldProducts.imageOf(packs.get(0));
        final boolean bigItem = packs.get(0).getAllCardsInASinglePool(true, true).countAll() > 30;
        final Product pic = bigItem || !img.isEmpty() ? null : packProduct(code, collector); //boosters: the set's pack; decks and cards: their box
        if (pic == null && !img.isEmpty() && EmeraldWebImages.get(img) != null) {
            final Texture t = EmeraldWebImages.get(img);
            final float ar = (float) t.getWidth() / t.getHeight();
            float dw = pw * 1.4f, dh = dw / ar;
            if (dh > ph) {
                dh = ph;
                dw = ph * ar;
            }
            g.drawImage(t, sw / 2f - dw / 2f, packRect.y + bob + (ph - dh) / 2f, dw, dh);
        } else if (pic != null && EmeraldWebImages.get(pic.imageUrl) != null) {
            drawProductPicture(g, pic, packRect.x, packRect.y + bob, pw, ph);
        } else {
            drawPackArt(g, code == null ? "?" : code, 1, collector, packRect.x, packRect.y + bob, pw, ph);
        }
        g.drawText(packGroup, FSkinFont.forHeight(u() * 0.032f), TEXT, 0, sh * 0.705f, sw, sh * 0.05f, false, Align.center, true);
        g.drawText(String.valueOf(packs.size()), FSkinFont.forHeight(u() * 0.032f), DIM, 0, sh * 0.75f, sw, sh * 0.045f, false, Align.center, true);
        final float bw = u() * 0.24f, bh = u() * 0.065f;
        openAllRect = new Rectangle(sw / 2f - bw / 2f, sh * 0.81f, bw, bh);
        EmeraldArenaBoard.pill(g, false, 0f, 0f, 0f, 0.55f, openAllRect.x, openAllRect.y, bw, bh);
        EmeraldArenaBoard.pill(g, true, 1f, 1f, 1f, 0.55f, openAllRect.x, openAllRect.y, bw, bh);
        g.drawText(packs.size() > 1 ? "Open All" : "Open", FSkinFont.forHeight(bh * 0.45f), TEXT, openAllRect.x, openAllRect.y, bw, bh, false, Align.center, true);
        //other kinds of packs: arrows either side
        if (names.size() > 1) {
            final float as = u() * 0.09f;
            prevRect = new Rectangle(sw * 0.2f - as / 2f, sh * 0.42f - as / 2f, as, as);
            nextRect = new Rectangle(sw * 0.8f - as / 2f, sh * 0.42f - as / 2f, as, as);
            arrow(g, prevRect, "‹");
            arrow(g, nextRect, "›");
            g.drawText((names.indexOf(packGroup) + 1) + " / " + names.size(), FSkinFont.forHeight(u() * 0.026f), DIM, 0, sh * 0.9f, sw, sh * 0.04f, false, Align.center, true);
        }
    }

    /** The store's single-pack product for this set, for its picture. */
    private static Product packProduct(final String code, final boolean collector) {
        if (code == null) {
            return null;
        }
        try {
            final CardEdition ed = forge.StaticData.instance().getCardEdition(code);
            if (ed == null) {
                return null;
            }
            for (final Product p : EmeraldStoreCatalog.products(ed)) {
                if (p.packs == 1 && p.collector == collector && !p.imageUrl.isEmpty()) {
                    return p;
                }
            }
        } catch (final RuntimeException ignored) {
            //no picture
        }
        return null;
    }

    private void arrow(final Graphics g, final Rectangle r, final String s) {
        g.fillCircle(new Color(0f, 0f, 0f, 0.5f), r.x + r.width / 2f, r.y + r.height / 2f, r.width / 2f);
        g.drawCircle(2f, new Color(1f, 1f, 1f, 0.5f), r.x + r.width / 2f, r.y + r.height / 2f, r.width / 2f);
        g.drawText(s, FSkinFont.forHeight(r.height * 0.6f), TEXT, r.x, r.y - r.height * 0.06f, r.width, r.height, false, Align.center, true);
    }

    // ---- little pieces ----

    private void pill(final Graphics g, final Rectangle r, final Color bg, final String text, final Color fg) {
        EmeraldArenaBoard.pill(g, false, bg.r, bg.g, bg.b, bg.a, r.x, r.y, r.width, r.height);
        EmeraldArenaBoard.pill(g, true, 1f, 1f, 1f, 0.3f, r.x, r.y, r.width, r.height);
        g.drawText(text, FSkinFont.forHeight(r.height * 0.45f), fg, r.x, r.y, r.width, r.height, false, Align.center, true);
    }

    /** Arena's glossy button. */
    private void priceButton(final Graphics g, final Rectangle r, final String text, final Color c) {
        EmeraldArenaBoard.pill(g, false, 0f, 0f, 0f, 0.5f, r.x, r.y + r.height * 0.06f, r.width, r.height);
        EmeraldArenaBoard.pill(g, false, c.r, c.g, c.b, 1f, r.x, r.y, r.width, r.height);
        EmeraldArenaBoard.pill(g, false, 1f, 1f, 1f, 0.18f, r.x + r.height * 0.1f, r.y + r.height * 0.06f, r.width - r.height * 0.2f, r.height * 0.4f);
        EmeraldArenaBoard.pill(g, true, 1f, 1f, 1f, 0.3f, r.x, r.y, r.width, r.height);
        g.drawText(text, FSkinFont.forHeight(r.height * 0.42f), TEXT, r.x, r.y, r.width, r.height, false, Align.center, true);
    }

    private void drawToast(final Graphics g) {
        if (toast == null) {
            return;
        }
        final long age = System.currentTimeMillis() - toastAt;
        if (age > 4000) {
            toast = null;
            return;
        }
        final float a = age > 3500 ? (4000 - age) / 500f : 1f;
        final FSkinFont f = FSkinFont.forHeight(u() * 0.035f);
        final float tw = Math.min(sw * 0.8f, f.getBounds(toast).width + u() * 0.1f), th = u() * 0.08f;
        final float x = sw / 2f - tw / 2f, y = sh * 0.11f;
        EmeraldArenaBoard.pill(g, false, 0.05f, 0.15f, 0.08f, 0.95f * a, x, y, tw, th);
        EmeraldArenaBoard.pill(g, true, GREEN.r, GREEN.g, GREEN.b, 0.8f * a, x, y, tw, th);
        g.drawText(toast, f, new Color(1f, 1f, 1f, a), x, y, tw, th, false, Align.center, true);
    }

    private void toast(final String s) {
        toast = s;
        toastAt = System.currentTimeMillis();
    }

    // ---- input ----

    @Override
    public boolean tap(final float x, final float y, final int count) {
        if (confirming != null) {
            if (buyRect != null && buyRect.contains(x, y)) {
                buy(confirming);
            } else if (cancelRect != null && cancelRect.contains(x, y)) {
                confirming = null;
            }
            return true;
        }
        if (pickingSet) {
            for (int i = 0; i < setRects.size(); i++) {
                final Rectangle r = setRects.get(i);
                if (r.contains(x, y) && y > sh * 0.1f && y < sh * 0.95f) {
                    set = setsShown.get(i);
                    rowScroll = 0f;
                    break;
                }
            }
            pickingSet = false;
            return true;
        }
        if (backRect != null && backRect.contains(x, y)) {
            EmeraldStoreScene.instance().leave(); //switchToLast doesn't call leave: free pictures, stop drawing this screen
            Forge.switchToLast();
            return true;
        }
        if (storeTabRect != null && storeTabRect.contains(x, y)) {
            mode = Mode.STORE;
            return true;
        }
        if (packsTabRect != null && packsTabRect.contains(x, y)) {
            mode = Mode.PACKS;
            return true;
        }
        if (mode == Mode.STORE) {
            if (setRect != null && setRect.contains(x, y)) {
                pickingSet = true;
                listScroll = Math.max(0f, EmeraldStoreCatalog.sets().indexOf(set) * u() * 0.075f - sh * 0.3f);
                return true;
            }
            for (int i = 0; i < tabRects.size(); i++) {
                if (tabRects.get(i).contains(x, y)) {
                    tab = i;
                    rowScroll = 0f;
                    return true;
                }
            }
            for (int i = 0; i < tileRects.size() && i < shown.size(); i++) {
                if (tileRects.get(i).contains(x, y)) {
                    confirming = shown.get(i);
                    return true;
                }
            }
            return true;
        }
        if (getPacksRect != null && getPacksRect.contains(x, y)) {
            mode = Mode.STORE;
            return true;
        }
        final Map<String, List<Deck>> groups = packGroups();
        final List<String> names = new ArrayList<>(groups.keySet());
        if (prevRect != null && prevRect.contains(x, y) && !names.isEmpty()) {
            packGroup = names.get((names.indexOf(packGroup) - 1 + names.size()) % names.size());
            return true;
        }
        if (nextRect != null && nextRect.contains(x, y) && !names.isEmpty()) {
            packGroup = names.get((names.indexOf(packGroup) + 1) % names.size());
            return true;
        }
        if (packRect != null && packRect.contains(x, y) && groups.containsKey(packGroup)) {
            openPacks(groups.get(packGroup).subList(0, 1));
            return true;
        }
        if (openAllRect != null && openAllRect.contains(x, y) && groups.containsKey(packGroup)) {
            final List<Deck> all = groups.get(packGroup);
            final boolean big = all.get(0).getAllCardsInASinglePool(true, true).countAll() > 30; //decks, land packs: one at a time
            openPacks(all.subList(0, big ? 1 : Math.min(all.size(), 10))); //ten packs at a time, so the cards stay big enough to read
            return true;
        }
        return true;
    }

    private void buy(final Product p) {
        if (player() == null || cash() < p.cents) {
            return;
        }
        final List<Deck> packs = EmeraldStoreCatalog.open(p);
        if (packs.isEmpty()) {
            toast("Couldn't make " + p.shortName + " (its cards aren't in the game yet)");
            confirming = null;
            return;
        }
        player().takeGold(p.cents);
        for (final Deck d : packs) {
            player().addBooster(d);
        }
        confirming = null;
        packGroup = p.contents != null ? packs.get(0).getName() : p.packName;
        toast("Bought " + p.shortName + "  —  " + packs.size() + (packs.size() == 1 ? " item" : " items") + " added to Packs");
    }

    /** Opens packs: one pack gets the full opening animation, several show all their cards together. */
    private void openPacks(final List<Deck> chosen) {
        if (chosen.isEmpty()) {
            return;
        }
        final List<Deck> list = new ArrayList<>(chosen);
        final Deck open;
        if (list.size() == 1) {
            open = list.get(0);
            EmeraldPackOpening.request(open);
        } else {
            open = new Deck(list.size() + " × " + packGroup);
            open.setComment(list.get(0).getComment());
            for (final Deck d : list) {
                for (final PaperCard c : d.getMain().toFlatList()) {
                    open.getMain().add(c);
                }
            }
            EmeraldPackOpening.request(open); //the same opening, with Reveal All
        }
        int saved = -1;
        for (final Deck d : list) {
            player().getBoostersOwned().removeValue(d, true);
            final int slot = forge.adventure.util.EmeraldProducts.onOpened(d);
            if (slot >= 0) {
                saved = slot;
            }
        }
        if (saved >= 0) {
            toast("Deck saved in slot " + (saved + 1));
        }
        forge.adventure.util.EmeraldDaily.onPackOpened();
        RewardScene.instance().loadRewards(open, RewardScene.Type.EventReward, null, false);
        Forge.switchScene(RewardScene.instance());
    }

    @Override
    public boolean pan(final float x, final float y, final float dx, final float dy, final boolean moreVertical) {
        panning = true;
        if (pickingSet) {
            listScroll -= dy;
        } else if (mode == Mode.STORE) {
            rowScroll -= dx;
        }
        return true;
    }

    @Override
    public boolean panStop(final float x, final float y) {
        panning = false;
        return true;
    }

    @Override
    public boolean fling(final float vx, final float vy) {
        return true;
    }

    @Override
    public boolean zoom(final float x, final float y, final float amount) {
        return true;
    }

    /** Leaving the store frees its pictures. */
    public void release() {
        for (final Texture t : packTextures.values()) {
            if (t != null) {
                t.dispose();
            }
        }
        packTextures.clear();
        EmeraldWebImages.release();
    }
}
