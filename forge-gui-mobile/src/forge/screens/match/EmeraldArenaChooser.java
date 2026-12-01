package forge.screens.match;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Align;

import forge.Graphics;
import forge.assets.FSkinFont;
import forge.card.CardRenderer;
import forge.game.card.CardView;
import forge.gui.FThreads;
import forge.gui.interfaces.IGuiGame;
import forge.util.Localizer;
import forge.util.WaitCallback;

/**
 * Emerald's Forge Arena battles: the screens where you choose cards, done the Arena way.
 * PICK fans the choices out big and glowing (search your library, choose a card), with Submit / Decline.
 * SPLIT is surveil and scry: drag cards between the library and the graveyard (or the bottom), then Done.
 * VIEW shows a pile (graveyard, exile, revealed cards) as a big fan with its count.
 * It only takes over while the Arena board is showing; otherwise Forge's own dialogs run as before.
 */
public final class EmeraldArenaChooser {
    public enum Mode { PICK, SPLIT, VIEW, CONFIRM }

    private static final Color TEXT = new Color(0.95f, 0.95f, 0.92f, 1f);
    private static final Color DIM = new Color(0.70f, 0.74f, 0.78f, 1f);
    private static final Color GLOW = new Color(0.30f, 0.85f, 1f, 1f);
    private static final Color PICKED = new Color(1f, 0.62f, 0.22f, 1f);
    private static final Color ORANGE = new Color(0.95f, 0.45f, 0.12f, 1f);
    private static final Color BLUE = new Color(0.25f, 0.45f, 0.95f, 1f);
    private static final Color GREY = new Color(0.3f, 0.32f, 0.36f, 1f);

    private static Mode mode;
    private static String title, otherLabel, mainLabel;
    private static List<CardView> cards = new ArrayList<>(), other = new ArrayList<>();
    private static final List<CardView> picked = new ArrayList<>();
    private static int min, max;
    private static Consumer<List<CardView>> onDone;
    private static Consumer<List<List<CardView>>> onSplit;
    private static boolean peek; //hidden for a moment to look at the board
    private static float scroll;
    private static long openedAt;
    //drawn positions, for touch
    private static final List<Rectangle> cardRects = new ArrayList<>(), otherRects = new ArrayList<>();
    private static Rectangle buttonRect, peekRect, otherBox;
    private static float sw, sh;
    //dragging in SPLIT
    private static CardView dragCard;
    private static float dragX, dragY, dragStartX, dragStartY;
    private static boolean dragging;
    //surveil/scry: the order of the cards left on top, for Forge's follow-up question
    private static List<Integer> rememberedTop;
    //revealed cards box
    private static List<CardView> revealed = new ArrayList<>();
    private static String revealedTitle;
    private static long revealedAt;
    private static Rectangle revealedRect;

    private EmeraldArenaChooser() { }

    public static boolean active() {
        return mode != null;
    }

    private static boolean arenaShowing() {
        final MatchScreen view = MatchController.getView();
        return view != null && view.isArena();
    }

    @SuppressWarnings("unchecked")
    private static <T> List<CardView> asCards(final List<T> items) {
        if (items == null || items.isEmpty() || items.size() > 60) {
            return null;
        }
        for (final T t : items) {
            if (!(t instanceof CardView)) {
                return null;
            }
        }
        return (List<CardView>) new ArrayList<>(items);
    }

    // ---- hooks from MatchController (game thread) ----

