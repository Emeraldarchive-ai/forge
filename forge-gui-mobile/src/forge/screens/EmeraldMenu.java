package forge.screens;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;

import forge.Graphics;
import forge.localinstance.properties.ForgePreferences;
import forge.model.FModel;

/**
 * Emerald's Forge Classic/Adventure menu: the mana-symbol background, the menu song and the select
 * sound. The logo's effects are EmeraldLogoFX; the buttons are EmeraldGlowButton.
 */
public final class EmeraldMenu {
    private static final String BG_FILE = "emerald/menu_bg.jpg";
    private static final String MUSIC_FILE = "emerald/menu.mp3";
    private static final String SELECT_FILE = "emerald/select.mp3";

    private static boolean checked, available;
    private static Texture background;

    private static Music music;
    private static boolean musicStarted;
    private static Music selectSound;

    private EmeraldMenu() { }

    /** True when this build has the menu background (loads it and the select sound on first use). */
    static boolean isOn() {
        if (!checked) {
            checked = true;
            try {
                final FileHandle bgFile = Gdx.files.internal(BG_FILE);
                if (bgFile.exists()) {
                    background = new Texture(bgFile);
                    background.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                    available = true;
                    loadSelectSound();
                }
            } catch (final Exception e) {
                e.printStackTrace();
                close();
            }
        }
        return available;
    }

    private static void loadSelectSound() {
        try {
            final FileHandle file = Gdx.files.internal(SELECT_FILE);
            if (file.exists()) {
                selectSound = Gdx.audio.newMusic(file);
                selectSound.setLooping(false);
            }
        } catch (final Exception e) {
            e.printStackTrace();
            selectSound = null;
        }
    }

    /** Plays the select sound once (Classic Mode / Adventure Mode pressed), at Forge's sound-effects volume. */
    static void playSelectSound() {
        final Music sound = selectSound;
        if (sound == null) {
            return;
        }
        selectSound = null; //plays once; frees itself when done
        try {
            final float volume = soundEffectsVolume();
            if (volume <= 0f) {
                sound.dispose();
                return;
            }
            sound.setVolume(volume);
            sound.setOnCompletionListener(m -> m.dispose());
            sound.play();
        } catch (final Exception e) {
            e.printStackTrace();
            sound.dispose();
        }
    }

    /** Forge's sound-effects setting (on/off and volume); full volume until the settings have loaded. */
    private static float soundEffectsVolume() {
        try {
            final ForgePreferences prefs = FModel.getPreferences();
            if (prefs != null) {
                if (!prefs.getPrefBoolean(ForgePreferences.FPref.UI_ENABLE_SOUNDS)) {
                    return 0f;
                }
                return Math.max(0f, Math.min(1f, prefs.getPrefInt(ForgePreferences.FPref.UI_VOL_SOUNDS) / 100f));
            }
        } catch (final Exception ignored) {
            //settings not loaded yet
        }
        return 1f;
    }

    /** Starts the menu song (once per app start) and fades out the opening sound. */
    static void startMusic() {
        if (musicStarted) {
            return;
        }
        musicStarted = true;
        EmeraldSplash.fadeOutOpening();
        try {
            final FileHandle file = Gdx.files.internal(MUSIC_FILE);
            if (!file.exists()) {
                return;
            }
            music = Gdx.audio.newMusic(file);
            music.setLooping(true);
            music.setVolume(EmeraldSplash.musicVolume());
            music.play();
        } catch (final Exception e) {
            e.printStackTrace();
            music = null;
        }
    }

    /** Keeps the song at Forge's music volume (it may change once settings finish loading). */
    static void updateMusicVolume() {
        if (music != null) {
            final float volume = EmeraldSplash.musicVolume();
            if (music.getVolume() != volume) {
                music.setVolume(volume);
            }
        }
    }

    private static final Color[] MANA = {
        new Color(1f, 0.93f, 0.62f, 1f),  //white
        new Color(0.35f, 0.72f, 1f, 1f),  //blue
        new Color(0.70f, 0.55f, 1f, 1f),  //black: a violet glow reads better than grey
        new Color(1f, 0.38f, 0.28f, 1f),  //red
        new Color(0.30f, 1f, 0.50f, 1f),  //green
    };
    private static final Color NEBULA_VIOLET = new Color(0.55f, 0.30f, 1f, 1f);
    private static final Color NEBULA_TEAL = new Color(0.15f, 0.80f, 0.80f, 1f);
    private static final Color STAR = new Color(0.85f, 0.92f, 1f, 1f);
    private static final Color VIGNETTE_TOP = new Color(0f, 0f, 0f, 0.45f);
    private static final Color VIGNETTE_BOTTOM = new Color(0f, 0f, 0f, 0.55f);
    private static final Color CLEAR = new Color(0f, 0f, 0f, 0f);
    private static final Color scratch = new Color();

