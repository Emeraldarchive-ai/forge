package forge.screens.match;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Align;

import forge.Graphics;
import forge.assets.FImage;
import forge.assets.FSkinFont;
import forge.card.CardRenderer;
import forge.game.GameEntityView;
import forge.game.card.CardView;
import forge.game.card.CounterEnumType;
import forge.game.player.PlayerView;
import forge.game.spellability.SpellAbilityView;
import forge.gui.FThreads;
import forge.util.WaitCallback;

/**
 * Emerald's Forge Arena battles: the questions Forge used to ask in its old pop-up boxes, done the Arena way.
 * OPTIONS: modes, abilities (planeswalker loyalty abilities as buttons beside the card), colours, card types,
 * players, "pay or not" choices. NUMBER: X and "choose a number" with a big number, - / + and a slider.
 * ASSIGN: splitting combat damage between blockers (and trample through), or dividing damage between targets.
 * Only while the Arena board is showing; otherwise Forge's own dialogs run as before.
 */
public final class EmeraldArenaAsk {
    private enum Kind { OPTIONS, NUMBER, ASSIGN }

    private static final Color TEXT = new Color(0.95f, 0.95f, 0.92f, 1f);
    private static final Color DIM = new Color(0.70f, 0.74f, 0.78f, 1f);
    private static final Color GOLD = new Color(0.98f, 0.80f, 0.40f, 1f);
    private static final Color GLOW = new Color(0.30f, 0.85f, 1f, 1f);
    private static final Color PICKED = new Color(1f, 0.62f, 0.22f, 1f);
    private static final Color ORANGE = new Color(0.95f, 0.45f, 0.12f, 1f);
    private static final Color BLUE = new Color(0.25f, 0.45f, 0.95f, 1f);
    private static final Color GREY = new Color(0.3f, 0.32f, 0.36f, 1f);
    private static final Color RED = new Color(0.92f, 0.25f, 0.2f, 1f);
    private static final Color PANEL = new Color(0.07f, 0.08f, 0.10f, 0.94f);

    private static Kind kind;
    private static String title;
    private static CardView source;
    private static boolean peek;
    private static long openedAt;
    private static float sw, sh;

    //OPTIONS
    private static List<String> labels = new ArrayList<>();
    private static List<CardView> optionCards = new ArrayList<>();
    private static final List<Integer> picked = new ArrayList<>();
    private static int min, max;
    private static boolean loyalty; //planeswalker: the card big with its abilities as buttons beside it
    private static boolean ordering; //putting things in order: tap them 1, 2, 3...
    private static String orderFirst; //what number 1 means ("Resolves first", "Top of library")
    private static Consumer<List<Integer>> onOptions;

    //NUMBER
    private static int nMin, nMax, value;
    private static boolean nCancel;
    private static Consumer<Integer> onNumber;
    private static Rectangle sliderRect;
    private static boolean sliding;

    //ASSIGN
    private static final List<Object> targets = new ArrayList<>(); //CardView, PlayerView, or null for "the player or planeswalker it's attacking"
    private static int[] amounts, maxPer;
    private static int total;
    private static boolean combat, atLeastOne, maySkip, skipped;
    private static boolean deathtouch, divide, infect, overrideOrder;
    private static GameEntityView defender;
    private static String amountLabel;
    private static Consumer<Object> onAssign;

    //drawn positions
    private static final List<Rectangle> optionRects = new ArrayList<>(), plusRects = new ArrayList<>(), minusRects = new ArrayList<>();
    private static Rectangle submitRect, cancelRect, autoRect, resetRect, skipRect, peekRect, plusRect, minusRect;

    private EmeraldArenaAsk() { }

    public static boolean active() {
        return kind != null;
    }

    /** Whether the Arena board can take this question (game thread, board showing). */
    public static boolean canAsk() {
        final MatchScreen view = MatchController.getView();
        return view != null && view.isArena() && !FThreads.isGuiThread();
    }

    // ---- questions (game thread) ----

    /** Pick from a list of things. @return the indexes picked (empty = cancelled) */
    public static List<Integer> askOptions(final String title0, final CardView source0, final List<String> labels0,
                                           final List<CardView> cards0, final int lo, final int hi, final boolean loyalty0) {
        final List<Integer> res = new WaitCallback<List<Integer>>() {
            @Override
            public void run() {
                open(Kind.OPTIONS, title0, source0);
                labels = new ArrayList<>(labels0);
                optionCards = new ArrayList<>();
                for (int i = 0; i < labels.size(); i++) {
                    optionCards.add(cards0 == null || i >= cards0.size() ? null : cards0.get(i));
                }
                picked.clear();
                min = Math.max(0, lo);
                max = Math.max(1, Math.max(lo, hi));
                loyalty = loyalty0;
                ordering = false;
                onOptions = this;
            }
        }.invokeAndWait();
        return res == null ? new ArrayList<>() : res;
    }

    /** Put things in order (simultaneous triggers, cards going on top of the library): tap them 1, 2, 3...
     *  @return the indexes in order, first = the one {@code first} describes */
    public static List<Integer> askOrder(final String title0, final String first, final List<String> labels0, final List<CardView> cards0) {
        final List<Integer> res = new WaitCallback<List<Integer>>() {
            @Override
            public void run() {
                open(Kind.OPTIONS, title0, null);
                labels = new ArrayList<>(labels0);
                optionCards = new ArrayList<>();
                for (int i = 0; i < labels.size(); i++) {
                    optionCards.add(cards0 == null || i >= cards0.size() ? null : cards0.get(i));
                }
                picked.clear();
                min = max = labels.size();
                loyalty = false;
                ordering = true;
                orderFirst = first;
                onOptions = this;
            }
        }.invokeAndWait();
        return res == null || res.size() != labels0.size() ? null : res;
    }