    /** Forge's order/many dialog. @return the result, or null to let Forge's own dialog run */
    @SuppressWarnings("unchecked")
    public static <T> IGuiGame.OrderResult<T> tryOrder(final String title0, final int remMin, final int remMax, final List<T> source, final List<T> dest) {
        if (!arenaShowing() || (dest != null && !dest.isEmpty()) || FThreads.isGuiThread()) {
            return null;
        }
        final List<CardView> list = asCards(source);
        if (list == null) {
            return null;
        }
        final Localizer loc = Localizer.getInstance();
        final boolean surveil = loc.getMessage("lblSelectCardsToBePutIntoTheGraveyard").equals(title0);
        final boolean scry = loc.getMessage("lblSelectCardsToBeOutOnTheBottomOfYourLibrary").equals(title0);
        if (surveil || scry) {
            final List<List<CardView>> res = new WaitCallback<List<List<CardView>>>() {
                @Override
                public void run() {
                    openSplit(surveil, list, this);
                }
            }.invokeAndWait();
            final List<CardView> toOther = res == null ? new ArrayList<>() : res.get(0);
            final List<Integer> top = new ArrayList<>();
            if (res != null) {
                for (final CardView c : res.get(1)) {
                    top.add(c.getId());
                }
            }
            rememberedTop = top;
            return new IGuiGame.OrderResult<>((List<T>) new ArrayList<>(toOther), false);
        }
        if (loc.getMessage("lblArrangeCardsToBePutOnTopOfYourLibrary").equals(title0) && rememberedTop != null
                && rememberedTop.size() == list.size()) {
            final List<CardView> ordered = new ArrayList<>();
            for (final Integer id : rememberedTop) {
                for (final CardView c : list) {
                    if (c.getId() == id) {
                        ordered.add(c);
                    }
                }
            }
            rememberedTop = null;
            if (ordered.size() == list.size()) {
                return new IGuiGame.OrderResult<>((List<T>) ordered, false);
            }
        }
        if (remMin == 0 && remMax == 0) {
            return null; //putting things in order: Forge's list does that
        }
        final int lo = remMax >= 0 ? Math.max(0, list.size() - remMax) : 0;
        final int hi = remMin >= 0 ? list.size() - remMin : list.size();
        final List<CardView> chosen = pickBlocking(title0, list, lo, hi);
        return new IGuiGame.OrderResult<>((List<T>) new ArrayList<>(chosen), false);
    }

    /** Forge's getChoices. @return the result, or null to let Forge's own dialog run */
    @SuppressWarnings("unchecked")
    public static <T> List<T> tryChoices(final String message, final int lo, final int hi, final List<T> choices) {
        if (!arenaShowing()) {
            return null;
        }
        final List<CardView> list = asCards(choices);
        if (list == null) {
            return null;
        }
        if (lo == -1 && hi == -1) { //only showing them: the Revealed Cards box, no waiting
            FThreads.invokeInEdtNowOrLater(() -> reveal(message, list));
            return new ArrayList<>();
        }
        if (FThreads.isGuiThread()) {
            return null;
        }
        return (List<T>) new ArrayList<>(pickBlocking(message, list, Math.max(0, lo), hi < 0 ? list.size() : hi));
    }

    /** Choosing one card for an effect. @return the card, null for none, or the list itself when not handled */
    public static List<CardView> tryEntities(final String message, final List<?> options, final int lo, final int hi) {
        if (!arenaShowing() || FThreads.isGuiThread()) {
            return null;
        }
        final List<CardView> list = asCards(options);
        if (list == null) {
            return null;
        }
        return pickBlocking(message, list, lo, hi);
    }

    private static List<CardView> pickBlocking(final String message, final List<CardView> list, final int lo, final int hi) {
        final List<CardView> res = new WaitCallback<List<CardView>>() {
            @Override
            public void run() {
                openPick(Mode.PICK, message, list, lo, hi, this);
            }
        }.invokeAndWait();
        return res == null ? new ArrayList<>() : res;
    }

    /** A yes/no question about a card (optional triggers, "do you want to..."). @return the option index, or null to let Forge ask */
    public static Integer tryConfirm(final CardView c, final String question, final List<String> options) {
        if (!arenaShowing() || FThreads.isGuiThread() || options == null || options.size() < 2 || options.size() > 3) {
            return null;
        }
        final List<CardView> res = new WaitCallback<List<CardView>>() {
            @Override
            public void run() {
                final List<CardView> list = new ArrayList<>();
                if (c != null) {
                    list.add(c);
                }
                openPick(Mode.CONFIRM, question, list, 0, 0, this);
                confirmOptions = new ArrayList<>(options);
                confirmChoice = options.size() - 1;
            }
        }.invokeAndWait();
        return confirmChoice;
    }

    private static List<String> confirmOptions = new ArrayList<>();
    private static int confirmChoice;
    private static final List<Rectangle> optionRects = new ArrayList<>();

    // ---- opening (UI thread) ----

    public static void openPick(final Mode m, final String title0, final List<CardView> list, final int lo, final int hi, final Consumer<List<CardView>> done) {
        mode = m;
        title = title0;
        cards = new ArrayList<>(list);
        other = new ArrayList<>();
        picked.clear();
        min = lo;
        max = Math.max(lo, hi);
        onDone = done;
        onSplit = null;
        peek = false;
        scroll = 0f;
        openedAt = System.currentTimeMillis();
    }

