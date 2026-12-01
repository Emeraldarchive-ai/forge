package forge.screens.match;

import java.util.ArrayList;
import java.util.List;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Align;

import forge.Graphics;
import forge.assets.FSkinFont;
import forge.gamemodes.match.YieldController;
import forge.localinstance.properties.ForgePreferences;
import forge.model.FModel;
import forge.sound.SoundSystem;
import forge.util.ThreadUtil;

/**
 * Emerald's Forge Arena battles: the gear opens a clean Options overlay like Arena's,
 * with Concede (tap twice), sound and music, Auto Pass / Full Control, and a way back to Forge's classic menu.
 */
public final class EmeraldArenaMenu {
    private static final Color TEXT = new Color(0.95f, 0.95f, 0.92f, 1f);
    private static final Color DIM = new Color(0.70f, 0.74f, 0.78f, 1f);

    private static boolean open, confirmConcede;
    private static MatchScreen screen;
    private static final List<Rectangle> rects = new ArrayList<>();
    private static final List<Runnable> actions = new ArrayList<>();

    private EmeraldArenaMenu() { }

    public static boolean active() {
        return open;
    }

    public static void toggle(final MatchScreen s) {
        screen = s;
        open = !open;
        confirmConcede = false;
    }

    private static boolean pref(final ForgePreferences.FPref p) {
        try {
            return FModel.getPreferences().getPrefBoolean(p);
        } catch (final Exception e) {
            return false;
        }
    }

    private static void flip(final ForgePreferences.FPref p) {
        final ForgePreferences prefs = FModel.getPreferences();
        prefs.setPref(p, !prefs.getPrefBoolean(p));
        prefs.save();
    }

    public static void draw(final Graphics g, final float sw, final float sh) {
        if (!open) {
            return;
        }
        rects.clear();
        actions.clear();
        g.fillRect(new Color(0f, 0f, 0f, 0.72f), 0, 0, sw, sh);
        g.drawText("Options", FSkinFont.forHeight(sh * 0.06f), TEXT, 0, sh * 0.07f, sw, sh * 0.08f, false, Align.center, true);
        final float bw = sw * 0.28f, bh = sh * 0.075f, gap = sh * 0.022f;
        float y = sh * 0.20f;
        final float x = sw / 2f - bw / 2f;
        final boolean sounds = pref(ForgePreferences.FPref.UI_ENABLE_SOUNDS);
        final boolean music = pref(ForgePreferences.FPref.UI_ENABLE_MUSIC);
        final boolean autoPass = pref(ForgePreferences.FPref.YIELD_AUTO_PASS_NO_ACTIONS);
        y = button(g, x, y, bw, bh, "Sound Effects: " + (sounds ? "On" : "Off"), false, () -> flip(ForgePreferences.FPref.UI_ENABLE_SOUNDS)) + gap;
        y = button(g, x, y, bw, bh, "Music: " + (music ? "On" : "Off"), false, () -> {
            flip(ForgePreferences.FPref.UI_ENABLE_MUSIC);
            if (pref(ForgePreferences.FPref.UI_ENABLE_MUSIC)) {
                SoundSystem.instance.resume();
            } else {
                SoundSystem.instance.pause();
            }
        }) + gap;
        y = button(g, x, y, bw, bh, autoPass ? "Auto Pass (tap for Full Control)" : "Full Control (tap for Auto Pass)", false,
                () -> YieldController.toggleAutoPassNoActions(MatchController.instance.getGameController())) + gap;
        y = button(g, x, y, bw, bh, "Classic Forge Menu", false, () -> {
            open = false;
            if (screen != null) {
                screen.toggleArenaMenu();
            }
        }) + gap;
        y = button(g, x, y, bw, bh, confirmConcede ? "Tap again to concede" : "Concede", true, () -> {
            if (!confirmConcede) {
                confirmConcede = true;
                return;
            }
            open = false;
            confirmConcede = false;
            ThreadUtil.invokeInGameThread(MatchController.instance::concede);
        }) + gap * 2f;
        button(g, x, y, bw, bh, "Back", false, () -> {
            open = false;
            confirmConcede = false;
        });
        g.drawText("Classic battle screen: Settings > Arena-style battles", EmeraldArenaFx.font(10), DIM, 0, sh - sh * 0.07f, sw, sh * 0.04f, false, Align.center, true);
    }

    private static float button(final Graphics g, final float x, final float y, final float w, final float h, final String text,
                                final boolean red, final Runnable action) {
        if (red) {
            EmeraldArenaBoard.pill(g, false, 0.75f, 0.16f, 0.14f, 0.95f, x, y, w, h);
        } else {
            EmeraldArenaBoard.pill(g, false, 0.10f, 0.11f, 0.14f, 0.92f, x, y, w, h);
        }
        EmeraldArenaBoard.pill(g, true, 1f, 1f, 1f, red ? 0.6f : 0.3f, x, y, w, h);
        g.drawText(text, FSkinFont.forHeight(h * 0.38f), TEXT, x, y, w, h, false, Align.center, true);
        rects.add(new Rectangle(x, y, w, h));
        actions.add(action);
        return y + h;
    }

    public static boolean tap(final float x, final float y) {
        if (!open) {
            return false;
        }
        for (int i = 0; i < rects.size(); i++) {
            if (rects.get(i).contains(x, y)) {
                actions.get(i).run();
                return true;
            }
        }
        open = false; //a tap outside closes it
        confirmConcede = false;
        return true;
    }
}