    /** Choose a number. @return the number, or null when cancelled */
    public static Integer askNumber(final String title0, final CardView source0, final int lo, final int hi, final int start, final boolean cancellable) {
        return new WaitCallback<Integer>() {
            @Override
            public void run() {
                open(Kind.NUMBER, title0, source0);
                nMin = lo;
                nMax = Math.max(lo, hi);
                value = Math.max(nMin, Math.min(nMax, start));
                nCancel = cancellable;
                onNumber = this;
            }
        }.invokeAndWait();
    }

    /** Split an attacker's combat damage. Same rules as Forge's own box. @return the split, or null to skip */
    @SuppressWarnings("unchecked")
    public static Map<CardView, Integer> askCombatDamage(final CardView attacker, final List<CardView> blockers, final int damage,
                                                         final GameEntityView defender0, final boolean overrideOrder0, final boolean maySkip0) {
        final Object res = new WaitCallback<Object>() {
            @Override
            public void run() {
                open(Kind.ASSIGN, "Assign " + damage + " damage dealt by " + attacker.getName(), attacker);
                combat = true;
                total = damage;
                defender = defender0;
                deathtouch = attacker.getCurrentState().hasDeathtouch();
                divide = attacker.getCurrentState().hasDivideDamage();
                infect = attacker.getCurrentState().hasInfect();
                overrideOrder = overrideOrder0;
                maySkip = maySkip0;
                skipped = false;
                atLeastOne = false;
                amountLabel = "damage";
                targets.clear();
                targets.addAll(blockers);
                final boolean trample = defender0 != null && attacker.getCurrentState().hasTrample();
                if (trample || (divide && overrideOrder0)) {
                    targets.add(null);
                }
                amounts = new int[targets.size()];
                maxPer = null;
                if (!overrideOrder) { //like Forge: the first blocker starts with lethal damage
                    autoAssign(false);
                }
                onAssign = this;
            }
        }.invokeAndWait();
        return (Map<CardView, Integer>) res;
    }

    /** Divide an amount (damage, counters...) between targets. */
    @SuppressWarnings("unchecked")
    public static Map<Object, Integer> askAmounts(final CardView effectSource, final Map<Object, Integer> targets0, final int amount,
                                                  final boolean atLeastOne0, final String amountLabel0) {
        final Object res = new WaitCallback<Object>() {
            @Override
            public void run() {
                final String what = amountLabel0 == null || amountLabel0.isEmpty() ? "" : " " + amountLabel0.toLowerCase();
                open(Kind.ASSIGN, "Divide " + amount + what + (effectSource == null ? "" : " from " + effectSource.getName()), effectSource);
                combat = false;
                total = amount;
                atLeastOne = atLeastOne0;
                amountLabel = amountLabel0;
                maySkip = false;
                skipped = false;
                targets.clear();
                final List<Integer> caps = new ArrayList<>();
                for (final Map.Entry<Object, Integer> e : targets0.entrySet()) {
                    targets.add(e.getKey());
                    caps.add(e.getValue() == null ? amount : e.getValue());
                }
                amounts = new int[targets.size()];
                maxPer = new int[targets.size()];
                for (int i = 0; i < maxPer.length; i++) {
                    maxPer[i] = caps.get(i);
                    if (atLeastOne) {
                        amounts[i] = 1;
                    }
                }
                onAssign = this;
            }
        }.invokeAndWait();
        return (Map<Object, Integer>) res;
    }

    private static void open(final Kind k, final String title0, final CardView source0) {
        kind = k;
        title = title0 == null ? null : title0.replaceAll("^.+? (?:activated|cast) (.+) - Choose a mode$", "$1: choose one");
        source = source0;
        peek = false;
        sliding = false;
        openedAt = System.currentTimeMillis();
    }

    // ---- helpers for MatchController ----

    /** A name for anything Forge might list. */
    public static String labelFor(final Object o) {
        if (o == null) {
            return "";
        }
        if (o instanceof SpellAbilityView) {
            return o.toString();
        }
        if (o instanceof CardView) {
            return ((CardView) o).getName();
        }
        if (o instanceof PlayerView) {
            return ((PlayerView) o).getName();
        }
        return String.valueOf(o);
    }

    /** The card to show with a choice, if it has one. */
    public static CardView cardFor(final Object o) {
        if (o instanceof CardView) {
            return (CardView) o;
        }
        if (o instanceof SpellAbilityView) {
            return ((SpellAbilityView) o).getHostCard();
        }
        return null;
    }

    public static boolean isPlaneswalker(final CardView c) {
        try {
            return c != null && c.getCurrentState().isPlaneswalker();
        } catch (final RuntimeException e) {
            return false;
        }
    }

    // ---- ASSIGN rules (the same as Forge's own damage box) ----

