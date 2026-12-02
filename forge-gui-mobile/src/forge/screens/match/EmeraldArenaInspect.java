package forge.screens.match;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Align;

import forge.Graphics;
import forge.assets.FSkinFont;
import forge.card.CardImageRenderer;
import forge.card.CardRenderer;
import forge.game.card.CardView;
import forge.game.keyword.KeywordView;

/**
 * Emerald's Forge Arena battles: holding a card opens it big, like Arena's inspect view.
 * Next to the card, every keyword it has is explained; double-faced cards show both faces with
 * "Transformed From" / "Other Face"; and "View Printed Card" switches between Forge's clean
 * text frame and the printed card picture. Tap the arrows (or the sides) to look through the pile, anywhere else to close.
 */
public final class EmeraldArenaInspect {
    private static final Color TEXT = new Color(0.95f, 0.95f, 0.92f, 1f);
    private static final Color DIM = new Color(0.72f, 0.75f, 0.78f, 1f);
    private static final Color GOLD = new Color(1f, 0.82f, 0.35f, 1f);
    private static final Color PANEL = new Color(0.06f, 0.07f, 0.09f, 0.92f);

    /** Keyword actions and ability words Forge doesn't list as keywords, in plain words. */
    private static final Map<String, String> GLOSSARY = new LinkedHashMap<>();

    static {
        GLOSSARY.put("Surveil", "Look at that many cards from the top of your library. Put any of them into your graveyard and the rest back on top in any order.");
        GLOSSARY.put("Scry", "Look at that many cards from the top of your library. Put any of them on the bottom and the rest back on top in any order.");
        GLOSSARY.put("Mill", "Put that many cards from the top of a library into its owner's graveyard.");
        GLOSSARY.put("Landfall", "An ability that happens whenever a land you control enters.");
        GLOSSARY.put("Investigate", "Create a Clue token: an artifact with \"{2}, Sacrifice this: Draw a card.\"");
        GLOSSARY.put("Explore", "Reveal the top card of your library. If it's a land, put it in your hand. If not, put a +1/+1 counter on this creature, and you may put that card into your graveyard.");
        GLOSSARY.put("Proliferate", "Choose any number of permanents and/or players, then give each another counter of each kind already there.");
        GLOSSARY.put("Connive", "Draw a card, then discard a card. If you discarded a nonland card, put a +1/+1 counter on this creature.");
        GLOSSARY.put("Treasure", "A Treasure is an artifact token with \"{T}, Sacrifice this: Add one mana of any color.\"");
        GLOSSARY.put("Food", "A Food is an artifact token with \"{2}, {T}, Sacrifice this: You gain 3 life.\"");
        GLOSSARY.put("Clue", "A Clue is an artifact token with \"{2}, Sacrifice this: Draw a card.\"");
        GLOSSARY.put("Blood", "A Blood is an artifact token with \"{1}, {T}, Discard a card, Sacrifice this: Draw a card.\"");
        GLOSSARY.put("Fight", "Each of the two creatures deals damage equal to its power to the other.");
        GLOSSARY.put("Amass", "Put +1/+1 counters on your Army. If you don't control one, create a 0/0 Army creature token first.");
        GLOSSARY.put("Adapt", "If this creature has no +1/+1 counters on it, put that many +1/+1 counters on it.");
        GLOSSARY.put("Learn", "You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.");
        GLOSSARY.put("Venture into the dungeon", "Enter the first room of a dungeon or move to the next room, and get that room's effect.");
        GLOSSARY.put("Incubate", "Create an Incubator token with that many +1/+1 counters. It can be paid for to become a Phyrexian artifact creature.");
        GLOSSARY.put("Discover", "Exile cards from the top of your library until you exile a nonland card with that mana value or less. Cast it free or put it into your hand.");
        GLOSSARY.put("Saga", "As a Saga enters and after your draw step, add a lore counter. Each chapter happens when its counter is added. It's sacrificed after the last one.");
        GLOSSARY.put("Equip", "Attach this to target creature you control. Equip only as a sorcery.");
        GLOSSARY.put("Enchant", "This Aura can only be attached to what it says, and is put into the graveyard if that becomes illegal.");
    }

    private static List<CardView> list = new ArrayList<>();
    private static int index;
    private static boolean printed;
    private static long openedAt;
    private static Rectangle toggleRect, prevRect, nextRect;
    private static float sw, sh;

    private EmeraldArenaInspect() { }

    public static boolean active() {
        return !list.isEmpty();
    }