    /** Shows a pile as a big fan with its count. */
    public static void openView(final String title0, final List<CardView> list) {
        openPick(Mode.VIEW, title0, list, 0, 0, null);
        backs = 0;
    }

    /** A pile you can't see into (a library, their hand): its card backs and how many. */
    public static void openBacks(final String title0, final int count, final forge.assets.FImage sleeve) {
        openPick(Mode.VIEW, title0, new ArrayList<>(), 0, 0, null);
        backs = count;
        backImage = sleeve;
    }

    private static int backs;
    private static forge.assets.FImage backImage;

    private static void openSplit(final boolean surveil, final List<CardView> list, final Consumer<List<List<CardView>>> done) {
        mode = Mode.SPLIT;
        title = surveil ? "Surveil: drag cards to put them on top of your library or into your graveyard."
                : "Scry: drag cards to put them on top or on the bottom of your library.";
        mainLabel = surveil ? "Library" : "Top";
        otherLabel = surveil ? "Graveyard" : "Bottom";
        cards = new ArrayList<>(list);
        other = new ArrayList<>();
        picked.clear();
        onDone = null;
        onSplit = done;
        peek = false;
        scroll = 0f;
        openedAt = System.currentTimeMillis();
    }

    public static void reveal(final String message, final List<CardView> list) {
        revealed = new ArrayList<>(list);
        revealedTitle = message;
        revealedAt = System.currentTimeMillis();
    }

    private static void finish() {
        final Mode m = mode;
        mode = null;
        dragCard = null;
        if (m == Mode.SPLIT && onSplit != null) {
            final List<List<CardView>> res = new ArrayList<>();
            res.add(new ArrayList<>(other));
            res.add(new ArrayList<>(cards));
            final Consumer<List<List<CardView>>> c = onSplit;
            onSplit = null;
            c.accept(res);
        } else if (onDone != null) {
            final Consumer<List<CardView>> c = onDone;
            onDone = null;
            c.accept(new ArrayList<>(picked));
        }
    }

    // ---- drawing ----

    public static void draw(final Graphics g, final float w, final float h) {
        sw = w;
        sh = h;
        drawRevealedBox(g);
        if (mode == null) {
            return;
        }
        cardRects.clear();
        otherRects.clear();
        final float m = sh * 0.02f;
        //peek: just a small pill to come back
        final float pw = sw * 0.09f, ph = sh * 0.05f;
        peekRect = new Rectangle(sw - m - pw, m + sh * 0.09f, pw, ph);
        if (peek) {
            pill(g, peekRect, new Color(0f, 0f, 0f, 0.75f), "Show", TEXT);
            return;
        }
        final float fade = Math.min(1f, (System.currentTimeMillis() - openedAt) / 200f);
        g.fillRect(new Color(0f, 0f, 0f, 0.62f * fade), 0, 0, sw, sh);
        //title and count
        String head = title == null ? "" : title;
        if (mode == Mode.VIEW) {
            final int count = cards.isEmpty() ? backs : cards.size();
            g.drawText(head, FSkinFont.forHeight(sh * 0.05f), TEXT, 0, sh * 0.04f, sw, sh * 0.07f, false, Align.center, true);
            g.drawText(count + (count == 1 ? " Card" : " Cards"), EmeraldArenaFx.font(12), DIM, 0, sh * 0.11f, sw, sh * 0.04f, false, Align.center, true);
            if (cards.isEmpty() && backs > 0) {
                final int n = Math.min(backs, 12);
                final float ch = sh * 0.46f, cw = ch * 0.716f;
                final float step = n <= 1 ? 0f : Math.min(cw * 0.6f, (sw * 0.8f - cw) / (n - 1));
                final float x0 = sw / 2f - (step * (n - 1) + cw) / 2f, y = sh * 0.47f - ch / 2f;
                for (int i = 0; i < n; i++) {
                    final float x = x0 + i * step;
                    if (backImage != null) {
                        g.drawImage(backImage, x, y, cw, ch);
                    } else {
                        g.fillRoundRect(new Color(0.15f, 0.2f, 0.35f, 1f), x, y, cw, ch, cw * 0.06f);
                    }
                    g.drawRoundRect(Math.max(1f, ch * 0.006f), new Color(0f, 0f, 0f, 0.7f), x, y, cw, ch, cw * 0.06f);
                }
            }
        } else {
            if (mode == Mode.PICK) {
                head = head + chooseHint();
            }
            g.drawText(head, EmeraldArenaFx.font(14), TEXT, sw * 0.12f, sh * 0.03f, sw * 0.76f, sh * 0.10f, true, Align.center, true);
        }
        pill(g, peekRect, new Color(0f, 0f, 0f, 0.6f), "Hide", DIM);
        if (mode == Mode.CONFIRM) {
            drawConfirm(g, m);
            return;
        }
        if (mode == Mode.SPLIT) {
            drawSplit(g, m);
        } else {
            drawFan(g, cards, sw * 0.04f, sw * 0.96f, sh * 0.47f, mode == Mode.VIEW ? sh * 0.46f : sh * 0.44f, true);
        }
        //the button
        final float bw = sw * 0.17f, bh = sh * 0.075f;
        buttonRect = new Rectangle(sw / 2f - bw / 2f, sh - m - bh - sh * 0.02f, bw, bh);
        String label;
        Color col;
        if (mode == Mode.VIEW || mode == Mode.SPLIT) {
            label = "Done";
            col = ORANGE;
        } else if (picked.isEmpty() && min == 0) {
            label = "Decline";
            col = BLUE;
        } else if (picked.size() < min) {
            label = "Choose " + (min - picked.size()) + " more";
            col = GREY;
        } else {
            label = max > 1 ? "Submit " + picked.size() : "Submit";
            col = ORANGE;
        }
        bigButton(g, buttonRect, label, col);
        //the card you're dragging
        if (dragCard != null && dragging) {
            final float ch = sh * 0.34f, cw = ch * 0.716f;
            glowRect(g, dragX - cw / 2f, dragY - ch / 2f, cw, ch, PICKED);
            CardRenderer.drawCard(g, dragCard, dragX - cw / 2f, dragY - ch / 2f, cw, ch, CardRenderer.CardStackPosition.Top);
        }
    }

