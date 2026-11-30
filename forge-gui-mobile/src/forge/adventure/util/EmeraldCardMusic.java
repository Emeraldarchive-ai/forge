package forge.adventure.util;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.files.FileHandle;
import forge.localinstance.properties.ForgeConstants;
import forge.localinstance.properties.ForgePreferences;
import forge.model.FModel;
import forge.sound.SoundSystem;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Emerald's Forge card music (V.13): one song showcased on your profile card. It plays while the card is open (yours,
 * or your friend's in a duel), with "Now playing - name" on the card. Choose it in Customize > Music.
 * <ul>
 * <li>Free: every song of the Adventure menu, the pause menu, and the Classic main menu theme.</li>
 * <li>Shop songs (later): mp3 files in res/adventure/common/emerald_card_music/, bought per profile.</li>
 * </ul>
 * Saved in the profile: the chosen song ("emeraldCardSong") and the bought ones ("emeraldCardSongs").
 */
public final class EmeraldCardMusic {
    public static final int PRICE = 50; //gems, for shop songs (not sold yet)
    private static final String SHOP_DIR = "emerald_card_music/";

    /** One song. group: "Main menu", "Pause menu" or "Shop". */
    public static final class Song {
        public final String id, name, group;
        public final boolean free;
        private final FileHandle file;

        Song(final String id, final String name, final String group, final boolean free, final FileHandle file) {
            this.id = id;
            this.name = name;
            this.group = group;
            this.free = free;
            this.file = file;
        }
    }

    private static Map<String, Song> catalog;
    private static final Set<String> owned = new LinkedHashSet<>();
    private static String chosen = "";
    private static Music playing;
    private static String playingId = "";
    private static boolean pausedBackground;

    private EmeraldCardMusic() { }

    // ---- catalog ----

    private static void loadCatalog() {
        if (catalog != null) {
            return;
        }
        catalog = new LinkedHashMap<>();
        try {
            final FileHandle classic = Gdx.files.internal("emerald/menu.mp3");
            if (classic.exists()) {
                catalog.put("main/classic", new Song("main/classic", "Emerald's Forge Theme", "Main menu", true, classic));
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
        addFolder(ForgeConstants.ADVENTURE_COMMON_DIR + "music/emerald_adventure_menu/", "menu/", "Main menu", true);
        addFolder(ForgeConstants.ADVENTURE_COMMON_DIR + "music/emerald_pause/", "pause/", "Pause menu", true);
        addFolder(ForgeConstants.ADVENTURE_COMMON_DIR + SHOP_DIR, "shop/", "Shop", false);
    }

    private static void addFolder(final String dir, final String prefix, final String group, final boolean free) {
        try {
            final File[] files = new File(dir).listFiles((d, n) -> n.toLowerCase().endsWith(".mp3") || n.toLowerCase().endsWith(".ogg"));
            if (files == null) {
                return;
            }
            Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (final File f : files) {
                final String stem = f.getName().substring(0, f.getName().lastIndexOf('.'));
                final String id = prefix + stem;
                catalog.put(id, new Song(id, prettyName(stem), group, free, Gdx.files.absolute(f.getPath())));
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    /** "lets_grooooove" -> "Lets Grooooove". */
    static String prettyName(final String stem) {
        final StringBuilder b = new StringBuilder();
        boolean up = true;
        for (final char c : stem.replace('_', ' ').replace('-', ' ').trim().toCharArray()) {
            b.append(up ? Character.toUpperCase(c) : c);
            up = c == ' ';
        }
        return b.toString();
    }

    /** Every song, free ones first. */
    public static List<Song> all() {
        loadCatalog();
        return new ArrayList<>(catalog.values());
    }

    public static Song get(final String id) {
        loadCatalog();
        return id == null || id.isEmpty() ? null : catalog.get(id);
    }

    public static boolean owns(final Song s) {
        return s != null && (s.free || owned.contains(s.id));
    }

    /** The song showcased on your card, or null. */
    public static Song chosen() {
        final Song s = get(chosen);
        return owns(s) ? s : null;
    }

    public static String chosenId() {
        final Song s = chosen();
        return s == null ? "" : s.id;
    }

    /** Showcases the song, or takes it off when it's the one showcased. */
    public static void toggleChosen(final Song s) {
        chosen = s == null || s.id.equals(chosen) ? "" : s.id;
    }

    /** Buys a shop song (for later). @return whether it was bought */
    public static boolean buy(final Song s) {
        if (s == null || owns(s) || !EmeraldAccount.spend(PRICE)) {
            return false;
        }
        owned.add(s.id);
        chosen = s.id;
        return true;
    }

    // ---- playing ----

    private static float volume() {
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

    /** Plays a song (a card opening, or a preview in Customize), pausing the background music. @return its name, or null */
    public static String play(final String id) {
        final Song s = get(id);
        if (s == null) {
            stop();
            return null;
        }
        if (s.id.equals(playingId) && playing != null) {
            return s.name;
        }
        stopSong();
        final float v = volume();
        if (v <= 0f) {
            return s.name; //music is off: the card still says what it would play
        }
        try {
            if (!s.file.exists()) {
                return null;
            }
            playing = Gdx.audio.newMusic(s.file);
            playing.setLooping(true);
            playing.setVolume(v);
            if (!pausedBackground) {
                pausedBackground = true;
                SoundSystem.instance.pause();
            }
            playing.play();
            playingId = s.id;
        } catch (final Exception e) {
            e.printStackTrace();
            stop();
            return null;
        }
        return s.name;
    }

    public static boolean isPlaying(final String id) {
        return playing != null && playingId.equals(id);
    }

    /** Stops the song and lets the background music carry on. */
    public static void stop() {
        stopSong();
        if (pausedBackground) {
            pausedBackground = false;
            try {
                SoundSystem.instance.resume();
            } catch (final Exception e) {
                e.printStackTrace();
            }
        }
    }

    private static void stopSong() {
        if (playing != null) {
            try {
                playing.stop();
                playing.dispose();
            } catch (final Exception ignored) {
                //already gone
            }
            playing = null;
        }
        playingId = "";
    }

    // ---- profile ----

    public static void clear() {
        owned.clear();
        chosen = "";
    }

    public static void save(final SaveFileData data) {
        data.storeObject("emeraldCardSongs", owned.toArray(new String[0]));
        data.store("emeraldCardSong", chosen);
    }

    public static void load(final SaveFileData data) {
        clear();
        try {
            if (data.containsKey("emeraldCardSongs")) {
                Collections.addAll(owned, (String[]) data.readObject("emeraldCardSongs"));
            }
            if (data.containsKey("emeraldCardSong")) {
                chosen = data.readString("emeraldCardSong");
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }
}
