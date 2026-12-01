package forge.screens.match;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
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

    @Override
    public void draw(final Graphics g) {
        final GameView game = MatchController.instance.getGameView();
        sw = getWidth();
        sh = getHeight();
        m = sh * 0.02f;
        hits.clear();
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
            drawOpponentHand(g, them);
            drawPiles(g, them, true);
            drawPiles(g, me, false);
            final Map<Integer, Rectangle> tiles = new LinkedHashMap<>();
            drawField(g, them, true, combat, tiles);
            drawField(g, me, false, combat, tiles);
            drawCombat(g, combat, tiles, me, them);
            drawStack(g, game);
            drawPortrait(g, topPanel, true);
            drawPortrait(g, bottomPanel, false);
            drawManaPool(g, me);
            drawPhaseLadder(g, game);
            drawButtons(g, game, me);
            drawPrompt(g);
            drawHand(g, me);
            drawLife(g, them, true);
            drawLife(g, me, false);
            drawTurnBanner(g, game, me);
            drawGear(g);
        } catch (final Exception e) {
            e.printStackTrace(); //never take the match down with a drawing problem
        }
        Gdx.graphics.requestRendering(); //glows and banners move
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
        final float x0 = sw * 0.30f - (step * (n - 1) + cw) / 2f;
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
        hits.add(new Hit(r, null, null));
    }

    private int liftedCard = -1;

    private void drawHand(final Graphics g, final PlayerView p) {
        final List<CardView> cards = new ArrayList<>(p.getCards(ZoneType.Hand));
        final int n = cards.size();
        if (n == 0) {
            return;
        }
        final boolean mulligan = MatchController.instance.getGameView() != null && MatchController.instance.getGameView().isMulligan();
        final float ch = mulligan ? sh * 0.42f : sh * 0.27f, cw = ch * 0.716f;
        final float maxW = mulligan ? sw * 0.80f : sw * 0.56f;
        final float step = n == 1 ? 0f : Math.min(cw * (mulligan ? 1.06f : 0.72f), (maxW - cw) / (n - 1));
        final float total = step * (n - 1) + cw;
        final float x0 = sw / 2f - total / 2f;
        final float baseY = mulligan ? sh * 0.30f : sh * 0.805f;
        final boolean selecting = MatchController.instance.isSelecting();
        for (int i = 0; i < n; i++) {
            final CardView c = cards.get(i);
            final boolean lifted = c.getId() == liftedCard;
            final float x = x0 + i * step;
            final float off = i - (n - 1) / 2f;
            final float angle = mulligan ? 0f : off * -2.2f;
            final float y = baseY + (mulligan ? 0f : Math.abs(off) * Math.abs(off) * sh * 0.004f) - (lifted ? ch * 0.55f : 0f);
            final float scale = lifted ? 1.18f : 1f;
            final float w = cw * scale, h = ch * scale;
            final float dx = x - (w - cw) / 2f;
            g.startRotateTransform(dx + w / 2f, y + h, angle);
            final boolean sel = selecting && MatchController.instance.isSelectable(c);
            if (sel) {
                glow(g, dx, y, w, h, w * 0.06f, GLOW);
            }
            CardRenderer.drawCard(g, c, dx, y, w, h, CardRenderer.CardStackPosition.Top);
            g.endTransform();
            final Rectangle r = new Rectangle(dx, Math.max(y, 0), i == n - 1 ? w : Math.max(step, 1f), sh - Math.max(y, 0));
            hits.add(new Hit(r, () -> tapHandCard(c), () -> zoom(cards, c)));
        }
    }

    /** First tap lifts a card so you can read it; a tap on the lifted card plays it. */
    private void tapHandCard(final CardView c) {
        if (MatchController.instance.isSelecting() || c.getId() == liftedCard) {
            liftedCard = -1;
            select(c);
            return;
        }
        liftedCard = c.getId();
    }

    // ---- libraries and graveyards ----

    private void drawPiles(final Graphics g, final PlayerView p, final boolean top) {
        final float ph = sh * 0.115f, pw = ph * 0.716f;
        final float x = top ? sw * 0.60f : m + sh * 0.005f;
        final float y = top ? m * 0.5f : sh * 0.62f;
        //library
        final int lib = p.getZoneSize(ZoneType.Library);
        final FImage sleeve = MatchController.getPlayerSleeve(p);
        for (int k = Math.min(3, lib) - 1; k >= 0; k--) {
            final float o = k * ph * 0.025f;
            if (sleeve != null) {
                g.drawImage(sleeve, x + o, y - o, pw, ph);
            } else {
                g.fillRoundRect(new Color(0.15f, 0.2f, 0.35f, 1f), x + o, y - o, pw, ph, pw * 0.06f);
            }
        }
        count(g, lib, x + pw * 0.5f, y + ph * 0.9f);
        //graveyard
        final List<CardView> grave = new ArrayList<>(p.getCards(ZoneType.Graveyard));
        final float gx = x + pw + ph * 0.12f;
        if (!grave.isEmpty()) {
            final CardView topCard = grave.get(grave.size() - 1);
            CardRenderer.drawCard(g, topCard, gx, y, pw, ph, CardRenderer.CardStackPosition.Top);
            count(g, grave.size(), gx + pw * 0.5f, y + ph * 0.9f);
            hits.add(new Hit(new Rectangle(gx, y, pw, ph), () -> zoom(grave, topCard), () -> zoom(grave, topCard)));
        } else {
            g.drawRoundRect(Math.max(1f, ph * 0.015f), new Color(1f, 1f, 1f, 0.18f), gx, y, pw, ph, pw * 0.08f);
        }
        //exile, when there is any
        final List<CardView> exile = new ArrayList<>(p.getCards(ZoneType.Exile));
        if (!exile.isEmpty()) {
            final float ex = gx + pw + ph * 0.12f;
            final CardView topCard = exile.get(exile.size() - 1);
            g.setAlphaComposite(0.75f);
            CardRenderer.drawCard(g, topCard, ex, y, pw, ph, CardRenderer.CardStackPosition.Top);
            g.resetAlphaComposite();
            g.drawRoundRect(Math.max(1f, ph * 0.02f), new Color(0.75f, 0.55f, 1f, 0.9f), ex, y, pw, ph, pw * 0.08f);
            count(g, exile.size(), ex + pw * 0.5f, y + ph * 0.9f);
            hits.add(new Hit(new Rectangle(ex, y, pw, ph), () -> zoom(exile, topCard), () -> zoom(exile, topCard)));
        }
        //command zone (commanders, emblems...)
        final List<CardView> command = new ArrayList<>(p.getCards(ZoneType.Command));
        if (!command.isEmpty()) {
            final float cx = top ? x - pw - ph * 0.12f : x;
            final float cy = top ? y : y - ph - ph * 0.1f;
            final CardView first = command.get(0);
            CardRenderer.drawCard(g, first, cx, cy, pw, ph, CardRenderer.CardStackPosition.Top);
            if (command.size() > 1) {
                count(g, command.size(), cx + pw * 0.5f, cy + ph * 0.9f);
            }
            hits.add(new Hit(new Rectangle(cx, cy, pw, ph), () -> select(first), () -> zoom(command, first)));
        }
    }

    private void count(final Graphics g, final int n, final float cx, final float cy) {
        final FSkinFont f = FSkinFont.get(11);
        final String s = String.valueOf(n);
        final float w = Math.max(f.getBounds(s).width + sh * 0.02f, sh * 0.035f), h = sh * 0.032f;
        g.fillRoundRect(new Color(0f, 0f, 0f, 0.75f), cx - w / 2f, cy - h / 2f, w, h, h / 2f);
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
        final float th = sh * 0.15f, tw = th * 1.18f;
        final float frontY = top ? sh * 0.285f : sh * 0.49f;
        final float backY = top ? sh * 0.115f : sh * 0.645f;
        final float left = sw * 0.13f, right = sw * 0.80f;
        //front row: centred
        drawRow(g, front, attached, (left + right) / 2f, frontY, th, tw, right - left, top, combat, tiles, true);
        //back row: lands grouped by name on the left, other permanents on the right
        final List<List<CardView>> groups = groupLands(lands);
        float x = left;
        final float maxLandW = (right - left) * (others.isEmpty() ? 1f : 0.62f);
        float landSlot = tw * 0.92f;
        final float need = groups.size() * landSlot;
        if (need > maxLandW) {
            landSlot = maxLandW / groups.size();
        }
        final float lth = th * Math.min(1f, landSlot / (tw * 0.92f));
        final float ltw = lth * 1.18f;
        for (final List<CardView> grp : groups) {
            drawLandStack(g, grp, x, backY + (th - lth), ltw, lth, top, tiles);
            x += landSlot;
        }
        if (!others.isEmpty()) {
            final float ow = (right - left) * 0.36f;
            drawRow(g, others, attached, right - ow / 2f, backY, th * 0.92f, tw * 0.92f, ow, top, combat, tiles, false);
        }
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
            final boolean blocking = combat != null && combat.isBlocking(c);
            //attackers step toward the other side
            final float push = attacking ? (top ? th * 0.30f : -th * 0.30f) : 0f;
            final float tx = x + (slot - tw) / 2f, ty = y + push;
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
            drawTile(g, c, tx, ty, tw, th, attacking, blocking, top);
            final Rectangle r = c.isTapped()
                    ? new Rectangle(tx + (tw - th) / 2f, ty + (th - tw) / 2f, th, tw) : new Rectangle(tx, ty, tw, th);
            tiles.put(c.getId(), r);
            hits.add(new Hit(r, () -> select(c), () -> zoom(cards, c)));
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
        final boolean tapped = c.isTapped();
        final float cx = x + w / 2f, cy = y + h / 2f;
        if (tapped) {
            g.startRotateTransform(cx, cy, top ? -90f : 90f);
        }
        final float r = h * 0.07f;
        final boolean selectable = MatchController.instance.isSelecting() && MatchController.instance.isSelectable(c);
        if (selectable) {
            glow(g, x, y, w, h, r, GLOW);
        } else if (attacking) {
            glow(g, x, y, w, h, r, ORANGE);
        } else if (blocking) {
            glow(g, x, y, w, h, r, new Color(0.45f, 0.65f, 1f, 1f));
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
        if (counters != null && !counters.isEmpty()) {
            int best = 0;
            for (final Multiset.Entry<CounterType> e : counters.entrySet()) {
                best = Math.max(best, e.getCount());
            }
            final float rr = h * 0.12f;
            final float bx = x + w - rr * 0.6f, by = y + nameH + rr * 0.4f;
            g.fillCircle(new Color(0.18f, 0.32f, 0.85f, 1f), bx, by, rr);
            g.drawCircle(Math.max(1f, h * 0.015f), new Color(1f, 1f, 1f, 0.85f), bx, by, rr);
            g.drawText(String.valueOf(best), FSkinFont.forHeight(rr * 1.1f), TEXT, bx - rr, by - rr, rr * 2f, rr * 2f, false, Align.center, true);
        }
        if (tapped) {
            g.fillRoundRect(new Color(0f, 0f, 0f, 0.22f), x, y, w, h, r);
            g.endTransform();
        }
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

    private static void glow(final Graphics g, final float x, final float y, final float w, final float h, final float r, final Color c) {
        final float pulse = 0.55f + 0.45f * (float) Math.sin(now() * 4f);
        for (int i = 3; i >= 1; i--) {
            final float o = i * h * 0.018f;
            g.fillRoundRect(new Color(c.r, c.g, c.b, 0.16f * pulse), x - o, y - o, w + o * 2f, h + o * 2f, r + o);
        }
        g.drawRoundRect(Math.max(2f, h * 0.022f), new Color(c.r, c.g, c.b, 0.75f + 0.25f * pulse), x - h * 0.01f, y - h * 0.01f,
                w + h * 0.02f, h + h * 0.02f, r);
    }

    // ---- combat ----

    private void drawCombat(final Graphics g, final CombatView combat, final Map<Integer, Rectangle> tiles,
                            final PlayerView me, final PlayerView them) {
        if (combat == null) {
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
            } else { //the player: their portrait
                final float ps = sh * 0.13f;
                tx = m + ps / 2f;
                ty = mine ? m + ps : sh - m - ps;
            }
            final float sx = ar.x + ar.width / 2f, sy = mine ? ar.y : ar.y + ar.height;
            final boolean blocked = combat.getBlockers(a) != null && !combat.getBlockers(a).isEmpty();
            if (!blocked) {
                g.drawArrow(Math.max(1f, sh * 0.004f), sh * 0.012f, sh * 0.035f, new Color(ORANGE.r, ORANGE.g, ORANGE.b, 0.85f), sx, sy, tx, ty);
            }
            final forge.util.collect.FCollection<CardView> blockers = combat.getBlockers(a);
            if (blockers != null) {
                for (final CardView b : blockers) {
                    final Rectangle br = tiles.get(b.getId());
                    if (br == null) {
                        continue;
                    }
                    final float bx = br.x + br.width / 2f, by = mine ? br.y + br.height : br.y;
                    g.drawArrow(Math.max(1f, sh * 0.004f), sh * 0.010f, sh * 0.03f, new Color(0.45f, 0.65f, 1f, 0.9f), bx, by, sx, sy);
                }
            }
        }
    }

    // ---- stack ----

    private void drawStack(final Graphics g, final GameView game) {
        final List<StackItemView> items = new ArrayList<>(game.getStack());
        if (items.isEmpty()) {
            return;
        }
        final float ch = sh * 0.26f, cw = ch * 0.716f;
        final float x = sw - m - cw - sh * 0.01f;
        float y = sh * 0.12f;
        final float step = Math.min(ch * 0.35f, (sh * 0.50f - ch) / Math.max(1, items.size() - 1));
        final List<CardView> sources = new ArrayList<>();
        for (final StackItemView it : items) {
            sources.add(it.getSourceCard());
        }
        //the top of the stack (first) is drawn last, so it's in front
        for (int i = Math.min(items.size(), 6) - 1; i >= 0; i--) {
            final StackItemView it = items.get(i);
            final CardView src = it.getSourceCard();
            final float yy = y + i * step;
            glow(g, x, yy, cw, ch, cw * 0.06f, i == 0 ? GOLD : new Color(1f, 1f, 1f, 0.4f));
            if (src != null) {
                CardRenderer.drawCard(g, src, x, yy, cw, ch, CardRenderer.CardStackPosition.Top);
            }
            final Rectangle r = new Rectangle(x, yy, cw, i == 0 ? ch : step);
            hits.add(new Hit(r, () -> zoom(sources, src), () -> zoom(sources, src)));
        }
        //what the top item does, under it
        final String text = items.get(0).getText();
        if (text != null && !text.isEmpty()) {
            final float tw = cw * 1.6f, tx = sw - m - tw, ty = y + ch + Math.min(items.size() - 1, 5) * step + sh * 0.01f;
            final FSkinFont f = FSkinFont.get(10);
            g.fillRoundRect(new Color(0f, 0f, 0f, 0.7f), tx, ty, tw, sh * 0.09f, sh * 0.012f);
            g.drawText(text, f, TEXT, tx + sh * 0.01f, ty, tw - sh * 0.02f, sh * 0.09f, true, Align.left, true);
        }
    }

    // ---- players ----

    private void drawPortrait(final Graphics g, final VPlayerPanel panel, final boolean top) {
        final PlayerView p = panel.getPlayer();
        final float ps = sh * 0.13f;
        final float x = m, y = top ? m : sh - m - ps;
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
        final FSkinFont f = FSkinFont.get(11);
        final float ny = top ? y + ps + sh * 0.005f : y - sh * 0.04f;
        g.drawText(p.getName(), f, TEXT, x, ny, sw * 0.2f, sh * 0.035f, false, Align.left, true);
        final Rectangle r = new Rectangle(x, y, ps, ps);
        hits.add(new Hit(r, () -> { if (va != null) { va.tap(0, 0, 1); } }, () -> { if (va != null) { va.longPress(0, 0); } }));
    }

    private void drawLife(final Graphics g, final PlayerView p, final boolean top) {
        final float rad = sh * 0.06f;
        final float cx = sw / 2f, cy = top ? m + rad * 0.95f : sh - m - rad * 0.95f;
        final boolean turn = MatchController.instance.getGameView() != null && MatchController.instance.getGameView().getPlayerTurn() == p;
        //wings and rim
        g.fillCircle(new Color(0f, 0f, 0f, 0.55f), cx, cy + rad * 0.06f, rad * 1.12f);
        g.fillCircle(new Color(0.30f, 0.26f, 0.20f, 1f), cx, cy, rad * 1.05f);
        g.fillCircle(turn ? new Color(0.95f, 0.72f, 0.30f, 1f) : new Color(0.62f, 0.55f, 0.42f, 1f), cx, cy, rad * 0.98f);
        g.fillCircle(new Color(0.13f, 0.12f, 0.12f, 1f), cx, cy, rad * 0.82f);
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
        float x = m + sh * 0.13f + sh * 0.04f;
        final float y = sh - m - sh * 0.03f;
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
        final float s = sh * 0.05f, gap = sh * 0.012f;
        final float total = LADDER.length * s + (LADDER.length - 1) * gap;
        final float x0 = sw - m - total, y = sh - m - sh * 0.075f - sh * 0.075f;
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
        final VPrompt prompt = screen.getActivePromptForArena();
        if (prompt == null) {
            return;
        }
        final FButton ok = prompt.getBtnOk(), cancel = prompt.getBtnCancel();
        final boolean okOn = ok.isVisible() && ok.isEnabled() && !isBlank(ok.getText());
        final boolean cancelOn = cancel.isVisible() && cancel.isEnabled() && !isBlank(cancel.getText());
        final Localizer loc = Localizer.getInstance();
        final String endTurn = loc.getMessage("lblEndTurn"), okText = loc.getMessage("lblOK");
        final float bw = sw * 0.17f, bh = sh * 0.075f;
        final float bx = sw - m - bw, by = sh - m - bh;
        //main button
        if (okOn || cancelOn) {
            final FButton main = okOn ? ok : cancel;
            String label = main.getText();
            if (main == ok && okText.equals(label)) {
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
                final float fw = bh * 1.3f, fx = bx - fw - sh * 0.015f;
                drawBigButton(g, fx, by, fw, bh, ">>", ORANGE, true);
                hits.add(new Hit(new Rectangle(fx, by, fw, bh), cancel::trigger, null));
            } else {
                final float sh = bh * 0.8f, sy = by - sh - sh * 0.015f;
                drawBigButton(g, bx, sy, bw, sh, cancel.getText(), BLUE_BTN, true);
                hits.add(new Hit(new Rectangle(bx, sy, bw, sh), cancel::trigger, null));
            }
        }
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
        final float r = h / 2f;
        if (live) {
            final float pulse = 0.5f + 0.5f * (float) Math.sin(now() * 3f);
            g.fillRoundRect(new Color(c.r, c.g, c.b, 0.25f * pulse), x - h * 0.08f, y - h * 0.08f, w + h * 0.16f, h + h * 0.16f, r + h * 0.08f);
        }
        g.fillRoundRect(new Color(0f, 0f, 0f, 0.5f), x, y + h * 0.06f, w, h, r);
        g.fillGradientRect(new Color(Math.min(1f, c.r * 1.15f), Math.min(1f, c.g * 1.15f), Math.min(1f, c.b * 1.15f), 1f),
                new Color(c.r * 0.8f, c.g * 0.8f, c.b * 0.8f, 1f), true, x + r * 0.3f, y, w - r * 0.6f, h);
        g.fillRoundRect(new Color(c.r, c.g, c.b, 1f), x, y, w, h, r);
        g.fillRoundRect(new Color(1f, 1f, 1f, 0.18f), x + h * 0.08f, y + h * 0.06f, w - h * 0.16f, h * 0.4f, r * 0.8f);
        g.drawRoundRect(Math.max(1f, h * 0.04f), new Color(1f, 1f, 1f, live ? 0.75f : 0.25f), x, y, w, h, r);
        g.drawText(text, FSkinFont.forHeight(h * 0.42f), live ? TEXT : DIM, x, y, w, h, false, Align.center, true);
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
        msg = msg.replace('\n', ' ').trim();
        final FSkinFont f = FSkinFont.get(12);
        final float maxW = sw * 0.42f;
        final float tw = Math.min(maxW, f.getBounds(msg).width + sh * 0.05f);
        final float th = sh * 0.055f * (f.getBounds(msg).width + sh * 0.05f > maxW ? 1.7f : 1f);
        final float x = sw / 2f - tw / 2f, y = sh * 0.448f - th / 2f;
        g.fillRoundRect(new Color(0f, 0f, 0f, 0.62f), x, y, tw, th, th * 0.35f);
        g.drawText(msg, f, TEXT, x + sh * 0.02f, y, tw - sh * 0.04f, th, true, Align.center, true);
    }

    private void drawGear(final Graphics g) {
        final float s = sh * 0.06f, x = sw - m - s, y = m;
        g.fillCircle(new Color(0f, 0f, 0f, 0.5f), x + s / 2f, y + s / 2f, s / 2f);
        final Color c = new Color(1f, 1f, 1f, 0.85f);
        for (int k = 0; k < 6; k++) {
            final double a = Math.PI / 3 * k;
            final float dx = (float) Math.cos(a) * s * 0.30f, dy = (float) Math.sin(a) * s * 0.30f;
            g.fillCircle(c, x + s / 2f + dx, y + s / 2f + dy, s * 0.08f);
        }
        g.fillCircle(c, x + s / 2f, y + s / 2f, s * 0.22f);
        g.fillCircle(new Color(0.1f, 0.1f, 0.12f, 1f), x + s / 2f, y + s / 2f, s * 0.10f);
        hits.add(new Hit(new Rectangle(x, y, s, s), screen::toggleArenaMenu, null));
    }

    private void drawTurnBanner(final Graphics g, final GameView game, final PlayerView me) {
        final int turn = game.getTurn();
        if (turn != bannerTurn && game.getPlayerTurn() != null) {
            bannerTurn = turn;
            bannerStart = System.currentTimeMillis();
            bannerMine = game.getPlayerTurn() == me;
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
        final int i = cards == null ? -1 : cards.indexOf(c);
        if (i < 0) {
            CardZoom.show(c);
        } else {
            CardZoom.show(cards, i, null);
        }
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
        final Hit h = hitAt(x, y);
        if (h != null && h.longPress != null) {
            h.longPress.run();
            return true;
        }
        return h != null;
    }
}