    //mana symbols in menu_bg.jpg: x, y, radius (fractions of the image width), colour (white, blue, black, red, green)
    private static final float[][] SYMBOLS = {
        {0.601f, 0.610f, 0.087f, 4}, {0.385f, 0.157f, 0.087f, 2}, {0.385f, 0.707f, 0.087f, 2}, {0.158f, 0.290f, 0.087f, 1},
        {0.708f, 0.290f, 0.087f, 1}, {0.158f, 0.840f, 0.087f, 1}, {0.708f, 0.840f, 0.087f, 1}, {0.831f, 0.490f, 0.087f, 3},
        {0.487f, 0.387f, 0.087f, 0}, {0.276f, 0.481f, 0.076f, 3}, {0.486f, 0.919f, 0.070f, 0}, {0.612f, 0.087f, 0.060f, 4},
        {0.078f, 0.624f, 0.059f, 4}, {0.907f, 0.715f, 0.058f, 2}, {0.907f, 0.166f, 0.058f, 2}, {0.082f, 0.093f, 0.054f, 4},
        {0.975f, 0.388f, 0.043f, 0}, {0.974f, 0.933f, 0.042f, 0}, {0.446f, 0.549f, 0.040f, 1}, {0.823f, 0.979f, 0.040f, 3},
        {0.210f, 0.124f, 0.040f, 0}, {0.760f, 0.124f, 0.040f, 0}, {0.274f, 0.979f, 0.040f, 3}, {0.210f, 0.674f, 0.040f, 0},
        {0.661f, 0.438f, 0.031f, 2}, {0.445f, 0.020f, 0.030f, 1}, {0.976f, 0.556f, 0.028f, 1}, {0.012f, 0.386f, 0.027f, 0},
        {0.011f, 0.938f, 0.027f, 0}, {0.759f, 0.696f, 0.024f, 0}, {0.838f, 0.016f, 0.024f, 3}, {0.288f, 0.016f, 0.024f, 3},
        {0.763f, 0.652f, 0.023f, 0}, {0.959f, 0.190f, 0.023f, 2}, {0.959f, 0.739f, 0.022f, 2}, {0.086f, 0.425f, 0.022f, 2},
        {0.978f, 0.020f, 0.020f, 1}, {0.861f, 0.894f, 0.020f, 4}, {0.311f, 0.894f, 0.020f, 4}, {0.311f, 0.344f, 0.020f, 4},
        {0.860f, 0.345f, 0.020f, 4}, {0.134f, 0.460f, 0.020f, 2}, {0.566f, 0.768f, 0.020f, 3}, {0.567f, 0.219f, 0.019f, 3},
        {0.090f, 0.964f, 0.019f, 2}, {0.640f, 0.964f, 0.019f, 2}, {0.019f, 0.768f, 0.018f, 3}, {0.019f, 0.217f, 0.018f, 3},
    };
    //dark gaps between the symbols where stars twinkle (fractions of the image)
    private static final float[][] STARS = {
        {0.623f, 0.742f}, {0.029f, 0.466f}, {0.943f, 0.649f}, {0.469f, 0.247f}, {0.279f, 0.916f}, {0.002f, 0.871f},
        {0.205f, 0.941f}, {0.691f, 0.967f}, {0.894f, 0.299f}, {0.146f, 0.065f}, {0.301f, 0.603f}, {0.338f, 0.310f},
        {0.705f, 0.057f}, {0.366f, 0.579f}, {0.009f, 0.047f}, {0.181f, 0.955f}, {0.344f, 0.355f}, {0.525f, 0.776f},
        {0.108f, 0.748f}, {0.611f, 0.918f}, {0.340f, 0.924f}, {0.162f, 0.049f}, {0.594f, 0.826f}, {0.056f, 0.916f},
        {0.033f, 0.494f}, {0.838f, 0.131f}, {0.732f, 0.950f}, {0.999f, 0.852f}, {0.976f, 0.454f}, {0.488f, 0.730f},
        {0.377f, 0.988f}, {0.012f, 0.547f}, {0.350f, 0.843f}, {0.518f, 0.529f}, {0.937f, 0.477f}, {0.691f, 0.720f},
    };

    private static Color rgba(final Color c, final float a) {
        return scratch.set(c.r, c.g, c.b, EmeraldFX.clamp01(a));
    }

