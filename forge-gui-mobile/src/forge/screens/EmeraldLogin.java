package forge.screens;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Align;

import forge.Graphics;
import forge.assets.FSkinFont;
import forge.screens.match.EmeraldArenaBoard;
import forge.toolbox.FDisplayObject;

/**
 * Emerald's Forge: the log-in at the start. The mode buttons stay hidden behind a "Log In" button until the
 * access code is entered on the keypad. Needed every time the app starts.
 */
public class EmeraldLogin extends FDisplayObject {
    private static final String CODE = "144866";
    private static boolean loggedIn;

    private static final Color TEXT = new Color(0.95f, 0.95f, 0.92f, 1f), DIM = new Color(0.7f, 0.75f, 0.8f, 1f);
    private static final Color GREEN = new Color(0.25f, 0.85f, 0.5f, 1f), RED = new Color(0.95f, 0.3f, 0.25f, 1f);

    private final Rectangle loginRect;
    private final Runnable onSuccess;
    private boolean keypad;
    private final StringBuilder typed = new StringBuilder();
    private long wrongAt;
    private final Rectangle[] keys = new Rectangle[12];
    private Rectangle cancelRect;

    public static boolean isLoggedIn() {
        return loggedIn;
    }

    /** @param loginRect where the Log In button goes (where the first mode button will be) */
    public EmeraldLogin(final Rectangle loginRect, final Runnable onSuccess) {
        this.loginRect = loginRect;
        this.onSuccess = onSuccess;
    }

