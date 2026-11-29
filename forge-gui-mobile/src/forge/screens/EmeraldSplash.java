package forge.screens;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.utils.Timer;

import forge.Graphics;
import forge.localinstance.properties.ForgePreferences;
import forge.model.FModel;

/**
 * Emerald's Forge startup screen: the Emerald's Forge logo on the emerald background,
 * drawn by SplashScreen in place of the Forge splash art and logo, with the opening sound.
 * The sound follows Forge's music setting and fades out when the startup screen closes.
 *
 * The images ship inside the Emerald's Forge APK (forge-gui-android/assets/emerald/).
 * Builds without them (official Forge, desktop) keep the normal Forge splash.
 */
public final class EmeraldSplash {
    private static final String BG_FILE = "emerald/splash_bg.jpg";
    private static final String LOGO_FILE = "emerald/logo.png";
    private static final String SOUND_FILE = "emerald/opening.mp3";
    private static final float FADE_SECONDS = 2f;

    private static Texture background, logo;
    private static boolean checked, available;
    private static Music opening;
    private static boolean soundPlayed; //only once per app start
    private static float soundVolume = 1f;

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
                    startSound();
                }
            } catch (final Exception e) {
                e.printStackTrace();
                dispose();
            }
        }
        if (available) {
            updateSoundVolume();
        }
        return available;
    }

    private static void startSound() {
        if (soundPlayed) {
            return;
        }
        soundPlayed = true;
        try {
            final FileHandle soundFile = Gdx.files.internal(SOUND_FILE);
            if (!soundFile.exists()) {
                return;
            }
            opening = Gdx.audio.newMusic(soundFile);
            opening.setLooping(false);
            opening.setVolume(musicVolume());
            opening.play();
        } catch (final Exception e) {
            e.printStackTrace();
            stopSound();
        }
    }

    /** Forge's music setting (on/off and volume); full volume until the settings have loaded. */
    static float musicVolume() {
        try {
            final ForgePreferences prefs = FModel.getPreferences();
            if (prefs != null) {
                if (!prefs.getPrefBoolean(ForgePreferences.FPref.UI_ENABLE_MUSIC)) {
                    return 0f;
                }
                return Math.max(0f, Math.min(1f, prefs.getPrefInt(ForgePreferences.FPref.UI_VOL_MUSIC) / 100f));
            }
        } catch (final Exception ignored) {
            //settings not loaded yet
        }
        return 1f;
    }

    private static void updateSoundVolume() {
        if (opening == null) {
            return;
        }
        final float volume = musicVolume();
        if (volume != soundVolume) {
            soundVolume = volume;
            opening.setVolume(volume);
        }
    }

    /** Called when the startup screens close: frees the images and fades the opening sound and menu song out. */
    public static void onSplashClosed() {
        disposeImages();
        fadeOutOpening();
        EmeraldMenu.close();
    }

    /** Fades the opening sound out (when the menu song takes over, or the startup screen closes). */
    static void fadeOutOpening() {
        final Music music = opening;
        opening = null;
        fadeOut(music);
    }

    /** Fades a sound out over FADE_SECONDS, then frees it. */
    static void fadeOut(final Music music) {
        if (music == null) {
            return;
        }
        if (!music.isPlaying()) {
            music.dispose();
            return;
        }
        final float startVolume = music.getVolume();
        final int steps = 20;
        Timer.schedule(new Timer.Task() {
            private int step = 0;
            @Override
            public void run() {
                step++;
                if (step >= steps) {
                    music.stop();
                    music.dispose();
                    cancel();
                } else {
                    music.setVolume(startVolume * (1f - (float) step / steps));
                }
            }
        }, 0f, FADE_SECONDS / steps, steps);
    }

    private static void stopSound() {
        if (opening != null) {
            try {
                opening.stop();
                opening.dispose();
            } catch (final Exception ignored) {
                //already gone
            }
            opening = null;
        }
    }

    /** The logo texture (loaded by isOn), for the menu's animated logo. */
    static Texture logoTexture() {
        return logo;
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

    static void dispose() {
        disposeImages();
        stopSound();
    }

    private static void disposeImages() {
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
