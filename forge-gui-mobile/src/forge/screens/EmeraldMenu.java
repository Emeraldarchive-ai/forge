package forge.screens;

import java.io.DataInputStream;
import java.io.InputStream;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;

import forge.Graphics;
import forge.localinstance.properties.ForgePreferences;
import forge.model.FModel;

/**
 * Emerald's Forge Classic/Adventure menu: the mana-symbol background with the confetti video
 * playing over it, and the menu song. Drawn by SplashScreen's mode picker.
 *
 * The confetti is a frame sequence (assets/emerald/confetti.bin: fps, frame count, then each
 * frame as length + JPEG), decoded one frame at a time into a single texture and drawn with
 * additive blending, so its black background disappears and only the confetti shows.
 */
public final class EmeraldMenu {
    private static final String BG_FILE = "emerald/menu_bg.jpg";
    private static final String CONFETTI_FILE = "emerald/confetti.bin";
    private static final String MUSIC_FILE = "emerald/menu.mp3";
    private static final String SELECT_FILE = "emerald/select.mp3";

    private static boolean checked, available;
    private static Texture background;

    private static byte[][] frames;
    private static float fps = 15f;
    private static Texture frameTexture;
    private static TextureRegion frameRegion, frameRegionFlipped;
    private static int shownFrame = -1;
    private static float time;

    private static Music music;
    private static boolean musicStarted;
    private static Music selectSound;

    private EmeraldMenu() { }

    /** True when this build has the menu background (loads it, the confetti and starts the song on first use). */
    static boolean isOn() {
        if (!checked) {
            checked = true;
            try {
                final FileHandle bgFile = Gdx.files.internal(BG_FILE);
                if (bgFile.exists()) {
                    background = new Texture(bgFile);
                    background.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                    available = true;
                    loadConfetti();
                    loadSelectSound();
                }
            } catch (final Exception e) {
                e.printStackTrace();
                close();
            }
        }
        return available;
    }

    private static void loadConfetti() {
        final FileHandle file = Gdx.files.internal(CONFETTI_FILE);
        if (!file.exists()) {
            return;
        }
        try (InputStream in = file.read(); DataInputStream data = new DataInputStream(in)) {
            fps = Math.max(1, data.readInt());
            final int count = data.readInt();
            final byte[][] loaded = new byte[count][];
            for (int i = 0; i < count; i++) {
                loaded[i] = new byte[data.readInt()];
                data.readFully(loaded[i]);
            }
            frames = loaded;
        } catch (final Exception e) {
            e.printStackTrace();
            frames = null;
        }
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

    /**
     * Draws the current confetti frame over the screen with additive blending. On tall screens the
     * landscape video is fitted to the width and repeated down the screen (every other copy mirrored).
     */
    static void drawConfetti(final Graphics g, final float screenW, final float screenH, final float alpha) {
        if (frames == null || frames.length == 0) {
            return;
        }
        time += Math.min(Gdx.graphics.getDeltaTime(), 0.1f);
        final int index = (int) (time * fps) % frames.length;
        if (!showFrame(index)) {
            return;
        }
        final float videoRatio = (float) frameTexture.getWidth() / frameTexture.getHeight();
        float w = screenW, h = screenW / videoRatio;
        if (h * 1.15f >= screenH) { //landscape-like screen: cover it
            final float scale = Math.max(screenW / frameTexture.getWidth(), screenH / frameTexture.getHeight());
            w = frameTexture.getWidth() * scale;
            h = frameTexture.getHeight() * scale;
        }
        final SpriteBatch batch = g.getBatch();
        final int oldSrc = batch.getBlendSrcFunc(), oldDst = batch.getBlendDstFunc();
        final float oldAlpha = g.getfloatAlphaComposite();
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE);
        g.setAlphaComposite(alpha);
        final float x = (screenW - w) / 2;
        int copy = 0;
        for (float y = h * 1.15f >= screenH ? (screenH - h) / 2 : 0; y < screenH; y += h, copy++) {
            g.drawImage(copy % 2 == 0 ? frameRegion : frameRegionFlipped, x, y, w, h);
        }
        g.setAlphaComposite(oldAlpha);
        batch.setBlendFunction(oldSrc, oldDst);
        Gdx.graphics.requestRendering(); //keep the video moving
    }

    private static boolean showFrame(final int index) {
        if (index == shownFrame && frameTexture != null) {
            return true;
        }
        Pixmap pixmap = null;
        try {
            pixmap = new Pixmap(frames[index], 0, frames[index].length);
            if (frameTexture == null || frameTexture.getWidth() != pixmap.getWidth() || frameTexture.getHeight() != pixmap.getHeight()) {
                if (frameTexture != null) {
                    frameTexture.dispose();
                }
                frameTexture = new Texture(pixmap);
                frameTexture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                frameRegion = new TextureRegion(frameTexture);
                frameRegionFlipped = new TextureRegion(frameTexture);
                frameRegionFlipped.flip(true, false);
            } else {
                frameTexture.draw(pixmap, 0, 0);
            }
            shownFrame = index;
            return true;
        } catch (final Exception e) {
            e.printStackTrace();
            frames = null; //stop trying
            return false;
        } finally {
            if (pixmap != null) {
                pixmap.dispose();
            }
        }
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
        if (frameTexture != null) {
            frameTexture.dispose();
            frameTexture = null;
        }
        frameRegion = frameRegionFlipped = null;
        frames = null;
        shownFrame = -1;
        time = 0;
        available = false;
        checked = false;
    }
}