    private static int lethalFor(final int i) {
        final Object t = targets.get(i);
        try {
            if (t == null) {
                if (defender instanceof PlayerView) {
                    final PlayerView p = (PlayerView) defender;
                    return infect ? MatchController.instance.getGameView().getPoisonCountersToLose() - p.getCounters(CounterEnumType.POISON) : p.getLife();
                }
                if (defender instanceof CardView) {
                    final CardView pw = (CardView) defender;
                    return Integer.parseInt(pw.getCurrentState().isPlaneswalker() ? pw.getCurrentState().getLoyalty() : pw.getCurrentState().getDefense());
                }
                return 0;
            }
            if (t instanceof CardView) {
                final CardView c = (CardView) t;
                if (c.getCurrentState().getType().isPlaneswalker()) {
                    return Integer.parseInt(c.getCurrentState().getLoyalty());
                }
                if (c.getCurrentState().getType().isBattle()) {
                    return Integer.parseInt(c.getCurrentState().getDefense());
                }
                int l = Math.max(0, c.getLethalDamage());
                if (combat && deathtouch) {
                    l = Math.min(l, 1);
                }
                return l;
            }
            if (t instanceof PlayerView) {
                return ((PlayerView) t).getLife();
            }
        } catch (final RuntimeException e) {
            //unreadable number: no lethal mark
        }
        return Integer.MAX_VALUE;
    }

    private static int remaining() {
        int spent = 0;
        for (final int a : amounts) {
            spent += a;
        }
        return total - spent;
    }

    private static boolean canAssignTo(final int idx) {
        for (int i = 0; i < targets.size(); i++) {
            if (i == idx) {
                return true;
            }
            if (lethalFor(i) > amounts[i]) {
                return false;
            }
        }
        return false;
    }

    private static void change(final int idx, final boolean add) {
        if (!combat) {
            final int left = Math.max(0, maxPer[idx] - amounts[idx]);
            int d = add ? 1 : -1;
            if (d > Math.min(remaining(), left)) {
                d = Math.min(remaining(), left);
            }
            if (atLeastOne && amounts[idx] + d < 1) {
                d = 1 - amounts[idx];
            }
            if (d == 0 || amounts[idx] + d < 0) {
                return;
            }
            amounts[idx] += d;
            return;
        }
        final Object t = targets.get(idx);
        if (!divide && (t == null || !overrideOrder) && add && !canAssignTo(idx)) {
            return;
        }
        int d = add ? 1 : -1;
        if (d > remaining()) {
            d = remaining();
        }
        if (!overrideOrder && idx == 0 && d + amounts[idx] < lethalFor(0)) {
            return; //the first blocker can't get less than lethal
        }
        if (d == 0 || d + amounts[idx] < 0) {
            return;
        }
        amounts[idx] += d;
        //like Forge: nothing goes past a blocker that isn't dead yet
        if (!(overrideOrder && divide)) {
            boolean alive = false;
            for (int i = 0; i < targets.size(); i++) {
                if (alive && (!overrideOrder || targets.get(i) == null)) {
                    amounts[i] = 0;
                } else {
                    alive |= amounts[i] < lethalFor(i);
                }
            }
        }
    }

    /** Lethal to each in order; with all=true the rest goes on the last one. */
    private static void autoAssign(final boolean all) {
        java.util.Arrays.fill(amounts, 0);
        int left = total;
        int last = -1;
        for (int i = 0; i < targets.size(); i++) {
            final int d = Math.min(Math.max(0, lethalFor(i) == Integer.MAX_VALUE ? left : lethalFor(i)), left);
            amounts[i] += d;
            left -= d;
            last = i;
            if (left <= 0 || !all) {
                break;
            }
        }
        if (all && left > 0 && last >= 0) {
            amounts[last] += left;
        }
    }

    private static void finishAssign() {
        if (!skipped && remaining() > 0) {
            return;
        }
        final Object result;
        if (skipped) {
            result = null;
        } else if (combat) {
            final Map<CardView, Integer> m = new HashMap<>();
            for (int i = 0; i < targets.size(); i++) {
                m.put((CardView) targets.get(i), amounts[i]);
            }
            result = m;
        } else {
            final Map<Object, Integer> m = new HashMap<>();
            for (int i = 0; i < targets.size(); i++) {
                m.put(targets.get(i), amounts[i]);
            }
            result = m;
        }
        final Consumer<Object> c = onAssign;
        close();
        if (c != null) {
            c.accept(result);
        }
    }

    private static void close() {
        kind = null;
        onOptions = null;
        onNumber = null;
        onAssign = null;
        sliding = false;
        ordering = false;
    }

    // ---- drawing (UI thread) ----

    public static void draw(final Graphics g, final float w, final float h) {
        sw = w;
        sh = h;
        if (kind == null) {
            return;
        }
        optionRects.clear();
        plusRects.clear();
        minusRects.clear();
        submitRect = cancelRect = autoRect = resetRect = skipRect = plusRect = minusRect = null;
        final float m = sh * 0.02f;
        final float pw = sw * 0.09f, ph = sh * 0.05f;
        peekRect = new Rectangle(sw - m - pw, m + sh * 0.09f, pw, ph);
        if (peek) {
            smallPill(g, peekRect, new Color(0f, 0f, 0f, 0.75f), "Show", TEXT);
            return;
        }
        final float fade = Math.min(1f, (System.currentTimeMillis() - openedAt) / 200f);
        g.fillRect(new Color(0f, 0f, 0f, 0.66f * fade), 0, 0, sw, sh);
        if (title != null) {
            g.drawText(title, FSkinFont.get(14), TEXT, sw * 0.12f, sh * 0.03f, sw * 0.76f, sh * 0.10f, true, Align.center, true);
        }
        smallPill(g, peekRect, new Color(0f, 0f, 0f, 0.6f), "Hide", DIM);
        switch (kind) {
            case OPTIONS:
                if (loyalty) {
                    drawLoyalty(g);
                } else {
                    drawOptions(g);
                }
                break;
            case NUMBER:
                drawNumber(g);
                break;
            default:
                drawAssign(g);
        }
    }