    private static void drawConfirm(final Graphics g, final float m) {
        optionRects.clear();
        if (!cards.isEmpty()) {
            final float ch = sh * 0.52f, cw = ch * 0.716f;
            final CardView c = cards.get(0);
            final float x = sw / 2f - cw / 2f, y = sh * 0.15f;
            glowRect(g, x, y, cw, ch, GLOW);
            CardRenderer.drawCard(g, c, x, y, cw, ch, CardRenderer.CardStackPosition.Top);
            cardRects.add(new Rectangle(x, y, cw, ch));
        }
        final int n = confirmOptions.size();
        final float bw = sw * 0.17f, bh = sh * 0.075f, gap = sh * 0.04f;
        final float total = n * bw + (n - 1) * gap;
        float x = sw / 2f - total / 2f;
        final float y = sh - m - bh - sh * 0.04f;
        for (int i = 0; i < n; i++) {
            final Rectangle r = new Rectangle(x, y, bw, bh);
            bigButton(g, r, confirmOptions.get(i), i == 0 ? ORANGE : BLUE);
            optionRects.add(r);
            x += bw + gap;
        }
    }

    private static String chooseHint() {
        if (max <= 0) {
            return "";
        }
        if (min == max) {
            return "  (choose " + min + ")";
        }
        return min == 0 ? "  (choose up to " + max + ")" : "  (choose " + min + " to " + max + ")";
    }

    private static void drawFan(final Graphics g, final List<CardView> list, final float left, final float right, final float cy,
                                final float ch0, final boolean main) {
        final int n = list.size();
        if (n == 0) {
            return;
        }
        float ch = ch0, cw = ch * 0.716f;
        final float room = right - left;
        float step = cw * 1.08f;
        if (step * (n - 1) + cw > room) {
            step = Math.max(cw * 0.55f, (room - cw) / Math.max(1, n - 1));
        }
        final float total = step * (n - 1) + cw;
        final boolean scrolls = total > room;
        if (!scrolls) {
            scroll = 0f;
        } else {
            scroll = Math.max(0f, Math.min(scroll, total - room));
        }
        float x = scrolls ? left - scroll : (left + right) / 2f - total / 2f;
        for (int i = 0; i < n; i++) {
            final CardView c = list.get(i);
            final float y = cy - ch / 2f;
            final boolean isPicked = picked.contains(c);
            final float lift = isPicked ? ch * 0.06f : 0f;
            final Rectangle r = new Rectangle(x, y - lift, cw, ch);
            if (!(dragging && dragCard == c)) {
                if (mode == Mode.PICK || mode == Mode.SPLIT) {
                    glowRect(g, r.x, r.y, r.width, r.height, isPicked ? PICKED : GLOW);
                }
                CardRenderer.drawCard(g, c, r.x, r.y, r.width, r.height, CardRenderer.CardStackPosition.Top);
                if (isPicked) {
                    g.drawRoundRect(Math.max(3f, ch * 0.012f), PICKED, r.x, r.y, r.width, r.height, cw * 0.05f);
                }
            }
            cardRects.add(r);
            x += step;
        }
    }

