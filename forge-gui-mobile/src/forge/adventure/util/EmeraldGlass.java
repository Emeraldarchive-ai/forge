package forge.adventure.util;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.NinePatch;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.Button;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable;
import com.github.tommyettinger.textra.TextraButton;

import forge.localinstance.properties.ForgePreferences;
import forge.model.FModel;

/**
 * Emerald's Forge glass buttons for the Adventure menu: see-through dark emerald glass with a thin glowing
 * mint edge and a soft sheen along the top, so the moving backgrounds show through. Pressed buttons light
 * up emerald, the selected one (gamepad / hover) gets a brighter edge, disabled ones fade.
 *
 * The button images are drawn here at 4x and scaled down, so the rounded corners stay smooth.
 * The Adventure menu and pause menu buttons play the Emerald's Forge menu sound (assets/emerald/menu_ok.mp3, see menuSounds)
 * instead of the default button sound, at Forge's sound-effects volume.
 */
public final class EmeraldGlass {
    private static final int SIZE = 64, RADIUS = 26, BORDER = 4, PATCH = 30;
    private static final float SCALE = 0.25f;

    private static Texture upTex, overTex, downTex, disabledTex;
    private static NinePatchDrawable up, over, down, disabled;
    private static final String CLICK_FILE = "emerald/menu_ok.mp3";
    private static Sound click;
    private static boolean clickLoaded;

    private EmeraldGlass() { }

    /** Restyles every button under root. */
    public static void apply(final Group root) {
        if (root == null) {
            return;
        }
        ensureDrawables();
        loadClick();
        for (final Actor a : root.getChildren()) {
            if (a instanceof TextraButton) {
                style((TextraButton) a);
            } else if (a instanceof Group) {
                apply((Group) a);
            }
        }
    }

    private static void style(final TextraButton button) {
        final Button.ButtonStyle old = button.getStyle();
        final TextButton.TextButtonStyle s = old instanceof TextButton.TextButtonStyle
                ? new TextButton.TextButtonStyle((TextButton.TextButtonStyle) old) : new TextButton.TextButtonStyle();
        s.up = up;
        s.over = over;
        s.checked = over;
        s.checkedOver = over;
        s.down = down;
        s.disabled = disabled;
        s.fontColor = new Color(0.93f, 1f, 0.96f, 1f);
        s.overFontColor = Color.WHITE;
        s.downFontColor = Color.WHITE;
        s.disabledFontColor = new Color(0.7f, 0.75f, 0.72f, 0.6f);
        final String text = button.getText();
        button.setStyle(s);
        if (text != null) {
            button.setText(text); //lay the label out again with the restored font
        }
    }

    /** The Adventure menu / pause menu buttons in the group play the menu sound; every other button keeps Forge's press. */
    public static void menuSounds(final com.badlogic.gdx.scenes.scene2d.Group group) {
        for (final com.badlogic.gdx.scenes.scene2d.Actor a : group.getChildren()) {
            if (a instanceof Controls.TextButtonFix) {
                ((Controls.TextButtonFix) a).clickSound = EmeraldGlass::playClick;
            } else if (a instanceof com.badlogic.gdx.scenes.scene2d.Group && !(a instanceof TextraButton)) {
                menuSounds((com.badlogic.gdx.scenes.scene2d.Group) a);
            }
        }
    }

    /** Silences a button's own press (its action plays a sound of its own). */
    public static void silence(final com.badlogic.gdx.scenes.scene2d.Actor button) {
        if (button instanceof Controls.TextButtonFix) {
            ((Controls.TextButtonFix) button).clickSound = () -> { };
        }
    }