    /**
     * The mana-symbol background, alive: the camera drifts and zooms very slowly across the image, a wave of
     * light sweeps over the symbols every few seconds (each glowing in its own colour) while they breathe
     * softly in between, stars twinkle in the dark gaps, violet and teal nebula light drifts, and a vignette
     * keeps the eye on the logo and buttons.
     */
    static void drawBackground(final Graphics g, final float screenW, final float screenH) {
        final float t = EmeraldFX.time();
        final float bw = background.getWidth(), bh = background.getHeight();
        final float cover = Math.max(screenW / bw, screenH / bh);
        final float zoom = cover * (1.12f + 0.03f * EmeraldFX.sin(t * 0.07f));
        final float w = bw * zoom, h = bh * zoom;
        final float extraX = w - screenW, extraY = h - screenH;
        final float x = -extraX / 2 + EmeraldFX.sin(t * 0.045f) * extraX * 0.45f;
        final float y = -extraY / 2 + EmeraldFX.sin(t * 0.033f + 1f) * extraY * 0.45f;
        g.drawImage(background, x, y, w, h);

        final int[] blend = EmeraldFX.additive(g);
        //nebula light drifting over the marble
        EmeraldFX.tex(g, EmeraldFX.soft(), x + w * (0.22f + 0.12f * EmeraldFX.sin(t * 0.05f)) - w * 0.35f, y + h * (0.40f + 0.10f * EmeraldFX.sin(t * 0.04f + 2f)) - w * 0.35f,
                w * 0.7f, w * 0.7f, rgba(NEBULA_VIOLET, 0.10f + 0.03f * EmeraldFX.sin(t * 0.6f)));
        EmeraldFX.tex(g, EmeraldFX.soft(), x + w * (0.70f + 0.10f * EmeraldFX.sin(t * 0.037f + 1f)) - w * 0.3f, y + h * (0.65f + 0.12f * EmeraldFX.sin(t * 0.045f)) - w * 0.3f,
                w * 0.6f, w * 0.6f, rgba(NEBULA_TEAL, 0.08f + 0.03f * EmeraldFX.sin(t * 0.5f + 1f)));

        //the mana wave: light sweeps diagonally across the symbols every 7 seconds
        final float cycle = EmeraldFX.repeat(t, 7f);
        final float wave = cycle < 3.6f ? -0.25f + cycle / 3.6f * 1.5f : -10f;
        for (int i = 0; i < SYMBOLS.length; i++) {
            final float[] sym = SYMBOLS[i];
            final float sx = x + sym[0] * w, sy = y + sym[1] * h, r = sym[2] * w;
            if (sx + r * 2 < 0 || sx - r * 2 > screenW || sy + r * 2 < 0 || sy - r * 2 > screenH) {
                continue;
            }
            final float along = sym[0] * 0.6f + sym[1] * 0.4f;
            final float d = (along - wave) / 0.09f;
            final float hit = (float) Math.exp(-d * d);
            final float breathe = 0.5f + 0.5f * EmeraldFX.sin(t * 1.3f + i * 1.7f);
            final Color c = MANA[(int) sym[3]];
            EmeraldFX.tex(g, EmeraldFX.soft(), sx - r * 1.9f, sy - r * 1.9f, r * 3.8f, r * 3.8f, rgba(c, 0.14f * breathe + 0.72f * hit));
            if (hit > 0.5f) { //a glint on the rim as the wave passes
                final float k = (hit - 0.5f) * 2f;
                EmeraldFX.texRotated(g, EmeraldFX.flare(), sx + r * 0.62f, sy - r * 0.62f, r * 0.9f * k, 45f * k, rgba(Color.WHITE, 0.8f * k));
            }
        }

        //stars twinkling in the dark gaps
        for (int i = 0; i < STARS.length; i++) {
            final float px = x + STARS[i][0] * w, py = y + STARS[i][1] * h;
            if (px < -20 || px > screenW + 20 || py < -20 || py > screenH + 20) {
                continue;
            }
            final float tw = (float) Math.pow(0.5f + 0.5f * EmeraldFX.sin(t * (1.1f + 1.6f * EmeraldFX.hash01(i * 7)) + i * 2.3f), 6);
            if (tw < 0.03f) {
                continue;
            }
            final float size = w * 0.018f * (0.4f + 0.8f * tw);
            EmeraldFX.texRotated(g, EmeraldFX.flare(), px, py, size, 0f, rgba(STAR, 0.9f * tw));
        }
        EmeraldFX.restoreBlend(g, blend);

        //vignette: darker at the top and toward the buttons, so the logo stands out
        g.fillGradientRect(VIGNETTE_TOP, CLEAR, true, 0, 0, screenW, screenH * 0.22f);
        g.fillGradientRect(CLEAR, VIGNETTE_BOTTOM, true, 0, screenH * 0.62f, screenW, screenH * 0.38f);
        Gdx.graphics.requestRendering();
    }

    /** Called when the startup screens close: fades the song out and frees the images. */
    static void close() {
        final Music song = music;
        music = null;
        EmeraldSplash.fadeOut(song);
        if (selectSound != null) { //never played
            selectSound.dispose();
            selectSound = null;
        }
        if (background != null) {
            background.dispose();
            background = null;
        }
        EmeraldLogoFX.reset();
        available = false;
        checked = false;
    }
}