    public static void show(final List<CardView> cards, final CardView c) {
        if (c == null) {
            return;
        }
        list = cards == null || cards.isEmpty() ? new ArrayList<>() : new ArrayList<>(cards);
        if (!list.contains(c)) {
            list.add(0, c);
        }
        index = Math.max(0, list.indexOf(c));
        openedAt = System.currentTimeMillis();
    }

    public static void close() {
        list = new ArrayList<>();
    }

    public static void draw(final Graphics g, final float w, final float h) {
        if (list.isEmpty()) {
            return;
        }
        sw = w;
        sh = h;
        final CardView c = list.get(Math.min(index, list.size() - 1));
        final float a = Math.min(1f, (System.currentTimeMillis() - openedAt) / 150f);
        g.fillRect(new Color(0f, 0f, 0f, 0.78f * a), 0, 0, sw, sh);
        final float m = sh * 0.04f;
        final float ch = sh * 0.80f, cw = ch * 0.716f;
        float x = sw * 0.06f;
        final float y = sh * 0.07f;
        final boolean backUp = c.getCurrentState() != null && c.getCurrentState().getState() == forge.card.CardStateName.Backside;
        final boolean twoFaces = c.hasAlternateState() && (c.isDoubleFacedCard() || backUp || c.isFlipped());
        drawFace(g, c, false, x, y, cw, ch);
        if (twoFaces) {
            final float x2 = x + cw + m * 0.6f;
            final float ch2 = ch * 0.86f, cw2 = ch2 * 0.716f;
            g.drawText(backUp ? "Transformed From" : "Other Face", FSkinFont.forHeight(sh * 0.04f), GOLD,
                    x2, y - sh * 0.005f, cw2, sh * 0.05f, false, Align.center, true);
            drawFace(g, c, true, x2, y + ch - ch2, cw2, ch2);
            x = x2 + cw2;
        } else {
            x = x + cw;
        }
        //keywords, explained
        final float px = x + m * 0.6f, pw = Math.min(sw * 0.36f, sw - px - m);
        if (pw > sw * 0.12f) {
            drawKeywords(g, c, px, y, pw, ch);
        }
        //the printed card switch
        final float tw = cw * 0.9f, th = sh * 0.06f;
        toggleRect = new Rectangle(sw * 0.14f, y + ch + sh * 0.02f, tw, th); //clear of the player's portrait in the corner
        final float box = th * 0.6f;
        g.drawRect(Math.max(1.5f, sh * 0.003f), TEXT, toggleRect.x, toggleRect.y + (th - box) / 2f, box, box);
        if (printed) {
            g.drawLine(Math.max(2f, sh * 0.005f), GOLD, toggleRect.x + box * 0.2f, toggleRect.y + th * 0.5f, toggleRect.x + box * 0.45f, toggleRect.y + (th + box) / 2f - box * 0.2f);
            g.drawLine(Math.max(2f, sh * 0.005f), GOLD, toggleRect.x + box * 0.45f, toggleRect.y + (th + box) / 2f - box * 0.2f, toggleRect.x + box * 0.95f, toggleRect.y + (th - box) / 2f);
        }
        g.drawText("View Printed Card", FSkinFont.forHeight(th * 0.5f), TEXT, toggleRect.x + box * 1.6f, toggleRect.y, tw, th, false, Align.left, true);
        //browse the pile
        prevRect = null;
        nextRect = null;
        if (list.size() > 1) {
            final float bs = sh * 0.09f;
            g.drawText((index + 1) + " / " + list.size(), FSkinFont.get(12), DIM, sw - m - sw * 0.2f, sh - m - sh * 0.05f, sw * 0.2f, sh * 0.05f, false, Align.right, true);
            prevRect = new Rectangle(sw - m - bs * 2.3f, sh - m - bs - sh * 0.06f, bs, bs);
            nextRect = new Rectangle(sw - m - bs, sh - m - bs - sh * 0.06f, bs, bs);
            arrow(g, prevRect, true);
            arrow(g, nextRect, false);
        }
    }

    private static void drawFace(final Graphics g, final CardView c, final boolean alt, final float x, final float y, final float w, final float h) {
        g.fillRoundRect(new Color(0f, 0f, 0f, 0.5f), x + h * 0.01f, y + h * 0.015f, w, h, w * 0.05f);
        if (printed) {
            CardRenderer.drawCard(g, c, x, y, w, h, CardRenderer.CardStackPosition.Top, alt, false, true);
        } else {
            //Forge's clean frame only draws the card's art in "Art" frame mode (it's otherwise its no-picture
            //fallback); here it is the view itself, so it always gets the art
            final String mask = forge.Forge.enableUIMask;
            forge.Forge.enableUIMask = "Art";
            try {
                CardImageRenderer.drawCardImage(g, c, alt, x, y, w, h, CardRenderer.CardStackPosition.Top, true, false);
            } finally {
                forge.Forge.enableUIMask = mask;
            }
        }
    }