    /** The Emerald's Forge menu click, at Forge's sound-effects volume (silent when sound effects are off). */
    public static void playClick() {
        try {
            loadClick();
            if (click == null) {
                return;
            }
            float volume = 1f;
            final ForgePreferences prefs = FModel.getPreferences();
            if (prefs != null) {
                if (!prefs.getPrefBoolean(ForgePreferences.FPref.UI_ENABLE_SOUNDS)) {
                    return;
                }
                volume = Math.max(0f, Math.min(1f, prefs.getPrefInt(ForgePreferences.FPref.UI_VOL_SOUNDS) / 100f));
            }
            if (volume > 0f) {
                click.play(volume);
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    //loaded with the menu, so the first press already has the sound ready (Android loads short sounds asynchronously)
    private static void loadClick() {
        if (clickLoaded) {
            return;
        }
        clickLoaded = true;
        try {
            final FileHandle f = Gdx.files.internal(CLICK_FILE);
            if (f.exists()) {
                click = Gdx.audio.newSound(f);
            }
        } catch (final Exception e) {
            e.printStackTrace();
            click = null;
        }
    }

    private static void ensureDrawables() {
        if (up != null) {
            return;
        }
        upTex = glass(new Color(0.02f, 0.10f, 0.07f, 0.38f), new Color(0.55f, 1f, 0.75f, 0.55f), 0.10f);
        overTex = glass(new Color(0.03f, 0.16f, 0.10f, 0.55f), new Color(0.70f, 1f, 0.85f, 0.95f), 0.16f);
        downTex = glass(new Color(0.06f, 0.42f, 0.25f, 0.62f), new Color(0.80f, 1f, 0.90f, 1f), 0.22f);
        disabledTex = glass(new Color(0.02f, 0.06f, 0.05f, 0.22f), new Color(0.55f, 0.75f, 0.65f, 0.22f), 0.04f);
        up = drawable(upTex);
        over = drawable(overTex);
        down = drawable(downTex);
        disabled = drawable(disabledTex);
    }

    private static NinePatchDrawable drawable(final Texture t) {
        final NinePatch patch = new NinePatch(t, PATCH, PATCH, PATCH, PATCH);
        patch.scale(SCALE, SCALE);
        return new NinePatchDrawable(patch);
    }

    /** A rounded glass panel: tinted fill, a sheen on the upper part, a thin bright edge, smooth corners. */
    private static Texture glass(final Color fill, final Color edge, final float sheen) {
        final Pixmap p = new Pixmap(SIZE, SIZE, Pixmap.Format.RGBA8888);
        p.setBlending(Pixmap.Blending.None);
        final float half = SIZE / 2f;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                //signed distance to the rounded rectangle (negative inside)
                final float qx = Math.abs(x + 0.5f - half) - (half - RADIUS);
                final float qy = Math.abs(y + 0.5f - half) - (half - RADIUS);
                final float outside = (float) Math.hypot(Math.max(qx, 0f), Math.max(qy, 0f));
                final float d = outside + Math.min(Math.max(qx, qy), 0f) - RADIUS;
                if (d > 0.5f) {
                    p.drawPixel(x, y, 0);
                    continue;
                }
                final float cover = Math.min(1f, 0.5f - d); //anti-aliased outer edge
                float r = fill.r, g = fill.g, b = fill.b, a = fill.a;
                //sheen: lighter toward the top
                final float v = y / (float) (SIZE - 1);
                final float s = sheen * Math.max(0f, 1f - v * 1.8f);
                r += (1f - r) * s;
                g += (1f - g) * s;
                b += (1f - b) * s;
                a = Math.min(1f, a + s * 0.6f);
                //the edge
                final float e = Math.max(0f, Math.min(1f, (d + BORDER + 0.5f)));
                if (e > 0f) {
                    r += (edge.r - r) * e;
                    g += (edge.g - g) * e;
                    b += (edge.b - b) * e;
                    a += (edge.a - a) * e;
                }
                p.drawPixel(x, y, Color.rgba8888(r, g, b, a * cover));
            }
        }
        final Texture t = new Texture(p);
        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        p.dispose();
        return t;
    }
}