    private static void drawSplit(final Graphics g, final float m) {
        //the other pile: a dark box on the left
        otherBox = new Rectangle(sw * 0.04f, sh * 0.17f, sw * 0.22f, sh * 0.62f);
        g.fillRoundRect(new Color(0f, 0f, 0f, 0.55f), otherBox.x, otherBox.y, otherBox.width, otherBox.height, sh * 0.02f);
        final boolean over = dragging && otherBox.contains(dragX, dragY);
        g.drawRoundRect(Math.max(2f, sh * 0.004f), over ? PICKED : new Color(1f, 1f, 1f, 0.25f), otherBox.x, otherBox.y, otherBox.width, otherBox.height, sh * 0.02f);
        g.drawText(otherLabel, EmeraldArenaFx.font(14), TEXT, otherBox.x, otherBox.y + otherBox.height + sh * 0.01f, otherBox.width, sh * 0.05f, false, Align.center, true);
        final float och = Math.min(sh * 0.30f, otherBox.height * 0.6f), ocw = och * 0.716f;
        final int n = other.size();
        for (int i = 0; i < n; i++) {
            final CardView c = other.get(i);
            final float step = n <= 1 ? 0f : Math.min(och * 0.22f, (otherBox.height - och - sh * 0.04f) / (n - 1));
            final Rectangle r = new Rectangle(otherBox.x + otherBox.width / 2f - ocw / 2f, otherBox.y + sh * 0.02f + i * step, ocw, och);
            if (!(dragging && dragCard == c)) {
                CardRenderer.drawCard(g, c, r.x, r.y, r.width, r.height, CardRenderer.CardStackPosition.Top);
            }
            otherRects.add(r);
        }
        //the library: the main fan, leftmost on top
        final float left = sw * 0.30f, right = sw * 0.96f;
        drawFan(g, cards, left, right, sh * 0.47f, sh * 0.42f, true);
        g.drawText(mainLabel + (cards.size() > 1 ? "  (left card on top)" : ""), EmeraldArenaFx.font(14), TEXT, left, sh * 0.47f + sh * 0.23f, right - left,
                sh * 0.05f, false, Align.center, true);
    }

    private static void drawRevealedBox(final Graphics g) {
        revealedRect = null;
        if (revealed.isEmpty() || System.currentTimeMillis() - revealedAt > 12000L) {
            return;
        }
        final float m = sh * 0.02f;
        final float bw = sw * 0.15f, bh = sh * 0.30f;
        final float x = m, y = sh * 0.20f;
        final float a = Math.min(1f, (System.currentTimeMillis() - revealedAt) / 250f);
        g.fillRoundRect(new Color(0f, 0f, 0f, 0.6f * a), x, y, bw, bh, sh * 0.015f);
        g.drawRoundRect(Math.max(1f, sh * 0.003f), new Color(1f, 1f, 1f, 0.25f * a), x, y, bw, bh, sh * 0.015f);
        g.drawText("Revealed Cards", EmeraldArenaFx.font(11), TEXT, x, y + sh * 0.005f, bw, sh * 0.04f, false, Align.center, true);
        final int n = Math.min(4, revealed.size());
        final float ch = bh - sh * 0.07f, cw = ch * 0.716f;
        final float step = n <= 1 ? 0f : Math.min(cw * 0.5f, (bw - cw - sh * 0.02f) / (n - 1));
        final float x0 = x + bw / 2f - (step * (n - 1) + cw) / 2f;
        for (int i = 0; i < n; i++) {
            CardRenderer.drawCard(g, revealed.get(i), x0 + i * step, y + sh * 0.05f, cw, ch, CardRenderer.CardStackPosition.Top);
        }
        revealedRect = new Rectangle(x, y, bw, bh);
    }

    // ---- touch (from the board) ----