    private static void drawKeywords(final Graphics g, final CardView c, final float x, final float y0, final float w, final float maxH) {
        final List<String[]> entries = new ArrayList<>();
        final List<String> seen = new ArrayList<>();
        try {
            for (final KeywordView k : c.getCurrentState().getKeywords()) {
                final String t = k.title();
                final String r = k.reminderText();
                if (t == null || t.isEmpty() || r == null || r.isEmpty() || seen.contains(t)) {
                    continue;
                }
                seen.add(t);
                //Forge's reminders have slots like {%d:+1/+1 counter} and %d: show them plainly
                entries.add(new String[] {t, r.replaceAll("\\{%[0-9$]*d:([^\\}]*)\\}", "$1").replaceAll("%[0-9$]*[ds]", "X")});
            }
        } catch (final Exception ignored) {
            //no keywords to show
        }
        String text = "";
        try {
            text = c.getText();
        } catch (final Exception ignored) {
            //no text
        }
        final String low = text == null ? "" : text.toLowerCase(Locale.ROOT);
        for (final Map.Entry<String, String> e : GLOSSARY.entrySet()) {
            if (low.contains(e.getKey().toLowerCase(Locale.ROOT)) && !seen.contains(e.getKey())) {
                seen.add(e.getKey());
                entries.add(new String[] {e.getKey(), e.getValue()});
            }
        }
        if (entries.isEmpty()) {
            return;
        }
        final FSkinFont tf = FSkinFont.get(14), bf = FSkinFont.get(12);
        final float pad = sh * 0.015f;
        float y = y0;
        for (final String[] e : entries) {
            final float bodyH = bf.getWrappedBounds(e[1], w - pad * 3f).height + sh * 0.01f;
            final float th = tf.getLineHeight() + sh * 0.005f;
            final float boxH = pad * 2f + th + bodyH;
            if (y + boxH > y0 + maxH) {
                break;
            }
            g.fillRoundRect(PANEL, x, y, w, boxH, sh * 0.012f);
            g.drawRoundRect(Math.max(1f, sh * 0.0025f), new Color(1f, 1f, 1f, 0.15f), x, y, w, boxH, sh * 0.012f);
            //a little gold diamond, then the name
            final float d = th * 0.3f, dx = x + pad + d, dy = y + pad + th / 2f;
            g.fillTriangle(GOLD, dx - d, dy, dx, dy - d, dx + d, dy);
            g.fillTriangle(GOLD, dx - d, dy, dx, dy + d, dx + d, dy);
            g.drawText(e[0], tf, TEXT, x + pad * 1.5f + d * 2f, y + pad, w - pad * 3f - d * 2f, th, false, Align.left, true);
            g.drawText(e[1], bf, DIM, x + pad * 1.5f, y + pad + th, w - pad * 3f, bodyH, true, Align.left, false);
            y += boxH + sh * 0.012f;
        }
    }

    private static void arrow(final Graphics g, final Rectangle r, final boolean left) {
        EmeraldArenaBoard.pill(g, false, 0f, 0f, 0f, 0.6f, r.x, r.y, r.width, r.height);
        EmeraldArenaBoard.pill(g, true, 1f, 1f, 1f, 0.4f, r.x, r.y, r.width, r.height);
        final float cx = r.x + r.width / 2f, cy = r.y + r.height / 2f, s = r.height * 0.22f;
        if (left) {
            g.fillTriangle(TEXT, cx - s, cy, cx + s * 0.7f, cy - s, cx + s * 0.7f, cy + s);
        } else {
            g.fillTriangle(TEXT, cx + s, cy, cx - s * 0.7f, cy - s, cx - s * 0.7f, cy + s);
        }
    }

    /** @return true always while open: taps never reach the board under it */
    public static boolean tap(final float x, final float y) {
        if (list.isEmpty()) {
            return false;
        }
        if (toggleRect != null && toggleRect.contains(x, y)) {
            printed = !printed;
            return true;
        }
        if (prevRect != null && prevRect.contains(x, y)) {
            index = (index - 1 + list.size()) % list.size();
            return true;
        }
        if (nextRect != null && nextRect.contains(x, y)) {
            index = (index + 1) % list.size();
            return true;
        }
        close();
        return true;
    }

    public static boolean fling(final float velocityX) {
        if (list.size() < 2) {
            return !list.isEmpty();
        }
        index = velocityX < 0 ? (index + 1) % list.size() : (index - 1 + list.size()) % list.size();
        return true;
    }
}