    /** Arena's main button size, centred near the bottom. */
    private static Rectangle mainButton(final float cx) {
        final float bw = sh * 0.40f, bh = sh * 0.086f;
        return new Rectangle(cx - bw / 2f, sh - sh * 0.04f - bh, bw, bh);
    }

    private static void drawOptions(final Graphics g) {
        final int n = labels.size();
        boolean anyCard = false;
        for (final CardView c : optionCards) {
            anyCard |= c != null;
        }
        if (n <= 5) {
            //side by side like Arena's mode choice: each option its own card, the option's text in a band over it
            final float gap = sh * 0.03f;
            final float ch = Math.min(sh * 0.56f, ((sw * 0.92f - gap * (n - 1)) / n) / 0.716f), cw = ch * 0.716f;
            final float total = n * cw + (n - 1) * gap;
            float x = sw / 2f - total / 2f;
            final float y = sh * 0.15f + (sh * 0.56f - ch) / 2f;
            for (int i = 0; i < n; i++) {
                final Rectangle r = new Rectangle(x, y, cw, ch);
                final boolean on = picked.contains(i);
                glowRect(g, r, on ? PICKED : GLOW);
                final CardView c = optionCards.get(i) != null ? optionCards.get(i) : anyCard ? null : source;
                if (c != null) {
                    CardRenderer.drawCard(g, c, x, y, cw, ch, CardRenderer.CardStackPosition.Top);
                    final float bh = ch * 0.42f, by = y + ch - bh - ch * 0.04f;
                    g.fillRoundRect(PANEL, x + cw * 0.05f, by, cw * 0.9f, bh, cw * 0.04f);
                    g.drawRoundRect(Math.max(1f, ch * 0.005f), new Color(GOLD.r, GOLD.g, GOLD.b, 0.9f), x + cw * 0.05f, by, cw * 0.9f, bh, cw * 0.04f);
                    g.drawText(labels.get(i), FSkinFont.get(11), TEXT, x + cw * 0.09f, by + ch * 0.01f, cw * 0.82f, bh - ch * 0.02f, true, Align.center, true);
                } else {
                    g.fillRoundRect(PANEL, x, y, cw, ch, cw * 0.06f);
                    g.drawRoundRect(Math.max(2f, ch * 0.006f), new Color(GOLD.r, GOLD.g, GOLD.b, 0.9f), x, y, cw, ch, cw * 0.06f);
                    g.drawText(labels.get(i), FSkinFont.get(13), TEXT, x + cw * 0.08f, y, cw * 0.84f, ch, true, Align.center, true);
                }
                if (on) {
                    g.drawRoundRect(Math.max(3f, ch * 0.012f), PICKED, x, y, cw, ch, cw * 0.05f);
                    if (ordering) { //Arena's order number on the card
                        final float rad = cw * 0.13f, bx = x + cw / 2f, byy = y - rad * 0.2f;
                        g.fillCircle(new Color(0f, 0f, 0f, 0.6f), bx, byy + rad * 0.1f, rad);
                        g.fillCircle(PICKED, bx, byy, rad);
                        g.drawCircle(Math.max(2f, rad * 0.08f), TEXT, bx, byy, rad);
                        g.drawText(String.valueOf(picked.indexOf(i) + 1), FSkinFont.forHeight(rad * 1.1f), TEXT, bx - rad, byy - rad, rad * 2f, rad * 2f, false, Align.center, true);
                    }
                }
                optionRects.add(r);
                x += cw + gap;
            }
        } else {
            //a long list (colours, card types, names): Arena-style buttons in a grid
            final int cols = n <= 12 ? 3 : 4;
            final int rows = (n + cols - 1) / cols;
            final float bw = sw * (cols == 3 ? 0.25f : 0.20f), gap = sh * 0.02f;
            final float bh = Math.min(sh * 0.075f, (sh * 0.62f - gap * (rows - 1)) / rows);
            final float total = cols * bw + (cols - 1) * gap;
            for (int i = 0; i < n; i++) {
                final int row = i / cols, col = i % cols;
                final Rectangle r = new Rectangle(sw / 2f - total / 2f + col * (bw + gap), sh * 0.15f + row * (bh + gap), bw, bh);
                final boolean on = picked.contains(i);
                EmeraldArenaBoard.pill(g, false, 0.07f, 0.08f, 0.10f, 0.94f, r.x, r.y, r.width, r.height);
                EmeraldArenaBoard.pill(g, true, on ? PICKED.r : GLOW.r, on ? PICKED.g : GLOW.g, on ? PICKED.b : GLOW.b, on ? 1f : 0.6f, r.x, r.y, r.width, r.height);
                g.drawText((ordering && on ? (picked.indexOf(i) + 1) + ".  " : "") + labels.get(i), FSkinFont.forHeight(r.height * 0.4f), TEXT, r.x + r.height * 0.3f, r.y, r.width - r.height * 0.6f, r.height, false, Align.center, true);
                optionRects.add(r);
            }
        }
        drawOptionButtons(g);
    }

