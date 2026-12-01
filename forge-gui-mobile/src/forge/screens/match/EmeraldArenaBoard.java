package forge.screens.match;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Align;
import com.google.common.collect.Multiset;

import forge.Forge;
import forge.Graphics;
import forge.adventure.util.AdventureDuel;
import forge.assets.FImage;
import forge.assets.FImageComplex;
import forge.assets.FSkinFont;
import forge.card.CardRenderer;
import forge.card.CardZoom;
import forge.card.ColorSet;
import forge.game.GameView;
import forge.game.card.CardView;
import forge.game.card.CounterType;
import forge.game.combat.CombatView;
import forge.game.phase.PhaseType;
import forge.game.player.PlayerView;
import forge.game.spellability.StackItemView;
import forge.game.zone.ZoneType;
import forge.gui.FThreads;
import forge.localinstance.properties.ForgeConstants;
import forge.screens.match.views.VAvatar;
import forge.screens.match.views.VPhaseIndicator;
import forge.screens.match.views.VPlayerPanel;
import forge.screens.match.views.VPrompt;
import forge.toolbox.FButton;
import forge.toolbox.FDisplayObject;
import forge.util.Localizer;
import forge.util.ThreadUtil;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Emerald's Forge Arena-style battle view (V.14), used in Adventure fights and online duels.
 * <p>
 * It draws the whole match its own way over Forge's match screen (which stays underneath, hidden, and keeps doing the
 * game work): one playmat, the opponent on top and you at the bottom, round life badges, corner portraits, the
 * opponent's hand as card backs, your hand fanned at the bottom, permanents as art tiles (lands in a back row),
 * the stack on the right, a phase icon ladder with one big context button, and turn banners. Taps go to the same
 * game controls Forge's own views use; dialogs, card zoom and the win screen open over it as usual.
 * <p>
 * Turn it off by creating the file {@code emerald_classic_battles} in the user folder (or from Settings).
 */
public final class EmeraldArenaBoard extends FDisplayObject {
    private static final String OFF_FILE = "emerald_classic_battles";

    private static final Color INK = new Color(0.04f, 0.05f, 0.06f, 1f);
    private static final Color PANEL = new Color(0.07f, 0.08f, 0.10f, 0.92f);
    private static final Color TEXT = new Color(0.95f, 0.96f, 0.98f, 1f);
    private static final Color DIM = new Color(0.70f, 0.74f, 0.78f, 1f);
    private static final Color GLOW = new Color(0.30f, 0.85f, 1f, 1f);
    private static final Color PLAYABLE = new Color(0.35f, 0.75f, 1f, 1f);
    private static final Color ORANGE = new Color(1f, 0.47f, 0.18f, 1f);
    private static final Color ORANGE_LIGHT = new Color(1f, 0.66f, 0.30f, 1f);
    private static final Color BLUE_BTN = new Color(0.30f, 0.42f, 0.95f, 1f);
    private static final Color GOLD = new Color(1f, 0.82f, 0.35f, 1f);
    private static final Color RED = new Color(1f, 0.32f, 0.28f, 1f);

    private final MatchScreen screen;

    /** What a tap or long press can hit this frame, front-most last. */
    private static final class Hit {
        final Rectangle r;
        final Runnable tap, longPress;

        Hit(final Rectangle r, final Runnable tap, final Runnable longPress) {
            this.r = r;
            this.tap = tap;
            this.longPress = longPress;
        }
    }

    private final List<Hit> hits = new ArrayList<>();

    //turn banner
    private int bannerTurn = -1;
    private long bannerStart;
    private boolean bannerMine;

    EmeraldArenaBoard(final MatchScreen screen) {
        this.screen = screen;
    }

    // ---- when it's used ----

    /** Adventure fights and online Adventure duels, sideways, two players, unless switched off. */
    public static boolean isWanted(final int players) {
        try {
            if (players != 2 || !Forge.isLandscapeMode()) {
                return false;
            }
            if (!Forge.isMobileAdventureMode && !AdventureDuel.isActive()) {
                return false;
            }
            return !new File(ForgeConstants.USER_DIR, OFF_FILE).exists();
        } catch (final Exception e) {
            return false;
        }
    }

    public static boolean isOff() {
        return new File(ForgeConstants.USER_DIR, OFF_FILE).exists();
    }

