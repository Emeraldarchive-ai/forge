package forge.screens;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;

import forge.Graphics;

/**
 * Emerald's Forge startup screen: the Emerald's Forge logo on the emerald background,
 * drawn by SplashScreen in place of the Forge splash art and logo.
 *
 * The images ship inside the Emerald's Forge APK (forge-gui-android/assets/emerald/).
 * Builds without them (official Forge, desktop) keep the normal Forge splash.
 */
final class EmeraldSplash {
    private static final String BG_FILE = "emerald/splash_bg.jpg";
    private static final String LOGO_FILE = "emerald/logo.png";

    private static Texture background, logo;
    private static boolean checked, available;

    private EmeraldSplash() { }

    /** True when this build has the Emerald's Forge splash images (loads them on first use). */
    static boolean isOn() {
        if (!checked) {
            checked = true;
            try {
                final FileHandle bgFile = Gdx.files.internal(BG_FILE);
                final FileHandle logoFile = Gdx.files.internal(LOGO_FILE);
                if (bgFile.exists() && logoFile.exists()) {
                    background = new Texture(bgFile);
                    background.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                    logo = new Texture(logoFile, true);
                    logo.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear);
                    available = true;
                }
            } catch (final Exception e) {
                e.printStackTrace();
                dispose();
            }
        }
        return available;
    }

    /** Fills the screen with the emerald background, cropped to keep its shape. */
    static void drawBackground(final Graphics g, final float screenW, final float screenH) {
        final float scale = Math.max(screenW / background.getWidth(), screenH / background.getHeight());
        final float w = background.getWidth() * scale, h = background.getHeight() * scale;
        g.drawImage(background, (screenW - w) / 2, (screenH - h) / 2, w, h);
    }

    /**
     * Draws the logo as large as fits between top and bottom (and 85% of the width),
     * centred, scaled by grow around its centre (1 = normal size).
     * @return the logo's bottom edge at normal size
     */
    static float drawLogo(final Graphics g, final float screenW, final float top, final float bottom, final float grow) {
        final float ratio = (float) logo.getWidth() / logo.getHeight();
        float w = screenW * 0.85f;
        float h = w / ratio;
        final float room = Math.max(1f, bottom - top);
        if (h > room) {
            h = room;
            w = h * ratio;
        }
        final float centreY = top + room / 2;
        if (grow > 0) {
            g.drawImage(logo, (screenW - w * grow) / 2, centreY - h * grow / 2, w * grow, h * grow);
        }
        return centreY + h / 2;
    }

    /** Frees the images once the startup screen is gone. */
    static void dispose() {
        if (background != null) {
            background.dispose();
            background = null;
        }
        if (logo != null) {
            logo.dispose();
            logo = null;
        }
        available = false;
        checked = false;
    }
}