    /** A planeswalker: the card big on the left, each loyalty ability a button beside it with its cost on a shield. */
    private static void drawLoyalty(final Graphics g) {
        final float ch = sh * 0.62f, cw = ch * 0.716f;
        final float cx = sw * 0.30f - cw / 2f, cy = sh * 0.15f;
        if (source != null) {
            glowRect(g, new Rectangle(cx, cy, cw, ch), GOLD);
            CardRenderer.drawCard(g, source, cx, cy, cw, ch, CardRenderer.CardStackPosition.Top);
        }
        final int n = labels.size();
        final float bx = cx + cw + sh * 0.05f, bw = sw * 0.92f - bx;
        final float gap = sh * 0.025f, bh = Math.min(sh * 0.14f, (ch - gap * (n - 1)) / Math.max(1, n));
        for (int i = 0; i < n; i++) {
            final float by = cy + i * (bh + gap);
            final Rectangle r = new Rectangle(bx, by, bw, bh);
            final String full = labels.get(i);
            final String[] cost = splitLoyaltyCost(full);
            g.fillRoundRect(PANEL, r.x, r.y, r.width, r.height, bh * 0.2f);
            g.drawRoundRect(Math.max(2f, sh * 0.004f), new Color(GLOW.r, GLOW.g, GLOW.b, 0.8f), r.x, r.y, r.width, r.height, bh * 0.2f);
            //the cost on a shield, like Arena's loyalty buttons
            final float s = bh * 0.8f, sx = r.x + bh * 0.12f, sy = r.y + (bh - s) / 2f;
            final boolean up = cost[0].startsWith("+"), zero = cost[0].equals("0");
            final Color shield = up ? new Color(0.25f, 0.6f, 0.3f, 1f) : zero ? new Color(0.45f, 0.45f, 0.5f, 1f) : new Color(0.65f, 0.2f, 0.18f, 1f);
            g.fillRoundRect(shield, sx, sy, s, s * 0.8f, s * 0.15f);
            g.fillTriangle(shield, sx, sy + s * 0.78f, sx + s, sy + s * 0.78f, sx + s / 2f, sy + s);
            g.drawText(cost[0].isEmpty() ? "?" : cost[0], FSkinFont.forHeight(s * 0.42f), TEXT, sx, sy, s, s * 0.85f, false, Align.center, true);
            g.drawText(cost[1], FSkinFont.get(11), TEXT, sx + s + bh * 0.15f, r.y, r.width - s - bh * 0.4f, r.height, true, Align.left, true);
            optionRects.add(r);
        }
        drawOptionButtons(g);
    }

    /** "+1: Draw a card." -> {"+1", "Draw a card."}. */
    private static String[] splitLoyaltyCost(final String s) {
        final String t = s == null ? "" : s.trim();
        final java.util.regex.Matcher mt = java.util.regex.Pattern.compile("^\\s*([+\u2212\\-]?\\s*(?:\\d+|X))\\s*:\\s*(.*)$", java.util.regex.Pattern.DOTALL).matcher(t);
        if (mt.find()) {
            return new String[] {mt.group(1).replace('\u2212', '-').replace(" ", ""), mt.group(2)};
        }
        final java.util.regex.Matcher m2 = java.util.regex.Pattern.compile("\\[([+\u2212\\-]?\\s*(?:\\d+|X))\\]\\s*:?\\s*(.*)$", java.util.regex.Pattern.DOTALL).matcher(t);
        if (m2.find()) {
            return new String[] {m2.group(1).replace('\u2212', '-').replace(" ", ""), m2.group(2)};
        }
        return new String[] {"", t};
    }

    private static void drawOptionButtons(final Graphics g) {
        if (ordering) {
            final float bw = sh * 0.40f, gap = sh * 0.03f;
            final Rectangle done = mainButton(sw / 2f + (bw + gap) / 2f);
            final Rectangle reset = mainButton(sw / 2f - (bw + gap) / 2f);
            submitRect = done;
            resetRect = reset;
            bigButton(g, reset, picked.isEmpty() ? "Auto" : "Reset", BLUE);
            final int left = min - picked.size();
            bigButton(g, done, left <= 0 ? "Done" : "Order " + left + " more", left <= 0 ? ORANGE : GREY);
            final String hint = picked.isEmpty() ? "Tap them in order.  1 = " + (orderFirst == null ? "first" : orderFirst)
                    : "1 = " + (orderFirst == null ? "first" : orderFirst);
            g.drawText(hint, FSkinFont.get(12), GOLD, 0, done.y - sh * 0.075f, sw, sh * 0.05f, false, Align.center, true);
            return;
        }
        final boolean single = max == 1;
        if (single && min == 0) {
            cancelRect = mainButton(sw / 2f);
            bigButton(g, cancelRect, "Cancel", BLUE);
        } else if (!single) {
            final Rectangle r = mainButton(sw / 2f);
            submitRect = r;
            if (picked.size() < min) {
                bigButton(g, r, "Choose " + (min - picked.size()) + " more", GREY);
            } else {
                bigButton(g, r, picked.isEmpty() ? "Decline" : "Submit " + picked.size(), picked.isEmpty() ? BLUE : ORANGE);
            }
        }
    }

