package forge.screens;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.files.FileHandle;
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

    /** Fills the screen with the mana-symbol background, cropped to keep its shape. */
    static void drawBackground(final Graphics g, final float screenW, final float screenH) {
        final float scale = Math.max(screenW / background.getWidth(), screenH / background.getHeight());
        final float w = background.getWidth() * scale, h = background.getHeight() * scale;
        g.drawImage(background, (screenW - w) / 2, (screenH - h) / 2, w, h);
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