    /** Settings switch. */
    public static void setOff(final boolean off) {
        try {
            final File f = new File(ForgeConstants.USER_DIR, OFF_FILE);
            if (off) {
                f.createNewFile();
            } else if (f.exists()) {
                f.delete();
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    // ---- drawing ----

    private float sw, sh, m; //screen width, height and margin
    private final EmeraldArenaFx fx = new EmeraldArenaFx();

    @Override
    public void draw(final Graphics g) {
        final GameView game = MatchController.instance.getGameView();
        sw = getWidth();
        sh = getHeight();
        m = sh * 0.02f;
        fx.setScale(sh);
        hits.clear();
        myTiles.clear();
        myTileCards.clear();
        drawPlaymat(g);
        if (game == null) {
            return;
        }
        final VPlayerPanel bottomPanel = screen.getBottomPlayerPanel(), topPanel = screen.getTopPlayerPanel();
        if (bottomPanel == null || topPanel == null) {
            return;
        }
        final PlayerView me = bottomPanel.getPlayer(), them = topPanel.getPlayer();
        try {
            final CombatView combat = game.getCombat();
            predictDeaths(combat);
            startMotion(game, me, them);
            drawOpponentHand(g, them);
            drawPiles(g, them, true);
            drawPiles(g, me, false);
            drawHistory(g);
            final Map<Integer, Rectangle> tiles = new LinkedHashMap<>();
            drawField(g, them, true, combat, tiles);
            drawField(g, me, false, combat, tiles);
            drawCombat(g, combat, tiles, me, them);
            drawStack(g, game);
            drawTargets(g, game, tiles, me, them);
            trackHits(g, game, tiles, me, them);
            drawPortrait(g, topPanel, true);
            drawPortrait(g, bottomPanel, false);
            drawManaPool(g, me);
            setupSmartPass();
            autoPay();
            drawPhaseLadder(g, game);
            drawFullControl(g);
            final boolean choice = drawPlayDrawChoice(g);
            if (!choice) {
                drawButtons(g, game, me);
                drawPrompt(g);
            }
            drawHand(g, me);
            drawLife(g, them, true);
            drawLife(g, me, false);
            drawMotion(g, tiles);
            drawFloaters(g);
            fx.draw(g);
            drawTimer(g, game, me);
            drawTurnBanner(g, game, me);
            drawGear(g);
            drawToast(g);
            drawDragged(g);
            drawZonePanel(g);
            drawIntro(g, game, bottomPanel, them);
            endMotion(tiles);
            applyDropTarget(game);
            EmeraldArenaChooser.draw(g, sw, sh);
            EmeraldArenaAsk.draw(g, sw, sh);
            EmeraldArenaMenu.draw(g, sw, sh);
            EmeraldArenaInspect.draw(g, sw, sh);
        } catch (final Exception e) {
            e.printStackTrace(); //never take the match down with a drawing problem
        }
        Gdx.graphics.requestRendering(); //glows and banners move
    }

    // ---- notices: Forge's little rule messages ("can't be blocked with 1 creature") as an Arena toast ----
    private static volatile String toastText;
    private static volatile long toastAt;

    /** Shows a short notice over the board. @return false when the Arena board isn't showing (Forge's box is used) */
    public static boolean toast(final String message) {
        final MatchScreen view = MatchController.getView();
        if (view == null || !view.isArena() || message == null || message.isEmpty() || message.length() > 300) {
            return false;
        }
        toastText = message.replaceAll("\\(\\d+\\)", "").replaceAll("\\s+", " ").trim();
        toastAt = System.currentTimeMillis();
        Gdx.graphics.requestRendering();
        return true;
    }

    private void drawToast(final Graphics g) {
        final String text = toastText;
        final long age = System.currentTimeMillis() - toastAt;
        if (text == null || age > 3500L) {
            return;
        }
        final float a = age < 200L ? age / 200f : age > 3000L ? (3500L - age) / 500f : 1f;
        final FSkinFont f = FSkinFont.get(12);
        final float tw = Math.min(sw * 0.5f, f.getBounds(text).width + sh * 0.08f);
        final float th = sh * 0.075f * (f.getBounds(text).width + sh * 0.08f > sw * 0.5f ? 1.6f : 1f);
        final float x = sw / 2f - tw / 2f, y = sh * 0.36f - th / 2f;
        pill(g, false, 0.55f, 0.08f, 0.06f, 0.92f * a, x, y, tw, th);
        pill(g, true, 1f, 0.7f, 0.6f, 0.8f * a, x, y, tw, th);
        g.drawText(text, f, new Color(1f, 1f, 1f, a), x + sh * 0.03f, y, tw - sh * 0.06f, th, true, Align.center, true);
    }

    private static float now() {
        return (System.nanoTime() / 1_000_000L % 10_000_000L) / 1000f;
    }

    // ---- playmat ----

    private void drawPlaymat(final Graphics g) {
        g.fillRect(INK, 0, 0, sw, sh);
        final FImage bg = screen.arenaBackground();
        if (bg != null && bg.getWidth() > 0 && bg.getHeight() > 0) {
            final float scale = Math.max(sw / bg.getWidth(), sh / bg.getHeight());
            final float w = bg.getWidth() * scale, h = bg.getHeight() * scale;
            g.drawImage(bg, (sw - w) / 2f, (sh - h) / 2f, w, h);
        }
        //soft shade at the top and bottom so the hands and badges read, and a faint line between the two sides
        g.fillGradientRect(new Color(0f, 0f, 0f, 0.55f), new Color(0f, 0f, 0f, 0f), true, 0, 0, sw, sh * 0.16f);
        g.fillGradientRect(new Color(0f, 0f, 0f, 0f), new Color(0f, 0f, 0f, 0.6f), true, 0, sh * 0.78f, sw, sh * 0.22f);
        g.fillGradientRect(new Color(1f, 1f, 1f, 0f), new Color(1f, 1f, 1f, 0.10f), false, sw * 0.12f, sh * 0.455f, sw * 0.38f, Math.max(1f, sh * 0.004f));
        g.fillGradientRect(new Color(1f, 1f, 1f, 0.10f), new Color(1f, 1f, 1f, 0f), false, sw * 0.5f, sh * 0.455f, sw * 0.38f, Math.max(1f, sh * 0.004f));
    }

    // ---- hands ----

    private void drawOpponentHand(final Graphics g, final PlayerView p) {
        final int n = p.getZoneSize(ZoneType.Hand);
        if (n <= 0) {
            return;
        }
        final FImage sleeve = MatchController.getPlayerSleeve(p);
        final float ch = sh * 0.15f, cw = ch * 0.716f;
        final float step = Math.min(cw * 0.55f, sw * 0.24f / Math.max(1, n));
        final float x0 = sw * 0.275f - (step * (n - 1) + cw) / 2f;
        final float y = -ch * 0.45f;
        for (int i = 0; i < n; i++) {
            final float x = x0 + i * step;
            final float angle = (i - (n - 1) / 2f) * -3f;
            g.startRotateTransform(x + cw / 2f, y, angle);
            if (sleeve != null) {
                g.drawImage(sleeve, x, y, cw, ch);
            } else {
                g.fillRoundRect(new Color(0.15f, 0.2f, 0.35f, 1f), x, y, cw, ch, cw * 0.06f);
            }
            g.drawRoundRect(Math.max(1f, ch * 0.01f), new Color(0f, 0f, 0f, 0.6f), x, y, cw, ch, cw * 0.06f);
            g.endTransform();
        }
        final Rectangle r = new Rectangle(x0, 0, step * (n - 1) + cw, ch * 0.55f);
        hits.add(new Hit(r, () -> openPile("Opponent Hand", p, ZoneType.Hand), null));
    }

    private int liftedCard = -1;
    /** Your hand last frame (null at the start of a game), and cards sliding in from the library. */
    private java.util.Set<Integer> prevMyHand;
    private final Map<Integer, Long> drawSlides = new java.util.HashMap<>();

    private void drawHand(final Graphics g, final PlayerView p) {
        handRects.clear();
        handCards.clear();
        final List<CardView> cards = new ArrayList<>(p.getCards(ZoneType.Hand));
        final int n = cards.size();
        if (n == 0) {
            return;
        }
        final boolean mulligan = isMulligan();
        //Arena: a tight fan at rest (cards 0.286 of the screen tall, tops at 0.80); touch it and it spreads out and rises
        final boolean open = !mulligan && liftedCard != -1;
        final float ch = mulligan ? sh * 0.42f : sh * 0.286f, cw = ch * 0.716f;
        final float maxW = mulligan ? sw * 0.80f : open ? Math.min(sw * 0.58f, 2f * (buttonX() - sh * 0.02f - sw / 2f)) : sw * 0.30f;
        final float step = n == 1 ? 0f : Math.min(cw * (mulligan ? 1.06f : open ? 0.95f : 0.36f), (maxW - cw) / (n - 1));
        final float total = step * (n - 1) + cw;
        final float x0 = sw / 2f - total / 2f;
        final float baseY = mulligan ? sh * 0.30f : open ? sh * 0.67f : sh * 0.80f;
        final boolean selecting = MatchController.instance.isSelecting();
        //new cards in your hand slide in from your library, one after another
        final long nowMs = System.currentTimeMillis();
        if (prevMyHand != null && !mulligan) {
            int k = 0;
            for (final CardView c : cards) {
                if (!prevMyHand.contains(c.getId()) && !prevTiles.containsKey(c.getId()) && !drawSlides.containsKey(c.getId())) {
                    drawSlides.put(c.getId(), nowMs + k * 140L);
                    k++;
                }
            }
        }
        prevMyHand = new java.util.HashSet<>();
        for (final CardView c : cards) {
            prevMyHand.add(c.getId());
        }
        drawSlides.values().removeIf(t0 -> nowMs - t0 > 1500L);
        final Rectangle lib = pileRects.get("me|" + ZoneType.Library);
        for (int i = 0; i < n; i++) {
            final CardView c = cards.get(i);
            if (dragging && dragCard != null && dragFromHand && dragCard.getId() == c.getId()) {
                continue; //it follows the finger instead
            }
            final Long slide = drawSlides.get(c.getId());
            if (slide != null && lib != null) {
                final float t = (nowMs - slide) / 450f;
                if (t < 0f) {
                    continue; //waiting its turn
                }
                if (t < 1f) {
                    final float x = x0 + i * step, y = baseY;
                    final float u = ease(t);
                    final float rx = lib.x + (x - lib.x) * u, ry = lib.y + (y - lib.y) * u;
                    final float rw = lib.width + (cw - lib.width) * u, rh = lib.height + (ch - lib.height) * u;
                    glow(g, rx, ry, rw, rh, rw * 0.06f, new Color(1f, 1f, 1f, 0.6f * (1f - u)));
                    CardRenderer.drawCard(g, c, rx, ry, rw, rh, CardRenderer.CardStackPosition.Top);
                    continue;
                }
            }
            final boolean lifted = c.getId() == liftedCard;
            final float x = x0 + i * step;
            final float off = i - (n - 1) / 2f;
            final float angle = mulligan ? 0f : off * -2.2f;
            final float y = baseY + (mulligan ? 0f : Math.abs(off) * Math.abs(off) * sh * (open ? 0.003f : 0.004f)) - (lifted ? ch * 0.08f : 0f);
            final float scale = lifted ? 1.06f : 1f;
            final float w = cw * scale, h = ch * scale;
            final float dx = x - (w - cw) / 2f;
            g.startRotateTransform(dx + w / 2f, y + h, angle);
            final boolean sel = selecting && MatchController.instance.isSelectable(c);
            final boolean playable = !sel && !mulligan && isActionable(c);
            if (sel || playable) {
                glow(g, dx, y, w, h, w * 0.06f, sel ? GLOW : PLAYABLE);
            }
            CardRenderer.drawCard(g, c, dx, y, w, h, CardRenderer.CardStackPosition.Top);
            if (sel || playable) {
                g.drawRoundRect(Math.max(3f, h * 0.012f), sel ? GLOW : new Color(PLAYABLE.r, PLAYABLE.g, PLAYABLE.b, 0.8f), dx, y, w, h, w * 0.05f);
            }
            if (chosen(c)) { //picked in a choice (cards to put on the bottom, to discard...): dimmed with an orange edge and a tag
                g.fillRoundRect(new Color(0f, 0f, 0f, 0.45f), dx, y, w, h, w * 0.05f);
                g.drawRoundRect(Math.max(4f, h * 0.016f), ORANGE, dx, y, w, h, w * 0.05f);
                final String tag = chosenTag();
                final float th = h * 0.11f;
                pill(g, false, ORANGE.r, ORANGE.g, ORANGE.b, 1f, dx + w * 0.12f, y + h * 0.42f, w * 0.76f, th);
                g.drawText(tag, FSkinFont.forHeight(th * 0.5f), TEXT, dx + w * 0.12f, y + h * 0.42f, w * 0.76f, th, false, Align.center, true);
            }
            g.endTransform();
            final Rectangle r = new Rectangle(dx, Math.max(y, 0), i == n - 1 ? w : Math.max(step, 1f), mulligan ? h : sh - Math.max(y, 0));
            hits.add(new Hit(r, () -> tapHandCard(c), () -> zoom(cards, c)));
            handRects.put(c.getId(), r);
            handCards.put(c.getId(), c);
        }
        //Arena shows the card you're touching big on the right (where the stack sits)
        if (open) {
            for (final CardView c : cards) {
                if (c.getId() == liftedCard && MatchController.instance.getGameView() != null
                        && MatchController.instance.getGameView().getStack().isEmpty()) {
                    final float pch = sh * 0.564f, pcw = pch * 0.716f;
                    CardRenderer.drawCard(g, c, sw - sh * 0.056f - pcw, sh * 0.106f, pcw, pch, CardRenderer.CardStackPosition.Top);
                }
            }
        }
    }

    /** Mulligan time: Forge's prompt offers Keep. */
    private boolean isMulligan() {
        final GameView game = MatchController.instance.getGameView();
        if (game != null && game.isMulligan()) {
            return true;
        }
        final VPrompt prompt = screen.getActivePromptForArena();
        return prompt != null && prompt.getBtnOk().isEnabled() && prompt.getBtnOk().getText() != null
                && prompt.getBtnOk().getText().toLowerCase().contains("keep");
    }

    private static boolean chosen(final CardView c) {
        try {
            return MatchController.instance.isHighlighted(c);
        } catch (final RuntimeException e) {
            return false;
        }
    }

    /** What a picked hand card is picked for, from the prompt. */
    private String chosenTag() {
        final VPrompt prompt = screen.getActivePromptForArena();
        final String m = prompt == null ? "" : String.valueOf(prompt.getMessage()).toLowerCase();
        if (m.contains("bottom")) {
            return "Bottom";
        }
        if (m.contains("discard")) {
            return "Discard";
        }
        if (m.contains("exile")) {
            return "Exile";
        }
        return "Chosen";
    }

    /** First tap lifts a card so you can read it; a tap on the lifted card plays it. */
    private void tapHandCard(final CardView c) {
        if (MatchController.instance.isSelecting() || c.getId() == liftedCard || isMulligan()) { //choosing (or the mulligan bottom pick): one tap
            liftedCard = -1;
            if (!MatchController.instance.isSelecting()) { //casting by tapping: no target left over from an earlier drag
                dropTargetCard = null;
                dropTargetPlayer = null;
                dropSourceName = null;
            }
            select(c);
            return;
        }
        liftedCard = c.getId();
    }

    // ---- libraries and graveyards ----

    private void drawPiles(final Graphics g, final PlayerView p, final boolean top) {
        //Arena: your graveyard and library sit right of your picture, partly off the bottom edge;
        //theirs sit small along the top edge, partly off the top
        final float pw = top ? sh * 0.09f : sh * 0.126f, ph = pw / 0.716f;
        final float y = top ? -ph * 0.33f : sh * 0.84f;
        final float libX = top ? sw * 0.644f : sh * 0.375f;
        final float graveX = top ? libX + pw + sh * 0.012f : sh * 0.28f;
        final String side = top ? "them|" : "me|";
        //graveyard (under the library on your side)
        final List<CardView> grave = new ArrayList<>(p.getCards(ZoneType.Graveyard));
        pileRects.put(side + ZoneType.Graveyard, new Rectangle(graveX, y, pw, ph));
        final float visTop = Math.max(0f, y), visH = top ? y + ph : sh - y;
        if (!grave.isEmpty()) {
            final CardView topCard = grave.get(grave.size() - 1);
            CardRenderer.drawCard(g, topCard, graveX, y, pw, ph, CardRenderer.CardStackPosition.Top);
            count(g, grave.size(), graveX + pw * 0.5f, top ? y + ph - sh * 0.03f : y + sh * 0.03f);
            hits.add(new Hit(new Rectangle(graveX, visTop, top ? pw : sh * 0.375f - graveX, visH), () -> openZone((top ? "Opponent Graveyard" : "Graveyard"), grave), () -> zoom(grave, topCard)));
        } else {
            g.drawRoundRect(Math.max(1f, ph * 0.015f), new Color(1f, 1f, 1f, 0.18f), graveX, y, pw, ph, pw * 0.08f);
        }
        //library
        final int lib = p.getZoneSize(ZoneType.Library);
        final FImage sleeve = MatchController.getPlayerSleeve(p);
        for (int k = Math.min(3, lib) - 1; k >= 0; k--) {
            final float o = k * ph * 0.02f;
            if (sleeve != null) {
                g.drawImage(sleeve, libX + o, y - o, pw, ph);
            } else {
                g.fillRoundRect(new Color(0.15f, 0.2f, 0.35f, 1f), libX + o, y - o, pw, ph, pw * 0.06f);
            }
            g.drawRoundRect(Math.max(1f, ph * 0.008f), new Color(0f, 0f, 0f, 0.6f), libX + o, y - o, pw, ph, pw * 0.06f);
        }
        count(g, lib, libX + pw * 0.5f, top ? y + ph - sh * 0.03f : y + sh * 0.03f);
        pileRects.put(side + ZoneType.Library, new Rectangle(libX, y, pw, ph));
        hits.add(new Hit(new Rectangle(libX, visTop, pw, visH), () -> openPile(top ? "Opponent Library" : "Library", p, ZoneType.Library), null));
        //exile and command zone, when there are any, carry on to the right
        float ex = libX + pw + sh * 0.012f + (top ? pw + sh * 0.012f : 0f);
        pileRects.put(side + ZoneType.Exile, new Rectangle(ex, y, pw, ph));
        final List<CardView> exile = new ArrayList<>(p.getCards(ZoneType.Exile));
        if (!exile.isEmpty()) {
            final CardView topCard = exile.get(exile.size() - 1);
            g.setAlphaComposite(0.75f);
            CardRenderer.drawCard(g, topCard, ex, y, pw, ph, CardRenderer.CardStackPosition.Top);
            g.resetAlphaComposite();
            g.drawRoundRect(Math.max(1f, ph * 0.02f), new Color(0.75f, 0.55f, 1f, 0.9f), ex, y, pw, ph, pw * 0.08f);
            count(g, exile.size(), ex + pw * 0.5f, top ? y + ph - sh * 0.03f : y + sh * 0.03f);
            hits.add(new Hit(new Rectangle(ex, visTop, pw, visH), () -> openZone((top ? "Opponent Exile" : "Exile"), exile), () -> zoom(exile, topCard)));
            ex += pw + sh * 0.012f;
        }
        final List<CardView> command = new ArrayList<>(p.getCards(ZoneType.Command));
        if (!command.isEmpty()) {
            final CardView first = command.get(0);
            CardRenderer.drawCard(g, first, ex, y, pw, ph, CardRenderer.CardStackPosition.Top);
            if (command.size() > 1) {
                count(g, command.size(), ex + pw * 0.5f, top ? y + ph - sh * 0.03f : y + sh * 0.03f);
            }
            hits.add(new Hit(new Rectangle(ex, visTop, pw, visH), () -> select(first), () -> zoom(command, first)));
            ex += pw + sh * 0.012f;
        }
        if (!top) {
            pilesRight = ex;
        }
    }

    /** Where your piles end, so the mana pool sits after them. */
    private float pilesRight;

    private void count(final Graphics g, final int n, final float cx, final float cy) {
        final FSkinFont f = FSkinFont.get(11);
        final String s = String.valueOf(n);
        final float w = Math.max(f.getBounds(s).width + sh * 0.02f, sh * 0.035f), h = sh * 0.032f;
        pill(g, false, 0f, 0f, 0f, 0.75f, cx - w / 2f, cy - h / 2f, w, h);
        g.drawText(s, f, TEXT, cx - w / 2f, cy - h / 2f, w, h, false, Align.center, true);
    }

    // ---- battlefield ----

    private static boolean backRow(final CardView c) {
        final CardView.CardStateView s = c.getCurrentState();
        return !s.isCreature() && !s.isPlaneswalker() && !s.isBattle();
    }

    private void drawField(final Graphics g, final PlayerView p, final boolean top, final CombatView combat,
                           final Map<Integer, Rectangle> tiles) {
        final List<CardView> front = new ArrayList<>(), lands = new ArrayList<>(), others = new ArrayList<>();
        final Map<Integer, List<CardView>> attached = new LinkedHashMap<>();
        for (final CardView c : p.getCards(ZoneType.Battlefield)) {
            final CardView host = c.getAttachedTo();
            if (host != null && host.getZone() == ZoneType.Battlefield) {
                attached.computeIfAbsent(host.getId(), k -> new ArrayList<>()).add(c);
                continue;
            }
            if (!backRow(c)) {
                front.add(c);
            } else if (c.getCurrentState().isLand()) {
                lands.add(c);
            } else {
                others.add(c);
            }
        }
        //sizes and rows measured from Arena on a phone; their side is a little smaller (the board is seen at an angle)
        final float fth = top ? sh * 0.130f : sh * 0.148f, ftw = top ? sh * 0.165f : sh * 0.175f; //creatures
        final float th = top ? sh * 0.108f : sh * 0.140f, tw = top ? sh * 0.150f : sh * 0.168f; //lands and others
        final float frontY = top ? sh * 0.268f : sh * 0.49f;
        final float backY = top ? sh * 0.131f : sh * 0.662f;
        final float left = top ? sw * 0.10f : sw * 0.12f, right = sw * 0.80f;
        //front row: centred; identical creatures and tokens stack up with a count, like Arena
        stacks.clear();
        final List<CardView> frontShown = stackIdentical(front, attached, combat);
        drawRow(g, frontShown, attached, sw / 2f, frontY, fth, ftw, sw * 0.60f, top, combat, tiles, true);
        //back row: lands grouped by name on the left, other permanents on the right
        final List<List<CardView>> groups = groupLands(lands);
        float x = left;
        final float maxLandW = (right - left) * (others.isEmpty() ? 1f : 0.62f);
        float landSlot = tw + sh * 0.012f;
        final float need = groups.size() * landSlot;
        if (need > maxLandW) {
            landSlot = maxLandW / groups.size();
        }
        final float k = Math.min(1f, landSlot / (tw + sh * 0.012f));
        final float lth = th * k;
        final float ltw = tw * k / 0.86f; //drawLandStack draws 0.86 of the width it's given
        for (final List<CardView> grp : groups) {
            drawLandStack(g, grp, x, backY + (th - lth), ltw, lth, top, tiles);
            x += landSlot;
        }
        if (!others.isEmpty()) {
            final float ow = (right - left) * 0.36f;
            drawRow(g, others, attached, right - ow / 2f, backY, th, tw, ow, top, combat, tiles, false);
        }
    }

    /** The other cards stacked under a shown one, by the shown card's id. */
    private final Map<Integer, List<CardView>> stacks = new java.util.HashMap<>();

    private List<CardView> stackIdentical(final List<CardView> cards, final Map<Integer, List<CardView>> attached, final CombatView combat) {
        final Map<String, List<CardView>> groups = new LinkedHashMap<>();
        for (final CardView c : cards) {
            final CardView.CardStateView st = c.getCurrentState();
            final boolean same = (c.getCounters() == null || c.getCounters().isEmpty()) && c.getDamage() == 0
                    && !attached.containsKey(c.getId()) && (combat == null || (!combat.isAttacking(c) && !blocking(combat, c)));
            final String key = same ? st.getName() + "|" + c.isTapped() + "|" + st.getPower() + "/" + st.getToughness()
                    + "|" + c.isToken() + "|" + c.isSick() : "#" + c.getId();
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(c);
        }
        final List<CardView> shown = new ArrayList<>();
        for (final List<CardView> grp : groups.values()) {
            shown.add(grp.get(0));
            if (grp.size() > 1) {
                stacks.put(grp.get(0).getId(), grp);
            }
        }
        return shown;
    }

    /** The card a tap on a stack should pick: the first one the game can use right now. */
    private static CardView pickFromStack(final List<CardView> grp) {
        if (MatchController.instance.isSelecting()) {
            for (final CardView c : grp) {
                if (MatchController.instance.isSelectable(c)) {
                    return c;
                }
            }
        }
        return grp.get(0);
    }

    private static List<List<CardView>> groupLands(final List<CardView> lands) {
        final Map<String, List<CardView>> groups = new LinkedHashMap<>();
        for (final CardView c : lands) {
            final boolean plain = (c.getCounters() == null || c.getCounters().isEmpty()) && c.getDamage() == 0;
            final String key = plain ? c.getCurrentState().getName() + "|" + c.isTapped() : "#" + c.getId();
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(c);
        }
        return new ArrayList<>(groups.values());
    }

    private void drawLandStack(final Graphics g, final List<CardView> grp, final float x, final float y, final float tw,
                               final float th, final boolean top, final Map<Integer, Rectangle> tiles) {
        final int shown = Math.min(4, grp.size());
        final float off = th * 0.07f;
        for (int k = shown - 1; k >= 0; k--) {
            final CardView c = grp.get(k);
            final float yy = y - k * off;
            drawTile(g, c, x, yy, tw * 0.86f, th, false, false, top);
            tiles.put(c.getId(), new Rectangle(x, yy, tw * 0.86f, th));
        }
        if (grp.size() > 1) {
            count(g, grp.size(), x + tw * 0.86f - sh * 0.02f, y + sh * 0.02f);
        }
        final CardView first = grp.get(0);
        hits.add(new Hit(new Rectangle(x, y - (shown - 1) * off, tw * 0.86f, th + (shown - 1) * off),
                () -> select(first), () -> zoom(grp, first)));
    }

    private void drawRow(final Graphics g, final List<CardView> cards, final Map<Integer, List<CardView>> attached,
                         final float centerX, final float y, float th, float tw, final float maxW, final boolean top,
                         final CombatView combat, final Map<Integer, Rectangle> tiles, final boolean frontRow) {
        if (cards.isEmpty()) {
            return;
        }
        final float gap = th * 0.10f;
        float need = 0;
        for (final CardView c : cards) {
            need += slotWidth(c, tw, th) + gap;
        }
        if (need > maxW) { //shrink to fit
            final float k = maxW / need;
            th *= k;
            tw *= k;
            need = maxW;
        }
        float x = centerX - (need - gap) / 2f;
        for (final CardView c : cards) {
            final float slot = slotWidth(c, tw, th);
            final boolean attacking = combat != null && combat.isAttacking(c);
            final boolean blocking = combat != null && blocking(combat, c);
            //attackers step toward the other side
            final float push = attacking ? (top ? th * 0.30f : -th * 0.30f) : 0f;
            float tx = x + (slot - tw) / 2f, ty = y + push;
            final float[] lo = (attacking || blocking) ? lungeOffset(c.getId(), tx + tw / 2f, ty + th / 2f) : null;
            if (lo != null) {
                tx += lo[0];
                ty += lo[1];
            }
            //attachments peek out behind
            final List<CardView> att = attached.get(c.getId());
            if (att != null) {
                for (int k = att.size() - 1; k >= 0; k--) {
                    final CardView a = att.get(k);
                    final float o = (k + 1) * th * 0.14f;
                    drawTile(g, a, tx - o * 0.5f, ty - o, tw, th, false, false, top);
                    final float ax = tx - o * 0.5f, ay = ty - o;
                    hits.add(new Hit(new Rectangle(ax, ay, tw, o), () -> select(a), () -> zoom(att, a)));
                }
            }
            final List<CardView> stack = frontRow ? stacks.get(c.getId()) : null;
            if (stack != null) { //the rest of the stack peeks out behind, up and to the right
                for (int k = Math.min(3, stack.size() - 1); k >= 1; k--) {
                    final float o = k * th * 0.06f;
                    drawTile(g, stack.get(k), tx + o, ty - o, tw, th, false, false, top);
                    tiles.put(stack.get(k).getId(), new Rectangle(tx + o, ty - o, tw, th));
                }
            }
            drawTile(g, c, tx, ty, tw, th, attacking, blocking, top);
            final Rectangle r = c.isTapped()
                    ? new Rectangle(tx + (tw - th) / 2f, ty + (th - tw) / 2f, th, tw) : new Rectangle(tx, ty, tw, th);
            tiles.put(c.getId(), r);
            if (stack != null) {
                count(g, stack.size(), r.x + r.width - sh * 0.015f, r.y + sh * 0.015f);
                hits.add(new Hit(r, () -> select(pickFromStack(stack)), () -> zoom(stack, c)));
            } else {
                hits.add(new Hit(r, () -> select(c), () -> zoom(cards, c)));
            }
            if (!top) {
                myTiles.put(c.getId(), r);
                myTileCards.put(c.getId(), c);
            }
            x += slot + gap;
        }
    }

    private static float slotWidth(final CardView c, final float tw, final float th) {
        return c.isTapped() ? Math.max(tw, th) : tw;
    }

    private static Color rimFor(final CardView c) {
        try {
            final ColorSet cs = c.getCurrentState().getColors();
            if (cs.isMulticolor()) {
                return new Color(0.85f, 0.70f, 0.30f, 1f);
            }
            if (cs.isColorless()) {
                return new Color(0.55f, 0.58f, 0.62f, 1f);
            }
            if (cs.hasWhite()) {
                return new Color(0.92f, 0.88f, 0.72f, 1f);
            }
            if (cs.hasBlue()) {
                return new Color(0.25f, 0.55f, 0.95f, 1f);
            }
            if (cs.hasBlack()) {
                return new Color(0.42f, 0.36f, 0.48f, 1f);
            }
            if (cs.hasRed()) {
                return new Color(0.92f, 0.32f, 0.22f, 1f);
            }
            if (cs.hasGreen()) {
                return new Color(0.25f, 0.70f, 0.38f, 1f);
            }
        } catch (final Exception ignored) {
            //no colours
        }
        return new Color(0.55f, 0.58f, 0.62f, 1f);
    }

    /** One permanent as an Arena tile: name strip, picture, power/toughness badge, counters; tapped ones turned sideways. */
    private void drawTile(final Graphics g, final CardView c, final float x, final float y, final float w, final float h,
                          final boolean attacking, final boolean blocking, final boolean top) {
        if (hiddenTiles.contains(c.getId())) {
            return; //still flying in
        }
        final boolean tapped = c.isTapped();
        final float cx = x + w / 2f, cy = y + h / 2f;
        if (tapped) {
            g.startRotateTransform(cx, cy, top ? -90f : 90f);
        }
        final float r = h * 0.07f;
        final boolean selectable = MatchController.instance.isSelecting() && MatchController.instance.isSelectable(c);
        final Color ring = selectable ? GLOW : attacking ? ORANGE : blocking ? new Color(0.45f, 0.65f, 1f, 1f)
                : isActionable(c) ? PLAYABLE : null;
        if (ring != null) {
            glow(g, x, y, w, h, r, ring);
        }
        //shadow, frame, rim in the card's colours
        g.fillRoundRect(new Color(0f, 0f, 0f, 0.45f), x + h * 0.025f, y + h * 0.04f, w, h, r);
        g.fillRoundRect(new Color(0.10f, 0.11f, 0.13f, 1f), x, y, w, h, r);
        final float pad = h * 0.035f;
        final float nameH = h * 0.15f;
        //picture
        final float ax = x + pad, ay = y + pad + nameH, aw = w - pad * 2f, ah = h - pad * 2f - nameH;
        boolean drewArt = false;
        if (!c.isFaceDown()) {
            try {
                final FImageComplex art = CardRenderer.getCardArt(c);
                if (art != null && art.getTexture() != null) {
                    drawCover(g, art, ax, ay, aw, ah);
                    drewArt = true;
                }
            } catch (final Exception ignored) {
                //no art yet
            }
        }
        if (!drewArt) {
            g.startClip(ax, ay, aw, ah);
            CardRenderer.drawCard(g, c, ax - aw * 0.12f, ay - ah * 0.28f, aw * 1.24f, aw * 1.24f / 0.716f, CardRenderer.CardStackPosition.Top);
            g.endClip();
        }
        //name strip
        g.fillRoundRect(new Color(0.86f, 0.87f, 0.85f, 0.95f), x + pad, y + pad, w - pad * 2f, nameH, nameH * 0.25f);
        final FSkinFont nameFont = FSkinFont.forHeight(nameH * 0.62f);
        g.drawText(c.isFaceDown() ? "Face-down" : c.getCurrentState().getName(), nameFont, INK, x + pad * 2f, y + pad, w - pad * 4f, nameH, false, Align.left, true);
        g.drawRoundRect(Math.max(1f, h * 0.025f), rimFor(c), x, y, w, h, r);
        if (ring != null) { //over the rim, so it reads at a glance
            final float pulse = 0.6f + 0.4f * (float) Math.sin(now() * 4f);
            g.drawRoundRect(Math.max(3f, h * 0.045f), new Color(ring.r, ring.g, ring.b, ring == PLAYABLE ? 0.7f : 0.7f + 0.3f * pulse), x, y, w, h, r);
        }
        //power / toughness, or loyalty / defense
        final CardView.CardStateView s = c.getCurrentState();
        String badge = null;
        Color badgeText = INK;
        if (s.isCreature()) {
            final int toughLeft = s.getToughness() - c.getDamage();
            badge = s.getPower() + "/" + toughLeft;
            if (c.getDamage() > 0) {
                badgeText = new Color(0.8f, 0.1f, 0.1f, 1f);
            }
        } else if (s.isPlaneswalker()) {
            badge = s.getLoyalty();
        } else if (s.isBattle()) {
            badge = s.getDefense();
        }
        if (badge != null && !badge.isEmpty() && s.isPlaneswalker()) { //Arena: loyalty on a shield at the bottom
            final float bs = h * 0.30f, bx = x + w / 2f - bs / 2f, by = y + h - bs * 0.85f;
            g.fillRoundRect(new Color(0f, 0f, 0f, 0.6f), bx - bs * 0.06f, by - bs * 0.06f, bs * 1.12f, bs * 0.74f, bs * 0.16f);
            g.fillTriangle(new Color(0f, 0f, 0f, 0.6f), bx - bs * 0.06f, by + bs * 0.6f, bx + bs * 1.06f, by + bs * 0.6f, bx + bs / 2f, by + bs * 0.98f);
            g.fillRoundRect(new Color(0.16f, 0.16f, 0.18f, 1f), bx, by, bs, bs * 0.66f, bs * 0.14f);
            g.fillTriangle(new Color(0.16f, 0.16f, 0.18f, 1f), bx, by + bs * 0.62f, bx + bs, by + bs * 0.62f, bx + bs / 2f, by + bs * 0.92f);
            g.drawText(badge, FSkinFont.forHeight(bs * 0.42f), TEXT, bx, by, bs, bs * 0.7f, false, Align.center, true);
            badge = null;
        }
        if (badge != null && !badge.isEmpty()) {
            final FSkinFont bf = FSkinFont.forHeight(h * 0.15f);
            final float bw = Math.max(bf.getBounds(badge).width + h * 0.10f, h * 0.36f), bh = h * 0.20f;
            final float bx = x + w - bw - pad * 1.5f, by = y + h - bh - pad * 1.5f;
            g.fillRoundRect(new Color(0.20f, 0.22f, 0.25f, 0.95f), bx - h * 0.012f, by - h * 0.012f, bw + h * 0.024f, bh + h * 0.024f, bh * 0.3f);
            g.fillRoundRect(new Color(0.90f, 0.91f, 0.90f, 1f), bx, by, bw, bh, bh * 0.25f);
            g.drawText(badge, bf, badgeText, bx, by, bw, bh, false, Align.center, true);
        }
        //counters: the biggest kind, as a bubble on the top-right corner
        final Multiset<CounterType> counters = c.getCounters();
        if (counters != null && !counters.isEmpty() && counterBubble(counters) > 0) {
            final int best = counterBubble(counters);
            final float rr = h * 0.12f;
            final float bx = x + w - rr * 0.6f, by = y + nameH + rr * 0.4f;
            g.fillCircle(new Color(0.18f, 0.32f, 0.85f, 1f), bx, by, rr);
            g.drawCircle(Math.max(1f, h * 0.015f), new Color(1f, 1f, 1f, 0.85f), bx, by, rr);
            g.drawText(String.valueOf(best), FSkinFont.forHeight(rr * 1.1f), TEXT, bx - rr, by - rr, rr * 2f, rr * 2f, false, Align.center, true);
        }
        //Arena's auto-pay preview: the lands Auto is about to tap light up gold
        if (!tapped && autoTapPreview(c)) {
            final float pulse = 0.55f + 0.45f * (float) Math.sin(now() * 6f);
            g.fillRoundRect(new Color(1f, 0.85f, 0.35f, 0.18f + 0.12f * pulse), x, y, w, h, r);
            g.drawRoundRect(Math.max(3f, h * 0.05f), new Color(1f, 0.85f, 0.35f, 0.7f + 0.3f * pulse), x, y, w, h, r);
        }
        //lethal warning: this creature dies if combat goes the way it's set up
        if (doomed.contains(c.getId())) {
            final float pulse = 0.5f + 0.5f * (float) Math.sin(now() * 5f);
            g.fillRoundRect(new Color(0.85f, 0.05f, 0.05f, 0.22f + 0.14f * pulse), x, y, w, h, r);
            g.drawRoundRect(Math.max(2f, h * 0.035f), new Color(1f, 0.15f, 0.12f, 0.75f + 0.25f * pulse), x, y, w, h, r);
            drawSkull(g, x + w / 2f, y + h * 0.52f, h * 0.17f);
        }
        if (tapped) {
            g.fillRoundRect(new Color(0f, 0f, 0f, 0.22f), x, y, w, h, r);
            g.endTransform();
        }
    }

    /** An attacker's blockers: the declared ones, or while you're still choosing, the ones you've picked so far. */
    private static forge.util.collect.FCollection<CardView> blockersOf(final CombatView combat, final CardView attacker) {
        final forge.util.collect.FCollection<CardView> b = combat.getBlockers(attacker);
        if (b != null && !b.isEmpty()) {
            return b;
        }
        return combat.getPlannedBlockers(attacker);
    }

    private static boolean blocking(final CombatView combat, final CardView c) {
        if (combat.isBlocking(c)) {
            return true;
        }
        for (final CardView a : combat.getAttackers()) {
            final forge.util.collect.FCollection<CardView> b = combat.getPlannedBlockers(a);
            if (b != null && b.contains(c)) {
                return true;
            }
        }
        return false;
    }

    /** A little skull, Arena's "this dies" mark. */
    private static void drawSkull(final Graphics g, final float cx, final float cy, final float s) {
        final Color bone = new Color(0.96f, 0.94f, 0.90f, 0.95f), hole = new Color(0.12f, 0.02f, 0.02f, 1f);
        g.fillCircle(new Color(0f, 0f, 0f, 0.45f), cx, cy + s * 0.08f, s * 1.08f);
        g.fillCircle(bone, cx, cy - s * 0.12f, s * 0.82f);
        g.fillRoundRect(bone, cx - s * 0.48f, cy + s * 0.25f, s * 0.96f, s * 0.55f, s * 0.15f);
        g.fillCircle(hole, cx - s * 0.32f, cy - s * 0.05f, s * 0.22f);
        g.fillCircle(hole, cx + s * 0.32f, cy - s * 0.05f, s * 0.22f);
        g.fillTriangle(hole, cx, cy + s * 0.12f, cx - s * 0.1f, cy + s * 0.3f, cx + s * 0.1f, cy + s * 0.3f);
        for (int k = -1; k <= 1; k++) {
            g.fillRect(hole, cx + k * s * 0.22f - s * 0.04f, cy + s * 0.5f, s * 0.08f, s * 0.26f);
        }
    }

    /** Whether Auto would tap this card right now (Forge's own auto-tap plan). */
    private static boolean autoTapPreview(final CardView c) {
        try {
            return MatchController.instance.getActionableStrength(c) >= 2;
        } catch (final RuntimeException e) {
            return false;
        }
    }

    /** The creatures that die if combat goes the way it's set up now, for the skull. */
    private final java.util.Set<Integer> doomed = new java.util.HashSet<>();

    //Forge's own combat predictor (the AI's), run on the game side: reads every card's real effects
    private volatile java.util.Set<Integer> doomedReal;
    private volatile String doomedKey, doomedRealKey;
    private volatile boolean doomedBusy;

    private void predictDeathsReal(final GameView gv, final CombatView combat, final String key) {
        final forge.game.Game game = gv == null ? null : gv.getGame();
        if (game == null || key.equals(doomedKey) || doomedBusy) {
            return; //online (no game here), already worked out, or still working
        }
        doomedBusy = true;
        doomedKey = key;
        ThreadUtil.invokeInGameThread(() -> {
            final java.util.Set<Integer> out = new java.util.HashSet<>();
            try {
                final forge.game.combat.Combat c = game.getCombat();
                if (c != null) {
                    for (final forge.game.card.Card a : new java.util.ArrayList<>(c.getAttackers())) {
                        final java.util.List<forge.game.card.Card> bl = c.getBlockers(a);
                        if (bl == null || bl.isEmpty()) {
                            continue;
                        }
                        if (forge.ai.ComputerUtilCombat.attackerWouldBeDestroyed(a.getController(), a, c)) {
                            out.add(a.getId());
                        }
                        for (final forge.game.card.Card b : new java.util.ArrayList<>(bl)) {
                            if (forge.ai.ComputerUtilCombat.blockerWouldBeDestroyed(b.getController(), b, c)) {
                                out.add(b.getId());
                            }
                        }
                    }
                }
                doomedReal = out;
                doomedRealKey = key;
            } catch (final RuntimeException e) {
                doomedReal = null;
                doomedRealKey = null;
            } finally {
                doomedBusy = false;
                Gdx.graphics.requestRendering();
            }
        });
    }

    private void predictDeaths(final CombatView combat) {
        doomed.clear();
        if (combat == null) {
            return;
        }
        //what's blocking what right now: Forge's predictor works on this, and our own guess is the fallback
        final StringBuilder sig = new StringBuilder();
        try {
            for (final CardView a : combat.getAttackers()) {
                sig.append(a.getId()).append(':');
                final forge.util.collect.FCollection<CardView> b = blockersOf(combat, a);
                if (b != null) {
                    for (final CardView x : b) {
                        sig.append(x.getId()).append('=').append(x.getCurrentState().getPower()).append('/').append(x.getCurrentState().getToughness()).append(',');
                    }
                }
                sig.append(a.getCurrentState().getPower()).append('/').append(a.getCurrentState().getToughness()).append(';');
            }
        } catch (final RuntimeException e) {
            //view changing under us: next frame
        }
        final String key = sig.toString();
        predictDeathsReal(MatchController.instance.getGameView(), combat, key);
        if (key.equals(doomedRealKey) && doomedReal != null) {
            doomed.addAll(doomedReal);
            return;
        }
        try {
            for (final CardView a : combat.getAttackers()) {
                final forge.util.collect.FCollection<CardView> bl = blockersOf(combat, a);
                if (bl == null || bl.isEmpty()) {
                    continue;
                }
                final CardView.CardStateView as = a.getCurrentState();
                final boolean aFirst = strikesFirst(as);
                //the attacker's damage, lethal to each blocker in order
                final java.util.Set<Integer> blockersDie = new java.util.HashSet<>();
                int left = Math.max(0, as.getPower());
                final boolean aTouch = as.hasDeathtouch();
                for (final CardView b : bl) {
                    final int need = aTouch ? 1 : Math.max(1, b.getLethalDamage());
                    final int d = Math.min(left, need);
                    if (d > 0 && dies(b, d, aTouch)) {
                        blockersDie.add(b.getId());
                    }
                    left -= d;
                    if (left <= 0) {
                        break;
                    }
                }
                //the blockers' damage to the attacker (a first striker kills normal blockers before they hit back)
                int toA = 0, firstToA = 0;
                boolean touchA = false, firstTouchA = false;
                for (final CardView b : bl) {
                    final CardView.CardStateView bs = b.getCurrentState();
                    final int p = Math.max(0, bs.getPower());
                    if (aFirst && !strikesFirst(bs) && blockersDie.contains(b.getId())) {
                        continue;
                    }
                    toA += p;
                    touchA |= p > 0 && bs.hasDeathtouch();
                    if (strikesFirst(bs)) {
                        firstToA += p;
                        firstTouchA |= p > 0 && bs.hasDeathtouch();
                    }
                }
                final boolean attackerDies = dies(a, toA, touchA);
                if (attackerDies) {
                    doomed.add(a.getId());
                }
                //killed by first strike before it deals damage: the blockers live
                if (!aFirst && dies(a, firstToA, firstTouchA)) {
                    blockersDie.clear();
                }
                doomed.addAll(blockersDie);
            }
        } catch (final RuntimeException e) {
            doomed.clear();
        }
    }

    private static boolean strikesFirst(final CardView.CardStateView s) {
        return s.hasKeyword(forge.game.keyword.Keyword.FIRST_STRIKE) || s.hasKeyword(forge.game.keyword.Keyword.DOUBLE_STRIKE);
    }

    private static boolean dies(final CardView c, final int dmg, final boolean deathtouch) {
        final CardView.CardStateView s = c.getCurrentState();
        if (dmg <= 0 || !s.isCreature() || s.hasKeyword(forge.game.keyword.Keyword.INDESTRUCTIBLE)) {
            return false;
        }
        return deathtouch || dmg >= c.getLethalDamage();
    }

    /** Draws the image cut to fill the box (keeps its shape). */
    private static void drawCover(final Graphics g, final FImageComplex art, final float x, final float y, final float w, final float h) {
        final float iw = art.getWidth(), ih = art.getHeight();
        if (iw <= 0 || ih <= 0) {
            return;
        }
        final float scale = Math.max(w / iw, h / ih);
        final float dw = iw * scale, dh = ih * scale;
        g.startClip(x, y, w, h);
        g.drawImage(art, x + (w - dw) / 2f, y + (h - dh) / 2f, dw, dh);
        g.endClip();
    }

    /** Cards worth acting on right now (castable from hand, usable lands while paying), like Arena's blue outline. */
    private static boolean isActionable(final CardView c) {
        try {
            return MatchController.instance.getSelection().actionable().contains(c);
        } catch (final RuntimeException e) {
            return false;
        }
    }

    private static void glow(final Graphics g, final float x, final float y, final float w, final float h, final float r, final Color c) {
        final float pulse = 0.55f + 0.45f * (float) Math.sin(now() * 4f);
        for (int i = 3; i >= 1; i--) {
            final float o = i * h * 0.028f;
            g.fillRoundRect(new Color(c.r, c.g, c.b, 0.16f * pulse), x - o, y - o, w + o * 2f, h + o * 2f, r + o);
        }
        g.drawRoundRect(Math.max(2f, h * 0.022f), new Color(c.r, c.g, c.b, 0.75f + 0.25f * pulse), x - h * 0.01f, y - h * 0.01f,
                w + h * 0.02f, h + h * 0.02f, r);
    }

    // ---- combat ----

    /** Where each creature in combat strikes: attacker to its target, blocker to its attacker. */
    private final Map<Integer, float[]> lungeTo = new java.util.HashMap<>();

    private void drawCombat(final Graphics g, final CombatView combat, final Map<Integer, Rectangle> tiles,
                            final PlayerView me, final PlayerView them) {
        if (combat == null) {
            lungeTo.clear();
            return;
        }
        for (final CardView a : combat.getAttackers()) {
            final Rectangle ar = tiles.get(a.getId());
            if (ar == null) {
                continue;
            }
            final boolean mine = a.getController() == me;
            final forge.game.GameEntityView def = combat.getDefender(a);
            Rectangle dr = null;
            if (def instanceof CardView) {
                dr = tiles.get(((CardView) def).getId());
            }
            float tx, ty;
            if (dr != null) {
                tx = dr.x + dr.width / 2f;
                ty = mine ? dr.y + dr.height : dr.y;
            } else { //the player: their life total
                tx = lifeX();
                ty = mine ? lifeY(true) + lifeRadius() : lifeY(false) - lifeRadius();
            }
            final float sx = ar.x + ar.width / 2f, sy = mine ? ar.y : ar.y + ar.height;
            final boolean blocked = blockersOf(combat, a) != null && !blockersOf(combat, a).isEmpty();
            if (!blocked) {
                EmeraldArenaFx.bolt(g, sx, sy, tx, ty, new Color(1f, 0.82f, 0.25f, 0.95f), Math.max(2f, sh * 0.006f), a.getId(), true);
            }
            lungeTo.put(a.getId(), new float[] {tx, ty});
            final forge.util.collect.FCollection<CardView> blockers = blockersOf(combat, a);
            if (blockers != null) {
                for (final CardView b : blockers) {
                    final Rectangle br = tiles.get(b.getId());
                    if (br == null) {
                        continue;
                    }
                    final float bx = br.x + br.width / 2f, by = mine ? br.y + br.height : br.y;
                    EmeraldArenaFx.bolt(g, bx, by, sx, sy, new Color(1f, 0.9f, 0.45f, 0.95f), Math.max(1.5f, sh * 0.004f), b.getId(), false);
                    lungeTo.put(b.getId(), new float[] {sx, sy});
                }
            }
        }
    }

    // ---- stack ----

    private final Map<Integer, Rectangle> stackRects = new java.util.HashMap<>();

    /** Arena's stack: the spell or ability about to resolve stands big on the right, the ones under it peek out behind. */
    private void drawStack(final Graphics g, final GameView game) {
        stackRects.clear();
        final List<StackItemView> items = new ArrayList<>(game.getStack());
        if (items.isEmpty()) {
            return;
        }
        final float ch = sh * 0.564f, cw = ch * 0.716f; //Arena: 0.564 of the screen tall, top at 0.106
        final float x0 = sw - sh * 0.056f - cw, y0 = sh * 0.106f;
        final float dx = -cw * 0.16f, dy = -ch * 0.07f;
        final List<CardView> sources = new ArrayList<>();
        for (final StackItemView it : items) {
            sources.add(it.getSourceCard());
        }
        final int shown = Math.min(items.size(), 5);
        //the top of the stack (first) is drawn last, so it's in front
        for (int i = shown - 1; i >= 0; i--) {
            final StackItemView it = items.get(i);
            final CardView src = it.getSourceCard();
            final float x = x0 + i * dx, y = y0 + i * dy;
            final Rectangle r = new Rectangle(x, y, cw, ch);
            stackRects.put(it.getId(), r);
            if (hiddenStack.contains(it.getId())) {
                continue; //still flying in
            }
            final boolean mineItem = it.getActivatingPlayer() != null && MatchController.instance.isLocalPlayer(it.getActivatingPlayer());
            if (i == 0) {
                final float pulse = 0.6f + 0.4f * (float) Math.sin(now() * 3f);
                glow(g, x, y, cw, ch, cw * 0.06f, new Color(mineItem ? 1f : 0.45f, mineItem ? 0.75f : 0.72f, mineItem ? 0.3f : 1f, pulse));
            } else {
                g.setAlphaComposite(0.85f);
            }
            if (src != null) {
                CardRenderer.drawCard(g, src, x, y, cw, ch, CardRenderer.CardStackPosition.Top);
            }
            if (it.isAbility()) { //an ability: say what it does over the card, like Arena's ability frames
                final float bh = ch * 0.46f, by = y + ch - bh - ch * 0.04f;
                g.fillRoundRect(new Color(0.06f, 0.07f, 0.09f, 0.92f), x + cw * 0.05f, by, cw * 0.9f, bh, cw * 0.04f);
                g.drawRoundRect(Math.max(1f, ch * 0.005f), new Color(0.85f, 0.72f, 0.45f, 0.9f), x + cw * 0.05f, by, cw * 0.9f, bh, cw * 0.04f);
                final String label = it.isTrigger() ? "Triggered Ability" : "Ability";
                g.drawText(label, FSkinFont.get(10), GOLD, x + cw * 0.09f, by + ch * 0.01f, cw * 0.82f, ch * 0.06f, false, Align.left, false);
                g.drawText(it.getText(), FSkinFont.get(10), TEXT, x + cw * 0.09f, by + ch * 0.07f, cw * 0.82f, bh - ch * 0.08f, true, Align.left, false);
            }
            if (i != 0) {
                g.resetAlphaComposite();
            }
            final Rectangle hit = i == 0 ? r : new Rectangle(x, y, cw, ch * 0.08f + Math.abs(dy));
            hits.add(new Hit(hit, () -> zoom(sources, src), () -> zoom(sources, src)));
        }
        if (items.size() > 1) {
            count(g, items.size(), x0 + cw - sh * 0.02f, y0 + sh * 0.02f);
        }
    }

    // ---- players ----

    private void drawPortrait(final Graphics g, final VPlayerPanel panel, final boolean top) {
        final PlayerView p = panel.getPlayer();
        final float ps = portraitSize();
        final float x = portraitX(), y = portraitY(top);
        final boolean turn = MatchController.instance.getGameView() != null && MatchController.instance.getGameView().getPlayerTurn() == p;
        if (turn) {
            glow(g, x, y, ps, ps, ps * 0.08f, GOLD);
        }
        g.fillRoundRect(new Color(0f, 0f, 0f, 0.6f), x - ps * 0.03f, y - ps * 0.03f, ps * 1.06f, ps * 1.06f, ps * 0.1f);
        final FImage avatar = MatchController.getPlayerAvatar(p);
        if (avatar != null) {
            g.drawImage(avatar, x, y, ps, ps);
        }
        g.drawRoundRect(Math.max(1.5f, ps * 0.025f), new Color(0.85f, 0.72f, 0.45f, 1f), x, y, ps, ps, ps * 0.08f);
        //the Emerald look (avatar, frame, title) and emotes find the picture through Forge's avatar view
        final VAvatar va = panel.getAvatar();
        if (va != null) {
            va.screenPos.set(screenPos.x + x, screenPos.y + y, ps, ps);
        }
        //name and poison under/over the picture
        final FSkinFont f = FSkinFont.get(12);
        //theirs to the right of their picture; yours just above your picture (your piles sit to its right)
        final float nx = top ? x + ps + m * 0.8f : x, ny = top ? y + ps * 0.08f : y - sh * 0.042f;
        final float nw = top ? sh * 0.32f : sh * 0.3f;
        g.drawText(p.getName(), f, new Color(0f, 0f, 0f, 0.75f), nx + 1f, ny + 1f, nw, sh * 0.04f, false, Align.left, true);
        g.drawText(p.getName(), f, TEXT, nx, ny, nw, sh * 0.04f, false, Align.left, true);
        final Rectangle r = new Rectangle(x, y, ps, ps);
        hits.add(new Hit(r, () -> { if (va != null) { va.tap(0, 0, 1); } }, () -> { if (va != null) { va.longPress(0, 0); } }));
        //like Arena: tapping your name opens your emotes too
        hits.add(new Hit(new Rectangle(nx, ny, Math.min(nw, f.getBounds(p.getName()).width + sh * 0.03f), sh * 0.04f),
                () -> { if (va != null) { va.tap(0, 0, 1); } }, () -> { if (va != null) { va.longPress(0, 0); } }));
    }

    private float portraitSize() {
        return sh * 0.125f; //Arena's portrait height
    }

    private float portraitX() {
        return sh * 0.10f;
    }

    private float portraitY(final boolean top) {
        return top ? sh * 0.01f : sh - sh * 0.016f - portraitSize();
    }

    //life sits big in the middle like Arena: yours at the bottom in front of your hand, theirs at the top
    private float lifeRadius() {
        return sh * 0.054f;
    }

    private float lifeX() {
        return sw / 2f;
    }

    private float lifeY(final boolean top) {
        return top ? sh * 0.047f : sh * 0.924f;
    }

    private void drawLife(final Graphics g, final PlayerView p, final boolean top) {
        final float rad = lifeRadius();
        final float cx = lifeX(), cy = lifeY(top);
        final boolean turn = MatchController.instance.getGameView() != null && MatchController.instance.getGameView().getPlayerTurn() == p;
        final Color rim = turn ? new Color(0.98f, 0.76f, 0.32f, 1f) : new Color(0.66f, 0.58f, 0.44f, 1f);
        //turn glow, wings, rim
        if (turn) {
            final float pulse = 0.5f + 0.5f * (float) Math.sin(now() * 3f);
            for (int i = 3; i >= 1; i--) {
                g.fillCircle(new Color(1f, 0.75f, 0.3f, 0.10f * pulse), cx, cy, rad * (1.12f + i * 0.13f));
            }
        }
        final float wy = top ? cy + rad * 0.15f : cy - rad * 0.15f;
        for (final float side : new float[] {-1f, 1f}) {
            final float wx = cx + side * rad * 0.85f;
            g.fillTriangle(new Color(0f, 0f, 0f, 0.55f), wx, wy - rad * 0.42f, wx, wy + rad * 0.42f, wx + side * rad * 0.95f, wy + rad * 0.05f);
            g.fillTriangle(rim, wx, wy - rad * 0.34f, wx, wy + rad * 0.34f, wx + side * rad * 0.82f, wy);
            g.fillTriangle(new Color(0.25f, 0.21f, 0.16f, 1f), wx, wy - rad * 0.18f, wx, wy + rad * 0.18f, wx + side * rad * 0.52f, wy);
        }
        g.fillCircle(new Color(0f, 0f, 0f, 0.6f), cx, cy + rad * 0.06f, rad * 1.1f);
        g.fillCircle(new Color(0.30f, 0.26f, 0.20f, 1f), cx, cy, rad * 1.05f);
        g.fillCircle(rim, cx, cy, rad * 0.98f);
        g.fillCircle(new Color(0.20f, 0.17f, 0.13f, 1f), cx, cy, rad * 0.86f);
        g.fillCircle(new Color(0.11f, 0.10f, 0.10f, 1f), cx, cy, rad * 0.80f);
        final String life = String.valueOf(p.getLife());
        g.drawText(life, FSkinFont.forHeight(rad * 0.95f), p.getLife() <= 5 ? RED : TEXT, cx - rad, cy - rad, rad * 2f, rad * 2f, false, Align.center, true);
        //poison, when any
        final int poison = p.getCounters(forge.game.card.CounterEnumType.POISON);
        if (poison > 0) {
            final float pr = rad * 0.38f, px = cx + rad * 1.05f, py = cy - rad * 0.55f;
            g.fillCircle(new Color(0.25f, 0.6f, 0.2f, 1f), px, py, pr);
            g.drawText(String.valueOf(poison), FSkinFont.forHeight(pr * 1.1f), TEXT, px - pr, py - pr, pr * 2f, pr * 2f, false, Align.center, true);
        }
        hits.add(new Hit(new Rectangle(cx - rad, cy - rad, rad * 2f, rad * 2f), () -> ThreadUtil.invokeInGameThread(
                () -> MatchController.instance.getGameController().selectPlayer(p, null)), null));
    }

    private void drawManaPool(final Graphics g, final PlayerView p) {
        final byte[] colors = {forge.card.MagicColor.WHITE, forge.card.MagicColor.BLUE, forge.card.MagicColor.BLACK,
                forge.card.MagicColor.RED, forge.card.MagicColor.GREEN, (byte) forge.card.mana.ManaAtom.COLORLESS};
        final Color[] fills = {new Color(0.95f, 0.92f, 0.75f, 1f), new Color(0.3f, 0.55f, 0.95f, 1f), new Color(0.3f, 0.25f, 0.3f, 1f),
                new Color(0.9f, 0.3f, 0.25f, 1f), new Color(0.3f, 0.7f, 0.35f, 1f), new Color(0.7f, 0.7f, 0.72f, 1f)};
        final float rr = sh * 0.028f;
        float x = Math.max(pilesRight, sh * 0.52f) + rr; //beside your picture
        final float y = sh * 0.935f;
        for (int i = 0; i < colors.length; i++) {
            final int n = p.getMana(colors[i]);
            if (n <= 0) {
                continue;
            }
            final byte code = colors[i];
            g.fillCircle(fills[i], x, y, rr);
            g.drawCircle(Math.max(1f, rr * 0.1f), TEXT, x, y, rr);
            g.drawText(String.valueOf(n), FSkinFont.forHeight(rr * 1.1f), i == 0 ? INK : TEXT, x - rr, y - rr, rr * 2f, rr * 2f, false, Align.center, true);
            hits.add(new Hit(new Rectangle(x - rr, y - rr, rr * 2f, rr * 2f), () -> {
                final forge.interfaces.IGameController gc = MatchController.instance.getGameController(p);
                if (gc != null) {
                    ThreadUtil.invokeInGameThread(() -> gc.useMana(code));
                }
            }, null));
            x += rr * 2.4f;
        }
    }

    // ---- phases and buttons ----

    private static final PhaseType[] LADDER = {PhaseType.UPKEEP, PhaseType.MAIN1, PhaseType.COMBAT_DECLARE_ATTACKERS,
            PhaseType.COMBAT_DECLARE_BLOCKERS, PhaseType.COMBAT_DAMAGE, PhaseType.MAIN2, PhaseType.END_OF_TURN};

    private void drawPhaseLadder(final Graphics g, final GameView game) {
        final PlayerView turn = game.getPlayerTurn();
        final VPlayerPanel panel = turn == null ? null : MatchScreen.getPlayerPanel(turn);
        final VPhaseIndicator ind = panel == null ? null : panel.getPhaseIndicator();
        final PhaseType now = game.getPhase();
        final float s = sh * 0.04f, gap = sh * 0.018f;
        final float total = LADDER.length * s + (LADDER.length - 1) * gap;
        final float x0 = buttonX() + (buttonW() - total) / 2f, y = ladderY();
        for (int i = 0; i < LADDER.length; i++) {
            final PhaseType ph = LADDER[i];
            final float x = x0 + i * (s + gap);
            final boolean current = isCurrent(now, ph);
            final VPhaseIndicator.PhaseLabel label = ind == null ? null : ind.getLabel(ph);
            final boolean stop = label != null && label.getStopAtPhase();
            final Color c = current ? ORANGE_LIGHT : stop ? TEXT : new Color(1f, 1f, 1f, 0.35f);
            if (current) {
                g.fillCircle(new Color(1f, 0.55f, 0.2f, 0.35f), x + s / 2f, y + s / 2f, s * 0.75f);
            }
            drawPhaseIcon(g, ph, x, y, s, c);
            if (label != null) {
                hits.add(new Hit(new Rectangle(x - gap / 2f, y - gap, s + gap, s + gap * 2f), label::toggleStop, null));
            }
        }
    }

    /** Button sizes: one place, so the phase icons and Full Control sit above them. */
    //Arena's main button: 0.40 x 0.086 of the screen height, 0.039 in from the right and 0.04 up from the bottom
    private float buttonW() {
        return sh * 0.40f;
    }

    private float buttonH() {
        return sh * 0.086f;
    }

    private float buttonX() {
        return sw - sh * 0.039f - buttonW();
    }

    private float buttonY() {
        return sh - sh * 0.04f - buttonH();
    }

    /** Top of the phase icons (0.04 tall, centred at 0.831). */
    private float ladderY() {
        return sh * 0.811f;
    }

    private static boolean isCurrent(final PhaseType now, final PhaseType icon) {
        if (now == null) {
            return false;
        }
        switch (icon) {
            case UPKEEP: return now == PhaseType.UNTAP || now == PhaseType.UPKEEP || now == PhaseType.DRAW;
            case COMBAT_DECLARE_ATTACKERS: return now == PhaseType.COMBAT_BEGIN || now == PhaseType.COMBAT_DECLARE_ATTACKERS;
            case COMBAT_DAMAGE: return now == PhaseType.COMBAT_FIRST_STRIKE_DAMAGE || now == PhaseType.COMBAT_DAMAGE || now == PhaseType.COMBAT_END;
            case END_OF_TURN: return now == PhaseType.END_OF_TURN || now == PhaseType.CLEANUP;
            default: return now == icon;
        }
    }

    /** Little drawn icons: card (beginning / end), panel (main), sword (attack), shield (block), burst (damage). */
    private static void drawPhaseIcon(final Graphics g, final PhaseType ph, final float x, final float y, final float s, final Color c) {
        final float cx = x + s / 2f, cy = y + s / 2f, t = Math.max(1.5f, s * 0.09f);
        switch (ph) {
            case UPKEEP:
            case END_OF_TURN:
                g.fillTriangle(c, cx, cy - s * 0.25f, cx + s * 0.18f, cy, cx, cy + s * 0.25f);
                g.fillTriangle(c, cx, cy - s * 0.25f, cx - s * 0.18f, cy, cx, cy + s * 0.25f);
                break;
            case MAIN1:
            case MAIN2:
                g.fillRoundRect(c, cx - s * 0.2f, cy - s * 0.3f, s * 0.4f, s * 0.6f, s * 0.06f);
                break;
            case COMBAT_DECLARE_ATTACKERS:
                g.drawLine(t, c, cx - s * 0.3f, cy + s * 0.3f, cx + s * 0.3f, cy - s * 0.3f);
                g.drawLine(t, c, cx - s * 0.3f, cy - s * 0.3f, cx + s * 0.3f, cy + s * 0.3f);
                g.drawLine(t, c, cx - s * 0.32f, cy + s * 0.1f, cx - s * 0.1f, cy + s * 0.32f);
                g.drawLine(t, c, cx + s * 0.32f, cy + s * 0.1f, cx + s * 0.1f, cy + s * 0.32f);
                break;
            case COMBAT_DECLARE_BLOCKERS:
                g.fillRoundRect(c, cx - s * 0.25f, cy - s * 0.3f, s * 0.5f, s * 0.32f, s * 0.04f);
                g.fillTriangle(c, cx - s * 0.25f, cy + s * 0.02f, cx + s * 0.25f, cy + s * 0.02f, cx, cy + s * 0.33f);
                break;
            default:
                for (int k = 0; k < 4; k++) {
                    final double a = Math.PI / 4 * k;
                    final float dx = (float) Math.cos(a) * s * 0.32f, dy = (float) Math.sin(a) * s * 0.32f;
                    g.drawLine(t, c, cx - dx, cy - dy, cx + dx, cy + dy);
                }
                g.fillCircle(c, cx, cy, s * 0.12f);
        }
    }

    private void drawButtons(final Graphics g, final GameView game, final PlayerView me) {
        if (EmeraldVictory.holding() || EmeraldArenaAsk.active()) {
            return; //the end screen and the Arena question screens have their own buttons
        }
        final VPrompt prompt = screen.getActivePromptForArena();
        if (prompt == null) {
            return;
        }
        final FButton ok = prompt.getBtnOk(), cancel = prompt.getBtnCancel();
        final boolean okOn = ok.isVisible() && ok.isEnabled() && !isBlank(ok.getText());
        final boolean cancelOn = cancel.isVisible() && cancel.isEnabled() && !isBlank(cancel.getText());
        final Localizer loc = Localizer.getInstance();
        final String endTurn = loc.getMessage("lblEndTurn"), okText = loc.getMessage("lblOK");
        final float bw = buttonW(), bh = buttonH();
        float bx = buttonX(), by = buttonY();
        final boolean mulligan = isMulligan();
        if (game != mulliganGame) { //a new game: no mulligans yet
            mulliganGame = game;
            mulligansTaken = 0;
        }
        if (mulligan && okOn && cancelOn) { //Mulligan and Keep side by side under the hand, like Arena
            final float mw = sw * 0.16f, mh = sh * 0.08f, my = sh * 0.74f;
            final float mx = sw / 2f - mw - sh * 0.04f, kx = sw / 2f + sh * 0.04f;
            drawBigButton(g, mx, my, mw, mh, cancel.getText(), BLUE_BTN, true);
            hits.add(new Hit(new Rectangle(mx, my, mw, mh), () -> {
                mulligansTaken++;
                cancel.trigger();
            }, null));
            String keep = ok.getText();
            final int hand = me.getZoneSize(ZoneType.Hand);
            if (keep != null && keep.toLowerCase().contains("keep") && hand > 0) {
                //Forge puts the cards on the bottom before asking again, so a short hand is already what you keep
                keep = "Keep " + (hand < 7 ? hand : Math.max(0, hand - mulligansTaken));
            }
            drawBigButton(g, kx, my, mw, mh, keep, ORANGE, true);
            hits.add(new Hit(new Rectangle(kx, my, mw, mh), ok::trigger, null));
            //London mulligan: each mulligan puts one more card on the bottom
            final int next = mulligansTaken + 1;
            if (next < 7) {
                final String note = "You will return " + next + (next == 1 ? " card" : " cards") + " to the bottom of your library.";
                final FSkinFont nf = FSkinFont.get(10);
                g.drawText(note, nf, new Color(0f, 0f, 0f, 0.8f), mx + 1f, my + mh + sh * 0.005f + 1f, mw, sh * 0.06f, true, Align.center, false);
                g.drawText(note, nf, TEXT, mx, my + mh + sh * 0.005f, mw, sh * 0.06f, true, Align.center, false);
            }
            if (mulligansTaken > 0) {
                final String took = "Mulligan " + mulligansTaken;
                g.drawText(took, FSkinFont.get(10), DIM, kx, my + mh + sh * 0.005f, mw, sh * 0.03f, false, Align.center, false);
            }
            return;
        }
        //targeting: Arena's "Submit N", greyed until enough targets are chosen, Cancel above it
        final String pmsg = prompt.getMessage();
        if (targetingLabel(pmsg) != null && okText.equals(ok.getText()) && ok.isVisible() && !mulligan) {
            final int n = targetedCount(pmsg);
            drawBigButton(g, bx, by, bw, bh, "Submit " + n, okOn ? ORANGE : new Color(0.3f, 0.32f, 0.36f, 1f), okOn);
            if (okOn) {
                hits.add(new Hit(new Rectangle(bx, by, bw, bh), ok::trigger, null));
            }
            if (cancelOn) {
                final float sbh = bh * 0.8f, sy = ladderY() - sbh - sh * 0.012f;
                drawBigButton(g, bx, sy, bw, sbh, cancel.getText(), BLUE_BTN, true);
                hits.add(new Hit(new Rectangle(bx, sy, bw, sbh), cancel::trigger, null));
            }
            return;
        }
        final String alpha = loc.getMessage("lblAlphaStrike"), callBack = loc.getMessage("lblCallBack");
        final boolean attacking = cancelOn && (alpha.equals(cancel.getText()) || callBack.equals(cancel.getText()));
        final boolean blocking = okOn && game.getPhase() == PhaseType.COMBAT_DECLARE_BLOCKERS && game.getPlayerTurn() != me;
        //main button
        if (okOn || cancelOn) {
            final FButton main = okOn ? ok : cancel;
            String label = main.getText();
            if (main == ok && attacking) {
                final int n = game.getCombat() == null ? 0 : game.getCombat().getNumAttackers();
                label = n == 0 ? "No Attacks" : n + (n == 1 ? " Attacker" : " Attackers");
            } else if (main == ok && blocking && okText.equals(label)) {
                int n = 0;
                if (game.getCombat() != null) {
                    for (final CardView c : me.getCards(ZoneType.Battlefield)) {
                        if (blocking(game.getCombat(), c)) {
                            n++;
                        }
                    }
                }
                label = n == 0 ? "No Blocks" : n + (n == 1 ? " Blocker" : " Blockers");
            } else if (main == ok && okText.equals(label) && (MatchController.instance.isSelecting() || isMulligan()
                    || String.valueOf(pmsg).toLowerCase().contains("bottom of your library"))) {
                label = "Done"; //finishing a choice, like Arena
            } else if (main == ok && okText.equals(label)) {
                label = game.getStack().isEmpty() ? (game.getPlayerTurn() == me ? nextLabel(game.getPhase()) : "Pass") : "Resolve";
            }
            drawBigButton(g, bx, by, bw, bh, label, ORANGE, true);
            hits.add(new Hit(new Rectangle(bx, by, bw, bh), main::trigger, null));
        } else {
            final boolean myTurn = game.getPlayerTurn() == me;
            drawBigButton(g, bx, by, bw, bh, myTurn ? "Waiting" : "Opponent's Turn", new Color(0.3f, 0.32f, 0.36f, 1f), false);
        }
        //the other button: End Turn becomes the fast-forward button, anything else sits above the main button
        if (okOn && cancelOn) {
            if (endTurn.equals(cancel.getText())) {
                final float fw = sh * 0.097f, fh = sh * 0.06f, fx = bx - fw - sh * 0.019f, fy = by + (bh - fh) / 2f;
                drawBigButton(g, fx, fy, fw, fh, ">>", BLUE_BTN, true);
                hits.add(new Hit(new Rectangle(fx, by, fw, bh), cancel::trigger, null));
            } else {
                final float sbh = bh * 0.8f, sy = ladderY() - sbh - sh * 0.012f;
                drawBigButton(g, bx, sy, bw, sbh, attacking && alpha.equals(cancel.getText()) ? "All Attack" : cancel.getText(), BLUE_BTN, true);
                hits.add(new Hit(new Rectangle(bx, sy, bw, sbh), cancel::trigger, null));
            }
        }
    }

    private GameView mulliganGame;
    private int mulligansTaken;

    // ---- auto-pay: like Arena, a card you play pays for itself (Full Control lets you tap lands yourself) ----
    private String autoPaidKey;
    private long autoSeen;

    private void autoPay() {
        final VPrompt prompt = screen.getActivePromptForArena();
        if (prompt == null) {
            return;
        }
        final FButton ok = prompt.getBtnOk();
        final boolean offered = ok.isVisible() && ok.isEnabled() && Localizer.getInstance().getMessage("lblAuto").equals(ok.getText());
        if (!offered) {
            autoSeen = 0L;
            autoPaidKey = null;
            return;
        }
        if (!smartPassOn()) {
            return; //Full Control
        }
        final String key = String.valueOf(prompt.getMessage());
        if (key.equals(autoPaidKey)) {
            return; //tried already: it needs you (not enough mana, or a choice)
        }
        final long now = System.currentTimeMillis();
        if (autoSeen == 0L) {
            autoSeen = now;
            return;
        }
        if (now - autoSeen < 450L) {
            return; //a moment so you see which lands it's about to tap (they light up gold)
        }
        autoPaidKey = key;
        autoSeen = 0L;
        ok.trigger();
    }

    private static String nextLabel(final PhaseType ph) {
        if (ph == PhaseType.MAIN1) {
            return "To Combat";
        }
        if (ph == PhaseType.MAIN2 || ph == PhaseType.END_OF_TURN || ph == PhaseType.CLEANUP) {
            return "End Turn";
        }
        return "Next";
    }

    private static boolean isBlank(final String s) {
        return s == null || s.trim().isEmpty();
    }

    private void drawBigButton(final Graphics g, final float x, final float y, final float w, final float h, final String text,
                               final Color c, final boolean live) {
        if (live) {
            final float pulse = 0.5f + 0.5f * (float) Math.sin(now() * 3f);
            pill(g, false, c.r, c.g, c.b, 0.25f * pulse, x - h * 0.08f, y - h * 0.08f, w + h * 0.16f, h + h * 0.16f);
        }
        pill(g, false, 0f, 0f, 0f, 0.5f, x, y + h * 0.06f, w, h);
        pill(g, false, c.r, c.g, c.b, 1f, x, y, w, h);
        pill(g, false, 1f, 1f, 1f, 0.18f, x + h * 0.1f, y + h * 0.06f, w - h * 0.2f, h * 0.4f);
        pill(g, true, 1f, 1f, 1f, live ? 0.75f : 0.25f, x, y, w, h);
        g.drawText(text, FSkinFont.forHeight(h * 0.42f), live ? TEXT : DIM, x, y, w, h, false, Align.center, true);
    }

    private static TextureRegion[] pillParts, ringParts;

    /** A smooth pill (or its outline) from one texture: the stitched round rects left hairlines at the joins. */
    public static void pill(final Graphics g, final boolean ring, final float r, final float gr, final float b, final float a,
                             final float x, final float y, final float w, final float h) {
        if (pillParts == null) {
            pillParts = pillTexture(false);
            ringParts = pillTexture(true);
        }
        final TextureRegion[] parts = ring ? ringParts : pillParts;
        final float cap = Math.min(h / 2f, w / 2f);
        g.setColorRGBA(r, gr, b, a);
        g.drawImage(parts[0], x, y, cap, h);
        if (w > cap * 2f) {
            g.drawImage(parts[1], x + cap, y, w - cap * 2f, h);
        }
        g.drawImage(parts[2], x + w - cap, y, cap, h);
        g.resetAlphaComposite();
    }

    private static TextureRegion[] pillTexture(final boolean ring) {
        final int size = 128, rad = size / 2, width = size + 1;
        final float thick = size * 0.045f;
        final Pixmap pm = new Pixmap(width, size, Pixmap.Format.RGBA8888);
        pm.setBlending(Pixmap.Blending.None);
        for (int px = 0; px < width; px++) {
            for (int py = 0; py < size; py++) {
                final float fx = px + 0.5f, fy = py + 0.5f;
                final float cx = fx < rad ? rad : fx > rad + 1 ? rad + 1 : fx;
                final float d = (float) Math.hypot(fx - cx, fy - rad);
                float cov = Math.max(0f, Math.min(1f, rad - d + 0.5f));
                if (ring) {
                    cov *= Math.max(0f, Math.min(1f, d - (rad - thick) + 0.5f));
                }
                pm.drawPixel(px, py, Color.rgba8888(1f, 1f, 1f, cov));
            }
        }
        final Texture t = new Texture(pm);
        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        pm.dispose();
        return new TextureRegion[] { new TextureRegion(t, 0, 0, rad, size), new TextureRegion(t, rad, 0, 1, size),
                new TextureRegion(t, rad + 1, 0, rad, size) };
    }

    private void drawPrompt(final Graphics g) {
        final VPrompt prompt = screen.getActivePromptForArena();
        if (prompt == null) {
            return;
        }
        String msg = prompt.getMessage();
        if (isBlank(msg)) {
            return;
        }
        final String targetLabel = targetingLabel(msg);
        if (targetLabel != null) {
            msg = targetLabel; //Arena's short label: "Target a creature."
        }
        msg = msg.replace('\n', ' ').trim();
        if (msg.startsWith("Waiting for") || msg.contains("Phase:") && msg.contains("Stack:")) {
            return; //Forge's status line (priority, turn, phase, stack): the board already shows all of that
        }
        final FSkinFont f = FSkinFont.get(12);
        if (!isMulligan()) {
            //Arena: a short line just above the main button, off the board, so it never covers an attacker
            msg = arenaWording(msg);
            final FSkinFont sf = FSkinFont.get(11);
            //the strip right of the land row (lands end at 0.80 of the width), so it never covers a card
            final float right = buttonX() + buttonW();
            final float tw = right - sw * 0.805f, th = sh * 0.12f;
            final float x = right - tw, y = ladderY() - sh * 0.035f - th;
            final Color shade = new Color(0f, 0f, 0f, 0.85f);
            final float o = Math.max(1.5f, sh * 0.0025f);
            g.drawText(msg, sf, shade, x + o, y + o, tw, th, true, Align.right, false);
            g.drawText(msg, sf, shade, x - o * 0.5f, y + o * 0.5f, tw, th, true, Align.right, false);
            g.drawText(msg, sf, TEXT, x, y, tw, th, true, Align.right, false);
            return;
        }
        msg = msg.replaceAll("^Return 0 card\\(s\\) to the bottom of your library.*$", "Tap Done to keep this hand")
                .replaceAll("^Return 1 card\\(s\\)", "Choose 1 card")
                .replaceAll("^Return (\\d+) card\\(s\\)", "Choose $1 cards");
        final float maxW = sw * 0.42f;
        final float tw = Math.min(maxW, f.getBounds(msg).width + sh * 0.05f);
        final float th = sh * 0.055f * (f.getBounds(msg).width + sh * 0.05f > maxW ? 1.7f : 1f);
        final float x = sw / 2f - tw / 2f, y = sh * 0.21f - th / 2f;
        pill(g, false, 0f, 0f, 0f, 0.62f, x - th * 0.25f, y, tw + th * 0.5f, th);
        g.drawText(msg, f, TEXT, x + sh * 0.02f, y, tw - sh * 0.04f, th, true, Align.center, true);
    }

    /** The biggest pile of counters worth a bubble (loyalty and defense live on the shield). */
    private static int counterBubble(final Multiset<CounterType> counters) {
        int best = 0;
        for (final Multiset.Entry<CounterType> e : counters.entrySet()) {
            final String kind = String.valueOf(e.getElement()).toUpperCase();
            if (!kind.contains("LOYALTY") && !kind.contains("DEFENSE")) {
                best = Math.max(best, e.getCount());
            }
        }
        return best;
    }

    /** Forge's long prompts in Arena's few words; card ids like "(63)" dropped. */
    static String arenaWording(final String msg0) {
        String msg = msg0.replaceAll(" ?\\(\\d+\\)", "").trim();
        final String low = msg.toLowerCase();
        if (low.startsWith("select creatures to block") || low.contains("declare blockers")) {
            return "Declare blockers";
        }
        if (low.contains("declare attackers") || low.startsWith("select creatures to attack") || low.contains("attack with")) {
            return "Declare attackers";
        }
        //"Blaze - Blaze deals X damage to any target. Select any target": Arena shows only the instruction
        final int sel = msg.lastIndexOf("Select ");
        if (sel > 0 && msg.indexOf(" - ") > 0 && msg.indexOf(" - ") < sel) {
            msg = msg.substring(sel);
        }
        //"Liliana of the Veil - +1: Each player discards a card. Discard 1 card(s)": only the last instruction
        final int dash = msg.indexOf(" - ");
        final int lastStop = msg.lastIndexOf(". ");
        if (dash > 0 && lastStop > dash && msg.length() - lastStop < 70) {
            msg = msg.substring(lastStop + 2).trim();
        }
        msg = msg.replaceAll("^Discard 1 card\\(s\\)", "Discard a card").replaceAll("^Discard (\\d+) card\\(s\\)", "Discard $1 cards");
        //"Select 1 creature(s) to sacrifice." -> "Choose a creature to sacrifice"
        msg = msg.replaceAll("^Select 1 (\\w+)\\(s\\)", "Choose a $1").replaceAll("^Select (\\d+) (\\w+)\\(s\\)", "Choose $1 $2s").replaceAll("^Choose a ([aeiouAEIOU])", "Choose an $1");
        if (msg.endsWith(".") && msg.startsWith("Choose ")) {
            msg = msg.substring(0, msg.length() - 1);
        }
        if (msg.contains("to distribute")) { //"Select any target to distribute damage to (2 more can be targeted)"
            final java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\((\\d+) more can be targeted\\)").matcher(msg);
            return "Choose targets to split it" + (m.find() ? " (up to " + m.group(1) + " more)" : "");
        }
        if (msg.equalsIgnoreCase("Select any target") || msg.equalsIgnoreCase("Select any target.")) {
            return "Choose any target";
        }
        return msg;
    }

    /** Forge's targeting prompt is "Card - Select target creature\nTargeted: ...". @return Arena's short label, or null */
    private static String targetingLabel(final String msg) {
        if (msg == null) {
            return null;
        }
        final String low = msg.toLowerCase();
        if (low.contains("phase:") && low.contains("stack:")) {
            return null; //Forge's status line
        }
        int i = low.indexOf("select target");
        if (i < 0) {
            i = low.indexOf("choose target");
        }
        if (i < 0) {
            return null;
        }
        String line = msg.substring(i + 7); //after "select " / "choose "
        final int nl = line.indexOf('\n');
        if (nl >= 0) {
            line = line.substring(0, nl);
        }
        final int targeted = line.indexOf("Targeted:");
        if (targeted >= 0) {
            line = line.substring(0, targeted);
        }
        line = line.replaceAll("\\[[^\\]]*\\]", "").replaceAll("\\(.*more can be targeted\\)", "").trim();
        if (line.isEmpty()) {
            return null;
        }
        line = Character.toUpperCase(line.charAt(0)) + line.substring(1);
        return line.endsWith(".") ? line : line + ".";
    }

    /** How many targets are chosen so far, from Forge's prompt ("Targeted: a, b, "). */
    private static int targetedCount(final String msg) {
        final int i = msg == null ? -1 : msg.indexOf("Targeted: ");
        if (i < 0) {
            return 0;
        }
        final String rest = msg.substring(i + 10).split("\n")[0];
        int n = 0;
        for (final String part : rest.split(",")) {
            if (!part.trim().isEmpty()) {
                n++;
            }
        }
        return n;
    }

    private void drawGear(final Graphics g) {
        final float s = sh * 0.061f, x = sw - sh * 0.028f - s, y = sh * 0.028f;
        g.fillCircle(new Color(0f, 0f, 0f, 0.5f), x + s / 2f, y + s / 2f, s / 2f);
        final Color c = new Color(1f, 1f, 1f, 0.85f);
        for (int k = 0; k < 6; k++) {
            final double a = Math.PI / 3 * k;
            final float dx = (float) Math.cos(a) * s * 0.30f, dy = (float) Math.sin(a) * s * 0.30f;
            g.fillCircle(c, x + s / 2f + dx, y + s / 2f + dy, s * 0.08f);
        }
        g.fillCircle(c, x + s / 2f, y + s / 2f, s * 0.22f);
        g.fillCircle(new Color(0.1f, 0.1f, 0.12f, 1f), x + s / 2f, y + s / 2f, s * 0.10f);
        hits.add(new Hit(new Rectangle(x, y, s, s), () -> EmeraldArenaMenu.toggle(screen), null));
    }

    private void drawTurnBanner(final Graphics g, final GameView game, final PlayerView me) {
        final int turn = game.getTurn();
        if (turn != bannerTurn && game.getPlayerTurn() != null) {
            bannerTurn = turn;
            bannerStart = System.currentTimeMillis();
            bannerMine = game.getPlayerTurn() == me;
            if (bannerMine && turn > 0) {
                forge.adventure.util.EmeraldSfx.play("arena_your_turn", 0.8f, 1f);
            }
        }
        final float t = (System.currentTimeMillis() - bannerStart) / 1000f;
        if (t > 1.6f || bannerTurn <= 0) {
            return;
        }
        final float in = Math.min(1f, t / 0.25f), out = t > 1.25f ? (1.6f - t) / 0.35f : 1f;
        final float a = Math.max(0f, Math.min(in, out));
        final float cy = sh * 0.455f;
        final float slide = (1f - in) * sw * 0.25f;
        final Color c = bannerMine ? GOLD : new Color(0.45f, 0.72f, 1f, 1f);
        g.fillGradientRect(new Color(c.r, c.g, c.b, 0f), new Color(c.r, c.g, c.b, 0.35f * a), false, sw * 0.1f - slide, cy - sh * 0.004f, sw * 0.4f, sh * 0.008f);
        g.fillGradientRect(new Color(c.r, c.g, c.b, 0.35f * a), new Color(c.r, c.g, c.b, 0f), false, sw * 0.5f + slide, cy - sh * 0.004f, sw * 0.4f, sh * 0.008f);
        final String text = bannerMine ? "YOUR TURN" : "OPPONENT'S TURN";
        final float th = sh * 0.09f;
        g.setAlphaComposite(a);
        g.drawText(text, FSkinFont.forHeight(th * 0.75f), new Color(0f, 0f, 0f, 0.6f), slide + sh * 0.004f, cy - th / 2f + sh * 0.006f, sw, th, false, Align.center, true);
        g.drawText(text, FSkinFont.forHeight(th * 0.75f), c, slide, cy - th / 2f, sw, th, false, Align.center, true);
        g.resetAlphaComposite();
    }


    // ---- stage 2: smart passing, Full Control, Play/Draw, VS intro, timer, zone panels ----

    private static final String SMART_PASS_FILE = "emerald_arena_smartpass_set";
    private boolean smartPassChecked;

    /** Arena passes by itself when you can't do anything: turn Forge's matching option on, once (you can turn it off). */
    private void setupSmartPass() {
        if (smartPassChecked) {
            return;
        }
        smartPassChecked = true;
        try { //Arena lights the lands auto-pay will use: turn Forge's auto-tap preview on, once
            final File tapPreview = new File(ForgeConstants.USER_DIR, "emerald_arena_autotap_set");
            if (!tapPreview.exists()) {
                tapPreview.createNewFile();
                final forge.localinstance.properties.ForgePreferences prefs = forge.model.FModel.getPreferences();
                prefs.setPref(forge.localinstance.properties.ForgePreferences.FPref.UI_SHOW_AUTOTAP_PREVIEW, true);
                prefs.save();
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
        try { //Arena outlines the cards you can play: turn Forge's highlight on, once (you can turn it off)
            final File glow = new File(ForgeConstants.USER_DIR, "emerald_arena_glow_set");
            if (!glow.exists()) {
                glow.createNewFile();
                final forge.localinstance.properties.ForgePreferences prefs = forge.model.FModel.getPreferences();
                prefs.setPref(forge.localinstance.properties.ForgePreferences.FPref.UI_SHOW_ACTIONABLE_HIGHLIGHTS, true);
                prefs.save();
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
        try {
            final File marker = new File(ForgeConstants.USER_DIR, SMART_PASS_FILE);
            if (marker.exists()) {
                return;
            }
            marker.createNewFile();
            if (!forge.model.FModel.getPreferences().getPrefBoolean(forge.localinstance.properties.ForgePreferences.FPref.YIELD_AUTO_PASS_NO_ACTIONS)) {
                forge.gamemodes.match.YieldController.toggleAutoPassNoActions(MatchController.instance.getGameController());
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    private static boolean smartPassOn() {
        try {
            return forge.model.FModel.getPreferences().getPrefBoolean(forge.localinstance.properties.ForgePreferences.FPref.YIELD_AUTO_PASS_NO_ACTIONS);
        } catch (final Exception e) {
            return false;
        }
    }

    /** Arena's Full Control: off = the game passes for you when you have nothing to do; on = it stops every time. */
    private void drawFullControl(final Graphics g) {
        final boolean full = !smartPassOn();
        //left of the phase icons, like Arena's little control toggle
        final float h = sh * 0.045f, w = sh * 0.17f;
        final float x = buttonX() - sh * 0.02f - w, y = ladderY() + sh * 0.02f - h / 2f;
        if (full) {
            pill(g, false, 0.75f, 0.2f, 0.2f, 0.9f, x, y, w, h);
        } else {
            pill(g, false, 0f, 0f, 0f, 0.55f, x, y, w, h);
        }
        pill(g, true, 1f, 1f, 1f, full ? 0.9f : 0.35f, x, y, w, h);
        g.drawText(full ? "Full Control" : "Auto Pass", FSkinFont.forHeight(h * 0.5f), full ? TEXT : DIM, x, y, w, h, false, Align.center, true);
        hits.add(new Hit(new Rectangle(x, y, w, h), () -> forge.gamemodes.match.YieldController.toggleAutoPassNoActions(
                MatchController.instance.getGameController()), null));
    }

    /** "Play or Draw?" from Forge, shown the Arena way: two big buttons in the middle. @return whether it's showing */
    private boolean drawPlayDrawChoice(final Graphics g) {
        final VPrompt prompt = screen.getActivePromptForArena();
        if (prompt == null) {
            return false;
        }
        final FButton ok = prompt.getBtnOk(), cancel = prompt.getBtnCancel();
        final Localizer loc = Localizer.getInstance();
        if (!ok.isEnabled() || !cancel.isEnabled() || !loc.getMessage("lblPlay").equals(ok.getText())
                || !loc.getMessage("lblDraw").equals(cancel.getText())) {
            return false;
        }
        g.fillRect(new Color(0f, 0f, 0f, 0.45f), 0, sh * 0.3f, sw, sh * 0.4f);
        g.drawText("Choose if You Will Draw First or Play First", FSkinFont.forHeight(sh * 0.055f), TEXT, 0, sh * 0.34f, sw, sh * 0.07f, false, Align.center, true);
        g.drawText("The player who plays first skips their first draw. It is usually best to play first.", FSkinFont.get(12), DIM,
                0, sh * 0.41f, sw, sh * 0.05f, false, Align.center, true);
        final float bw = sw * 0.16f, bh = sh * 0.085f, by = sh * 0.50f;
        drawBigButton(g, sw / 2f - bw - sh * 0.03f, by, bw, bh, "Draw First", BLUE_BTN, true);
        hits.add(new Hit(new Rectangle(sw / 2f - bw - sh * 0.03f, by, bw, bh), cancel::trigger, null));
        drawBigButton(g, sw / 2f + sh * 0.03f, by, bw, bh, "Play First", ORANGE, true);
        hits.add(new Hit(new Rectangle(sw / 2f + sh * 0.03f, by, bw, bh), ok::trigger, null));
        return true;
    }

    // VS intro
    private long introStart = -1;
    private boolean introDone;

    private void drawIntro(final Graphics g, final GameView game, final VPlayerPanel mePanel, final PlayerView them) {
        if (introDone || !forge.gui.GuiBase.isNetPlay(MatchController.instance)) {
            return; //Adventure fights already open with their own VS screen
        }
        if (introStart < 0) {
            if (game.getTurn() > 1) { //joined late (or came back): no intro
                introDone = true;
                return;
            }
            introStart = System.currentTimeMillis();
        }
        final float t = (System.currentTimeMillis() - introStart) / 1000f;
        if (t > 3.2f) {
            introDone = true;
            return;
        }
        final float a = t > 2.6f ? (3.2f - t) / 0.6f : 1f;
        g.setAlphaComposite(a);
        g.fillRect(new Color(0.03f, 0.04f, 0.06f, 0.96f), 0, 0, sw, sh);
        final float in = Math.min(1f, t / 0.45f);
        final float ease = 1f - (1f - in) * (1f - in);
        //you on the left, them on the right, sliding in
        final float pic = sh * 0.5f, py = sh * 0.17f;
        final float lx = sw * 0.12f - (1f - ease) * sw * 0.3f, rx = sw * 0.88f - pic + (1f - ease) * sw * 0.3f;
        final PlayerView me = mePanel.getPlayer();
        drawIntroSide(g, me, lx, py, pic, true);
        drawIntroSide(g, them, rx, py, pic, false);
        final float vsSize = sh * 0.22f * (0.6f + 0.4f * ease);
        g.drawText("VS", FSkinFont.forHeight(vsSize), new Color(0.6f, 0.3f, 0.05f, 0.9f), 0, sh * 0.42f - vsSize / 2f + sh * 0.008f, sw + sh * 0.008f, vsSize, false, Align.center, true);
        g.drawText("VS", FSkinFont.forHeight(vsSize), GOLD, 0, sh * 0.42f - vsSize / 2f, sw, vsSize, false, Align.center, true);
        g.resetAlphaComposite();
        hits.add(new Hit(new Rectangle(0, 0, sw, sh), () -> introDone = true, null));
    }

    private void drawIntroSide(final Graphics g, final PlayerView p, final float x, final float y, final float s, final boolean mine) {
        glow(g, x, y, s, s, s * 0.06f, mine ? GOLD : new Color(0.45f, 0.72f, 1f, 1f));
        if (mine) {
            final forge.adventure.util.EmeraldCosmetics.Item f = forge.adventure.util.EmeraldCosmetics.equippedFrame();
            final forge.adventure.util.EmeraldCosmetics.Item t = forge.adventure.util.EmeraldCosmetics.equippedTitle();
            final FImage av = MatchController.getPlayerAvatar(p);
            if (av != null) {
                g.drawImage(av, x, y, s, s);
            }
            EmeraldLook.drawPicture(g, new Rectangle(screenPos.x + x, screenPos.y + y, s, s), forge.adventure.util.EmeraldAvatars.equippedId(),
                    f == null ? "" : f.color, "", "");
            final String title = t == null ? "" : t.name;
            g.drawText(p.getName(), FSkinFont.forHeight(sh * 0.06f), TEXT, x - s * 0.2f, y + s + sh * 0.03f, s * 1.4f, sh * 0.07f, false, Align.center, true);
            if (!title.isEmpty()) {
                g.drawText(title, FSkinFont.forHeight(sh * 0.035f), GOLD, x - s * 0.2f, y + s + sh * 0.1f, s * 1.4f, sh * 0.05f, false, Align.center, true);
            }
            g.drawText("Lv " + forge.adventure.util.EmeraldAccount.level(), FSkinFont.forHeight(sh * 0.03f), DIM, x - s * 0.2f, y + s + sh * 0.15f, s * 1.4f, sh * 0.04f, false, Align.center, true);
        } else {
            final FImage av = MatchController.getPlayerAvatar(p);
            if (av != null) {
                g.drawImage(av, x, y, s, s);
            }
            g.drawText(p.getName(), FSkinFont.forHeight(sh * 0.06f), TEXT, x - s * 0.2f, y + s + sh * 0.03f, s * 1.4f, sh * 0.07f, false, Align.center, true);
            g.drawText("Opponent", FSkinFont.forHeight(sh * 0.035f), DIM, x - s * 0.2f, y + s + sh * 0.1f, s * 1.4f, sh * 0.05f, false, Align.center, true);
        }
        g.drawRoundRect(Math.max(2f, s * 0.012f), new Color(0.85f, 0.72f, 0.45f, 1f), x, y, s, s, s * 0.05f);
    }

    // the timer: idle too long on your decision and a rope burns down, then the game passes for you;
    // online, someone is waiting on you, so 3 timeouts lose the game
    private static final float IDLE_SECONDS = 40f, ROPE_SECONDS = 20f;
    private static final int TIMEOUTS_TO_LOSE = 3;
    private long lastInput = System.currentTimeMillis();
    private String lastPromptKey = "";
    private int timeouts;
    private boolean conceded;

    private void drawTimer(final Graphics g, final GameView game, final PlayerView me) {
        final boolean online = forge.gui.GuiBase.isNetPlay(MatchController.instance);
        if (conceded || game.isGameOver()) {
            return;
        }
        final VPrompt prompt = screen.getActivePromptForArena();
        if (prompt == null) {
            return;
        }
        final FButton ok = prompt.getBtnOk(), cancel = prompt.getBtnCancel();
        if (EmeraldArenaChooser.active() || EmeraldArenaAsk.active() || EmeraldArenaInspect.active() || EmeraldArenaMenu.active()) {
            lastInput = System.currentTimeMillis(); //looking at something: the clock waits
        }
        final boolean myDecision = (ok.isEnabled() && ok.isVisible()) || (cancel.isEnabled() && cancel.isVisible());
        final String key = prompt.getMessage() + "|" + ok.getText() + "|" + cancel.getText() + "|" + myDecision;
        if (!key.equals(lastPromptKey)) {
            lastPromptKey = key;
            lastInput = System.currentTimeMillis();
        }
        //timeouts so far, beside your name
        if (timeouts > 0) {
            g.drawText("Timeouts " + timeouts + "/" + TIMEOUTS_TO_LOSE, FSkinFont.get(11), RED, portraitX(), portraitY(false) - sh * 0.08f, sw * 0.2f, sh * 0.04f, false, Align.left, true);
        }
        if (!myDecision) {
            return;
        }
        final float idle = (System.currentTimeMillis() - lastInput) / 1000f;
        if (idle < IDLE_SECONDS) {
            return;
        }
        final float left = 1f - (idle - IDLE_SECONDS) / ROPE_SECONDS;
        if (left <= 0f && !online) {
            return; //Adventure: nobody is waiting on you, so the rope is only a reminder and never plays for you
        }
        if (left <= 0f) {
            if (online) {
                timeouts++;
            }
            lastInput = System.currentTimeMillis();
            if (online && timeouts >= TIMEOUTS_TO_LOSE) {
                conceded = true;
                ThreadUtil.invokeInGameThread(MatchController.instance::concede);
            } else if (ok.isEnabled()) {
                ok.trigger(); //time's up: the game passes for you
            } else {
                cancel.trigger();
            }
            return;
        }
        drawRope(g, left, false);
    }

    /** Arena's rope: an hourglass on the left and a glowing blue line that burns back toward it. */
    private void drawRope(final Graphics g, final float left, final boolean theirs) {
        final float y = theirs ? sh * 0.43f : sh * 0.585f;
        final float x0 = m + sh * 0.09f, full = sw * 0.80f - x0;
        final float w = full * Math.max(0f, left);
        final float pulse = 0.5f + 0.5f * (float) Math.sin(now() * 6f);
        final Color blue = new Color(0.35f, 0.78f, 1f, 1f);
        //glow, line, bright core
        g.fillRect(new Color(0.3f, 0.7f, 1f, 0.12f + 0.08f * pulse), x0, y - sh * 0.011f, w, sh * 0.022f);
        g.fillRect(new Color(0.35f, 0.78f, 1f, 0.55f), x0, y - sh * 0.005f, w, sh * 0.010f);
        g.fillRect(new Color(0.85f, 0.97f, 1f, 1f), x0, y - sh * 0.0018f, w, sh * 0.0036f);
        //the burning end
        g.fillCircle(new Color(0.6f, 0.9f, 1f, 0.35f + 0.3f * pulse), x0 + w, y, sh * 0.016f);
        g.fillCircle(new Color(1f, 1f, 1f, 0.95f), x0 + w, y, sh * 0.006f);
        if ((System.currentTimeMillis() / 60L) % 3L == 0L) {
            fx.sparks(x0 + w, y, 1, blue);
        }
        //the hourglass in a dark diamond
        final float hs = sh * 0.032f, hx = x0 - hs * 0.2f;
        g.fillTriangle(new Color(0f, 0f, 0f, 0.7f), hx - hs, y, hx, y - hs, hx + hs, y);
        g.fillTriangle(new Color(0f, 0f, 0f, 0.7f), hx - hs, y, hx, y + hs, hx + hs, y);
        final float gs = hs * 0.55f;
        g.fillTriangle(blue, hx - gs * 0.7f, y - gs, hx + gs * 0.7f, y - gs, hx, y);
        g.fillTriangle(blue, hx - gs * 0.7f, y + gs, hx + gs * 0.7f, y + gs, hx, y);
        g.drawLine(Math.max(1.5f, sh * 0.003f), new Color(0.85f, 0.97f, 1f, 1f), hx - gs * 0.8f, y - gs, hx + gs * 0.8f, y - gs);
        g.drawLine(Math.max(1.5f, sh * 0.003f), new Color(0.85f, 0.97f, 1f, 1f), hx - gs * 0.8f, y + gs, hx + gs * 0.8f, y + gs);
    }

    // zone panels: graveyard / exile laid out in a row, with Done
    private String zoneTitle;
    private List<CardView> zoneCards;
    private float zoneScroll;

    /** A pile: its cards if you can see them (revealed), otherwise its card backs and count. */
    private static void openPile(final String title, final PlayerView p, final ZoneType z) {
        final List<CardView> seen = new ArrayList<>();
        for (final CardView c : p.getCards(z)) {
            if (c != null && !c.isFaceDown() && c.getCurrentState() != null && c.getCurrentState().getName() != null
                    && !c.getCurrentState().getName().isEmpty() && MatchController.instance.mayView(c)) {
                seen.add(c);
            }
        }
        if (!seen.isEmpty() && seen.size() == p.getZoneSize(z)) {
            EmeraldArenaChooser.openView(title, seen);
        } else {
            EmeraldArenaChooser.openBacks(title, p.getZoneSize(z), MatchController.getPlayerSleeve(p));
        }
    }

    private void openZone(final String title, final List<CardView> cards) {
        final List<CardView> list = new ArrayList<>(cards);
        java.util.Collections.reverse(list); //newest first
        EmeraldArenaChooser.openView(title, list);
    }

    private void drawZonePanel(final Graphics g) {
        if (zoneCards == null) {
            return;
        }
        hits.clear(); //the panel takes every tap while it's open
        g.fillRect(new Color(0f, 0f, 0f, 0.78f), 0, 0, sw, sh);
        g.drawText(zoneTitle, FSkinFont.forHeight(sh * 0.06f), TEXT, 0, sh * 0.04f, sw, sh * 0.07f, false, Align.center, true);
        g.drawText(zoneCards.size() + (zoneCards.size() == 1 ? " Card" : " Cards"), FSkinFont.get(12), DIM, 0, sh * 0.11f, sw, sh * 0.04f, false, Align.center, true);
        final float ch = sh * 0.55f, cw = ch * 0.716f, gap = sh * 0.02f;
        final float total = zoneCards.size() * (cw + gap) - gap;
        final float maxScroll = Math.max(0f, total - sw * 0.9f);
        zoneScroll = Math.max(0f, Math.min(zoneScroll, maxScroll));
        float x = total < sw * 0.9f ? (sw - total) / 2f : sw * 0.05f - zoneScroll;
        final float y = sh * 0.18f;
        for (final CardView c : zoneCards) {
            if (x + cw > 0 && x < sw) {
                CardRenderer.drawCard(g, c, x, y, cw, ch, CardRenderer.CardStackPosition.Top);
                final List<CardView> all = zoneCards;
                hits.add(new Hit(new Rectangle(x, y, cw, ch), () -> zoom(all, c), () -> zoom(all, c)));
            }
            x += cw + gap;
        }
        final float bw = sw * 0.14f, bh = sh * 0.075f, bx = sw / 2f - bw / 2f, by = sh * 0.82f;
        drawBigButton(g, bx, by, bw, bh, "Done", ORANGE, true);
        hits.add(new Hit(new Rectangle(bx, by, bw, bh), () -> zoneCards = null, null));
    }

    // ---- stage 3: targeting lines, hit numbers, dragging cards ----

    /** Curved lines from the top of the stack to what it targets. */
    private void drawTargets(final Graphics g, final GameView game, final Map<Integer, Rectangle> tiles, final PlayerView me, final PlayerView them) {
        if (game.getStack().isEmpty()) {
            return;
        }
        final StackItemView top = game.getStack().get(0);
        final Rectangle sr = stackRects.get(top.getId());
        if (sr == null || hiddenStack.contains(top.getId())) {
            return;
        }
        final float sx = sr.x + sr.width * 0.15f, sy = sr.y + sr.height * 0.35f;
        final boolean mineItem = top.getActivatingPlayer() != null && MatchController.instance.isLocalPlayer(top.getActivatingPlayer());
        final Color line = mineItem ? new Color(1f, 0.72f, 0.28f, 1f) : new Color(0.4f, 0.8f, 1f, 1f);
        final float thick = Math.max(2f, sh * 0.006f);
        try {
            if (top.getTargetCards() != null) {
                for (final CardView t : top.getTargetCards()) {
                    final Rectangle r = tiles.get(t.getId());
                    if (r != null) {
                        EmeraldArenaFx.arc(g, sx, sy, r.x + r.width / 2f, r.y + r.height / 2f, line, thick);
                    }
                }
            }
            if (top.getTargetPlayers() != null) {
                for (final PlayerView p : top.getTargetPlayers()) {
                    EmeraldArenaFx.arc(g, sx, sy, lifeX(), lifeY(p == them), line, thick);
                }
            }
            if (top.getTargetStackItems() != null) {
                for (final StackItemView t : top.getTargetStackItems()) {
                    final Rectangle r = stackRects.get(t.getId());
                    if (r != null) {
                        EmeraldArenaFx.arc(g, sx, sy, r.x + r.width * 0.3f, r.y + r.height * 0.2f, line, thick);
                    }
                }
            }
        } catch (final Exception ignored) {
            //targets changed while drawing
        }
    }

    /** Floating numbers: damage and life changes rise and fade where they happened. */
    private static final class Floater {
        final String text;
        final Color color;
        final float x, y;
        final long start = System.currentTimeMillis();

        Floater(final String text, final Color color, final float x, final float y) {
            this.text = text;
            this.color = color;
            this.x = x;
            this.y = y;
        }
    }

    private final List<Floater> floaters = new ArrayList<>();
    private final Map<Integer, Integer> lastDamage = new java.util.HashMap<>();
    private final Map<PlayerView, Integer> lastLife = new java.util.HashMap<>();

    private void trackHits(final Graphics g, final GameView game, final Map<Integer, Rectangle> tiles, final PlayerView me, final PlayerView them) {
        for (final PlayerView p : new PlayerView[] {me, them}) {
            final Integer before = lastLife.put(p, p.getLife());
            if (before != null && before != p.getLife()) {
                final int d = p.getLife() - before;
                final float y = p == them ? lifeY(true) + lifeRadius() * 1.6f : lifeY(false) - lifeRadius() * 1.9f;
                floaters.add(new Floater((d > 0 ? "+" : "") + d, d > 0 ? new Color(0.4f, 1f, 0.5f, 1f) : RED, lifeX() + lifeRadius() * 2.6f, y));
                if (d < 0) {
                    fx.sparks(lifeX(), lifeY(p == them), 22, new Color(1f, 0.82f, 0.35f, 1f));
                }
            }
        }
        for (final Map.Entry<Integer, Rectangle> e : tiles.entrySet()) {
            final CardView c = findCard(game, e.getKey());
            if (c == null) {
                continue;
            }
            final Integer before = lastDamage.put(c.getId(), c.getDamage());
            if (before != null && c.getDamage() > before) {
                final Rectangle r = e.getValue();
                floaters.add(new Floater("-" + (c.getDamage() - before), RED, r.x + r.width / 2f, r.y + r.height * 0.3f));
                fx.sparks(r.x + r.width / 2f, r.y + r.height / 2f, 18, new Color(1f, 0.82f, 0.35f, 1f));
            }
        }
    }

    private static CardView findCard(final GameView game, final int id) {
        for (final PlayerView p : game.getPlayers()) {
            for (final CardView c : p.getCards(ZoneType.Battlefield)) {
                if (c.getId() == id) {
                    return c;
                }
            }
        }
        return null;
    }

    private void drawFloaters(final Graphics g) {
        final long nowMs = System.currentTimeMillis();
        for (int i = floaters.size() - 1; i >= 0; i--) {
            final Floater f = floaters.get(i);
            final float t = (nowMs - f.start) / 1000f;
            if (t > 1.4f) {
                floaters.remove(i);
                continue;
            }
            final float a = t > 0.9f ? (1.4f - t) / 0.5f : 1f;
            final float rise = t * sh * 0.08f;
            final float burst = t < 0.25f ? (0.25f - t) / 0.25f : 0f;
            if (burst > 0f && f.color == RED) { //a spark ring where it hit
                g.drawCircle(Math.max(2f, sh * 0.006f), new Color(1f, 0.75f, 0.3f, burst), f.x, f.y, sh * 0.07f * (1.2f - burst));
            }
            final float th = sh * 0.075f;
            g.setAlphaComposite(a);
            g.drawText(f.text, FSkinFont.forHeight(th), new Color(0f, 0f, 0f, 0.7f), f.x - sw * 0.1f + 2f, f.y - th / 2f - rise + 2f, sw * 0.2f, th, false, Align.center, true);
            g.drawText(f.text, FSkinFont.forHeight(th), f.color, f.x - sw * 0.1f, f.y - th / 2f - rise, sw * 0.2f, th, false, Align.center, true);
            g.resetAlphaComposite();
        }
    }

    // ---- motion: the played card grows big in the middle, cards glide into place, creatures shatter ----

    /** A card on its way somewhere: from your hand (or theirs) to the battlefield or the stack. */
    private static final class Flight {
        final CardView card;
        final Rectangle from;
        final boolean spotlight, toStack, mine;
        final int destId;
        final long start = System.currentTimeMillis();
        Rectangle lastDest;

        Flight(final CardView card, final Rectangle from, final boolean spotlight, final int destId, final boolean toStack, final boolean mine) {
            this.card = card;
            this.from = from;
            this.spotlight = spotlight;
            this.destId = destId;
            this.toStack = toStack;
            this.mine = mine;
        }

        float length() {
            return spotlight ? 0.95f : 0.38f;
        }
    }

    /** A card leaving the battlefield: flying to a pile, or shattering. */
    private static final class Ghost {
        static final int FLY = 0, SHATTER = 1, EXILE = 2;
        final CardView card;
        final Rectangle from, to;
        final int kind;
        final long start = System.currentTimeMillis();

        Ghost(final CardView card, final Rectangle from, final Rectangle to, final int kind) {
            this.card = card;
            this.from = from;
            this.to = to;
            this.kind = kind;
        }
    }

    private final List<Flight> flights = new ArrayList<>();
    private final List<Ghost> ghosts = new ArrayList<>();
    private final java.util.Set<Integer> hiddenTiles = new java.util.HashSet<>(), hiddenStack = new java.util.HashSet<>();
    private final Map<String, Rectangle> pileRects = new java.util.HashMap<>();
    private Map<Integer, Rectangle> prevTiles = new java.util.HashMap<>(), prevHand = new java.util.HashMap<>();
    private Map<Integer, CardView> prevTileCards = new java.util.HashMap<>(), prevHandCards = new java.util.HashMap<>();
    private Map<Integer, Rectangle> prevStackRects = new java.util.HashMap<>();
    private final Map<Integer, Integer> prevStackSource = new java.util.HashMap<>();
    private java.util.Set<Integer> prevBattle;
    private PhaseType prevPhase;
    private long lungeStart;
    private boolean impactPending;
    private CardView sagaCard;
    private long sagaStart;

    private Rectangle oppHandRect() {
        final float ch = sh * 0.15f, cw = ch * 0.716f;
        return new Rectangle(sw * 0.30f - cw / 2f, -ch * 0.3f, cw, ch);
    }

    private Rectangle centerRect() {
        final float ch = sh * 0.5f, cw = ch * 0.716f;
        return new Rectangle(sw / 2f - cw / 2f, sh * 0.45f - ch / 2f, cw, ch);
    }

    /** Compares the game with the last frame and starts the animations for whatever moved. */
    // ---- recent plays: the last cards played, down the left side ----
    private final List<CardView> history = new ArrayList<>();
    private final List<Boolean> historyMine = new ArrayList<>();

    private void remember(final CardView c, final boolean mine) {
        history.add(0, c);
        historyMine.add(0, mine);
        while (history.size() > 6) {
            history.remove(history.size() - 1);
            historyMine.remove(historyMine.size() - 1);
        }
    }

    private void drawHistory(final Graphics g) {
        if (history.isEmpty()) {
            return;
        }
        final float iw = sh * 0.085f, ih = sh * 0.058f, gap = sh * 0.008f;
        final float x = m, y0 = sh * 0.19f;
        final List<CardView> all = new ArrayList<>(history);
        for (int i = 0; i < history.size(); i++) {
            final CardView c = history.get(i);
            final float y = y0 + i * (ih + gap);
            final float a = 1f - i * 0.11f;
            g.setAlphaComposite(a);
            g.fillRoundRect(new Color(0f, 0f, 0f, 0.6f), x, y, iw, ih, ih * 0.15f);
            try {
                final FImageComplex art = c.isFaceDown() ? null : CardRenderer.getCardArt(c);
                if (art != null && art.getTexture() != null) {
                    g.startClip(x, y, iw, ih);
                    drawCover(g, art, x, y, iw, ih);
                    g.endClip();
                }
            } catch (final Exception ignored) {
                //no art yet
            }
            final boolean mine = historyMine.get(i);
            g.drawRoundRect(Math.max(1.5f, sh * 0.003f), mine ? new Color(1f, 0.72f, 0.3f, 1f) : new Color(0.4f, 0.75f, 1f, 1f), x, y, iw, ih, ih * 0.15f);
            g.resetAlphaComposite();
            hits.add(new Hit(new Rectangle(x, y, iw, ih), () -> zoom(all, c), () -> zoom(all, c)));
        }
    }

    private GameView motionGame;

    private void startMotion(final GameView game, final PlayerView me, final PlayerView them) {
        if (game != motionGame) { //a new game: start fresh
            motionGame = game;
            prevMyHand = null;
            drawSlides.clear();
            history.clear();
            historyMine.clear();
            prevBattle = null;
            flights.clear();
            ghosts.clear();
            prevStackSource.clear();
        }
        final java.util.Set<Integer> nowBattle = new java.util.HashSet<>();
        final Map<Integer, CardView> nowCards = new java.util.HashMap<>();
        for (final PlayerView p : game.getPlayers()) {
            for (final CardView c : p.getCards(ZoneType.Battlefield)) {
                nowBattle.add(c.getId());
                nowCards.put(c.getId(), c);
            }
        }
        final List<StackItemView> stack = new ArrayList<>(game.getStack());
        final Map<Integer, Integer> nowStack = new java.util.HashMap<>();
        for (final StackItemView it : stack) {
            nowStack.put(it.getId(), it.getSourceCard() == null ? -1 : it.getSourceCard().getId());
        }
        if (prevBattle != null && !game.isGameOver()) {
            //spells and abilities going on the stack
            for (final StackItemView it : stack) {
                if (prevStackSource.containsKey(it.getId())) {
                    continue;
                }
                final CardView src = it.getSourceCard();
                if (src == null) {
                    continue;
                }
                final boolean mineItem = it.getActivatingPlayer() == me;
                if (!it.isAbility()) { //a spell: from the hand to the middle, then onto the stack
                    Rectangle from = src.getId() == lastDropId ? lastDropRect : prevHand.get(src.getId());
                    if (from == null && !mineItem) {
                        from = oppHandRect();
                    }
                    flights.add(new Flight(src, from, true, it.getId(), true, mineItem));
                    forge.adventure.util.EmeraldSfx.play("arena_play", 0.7f, 1f);
                    remember(src, mineItem);
                } else { //an ability: from its card to the stack
                    flights.add(new Flight(src, prevTiles.get(src.getId()), false, it.getId(), true, mineItem));
                }
            }
            //cards arriving on the battlefield
            for (final Integer id : nowBattle) {
                if (prevBattle.contains(id)) {
                    continue;
                }
                final CardView c = nowCards.get(id);
                final boolean mineCard = c.getController() == me;
                Rectangle from = id == lastDropId ? lastDropRect : prevHand.get(id);
                boolean spot = from != null;
                if (from == null) {
                    for (final Map.Entry<Integer, Integer> e : prevStackSource.entrySet()) {
                        if (e.getValue().equals(id)) {
                            from = prevStackRects.get(e.getKey()); //a spell resolving
                        }
                    }
                }
                if (from == null && !mineCard && c.getCurrentState().isLand()) {
                    from = oppHandRect(); //their land drop
                    spot = true;
                }
                if (spot && c.getCurrentState().isLand()) {
                    remember(c, mineCard);
                }
                flights.add(new Flight(c, from, spot, id, false, mineCard));
                if (c.getCurrentState().getType().isSaga()) {
                    sagaCard = c;
                    sagaStart = System.currentTimeMillis() + (long) ((spot ? 0.95f : 0.38f) * 1000f);
                }
            }
            //cards leaving the battlefield
            for (final Integer id : prevBattle) {
                if (nowBattle.contains(id)) {
                    continue;
                }
                final CardView c = prevTileCards.get(id);
                final Rectangle r = prevTiles.get(id);
                if (c == null || r == null) {
                    continue;
                }
                leave(c, r, me);
            }
            //spells that resolved into a graveyard, and cards discarded from your hand
            for (final Map.Entry<Integer, Integer> e : prevStackSource.entrySet()) {
                if (nowStack.containsKey(e.getKey())) {
                    continue;
                }
                final Rectangle r = prevStackRects.get(e.getKey());
                final CardView src = findAnyCard(game, e.getValue());
                if (r != null && src != null && src.getZone() == ZoneType.Graveyard) {
                    ghosts.add(new Ghost(src, r, pileFor(src, ZoneType.Graveyard, me), Ghost.FLY));
                }
            }
            for (final Map.Entry<Integer, CardView> e : prevHandCards.entrySet()) {
                final CardView c = e.getValue();
                if (c.getZone() == ZoneType.Graveyard || c.getZone() == ZoneType.Exile) {
                    ghosts.add(new Ghost(c, prevHand.get(e.getKey()), pileFor(c, c.getZone(), me), c.getZone() == ZoneType.Exile ? Ghost.EXILE : Ghost.FLY));
                }
            }
            //combat: a whoosh when the attack is locked in, then they strike
            final PhaseType ph = game.getPhase();
            final CombatView combat = game.getCombat();
            final boolean anyAttack = combat != null && combat.getNumAttackers() > 0;
            if (ph != prevPhase && anyAttack) {
                if (prevPhase == PhaseType.COMBAT_DECLARE_ATTACKERS) {
                    forge.adventure.util.EmeraldSfx.play("arena_attack", 0.8f, 1f);
                }
                if (ph == PhaseType.COMBAT_FIRST_STRIKE_DAMAGE || ph == PhaseType.COMBAT_DAMAGE) {
                    lungeStart = System.currentTimeMillis();
                    impactPending = true;
                }
            }
        }
        prevPhase = game.getPhase();
        prevBattle = nowBattle;
        prevStackSource.clear();
        prevStackSource.putAll(nowStack);
        //which tiles and stack cards are still flying in
        hiddenTiles.clear();
        hiddenStack.clear();
        final long now = System.currentTimeMillis();
        for (int i = flights.size() - 1; i >= 0; i--) {
            final Flight f = flights.get(i);
            if ((now - f.start) / 1000f >= f.length()) {
                flights.remove(i);
                continue;
            }
            if (f.toStack) {
                hiddenStack.add(f.destId);
            } else {
                hiddenTiles.add(f.destId);
            }
        }
        //the strike lands
        if (impactPending && now - lungeStart > 190L) {
            impactPending = false;
            boolean any = false;
            for (final float[] t : lungeTo.values()) {
                fx.impact(t[0], t[1]);
                any = true;
            }
            if (any) {
                forge.adventure.util.EmeraldSfx.play("arena_impact", 0.9f, 1f);
            }
        }
    }

    private void leave(final CardView c, final Rectangle r, final PlayerView me) {
        final ZoneType z = c.getZone();
        final boolean creature = c.getCurrentState().isCreature();
        if (creature && (z == ZoneType.Graveyard || z == null)) {
            ghosts.add(new Ghost(c, r, z == null ? null : pileFor(c, ZoneType.Graveyard, me), Ghost.SHATTER));
            fx.sparks(r.x + r.width / 2f, r.y + r.height / 2f, 26, rimFor(c));
            forge.adventure.util.EmeraldSfx.play("arena_shatter", 0.8f, 1f);
        } else if (z == ZoneType.Exile) {
            ghosts.add(new Ghost(c, r, pileFor(c, ZoneType.Exile, me), Ghost.EXILE));
        } else if (z == ZoneType.Hand) {
            final boolean mine = c.getOwner() == me;
            final float ch = sh * 0.27f, cw = ch * 0.716f;
            ghosts.add(new Ghost(c, r, mine ? new Rectangle(sw / 2f - cw / 2f, sh, cw, ch) : oppHandRect(), Ghost.FLY));
        } else if (z == ZoneType.Graveyard || z == ZoneType.Library) {
            ghosts.add(new Ghost(c, r, pileFor(c, z, me), Ghost.FLY));
        } else {
            ghosts.add(new Ghost(c, r, null, Ghost.SHATTER));
        }
    }

    private Rectangle pileFor(final CardView c, final ZoneType z, final PlayerView me) {
        final PlayerView owner = c.getOwner();
        return pileRects.get((owner == me ? "me|" : "them|") + z);
    }

    private static CardView findAnyCard(final GameView game, final int id) {
        for (final PlayerView p : game.getPlayers()) {
            for (final ZoneType z : new ZoneType[] {ZoneType.Graveyard, ZoneType.Exile, ZoneType.Battlefield, ZoneType.Hand}) {
                for (final CardView c : p.getCards(z)) {
                    if (c.getId() == id) {
                        return c;
                    }
                }
            }
        }
        return null;
    }

    /** Where an attacker (or blocker) is in its strike: it lunges toward its target and back. */
    private float[] lungeOffset(final int id, final float cx, final float cy) {
        final float t = (System.currentTimeMillis() - lungeStart) / 1000f;
        final float[] to = lungeTo.get(id);
        if (to == null || t < 0f || t > 0.45f) {
            return null;
        }
        final float k = (float) Math.sin(Math.PI * t / 0.45f) * 0.38f;
        float dx = (to[0] - cx) * k, dy = (to[1] - cy) * k;
        final float d = (float) Math.sqrt(dx * dx + dy * dy), max = sh * 0.2f;
        if (d > max) {
            dx *= max / d;
            dy *= max / d;
        }
        return new float[] {dx, dy};
    }

    private static float ease(final float t) {
        final float u = Math.max(0f, Math.min(1f, t));
        return u * u * (3f - 2f * u);
    }

    private static Rectangle lerp(final Rectangle a, final Rectangle b, final float t) {
        return new Rectangle(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.width + (b.width - a.width) * t, a.height + (b.height - a.height) * t);
    }

    /** A card-shaped box standing in a tile's place. */
    private static Rectangle cardIn(final Rectangle r) {
        final float h = Math.max(r.height, r.width / 0.716f * 0.8f), w = h * 0.716f;
        return new Rectangle(r.x + r.width / 2f - w / 2f, r.y + r.height / 2f - h / 2f, w, h);
    }

    private void drawMotion(final Graphics g, final Map<Integer, Rectangle> tiles) {
        final long now = System.currentTimeMillis();
        //leaving cards first, under the arrivals
        for (int i = ghosts.size() - 1; i >= 0; i--) {
            final Ghost gh = ghosts.get(i);
            final float t = (now - gh.start) / 1000f;
            if (gh.from == null || t > (gh.kind == Ghost.SHATTER ? 0.8f : 0.5f)) {
                ghosts.remove(i);
                continue;
            }
            if (gh.kind == Ghost.SHATTER) {
                drawShatter(g, gh, t / 0.8f);
                continue;
            }
            final Rectangle from = cardIn(gh.from);
            final Rectangle to = gh.to != null ? gh.to : from;
            final Rectangle r = lerp(from, to, ease(t / 0.5f));
            final float a = gh.kind == Ghost.EXILE ? 1f - t / 0.5f : 1f - 0.4f * t / 0.5f;
            if (gh.kind == Ghost.EXILE) {
                glow(g, r.x, r.y, r.width, r.height, r.width * 0.06f, new Color(0.75f, 0.55f, 1f, a));
            }
            g.setAlphaComposite(Math.max(0f, a));
            CardRenderer.drawCard(g, gh.card, r.x, r.y, r.width, r.height, CardRenderer.CardStackPosition.Top);
            g.resetAlphaComposite();
        }
        //arrivals and the big moment in the middle
        for (final Flight f : flights) {
            final float t = (now - f.start) / 1000f;
            Rectangle dest = f.toStack ? stackRects.get(f.destId) : tiles.get(f.destId);
            if (dest == null) {
                dest = f.lastDest;
            }
            if (dest == null) {
                continue;
            }
            f.lastDest = dest;
            final Rectangle d = f.toStack ? dest : cardIn(dest);
            Rectangle r;
            float glowA = 0f;
            if (f.spotlight) {
                final Rectangle c = centerRect();
                final Rectangle from = f.from != null ? f.from : new Rectangle(c.x + c.width * 0.4f, c.y + c.height * 0.4f, c.width * 0.2f, c.height * 0.2f);
                if (t < 0.28f) {
                    r = lerp(from, c, ease(t / 0.28f));
                    glowA = t / 0.28f;
                } else if (t < 0.62f) {
                    final float pulse = 1f + 0.015f * (float) Math.sin((t - 0.28f) * 18f);
                    r = new Rectangle(c.x - c.width * (pulse - 1f) / 2f, c.y - c.height * (pulse - 1f) / 2f, c.width * pulse, c.height * pulse);
                    glowA = 1f;
                } else {
                    final float u = ease((t - 0.62f) / 0.33f);
                    r = lerp(c, d, u);
                    glowA = 1f - u;
                }
            } else {
                final Rectangle from = f.from != null ? cardIn(f.from)
                        : new Rectangle(d.x + d.width * 0.3f, d.y + d.height * 0.3f, d.width * 0.4f, d.height * 0.4f);
                r = lerp(from, d, ease(t / f.length()));
                glowA = 0.5f * (1f - t / f.length());
            }
            if (glowA > 0f) {
                final Color gc = f.mine ? new Color(1f, 0.62f, 0.22f, glowA) : new Color(0.4f, 0.72f, 1f, glowA);
                glow(g, r.x, r.y, r.width, r.height, r.width * 0.06f, gc);
                glow(g, r.x, r.y, r.width, r.height, r.width * 0.06f, gc);
            }
            CardRenderer.drawCard(g, f.card, r.x, r.y, r.width, r.height, CardRenderer.CardStackPosition.Top);
        }
        drawSaga(g);
    }

    /** A creature that died breaks into pieces that fly apart and fade. */
    private void drawShatter(final Graphics g, final Ghost gh, final float t) {
        final Rectangle r = gh.from;
        final int cols = 4, rows = 3;
        final float pw = r.width / cols, ph = r.height / rows;
        FImageComplex art = null;
        try {
            art = gh.card.isFaceDown() ? null : CardRenderer.getCardArt(gh.card);
        } catch (final Exception ignored) {
            //no art
        }
        final java.util.Random rnd = new java.util.Random(gh.card.getId());
        final float a = Math.max(0f, 1f - t * 1.1f);
        for (int i = 0; i < cols; i++) {
            for (int j = 0; j < rows; j++) {
                final float px = r.x + i * pw, py = r.y + j * ph;
                final float dirX = (px + pw / 2f - (r.x + r.width / 2f)) / r.width + (rnd.nextFloat() - 0.5f) * 0.6f;
                final float dirY = (py + ph / 2f - (r.y + r.height / 2f)) / r.height + (rnd.nextFloat() - 0.5f) * 0.6f;
                final float dist = (float) Math.pow(t, 0.8f) * r.height * 1.4f;
                final float ox = dirX * dist, oy = dirY * dist + t * t * r.height * 0.9f;
                final float shrink = 1f - t * 0.5f;
                final float sx = px + ox + pw * (1f - shrink) / 2f, sy = py + oy + ph * (1f - shrink) / 2f;
                g.setAlphaComposite(a);
                g.startClip(sx, sy, pw * shrink, ph * shrink);
                if (art != null && art.getTexture() != null) {
                    drawCover(g, art, r.x + ox, r.y + oy, r.width, r.height);
                } else {
                    g.fillRect(rimFor(gh.card), r.x + ox, r.y + oy, r.width, r.height);
                }
                g.endClip();
                g.resetAlphaComposite();
                g.drawRect(Math.max(1f, sh * 0.002f), new Color(1f, 1f, 1f, a * 0.6f), sx, sy, pw * shrink, ph * shrink);
            }
        }
        if (t < 0.15f) { //the flash as it breaks
            g.fillRoundRect(new Color(1f, 1f, 1f, 0.7f * (1f - t / 0.15f)), r.x, r.y, r.width, r.height, r.height * 0.07f);
        }
    }

    /** A Saga coming in unrolls as a scroll in the middle, like Arena's saga entrance. */
    private void drawSaga(final Graphics g) {
        if (sagaCard == null) {
            return;
        }
        final float t = (System.currentTimeMillis() - sagaStart) / 1000f;
        if (t < 0f) {
            return;
        }
        if (t > 2.4f) {
            sagaCard = null;
            return;
        }
        if (t < 0.05f) {
            forge.adventure.util.EmeraldSfx.play("arena_saga", 0.8f, 1f);
        }
        final float open = ease(t / 0.5f), a = t > 2f ? 1f - (t - 2f) / 0.4f : 1f;
        final float w = sw * 0.30f, full = sh * 0.82f, h = full * open;
        final float x = sw / 2f - w / 2f, y = sh * 0.46f - h / 2f;
        g.setAlphaComposite(Math.max(0f, a));
        g.fillRect(new Color(0f, 0f, 0f, 0.35f), 0, 0, sw, sh);
        //the parchment
        g.fillGradientRect(new Color(0.92f, 0.85f, 0.66f, 1f), new Color(0.80f, 0.70f, 0.50f, 1f), false, x, y, w, h);
        g.fillGradientRect(new Color(0.55f, 0.42f, 0.25f, 0.35f), new Color(0.55f, 0.42f, 0.25f, 0f), false, x, y, w * 0.12f, h);
        g.fillGradientRect(new Color(0.55f, 0.42f, 0.25f, 0f), new Color(0.55f, 0.42f, 0.25f, 0.35f), false, x + w * 0.88f, y, w * 0.12f, h);
        if (open > 0.6f) {
            final float ia = (open - 0.6f) / 0.4f;
            final float pad = w * 0.08f;
            g.setAlphaComposite(Math.max(0f, a * ia));
            g.drawText(sagaCard.getCurrentState().getName(), FSkinFont.forHeight(sh * 0.045f), new Color(0.25f, 0.16f, 0.08f, 1f),
                    x + pad, y + h * 0.05f, w - pad * 2f, sh * 0.06f, false, Align.center, true);
            final float artY = y + h * 0.05f + sh * 0.07f, artH = h * 0.62f;
            try {
                final FImageComplex art = CardRenderer.getCardArt(sagaCard);
                if (art != null && art.getTexture() != null) {
                    drawCover(g, art, x + pad, artY, w - pad * 2f, artH);
                }
            } catch (final Exception ignored) {
                //no art
            }
            g.drawRect(Math.max(1f, sh * 0.003f), new Color(0.35f, 0.24f, 0.12f, 1f), x + pad, artY, w - pad * 2f, artH);
            //chapter numerals down the side
            final String[] roman = {"I", "II", "III", "IV"};
            for (int i = 0; i < 3; i++) {
                g.drawText(roman[i], FSkinFont.forHeight(sh * 0.035f), new Color(0.35f, 0.22f, 0.1f, 1f),
                        x + pad * 0.1f, artY + artH * (0.15f + i * 0.33f), pad * 0.8f, sh * 0.05f, false, Align.center, true);
            }
            g.setAlphaComposite(Math.max(0f, a));
        }
        //rolled ends
        final float rh = sh * 0.035f;
        for (final float ry : new float[] {y - rh / 2f, y + h - rh / 2f}) {
            g.fillRoundRect(new Color(0.62f, 0.48f, 0.28f, 1f), x - w * 0.03f, ry, w * 1.06f, rh, rh / 2f);
            g.fillRoundRect(new Color(0.85f, 0.74f, 0.52f, 1f), x - w * 0.03f, ry + rh * 0.15f, w * 1.06f, rh * 0.3f, rh * 0.15f);
        }
        g.resetAlphaComposite();
    }

    /** Remembers this frame, for spotting what moves next frame. */
    private void endMotion(final Map<Integer, Rectangle> tiles) {
        prevTiles = new java.util.HashMap<>(tiles);
        final Map<Integer, CardView> cards = new java.util.HashMap<>();
        final GameView game = MatchController.instance.getGameView();
        if (game != null) {
            for (final PlayerView p : game.getPlayers()) {
                for (final CardView c : p.getCards(ZoneType.Battlefield)) {
                    cards.put(c.getId(), c);
                }
            }
        }
        prevTileCards = cards;
        prevHand = new java.util.HashMap<>(handRects);
        prevHandCards = new java.util.HashMap<>(handCards);
        prevStackRects = new java.util.HashMap<>(stackRects);
    }

    // dragging: a card from your hand up onto the field plays it; a creature of yours dragged toward them attacks
    private CardView dragCard;
    private boolean dragFromHand, dragging;
    private float dragX, dragY, dragStartY;
    private final Map<Integer, Rectangle> handRects = new java.util.HashMap<>();
    private final Map<Integer, CardView> handCards = new java.util.HashMap<>();
    private final Map<Integer, Rectangle> myTiles = new java.util.HashMap<>();
    private final Map<Integer, CardView> myTileCards = new java.util.HashMap<>();

    private void drawDragged(final Graphics g) {
        if (dragCard == null || !dragFromHand || !dragging) {
            hoverKey = null;
            return;
        }
        final boolean willPlay = dragY < sh * 0.70f;
        final boolean aims = willPlay && aimsAtTarget(dragCard);
        //a card that targets rides above your finger with an arrow, so you can see exactly what you'd drop it on
        final float ch = aims ? sh * 0.22f : sh * 0.30f, cw = ch * 0.716f;
        final float cx = dragX, cy = aims ? dragY - ch * 0.80f : dragY;
        String key = null;
        if (aims) {
            final CardView over = tileCardAt(dragX, dragY);
            final PlayerView overPlayer = over == null ? playerAt(dragX, dragY) : null;
            Rectangle tr = null;
            if (over != null) {
                key = "c" + over.getId();
                tr = prevTiles.get(over.getId());
            } else if (overPlayer != null) {
                key = "p" + overPlayer.getId();
                final float r = lifeRadius();
                tr = new Rectangle(lifeX() - r, lifeY(!MatchController.instance.isLocalPlayer(overPlayer)) - r, r * 2f, r * 2f);
            }
            if (tr != null) {
                glow(g, tr.x, tr.y, tr.width, tr.height, tr.height * 0.07f, GLOW);
                EmeraldArenaFx.arc(g, cx, cy + ch / 2f, tr.x + tr.width / 2f, tr.y + tr.height / 2f, GLOW, Math.max(3f, sh * 0.008f));
            }
        }
        if (key == null ? hoverKey != null : !key.equals(hoverKey)) {
            hoverKey = key;
            hoverSince = System.currentTimeMillis();
        }
        if (willPlay) {
            glow(g, cx - cw / 2f, cy - ch / 2f, cw, ch, cw * 0.06f, GLOW);
        }
        CardRenderer.drawCard(g, dragCard, cx - cw / 2f, cy - ch / 2f, cw, ch, CardRenderer.CardStackPosition.Top);
        lastDropId = dragCard.getId();
        lastDropRect = new Rectangle(cx - cw / 2f, cy - ch / 2f, cw, ch);
    }

    /** What the dragged card is aimed at ("c"+card id or "p"+player id), and since when. */
    private String hoverKey;
    private long hoverSince;

    /** Auras and cards whose text says "target": they can be dropped onto what they target. */
    private static boolean aimsAtTarget(final CardView c) {
        try {
            final CardView.CardStateView st = c.getCurrentState();
            if (st == null || st.getType() == null || st.getType().isLand()) {
                return false;
            }
            if (st.getType().isAura()) {
                return true;
            }
            final String text = st.getOracleText();
            return text != null && text.toLowerCase().contains("target");
        } catch (final RuntimeException e) {
            return false;
        }
    }

    /** Where the last dragged card was let go, so it flies on from there. */
    private int lastDropId = -1;
    private Rectangle lastDropRect;

    @Override
    public boolean press(final float x, final float y) {
        lastInput = System.currentTimeMillis();
        dragCard = null;
        if (EmeraldArenaInspect.active() || EmeraldArenaMenu.active()) {
            return true;
        }
        if (EmeraldArenaAsk.active() && EmeraldArenaAsk.press(x, y)) {
            return true;
        }
        if (EmeraldArenaChooser.active() && EmeraldArenaChooser.press(x, y)) {
            return true;
        }
        for (final Map.Entry<Integer, Rectangle> e : handRects.entrySet()) {
            if (e.getValue().contains(x, y)) {
                dragCard = handCards.get(e.getKey());
                dragFromHand = true;
            }
        }
        if (dragCard == null) {
            for (final Map.Entry<Integer, Rectangle> e : myTiles.entrySet()) {
                if (e.getValue().contains(x, y)) {
                    dragCard = myTileCards.get(e.getKey());
                    dragFromHand = false;
                }
            }
        }
        dragX = x;
        dragY = y;
        dragStartY = y;
        dragging = false;
        if (isMulligan()) {
            dragCard = null; //no playing cards while choosing to keep
        }
        return false; //taps and long presses still go through
    }

    @Override
    public boolean pan(final float x, final float y, final float deltaX, final float deltaY, final boolean moreVertical) {
        if (EmeraldArenaInspect.active() || EmeraldArenaMenu.active()) {
            return true;
        }
        if (EmeraldArenaAsk.active() && EmeraldArenaAsk.pan(x, y)) {
            Gdx.graphics.requestRendering();
            return true;
        }
        if (EmeraldArenaChooser.active() && EmeraldArenaChooser.pan(x, y, deltaX)) {
            Gdx.graphics.requestRendering();
            return true;
        }
        if (zoneCards != null) {
            zoneScroll -= deltaX;
            return true;
        }
        if (dragCard == null) {
            return false;
        }
        dragX = x;
        dragY = y;
        if (!dragging && Math.abs(y - dragStartY) < sh * 0.03f) {
            return true; //not a drag yet
        }
        dragging = true;
        if (dragFromHand) {
            liftedCard = -1;
        }
        Gdx.graphics.requestRendering();
        return true;
    }

    @Override
    public boolean panStop(final float x, final float y) {
        if (EmeraldArenaInspect.active() || EmeraldArenaMenu.active()) {
            return true;
        }
        if (EmeraldArenaAsk.active() && EmeraldArenaAsk.panStop(x, y)) {
            return true;
        }
        if (EmeraldArenaChooser.active() && EmeraldArenaChooser.panStop(x, y)) {
            return true;
        }
        final CardView c = dragCard;
        final boolean fromHand = dragFromHand, moved = dragging;
        dragCard = null;
        dragging = false;
        if (c == null || !moved) {
            return false;
        }
        final GameView game = MatchController.instance.getGameView();
        if (fromHand && y < sh * 0.70f) {
            //dropped on something: that's its target once the game asks (drag a removal spell onto a creature).
            //Only when it was aimed there on purpose: the card targets, the arrow showed on that card or player,
            //and the finger rested on it for a moment. Just letting go over the board never picks a target.
            dropTargetCard = null;
            dropTargetPlayer = null;
            dropSourceName = null;
            final boolean aimed = hoverKey != null && aimsAtTarget(c) && System.currentTimeMillis() - hoverSince >= AIM_MS;
            final CardView over = aimed ? tileCardAt(x, y) : null;
            final PlayerView overPlayer = aimed && over == null ? playerAt(x, y) : null;
            final String overKey = over != null ? "c" + over.getId() : overPlayer != null ? "p" + overPlayer.getId() : null;
            if (overKey != null && overKey.equals(hoverKey)) {
                dropTargetCard = over;
                dropTargetPlayer = overPlayer;
                dropSourceName = c.getCurrentState().getName();
                dropTargetAt = System.currentTimeMillis();
            }
            hoverKey = null;
            select(c); //dropped on the field: play it
        } else if (!fromHand && game != null && game.getPhase() == PhaseType.COMBAT_DECLARE_BLOCKERS && game.getCombat() != null) {
            final CardView attacker = tileCardAt(x, y);
            if (attacker != null && game.getCombat().isAttacking(attacker)) { //dropped on an attacker: block it
                ThreadUtil.invokeInGameThread(() -> {
                    MatchController.instance.getGameController().selectCard(attacker, null, null);
                    MatchController.instance.getGameController().selectCard(c, null, null);
                    Gdx.graphics.requestRendering();
                });
            }
        } else if (!fromHand && game != null && game.getPhase() == PhaseType.COMBAT_DECLARE_ATTACKERS
                && MatchController.instance.isLocalPlayer(game.getPlayerTurn()) && dragStartY - y > sh * 0.05f) {
            //dropped on their planeswalker or battle: attack that; pushed toward them anywhere else: attack the player
            final CardView over = tileCardAt(x, y);
            final boolean onDefender = over != null && over.getController() != null && !MatchController.instance.isLocalPlayer(over.getController())
                    && (over.getCurrentState().isPlaneswalker() || over.getCurrentState().isBattle());
            final PlayerView opponent = screen.getTopPlayerPanel() == null ? null : screen.getTopPlayerPanel().getPlayer();
            if (onDefender) {
                ThreadUtil.invokeInGameThread(() -> {
                    MatchController.instance.getGameController().selectCard(over, null, null); //aim at it
                    MatchController.instance.getGameController().selectCard(c, null, null); //and attack it
                    Gdx.graphics.requestRendering();
                });
            } else if (dragStartY - y > sh * 0.10f) {
                ThreadUtil.invokeInGameThread(() -> {
                    if (opponent != null) {
                        MatchController.instance.getGameController().selectPlayer(opponent, null); //an earlier drag may have aimed at a planeswalker
                    }
                    MatchController.instance.getGameController().selectCard(c, null, null); //attack (or call back)
                    Gdx.graphics.requestRendering();
                });
            }
        } else if (!fromHand && dragStartY - y > sh * 0.10f) {
            select(c); //pushed toward the opponent: attack (or untoggle)
        }
        Gdx.graphics.requestRendering();
        return true;
    }

    // ---- input ----

    private static void select(final CardView c) {
        if (c == null) {
            return;
        }
        ThreadUtil.invokeInGameThread(() -> {
            if (!MatchController.instance.getGameController().selectCard(c, null, null) && !MatchController.instance.isSelecting()) {
                FThreads.invokeInEdtLater(() -> CardZoom.show(c));
            }
            Gdx.graphics.requestRendering();
        });
    }

    private static void zoom(final List<CardView> cards, final CardView c) {
        if (c == null) {
            return;
        }
        EmeraldArenaInspect.show(cards, c); //Arena's inspect view, with the keywords explained
    }

    private Hit hitAt(final float x, final float y) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            final Hit h = hits.get(i);
            if (h.r.contains(x, y)) {
                return h;
            }
        }
        return null;
    }

    @Override
    public boolean tap(final float x, final float y, final int count) {
        lastInput = System.currentTimeMillis();
        lastDropId = -1;
        dragCard = null;
        dragging = false;
        if (EmeraldVictory.tap(x, y) || EmeraldArenaInspect.tap(x, y) || EmeraldArenaMenu.tap(x, y) || EmeraldArenaAsk.tap(x, y) || EmeraldArenaChooser.tap(x, y)) {
            Gdx.graphics.requestRendering();
            return true;
        }
        final Hit h = hitAt(x, y);
        if (h == null) {
            liftedCard = -1; //a tap on the playmat drops a lifted card
            return true;
        }
        if (h.tap != null) {
            h.tap.run();
        }
        Gdx.graphics.requestRendering();
        return true;
    }

    @Override
    public boolean longPress(final float x, final float y) {
        if (EmeraldArenaInspect.active() || EmeraldArenaMenu.active()) {
            return true;
        }
        if (EmeraldArenaAsk.active() && EmeraldArenaAsk.longPress(x, y)) {
            return true;
        }
        if (EmeraldArenaChooser.active() && EmeraldArenaChooser.longPress(x, y)) {
            return true;
        }
        final Hit h = hitAt(x, y);
        if (h != null && h.longPress != null) {
            h.longPress.run();
            return true;
        }
        return h != null;
    }

    @Override
    public boolean fling(final float velocityX, final float velocityY) {
        if (EmeraldArenaInspect.active()) {
            return EmeraldArenaInspect.fling(velocityX);
        }
        return EmeraldArenaChooser.active() || EmeraldArenaAsk.active() || EmeraldArenaMenu.active();
    }

    // ---- drag to target ----
    private CardView dropTargetCard;
    private PlayerView dropTargetPlayer;
    private String dropSourceName;
    private long dropTargetAt;
    private static final long AIM_MS = 300L;

    private CardView tileCardAt(final float x, final float y) {
        for (final Map.Entry<Integer, Rectangle> e : prevTiles.entrySet()) {
            if (e.getValue().contains(x, y)) {
                return prevTileCards.get(e.getKey());
            }
        }
        return null;
    }

    private PlayerView playerAt(final float x, final float y) {
        final GameView game = MatchController.instance.getGameView();
        if (game == null) {
            return null;
        }
        final float r = lifeRadius() * 1.3f, ps = portraitSize();
        for (final PlayerView p : game.getPlayers()) {
            final boolean top = !MatchController.instance.isLocalPlayer(p);
            final float cx = lifeX(), cy = lifeY(top);
            final Rectangle portrait = new Rectangle(portraitX(), portraitY(top), ps, ps);
            if ((x - cx) * (x - cx) + (y - cy) * (y - cy) < r * r || portrait.contains(x, y)) {
                return p;
            }
        }
        return null;
    }

    /** Once the game asks for a target, picks the one the card was dropped on. */
    private void applyDropTarget(final GameView game) {
        if (dropTargetCard == null && dropTargetPlayer == null) {
            return;
        }
        if (System.currentTimeMillis() - dropTargetAt > 6000L) {
            dropTargetCard = null;
            dropTargetPlayer = null;
            return;
        }
        if (!MatchController.instance.isSelecting()) {
            return;
        }
        //only the dropped card's own targeting question, never some other card's
        final VPrompt prompt = screen.getActivePromptForArena();
        final String msg = prompt == null ? "" : String.valueOf(prompt.getMessage()).toLowerCase();
        if (dropSourceName == null || !msg.contains(dropSourceName.toLowerCase()) || !msg.contains("target")) {
            return;
        }
        final CardView c = dropTargetCard;
        final PlayerView p = dropTargetPlayer;
        if (c != null && MatchController.instance.isSelectable(c)) {
            dropTargetCard = null;
            dropTargetPlayer = null;
            select(c);
        } else if (p != null) {
            dropTargetCard = null;
            dropTargetPlayer = null;
            ThreadUtil.invokeInGameThread(() -> MatchController.instance.getGameController().selectPlayer(p, null));
        }
    }
}