    @Override
    public void draw(final Graphics g) {
        final float sw = getWidth(), sh = getHeight();
        if (!keypad) {
            //the Log In button, glowing gently
            final Rectangle r = loginRect;
            final float pulse = 0.55f + 0.45f * (float) Math.sin(System.currentTimeMillis() / 500.0);
            EmeraldArenaBoard.pill(g, false, 0.03f, 0.18f, 0.10f, 0.92f, r.x, r.y, r.width, r.height);
            EmeraldArenaBoard.pill(g, true, GREEN.r, GREEN.g, GREEN.b, 0.5f + 0.5f * pulse, r.x, r.y, r.width, r.height);
            g.drawText("Log In", FSkinFont.forHeight(r.height * 0.45f), TEXT, r.x, r.y, r.width, r.height, false, Align.center, true);
            Gdx.graphics.requestRendering();
            return;
        }
        //the keypad
        g.fillRect(new Color(0f, 0f, 0f, 0.78f), 0, 0, sw, sh);
        final float unit = Math.min(sw, sh);
        final float pw = Math.min(sw * 0.9f, unit * 0.62f), ph = Math.min(sh * 0.94f, unit * 0.92f);
        final float px = (sw - pw) / 2f, py = (sh - ph) / 2f;
        g.fillRoundRect(new Color(0.05f, 0.07f, 0.09f, 0.97f), px, py, pw, ph, unit * 0.03f);
        g.drawRoundRect(2f, new Color(GREEN.r, GREEN.g, GREEN.b, 0.7f), px, py, pw, ph, unit * 0.03f);
        g.drawText("Enter access code", FSkinFont.forHeight(ph * 0.05f), TEXT, px, py + ph * 0.03f, pw, ph * 0.08f, false, Align.center, true);
        //six boxes, shaking when the code is wrong
        final long since = System.currentTimeMillis() - wrongAt;
        final boolean wrong = since < 900;
        final float shake = wrong ? (float) Math.sin(since / 25.0) * unit * 0.012f * (1f - since / 900f) : 0f;
        final float bs = pw * 0.11f, gap = pw * 0.025f, total = 6 * bs + 5 * gap;
        final float bx0 = px + (pw - total) / 2f + shake, by = py + ph * 0.13f;
        for (int i = 0; i < 6; i++) {
            final float bx = bx0 + i * (bs + gap);
            g.fillRoundRect(new Color(0.1f, 0.13f, 0.16f, 1f), bx, by, bs, bs * 1.2f, bs * 0.15f);
            g.drawRoundRect(2f, wrong ? RED : i == typed.length() ? GREEN : new Color(1f, 1f, 1f, 0.25f), bx, by, bs, bs * 1.2f, bs * 0.15f);
            if (i < typed.length()) {
                g.fillCircle(TEXT, bx + bs / 2f, by + bs * 0.6f, bs * 0.14f); //hidden like a password
            }
        }
        if (wrong) {
            g.drawText("Wrong code", FSkinFont.forHeight(ph * 0.035f), RED, px, by + bs * 1.25f, pw, ph * 0.06f, false, Align.center, true);
        }
        //1-9, then Clear, 0, Back
        final String[] labels = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "Clear", "0", "Del"};
        final float kTop = py + ph * 0.36f, kw = pw * 0.26f, kh = ph * 0.11f, kgx = pw * 0.035f, kgy = ph * 0.02f;
        final float kx0 = px + (pw - 3 * kw - 2 * kgx) / 2f;
        for (int i = 0; i < 12; i++) {
            final Rectangle r = new Rectangle(kx0 + (i % 3) * (kw + kgx), kTop + (i / 3) * (kh + kgy), kw, kh);
            keys[i] = r;
            EmeraldArenaBoard.pill(g, false, 0.12f, 0.15f, 0.2f, 1f, r.x, r.y, r.width, r.height);
            EmeraldArenaBoard.pill(g, true, 1f, 1f, 1f, 0.25f, r.x, r.y, r.width, r.height);
            g.drawText(labels[i], FSkinFont.forHeight(kh * (i == 9 ? 0.32f : 0.45f)), i >= 9 && i != 10 ? DIM : TEXT, r.x, r.y, r.width, r.height, false, Align.center, true);
        }
        cancelRect = new Rectangle(px + pw * 0.3f, py + ph * 0.89f, pw * 0.4f, ph * 0.07f);
        g.drawText("Cancel", FSkinFont.forHeight(cancelRect.height * 0.55f), DIM, cancelRect.x, cancelRect.y, cancelRect.width, cancelRect.height, false, Align.center, true);
        Gdx.graphics.requestRendering();
    }

    @Override
    public boolean tap(final float x, final float y, final int count) {
        if (!keypad) {
            if (loginRect.contains(x, y)) {
                EmeraldMenu.playSelectSound();
                keypad = true;
                typed.setLength(0);
            }
            return true; //nothing else on the menu until logged in
        }
        if (cancelRect != null && cancelRect.contains(x, y)) {
            keypad = false;
            typed.setLength(0);
            return true;
        }
        for (int i = 0; i < 12; i++) {
            if (keys[i] == null || !keys[i].contains(x, y)) {
                continue;
            }
            if (i == 9) {
                typed.setLength(0);
            } else if (i == 11) {
                if (typed.length() > 0) {
                    typed.setLength(typed.length() - 1);
                }
            } else if (typed.length() < 6) {
                typed.append(i == 10 ? '0' : (char) ('1' + i));
                if (typed.length() == 6) {
                    check();
                }
            }
            return true;
        }
        return true;
    }

    private void check() {
        if (CODE.contentEquals(typed)) {
            loggedIn = true;
            EmeraldMenu.playSelectSound();
            setVisible(false);
            if (onSuccess != null) {
                onSuccess.run();
            }
        } else {
            wrongAt = System.currentTimeMillis();
            typed.setLength(0);
        }
    }

    //swallow everything else while the log-in is up
    @Override
    public boolean press(final float x, final float y) {
        return true;
    }

    @Override
    public boolean pan(final float x, final float y, final float dx, final float dy, final boolean moreVertical) {
        return true;
    }

    @Override
    public boolean fling(final float vx, final float vy) {
        return true;
    }
}