    public static boolean tap(final float x, final float y) {
        if (mode == null) {
            if (revealedRect != null && revealedRect.contains(x, y)) {
                openView(revealedTitle == null ? "Revealed Cards" : revealedTitle, revealed);
                revealed = new ArrayList<>();
                return true;
            }
            return false;
        }
        if (peekRect != null && peekRect.contains(x, y)) {
            peek = !peek;
            return true;
        }
        if (peek) {
            return false; //let the board take taps while you look
        }
        if (mode == Mode.CONFIRM) {
            for (int i = 0; i < optionRects.size(); i++) {
                if (optionRects.get(i).contains(x, y)) {
                    confirmChoice = i;
                    finish();
                    return true;
                }
            }
            return true;
        }
        if (buttonRect != null && buttonRect.contains(x, y)) {
            if (mode == Mode.PICK && picked.size() < min) {
                return true;
            }
            finish();
            return true;
        }
        final int i = indexAt(cardRects, x, y);
        if (i >= 0) {
            final CardView c = cards.get(i);
            if (mode == Mode.PICK) {
                if (picked.contains(c)) {
                    picked.remove(c);
                } else if (max == 1) {
                    picked.clear();
                    picked.add(c);
                } else if (picked.size() < max) {
                    picked.add(c);
                }
            } else if (mode == Mode.SPLIT) { //a tap moves it across
                cards.remove(c);
                other.add(c);
            }
            return true;
        }
        if (mode == Mode.SPLIT) {
            final int k = indexAt(otherRects, x, y);
            if (k >= 0) {
                final CardView c = other.remove(k);
                cards.add(0, c); //back on top
            }
        }
        return true;
    }

    public static boolean longPress(final float x, final float y) {
        if (mode == null || peek) {
            return false;
        }
        int i = indexAt(cardRects, x, y);
        if (i >= 0) {
            EmeraldArenaInspect.show(cards, cards.get(i));
            return true;
        }
        i = indexAt(otherRects, x, y);
        if (i >= 0) {
            EmeraldArenaInspect.show(other, other.get(i));
        }
        return true;
    }

    public static boolean press(final float x, final float y) {
        if (mode == null || peek) {
            return false;
        }
        dragCard = null;
        dragging = false;
        if (mode == Mode.SPLIT) {
            int i = indexAt(cardRects, x, y);
            if (i >= 0) {
                dragCard = cards.get(i);
            } else {
                i = indexAt(otherRects, x, y);
                if (i >= 0) {
                    dragCard = other.get(i);
                }
            }
        }
        dragX = x;
        dragY = y;
        dragStartX = x;
        dragStartY = y;
        return true;
    }

    public static boolean pan(final float x, final float y, final float dx) {
        if (mode == null || peek) {
            return false;
        }
        if (dragCard != null) {
            if (!dragging && Math.abs(x - dragStartX) + Math.abs(y - dragStartY) < sh * 0.03f) {
                return true;
            }
            dragging = true;
            dragX = x;
            dragY = y;
            return true;
        }
        scroll -= dx; //sliding the fan
        return true;
    }

    public static boolean panStop(final float x, final float y) {
        if (mode == null || peek) {
            return false;
        }
        final CardView c = dragCard;
        final boolean moved = dragging;
        dragCard = null;
        dragging = false;
        if (c == null || !moved || mode != Mode.SPLIT) {
            return true;
        }
        cards.remove(c);
        other.remove(c);
        if (otherBox != null && otherBox.contains(x, y)) {
            other.add(c);
        } else { //into the library at the spot it was dropped
            int at = 0;
            for (int i = 0; i < cardRects.size() && i < cards.size() + 1; i++) {
                final Rectangle r = cardRects.get(i);
                if (x > r.x + r.width / 2f) {
                    at = i + 1;
                }
            }
            cards.add(Math.min(at, cards.size()), c);
        }
        return true;
    }

    private static int indexAt(final List<Rectangle> rects, final float x, final float y) {
        for (int i = rects.size() - 1; i >= 0; i--) { //the one on top
            if (rects.get(i).contains(x, y)) {
                return i;
            }
        }
        return -1;
    }

    // ---- little drawing helpers ----

    private static void glowRect(final Graphics g, final float x, final float y, final float w, final float h, final Color c) {
        final float pulse = 0.65f + 0.35f * (float) Math.sin(System.currentTimeMillis() / 1000f * 3f);
        for (int i = 3; i >= 1; i--) {
            final float o = i * h * 0.022f;
            g.fillRoundRect(new Color(c.r, c.g, c.b, 0.16f * pulse), x - o, y - o, w + o * 2f, h + o * 2f, w * 0.06f + o);
        }
    }

    private static void pill(final Graphics g, final Rectangle r, final Color bg, final String text, final Color fg) {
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
}