    private static void drawNumber(final Graphics g) {
        float centerX = sw / 2f;
        if (source != null) {
            final float ch = sh * 0.56f, cw = ch * 0.716f;
            final float x = sw * 0.24f - cw / 2f, y = sh * 0.15f;
            glowRect(g, new Rectangle(x, y, cw, ch), GLOW);
            CardRenderer.drawCard(g, source, x, y, cw, ch, CardRenderer.CardStackPosition.Top);
            centerX = sw * 0.62f;
        }
        //the big number with - and + either side
        final float ny = sh * 0.36f, nh = sh * 0.2f;
        g.drawText(String.valueOf(value), FSkinFont.forHeight(nh), TEXT, centerX - sw * 0.15f, ny - nh / 2f, sw * 0.3f, nh, false, Align.center, true);
        final float r = sh * 0.065f;
        minusRect = new Rectangle(centerX - sw * 0.16f - r, ny - r, r * 2f, r * 2f);
        plusRect = new Rectangle(centerX + sw * 0.16f - r, ny - r, r * 2f, r * 2f);
        roundButton(g, minusRect, "-", value > nMin);
        roundButton(g, plusRect, "+", value < nMax);
        //the slider
        final float slw = sw * 0.34f, slh = sh * 0.014f, sly = sh * 0.56f;
        sliderRect = new Rectangle(centerX - slw / 2f, sly - sh * 0.04f, slw, sh * 0.08f);
        EmeraldArenaBoard.pill(g, false, 1f, 1f, 1f, 0.18f, centerX - slw / 2f, sly - slh / 2f, slw, slh);
        final float f = nMax == nMin ? 1f : (value - nMin) / (float) (nMax - nMin);
        EmeraldArenaBoard.pill(g, false, ORANGE.r, ORANGE.g, ORANGE.b, 1f, centerX - slw / 2f, sly - slh / 2f, Math.max(slh, slw * f), slh);
        g.fillCircle(new Color(0f, 0f, 0f, 0.5f), centerX - slw / 2f + slw * f, sly + sh * 0.004f, sh * 0.03f);
        g.fillCircle(TEXT, centerX - slw / 2f + slw * f, sly, sh * 0.028f);
        g.drawText(String.valueOf(nMin), FSkinFont.get(11), DIM, centerX - slw / 2f - sw * 0.06f, sly - sh * 0.02f, sw * 0.05f, sh * 0.04f, false, Align.right, true);
        g.drawText(String.valueOf(nMax), FSkinFont.get(11), DIM, centerX + slw / 2f + sw * 0.01f, sly - sh * 0.02f, sw * 0.05f, sh * 0.04f, false, Align.left, true);
        //buttons
        if (nCancel) {
            cancelRect = mainButton(centerX - sh * 0.23f);
            cancelRect.width = sh * 0.36f;
            bigButton(g, cancelRect, "Cancel", BLUE);
            submitRect = mainButton(centerX + sh * 0.23f);
            submitRect.width = sh * 0.36f;
            submitRect.x = centerX + sh * 0.05f;
            cancelRect.x = centerX - sh * 0.05f - sh * 0.36f;
        } else {
            submitRect = mainButton(centerX);
        }
        bigButton(g, submitRect, "Submit " + value, ORANGE);
    }

    private static void drawAssign(final Graphics g) {
        final int n = targets.size();
        float left = sw * 0.05f;
        if (source != null) { //the attacker or source on the left
            final float ch = sh * 0.46f, cw = ch * 0.716f;
            final float x = sw * 0.05f, y = sh * 0.17f;
            glowRect(g, new Rectangle(x, y, cw, ch), combat ? ORANGE : GLOW);
            CardRenderer.drawCard(g, source, x, y, cw, ch, CardRenderer.CardStackPosition.Top);
            left = x + cw + sh * 0.06f;
        }
        final float right = sw * 0.95f, gap = sh * 0.03f;
        final float ch = Math.min(sh * 0.40f, ((right - left - gap * (n - 1)) / Math.max(1, n)) / 0.716f), cw = ch * 0.716f;
        final float total = n * cw + (n - 1) * gap;
        float x = (left + right) / 2f - total / 2f;
        final float y = sh * 0.17f;
        for (int i = 0; i < n; i++) {
            final Object t = targets.get(i);
            final Rectangle r = new Rectangle(x, y, cw, ch);
            final int lethal = lethalFor(i);
            final boolean dead = amounts[i] > 0 && amounts[i] >= lethal;
            glowRect(g, r, dead ? RED : GLOW);
            drawTarget(g, t, r);
            //the amount, big, on the card
            final float bs = cw * 0.42f;
            g.fillCircle(new Color(0f, 0f, 0f, 0.75f), x + cw / 2f, y + ch * 0.5f, bs * 0.62f);
            g.fillCircle(dead ? RED : amounts[i] > 0 ? ORANGE : GREY, x + cw / 2f, y + ch * 0.5f, bs * 0.55f);
            g.drawText(String.valueOf(amounts[i]), FSkinFont.forHeight(bs * 0.6f), TEXT, x, y + ch * 0.5f - bs / 2f, cw, bs, false, Align.center, true);
            if (combat && dead) {
                g.drawText("Lethal" + (amounts[i] > lethal && lethal != Integer.MAX_VALUE ? " +" + (amounts[i] - lethal) : ""), FSkinFont.get(11), RED,
                        x, y + ch * 0.5f + bs * 0.6f, cw, sh * 0.04f, false, Align.center, true);
            }
            //- and + under it
            final float br = sh * 0.04f, byc = y + ch + sh * 0.06f;
            final Rectangle mr = new Rectangle(x + cw * 0.25f - br, byc - br, br * 2f, br * 2f);
            final Rectangle pr = new Rectangle(x + cw * 0.75f - br, byc - br, br * 2f, br * 2f);
            roundButton(g, mr, "-", amounts[i] > 0);
            roundButton(g, pr, "+", remaining() > 0);
            minusRects.add(mr);
            plusRects.add(pr);
            optionRects.add(r);
            x += cw + gap;
        }
        //what's left
        final int left2 = remaining();
        g.drawText(left2 == 0 ? "All assigned" : left2 + " left to assign", FSkinFont.get(13), left2 == 0 ? GOLD : TEXT,
                0, sh * 0.72f, sw, sh * 0.05f, false, Align.center, true);
        //buttons: Auto / Reset on the left, Done on the right (Skip when allowed)
        final float bw = sh * 0.30f, bh = sh * 0.075f, by = sh - sh * 0.04f - sh * 0.086f;
        final Rectangle done = mainButton(sw / 2f + sh * 0.30f);
        submitRect = done;
        bigButton(g, done, "Done", left2 == 0 ? ORANGE : GREY);
        autoRect = new Rectangle(sw / 2f - sh * 0.30f - bw / 2f - sh * 0.18f, by + (sh * 0.086f - bh) / 2f, bw, bh);
        bigButton(g, autoRect, "Auto", BLUE);
        resetRect = new Rectangle(autoRect.x + bw + sh * 0.03f, autoRect.y, bw * 0.8f, bh);
        bigButton(g, resetRect, "Reset", GREY);
        if (maySkip) {
            skipRect = new Rectangle(sw - sh * 0.04f - bw * 0.8f, sh * 0.20f, bw * 0.8f, bh); //below Hide
            bigButton(g, skipRect, "Skip", GREY);
        }
    }

    private static void drawTarget(final Graphics g, final Object t, final Rectangle r) {
        GameEntityView who = t == null ? defender : (GameEntityView) (t instanceof GameEntityView ? t : null);
        if (who instanceof CardView) {
            CardRenderer.drawCard(g, (CardView) who, r.x, r.y, r.width, r.height, CardRenderer.CardStackPosition.Top);
            return;
        }
        g.fillRoundRect(PANEL, r.x, r.y, r.width, r.height, r.width * 0.06f);
        g.drawRoundRect(Math.max(2f, r.height * 0.006f), new Color(GOLD.r, GOLD.g, GOLD.b, 0.9f), r.x, r.y, r.width, r.height, r.width * 0.06f);
        if (who instanceof PlayerView) {
            final PlayerView p = (PlayerView) who;
            final FImage av = MatchController.getPlayerAvatar(p);
            final float s = r.width * 0.7f;
            if (av != null) {
                g.drawImage(av, r.x + (r.width - s) / 2f, r.y + r.height * 0.06f, s, s);
            }
            g.drawText(p.getName(), FSkinFont.get(12), TEXT, r.x, r.y + r.height * 0.06f + s, r.width, r.height * 0.1f, false, Align.center, true);
            g.drawText("Life " + p.getLife(), FSkinFont.get(11), DIM, r.x, r.y + r.height * 0.16f + s, r.width, r.height * 0.08f, false, Align.center, true);
        } else {
            g.drawText(t == null ? "Defending player" : labelFor(t), FSkinFont.get(12), TEXT, r.x, r.y, r.width, r.height * 0.4f, true, Align.center, true);
        }
    }

    // ---- touch (from the board) ----

    public static boolean tap(final float x, final float y) {
        if (kind == null) {
            return false;
        }
        if (peekRect != null && peekRect.contains(x, y)) {
            peek = !peek;
            return true;
        }
        if (peek) {
            return false;
        }
        switch (kind) {
            case OPTIONS: {
                if (cancelRect != null && cancelRect.contains(x, y)) {
                    finishOptions(new ArrayList<>());
                    return true;
                }
                if (submitRect != null && submitRect.contains(x, y)) {
                    if (picked.size() >= min) {
                        finishOptions(new ArrayList<>(picked));
                    }
                    return true;
                }
                if (ordering && resetRect != null && resetRect.contains(x, y)) {
                    if (picked.isEmpty()) { //Auto: Forge's own order
                        final List<Integer> all = new ArrayList<>();
                        for (int k = 0; k < labels.size(); k++) {
                            all.add(k);
                        }
                        finishOptions(all);
                    } else {
                        picked.clear();
                    }
                    return true;
                }
                final int i = indexAt(optionRects, x, y);
                if (i >= 0 && ordering) {
                    if (picked.contains(i)) { //take it and everything after it back off
                        while (picked.size() > picked.indexOf(i)) {
                            picked.remove(picked.size() - 1);
                        }
                    } else {
                        picked.add(i);
                        if (picked.size() == labels.size() - 1) { //the last one can only go last
                            for (int k = 0; k < labels.size(); k++) {
                                if (!picked.contains(k)) {
                                    picked.add(k);
                                }
                            }
                        }
                    }
                    return true;
                }
                if (i >= 0) {
                    if (max == 1) { //one choice: tapping it is the answer, like Arena
                        final List<Integer> one = new ArrayList<>();
                        one.add(i);
                        finishOptions(one);
                    } else if (picked.contains(i)) {
                        picked.remove(Integer.valueOf(i));
                    } else if (picked.size() < max) {
                        picked.add(i);
                    }
                }
                return true;
            }
            case NUMBER: {
                if (minusRect != null && minusRect.contains(x, y)) {
                    value = Math.max(nMin, value - 1);
                } else if (plusRect != null && plusRect.contains(x, y)) {
                    value = Math.min(nMax, value + 1);
                } else if (sliderRect != null && sliderRect.contains(x, y)) {
                    slideTo(x);
                } else if (cancelRect != null && cancelRect.contains(x, y)) {
                    finishNumber(null);
                } else if (submitRect != null && submitRect.contains(x, y)) {
                    finishNumber(value);
                }
                return true;
            }
            default: {
                if (submitRect != null && submitRect.contains(x, y)) {
                    finishAssign();
                    return true;
                }
                if (autoRect != null && autoRect.contains(x, y)) {
                    autoAssign(true);
                    return true;
                }
                if (resetRect != null && resetRect.contains(x, y)) {
                    java.util.Arrays.fill(amounts, 0);
                    if (combat && !overrideOrder) {
                        autoAssign(false);
                    } else if (!combat && atLeastOne) {
                        java.util.Arrays.fill(amounts, 1);
                    }
                    return true;
                }
                if (skipRect != null && skipRect.contains(x, y)) {
                    skipped = true;
                    finishAssign();
                    return true;
                }
                int i = indexAt(minusRects, x, y);
                if (i >= 0) {
                    change(i, false);
                    return true;
                }
                i = indexAt(plusRects, x, y);
                if (i < 0) {
                    i = indexAt(optionRects, x, y); //tapping the card adds one, like Arena
                }
                if (i >= 0) {
                    change(i, true);
                }
                return true;
            }
        }
    }

    public static boolean longPress(final float x, final float y) {
        if (kind == null || peek) {
            return false;
        }
        if (kind == Kind.OPTIONS) {
            final int i = indexAt(optionRects, x, y);
            final CardView c = i >= 0 && i < optionCards.size() ? optionCards.get(i) : null;
            if (c != null) {
                final List<CardView> one = new ArrayList<>();
                one.add(c);
                EmeraldArenaInspect.show(one, c);
            }
        }
        if (kind == Kind.ASSIGN) {
            final int i = indexAt(optionRects, x, y);
            if (i >= 0 && targets.get(i) instanceof CardView) {
                final List<CardView> one = new ArrayList<>();
                one.add((CardView) targets.get(i));
                EmeraldArenaInspect.show(one, (CardView) targets.get(i));
            }
        }
        return true;
    }

    public static boolean press(final float x, final float y) {
        if (kind == null || peek) {
            return false;
        }
        sliding = kind == Kind.NUMBER && sliderRect != null && sliderRect.contains(x, y);
        return true;
    }

    public static boolean pan(final float x, final float y) {
        if (kind == null || peek) {
            return false;
        }
        if (sliding) {
            slideTo(x);
        }
        return true;
    }

    public static boolean panStop(final float x, final float y) {
        if (kind == null || peek) {
            return false;
        }
        sliding = false;
        return true;
    }

    private static void slideTo(final float x) {
        if (sliderRect == null) {
            return;
        }
        final float f = Math.max(0f, Math.min(1f, (x - sliderRect.x) / sliderRect.width));
        value = nMin + Math.round(f * (nMax - nMin));
    }

    private static void finishOptions(final List<Integer> res) {
        final Consumer<List<Integer>> c = onOptions;
        close();
        if (c != null) {
            c.accept(res);
        }
    }

    private static void finishNumber(final Integer res) {
        final Consumer<Integer> c = onNumber;
        close();
        if (c != null) {
            c.accept(res);
        }
    }

    private static int indexAt(final List<Rectangle> rects, final float x, final float y) {
        for (int i = rects.size() - 1; i >= 0; i--) {
            if (rects.get(i).contains(x, y)) {
                return i;
            }
        }
        return -1;
    }

    // ---- little drawing helpers ----

    private static void glowRect(final Graphics g, final Rectangle r, final Color c) {
        final float pulse = 0.65f + 0.35f * (float) Math.sin(System.currentTimeMillis() / 1000f * 3f);
        for (int i = 3; i >= 1; i--) {
            final float o = i * r.height * 0.022f;
            g.fillRoundRect(new Color(c.r, c.g, c.b, 0.16f * pulse), r.x - o, r.y - o, r.width + o * 2f, r.height + o * 2f, r.width * 0.06f + o);
        }
    }

    private static void smallPill(final Graphics g, final Rectangle r, final Color bg, final String text, final Color fg) {
        EmeraldArenaBoard.pill(g, false, bg.r, bg.g, bg.b, bg.a, r.x, r.y, r.width, r.height);
        EmeraldArenaBoard.pill(g, true, 1f, 1f, 1f, 0.35f, r.x, r.y, r.width, r.height);
        g.drawText(text, FSkinFont.forHeight(r.height * 0.5f), fg, r.x, r.y, r.width, r.height, false, Align.center, true);
    }

    private static void bigButton(final Graphics g, final Rectangle r, final String text, final Color c) {
        EmeraldArenaBoard.pill(g, false, 0f, 0f, 0f, 0.5f, r.x, r.y + r.height * 0.06f, r.width, r.height);
        EmeraldArenaBoard.pill(g, false, c.r, c.g, c.b, 1f, r.x, r.y, r.width, r.height);
        EmeraldArenaBoard.pill(g, false, 1f, 1f, 1f, 0.18f, r.x + r.height * 0.1f, r.y + r.height * 0.06f, r.width - r.height * 0.2f, r.height * 0.4f);
        EmeraldArenaBoard.pill(g, true, 1f, 1f, 1f, 0.3f, r.x, r.y, r.width, r.height);
        g.drawText(text, FSkinFont.forHeight(r.height * 0.42f), TEXT, r.x, r.y, r.width, r.height, false, Align.center, true);
    }

    private static void roundButton(final Graphics g, final Rectangle r, final String text, final boolean live) {
        final float cx = r.x + r.width / 2f, cy = r.y + r.height / 2f, rad = r.width / 2f;
        g.fillCircle(new Color(0f, 0f, 0f, 0.5f), cx, cy + rad * 0.08f, rad);
        g.fillCircle(live ? BLUE : GREY, cx, cy, rad);
        g.drawCircle(Math.max(1.5f, rad * 0.06f), new Color(1f, 1f, 1f, live ? 0.5f : 0.2f), cx, cy, rad);
        //draw the sign as bars so it's crisp at any size
        final float t = rad * 0.16f, l = rad * 0.9f;
        final Color c = live ? TEXT : DIM;
        g.fillRect(c, cx - l / 2f, cy - t / 2f, l, t);
        if ("+".equals(text)) {
            g.fillRect(c, cx - t / 2f, cy - l / 2f, t, l);
        }
    }
}
