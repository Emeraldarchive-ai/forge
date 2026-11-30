package forge.adventure.util;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import forge.localinstance.properties.ForgeConstants;
import forge.localinstance.properties.ForgePreferences;
import forge.model.FModel;
import forge.sound.SoundSystem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Emerald's Forge emotes: the catalog of emotes and emote sounds, what the player owns, and which sound each
 * owned emote plays.
 * <p>
 * The art and sounds ship in the card pack under res/emerald_emotes: emotes/&lt;id&gt;.png is a sprite sheet
 * (frames left to right, then the next row), sounds/&lt;id&gt;.mp3, and catalog.txt lists both.
 * Prices in Adventure gold: still emotes {@link #STILL_PRICE}, moving emotes {@link #MOVING_PRICE}, sounds {@link #SOUND_PRICE}. Owned emotes, owned sounds and the pairs are kept in the
 * Adventure save (AdventurePlayer.save/load call {@link #save} and {@link #load}).
 */
public final class EmeraldEmotes {
    public static final int STILL_PRICE = 5, MOVING_PRICE = 15, SOUND_PRICE = 10; //gems
    private static final String DIR = "emerald_emotes/";

    /** One emote: its sprite sheet layout. */
    public static final class Emote {
        public final String id, name;
        final int frames, cols, frameMs, frameW, frameH;
        private Texture texture;
        private TextureRegion[] regions;

        Emote(final String id, final String name, final int frames, final int cols, final int frameMs, final int frameW, final int frameH) {
            this.id = id;
            this.name = name;
            this.frames = Math.max(1, frames);
            this.cols = Math.max(1, cols);
            this.frameMs = frameMs;
            this.frameW = frameW;
            this.frameH = frameH;
        }

        /** What it costs: moving emotes more than still ones. */
        public int price() {
            return frames > 1 ? MOVING_PRICE : STILL_PRICE;
        }

        /** Width / height of a frame. */
        public float aspect() {
            return frameH <= 0 ? 1f : (float) frameW / frameH;
        }

        /** How long one loop of the animation lasts, in seconds. */
        public float loopSeconds() {
            return frames * Math.max(frameMs, 1) / 1000f;
        }

        /** The frame to show at the given time in seconds, or null when the art isn't there. */
        public TextureRegion frame(final float seconds) {
            if (regions == null) {
                regions = new TextureRegion[0];
                try {
                    final FileHandle f = Gdx.files.absolute(ForgeConstants.RES_DIR + DIR + "emotes/" + id + ".png");
                    if (f.exists()) {
                        final Texture t = new Texture(f);
                        texture = t;
                        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                        regions = new TextureRegion[frames];
                        for (int i = 0; i < frames; i++) {
                            regions[i] = new TextureRegion(t, (i % cols) * frameW, (i / cols) * frameH, frameW, frameH);
                        }
                    }
                } catch (final Exception e) {
                    e.printStackTrace();
                }
            }
            if (regions.length == 0) {
                return null;
            }
            if (regions.length == 1 || frameMs <= 0) {
                return regions[0];
            }
            final int i = (int) (Math.max(0f, seconds) * 1000f / frameMs) % regions.length;
            return regions[i];
        }

        /** Frees the sheet; it loads again the next time it is drawn. */
        public void unload() {
            if (texture != null) {
                texture.dispose();
                texture = null;
            }
            regions = null;
        }
    }

    /** Frees the sheets of every emote except the ones in keep and the pinned ones (the Shop pages through them). */
    public static void unloadExcept(final java.util.Set<String> keep) {
        if (emotes == null) {
            return;
        }
        for (final Emote e : emotes.values()) {
            if ((keep == null || !keep.contains(e.id)) && !favorites.contains(e.id)) {
                e.unload();
            }
        }
    }

    /** One emote sound. */
    public static final class EmoteSound {
        public final String id, name;

        EmoteSound(final String id, final String name) {
            this.id = id;
            this.name = name;
        }
    }

    private static Map<String, Emote> emotes;
    private static Map<String, EmoteSound> sounds;
    private static final Set<String> ownedEmotes = new LinkedHashSet<>();
    private static final Set<String> ownedSounds = new LinkedHashSet<>();
    private static final Map<String, String> pairs = new HashMap<>();
    /** Pinned emotes for the one-tap bar in matches, in pin order. */
    private static final List<String> favorites = new ArrayList<>();
    public static final int MAX_FAVORITES = 4;
    private static final Map<String, Music> playing = new HashMap<>();
    /** How many times each emote was sent in matches (the profile's favourite emote). */
    private static final Map<String, Integer> uses = new HashMap<>();

    public static void noteSent(final String id) {
        if (id != null) {
            uses.merge(id, 1, Integer::sum);
        }
    }

    /** The owned emote sent most often, or null if none has been sent. */
    public static Emote mostUsed() {
        String best = null;
        int n = 0;
        for (final Map.Entry<String, Integer> e : uses.entrySet()) {
            if (e.getValue() > n && ownedEmotes.contains(e.getKey()) && emote(e.getKey()) != null) {
                best = e.getKey();
                n = e.getValue();
            }
        }
        return emote(best);
    }
    private static final long START = System.nanoTime();
    /** Music volume while an emote sound plays. */
    private static final float MUSIC_UNDER_EMOTE = 0.15f;

    private EmeraldEmotes() { }

    /** Seconds since the app started, for animating emotes. */
    public static float time() {
        return (System.nanoTime() - START) / 1e9f;
    }

    private static void loadCatalog() {
        if (emotes != null) {
            return;
        }
        emotes = new LinkedHashMap<>();
        sounds = new LinkedHashMap<>();
        try {
            final FileHandle f = Gdx.files.absolute(ForgeConstants.RES_DIR + DIR + "catalog.txt");
            if (!f.exists()) {
                return;
            }
            for (final String line : f.readString("UTF-8").split("\n")) {
                final String[] p = line.trim().split("\\|");
                if (p.length >= 8 && "emote".equals(p[0])) {
                    emotes.put(p[1], new Emote(p[1], p[2], Integer.parseInt(p[3]), Integer.parseInt(p[4]),
                            Integer.parseInt(p[5]), Integer.parseInt(p[6]), Integer.parseInt(p[7])));
                } else if (p.length >= 3 && "sound".equals(p[0])) {
                    sounds.put(p[1], new EmoteSound(p[1], p[2]));
                }
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    public static List<Emote> allEmotes() {
        loadCatalog();
        return new ArrayList<>(emotes.values());
    }

    public static List<EmoteSound> allSounds() {
        loadCatalog();
        return new ArrayList<>(sounds.values());
    }

    public static Emote emote(final String id) {
        loadCatalog();
        return id == null ? null : emotes.get(id);
    }

    public static EmoteSound sound(final String id) {
        loadCatalog();
        return id == null ? null : sounds.get(id);
    }

    // ---- what the player owns ----

    /** Whether an Adventure game is loaded (the player object exists even before one is). */
    public static boolean hasPlayer() {
        try {
            return Current.player() != null && Current.player().getName() != null
                    && forge.adventure.world.WorldSave.getCurrentSave().getWorld().getData() != null;
        } catch (final Exception e) {
            return false;
        }
    }

    public static boolean ownsEmote(final String id) {
        return ownedEmotes.contains(id);
    }

    public static boolean ownsSound(final String id) {
        return ownedSounds.contains(id);
    }

    /** Owned emotes in catalog order. */
    public static List<Emote> ownedEmotes() {
        final List<Emote> list = new ArrayList<>();
        for (final Emote e : allEmotes()) {
            if (ownedEmotes.contains(e.id)) {
                list.add(e);
            }
        }
        return list;
    }

    /** Owned sounds in catalog order. */
    public static List<EmoteSound> ownedSounds() {
        final List<EmoteSound> list = new ArrayList<>();
        for (final EmoteSound s : allSounds()) {
            if (ownedSounds.contains(s.id)) {
                list.add(s);
            }
        }
        return list;
    }

    /** The sound paired with an owned emote, or null for none. */
    public static String soundFor(final String emoteId) {
        final String s = pairs.get(emoteId);
        return s != null && ownedSounds.contains(s) ? s : null;
    }

    /** Pairs a sound with an emote; null removes the sound. */
    public static void setSound(final String emoteId, final String soundId) {
        if (soundId == null) {
            pairs.remove(emoteId);
        } else if (ownedEmotes.contains(emoteId) && ownedSounds.contains(soundId)) {
            pairs.put(emoteId, soundId);
        }
    }

    // ---- pinned favorites ----

    /** Pinned emotes the player still owns, in pin order (at most {@link #MAX_FAVORITES}). */
    public static List<Emote> favorites() {
        final List<Emote> list = new ArrayList<>();
        for (final String id : favorites) {
            final Emote e = emote(id);
            if (e != null && ownedEmotes.contains(id)) {
                list.add(e);
            }
        }
        return list;
    }

    public static boolean isFavorite(final String id) {
        return favorites.contains(id);
    }

    /** Pins or unpins an owned emote. @return false when it couldn't be pinned because 4 are already pinned */
    public static boolean toggleFavorite(final String id) {
        if (favorites.remove(id)) {
            return true;
        }
        if (!ownedEmotes.contains(id) || favorites().size() >= MAX_FAVORITES) {
            return false;
        }
        favorites.removeIf(f -> !ownedEmotes.contains(f) || emote(f) == null); //drop pins of emotes no longer there
        favorites.add(id);
        return true;
    }

    /** The profile's gems (the Shop's money). */
    public static int gold() {
        return EmeraldAccount.gems();
    }

    /** Buys an emote for its price. @return whether it was bought */
    public static boolean buyEmote(final String id) {
        if (emote(id) == null || ownedEmotes.contains(id) || EmeraldExclusives.isExclusive(EmeraldExclusives.Kind.EMOTE, id)
                || !pay(emote(id).price())) {
            return false;
        }
        ownedEmotes.add(id);
        EmeraldDaily.onEmoteShopPurchase();
        return true;
    }

    /** Buys an emote sound for {@link #SOUND_PRICE} gold. @return whether it was bought */
    public static boolean buySound(final String id) {
        if (sound(id) == null || ownedSounds.contains(id) || EmeraldExclusives.isExclusive(EmeraldExclusives.Kind.SOUND, id)
                || !pay(SOUND_PRICE)) {
            return false;
        }
        ownedSounds.add(id);
        EmeraldDaily.onEmoteShopPurchase();
        return true;
    }

    /** Gives an exclusive emote that was earned. @return whether it was new */
    static boolean grantEmote(final String id) {
        return emote(id) != null && ownedEmotes.add(id);
    }

    /** Gives an exclusive sound that was earned. @return whether it was new */
    static boolean grantSound(final String id) {
        return sound(id) != null && ownedSounds.add(id);
    }

    /** Gives a random emote the player doesn't own yet (a daily reward). @return its name, or null if all are owned */
    public static String giveRandomEmote() {
        final List<Emote> missing = new ArrayList<>();
        for (final Emote e : allEmotes()) {
            if (!ownedEmotes.contains(e.id) && !EmeraldExclusives.isExclusive(EmeraldExclusives.Kind.EMOTE, e.id)) {
                missing.add(e);
            }
        }
        if (missing.isEmpty()) {
            return null;
        }
        final Emote e = missing.get(new java.util.Random().nextInt(missing.size()));
        ownedEmotes.add(e.id);
        return "the " + e.name + " emote";
    }

    /** Gives a random emote sound the player doesn't own yet. @return its name, or null if all are owned */
    public static String giveRandomSound() {
        final List<EmoteSound> missing = new ArrayList<>();
        for (final EmoteSound s : allSounds()) {
            if (!ownedSounds.contains(s.id) && !EmeraldExclusives.isExclusive(EmeraldExclusives.Kind.SOUND, s.id)) {
                missing.add(s);
            }
        }
        if (missing.isEmpty()) {
            return null;
        }
        final EmoteSound s = missing.get(new java.util.Random().nextInt(missing.size()));
        ownedSounds.add(s.id);
        return "the " + s.name + " sound";
    }

    private static boolean pay(final int price) {
        return EmeraldAccount.spend(price);
    }

    // ---- save file ----

    /** The one emote shown on your profile card (V.12), or "" for none. */
    private static String showcase = "";

    public static Emote showcase() {
        return showcase.isEmpty() || !ownedEmotes.contains(showcase) ? null : emote(showcase);
    }

    /** Shows this emote on your profile card, or takes it off if it's the one shown. */
    public static void toggleShowcase(final String id) {
        showcase = id == null || id.equals(showcase) ? "" : id;
    }

    public static void clear() {
        showcase = "";
        ownedEmotes.clear();
        ownedSounds.clear();
        pairs.clear();
        favorites.clear();
        uses.clear();
    }

    public static void save(final SaveFileData data) {
        data.storeObject("emeraldEmotes", ownedEmotes.toArray(new String[0]));
        data.storeObject("emeraldEmoteSounds", ownedSounds.toArray(new String[0]));
        final List<String> list = new ArrayList<>();
        for (final Map.Entry<String, String> e : pairs.entrySet()) {
            list.add(e.getKey() + "=" + e.getValue());
        }
        data.storeObject("emeraldEmotePairs", list.toArray(new String[0]));
        data.storeObject("emeraldEmoteFavorites", favorites.toArray(new String[0]));
        data.store("emeraldShowcase", showcase);
        final List<String> used = new ArrayList<>();
        for (final Map.Entry<String, Integer> e : uses.entrySet()) {
            used.add(e.getKey() + "=" + e.getValue());
        }
        data.storeObject("emeraldEmoteUse", used.toArray(new String[0]));
    }

    public static void load(final SaveFileData data) {
        clear();
        try {
            if (data.containsKey("emeraldEmotes")) {
                Collections.addAll(ownedEmotes, (String[]) data.readObject("emeraldEmotes"));
            }
            if (data.containsKey("emeraldEmoteSounds")) {
                Collections.addAll(ownedSounds, (String[]) data.readObject("emeraldEmoteSounds"));
            }
            if (data.containsKey("emeraldEmoteUse")) {
                for (final String u : (String[]) data.readObject("emeraldEmoteUse")) {
                    final int i = u.lastIndexOf('=');
                    if (i > 0) {
                        try {
                            uses.put(u.substring(0, i), Integer.parseInt(u.substring(i + 1)));
                        } catch (final NumberFormatException ignored) {
                            //skip a broken entry
                        }
                    }
                }
            }
            if (data.containsKey("emeraldShowcase")) {
                showcase = data.readString("emeraldShowcase");
            }
            if (data.containsKey("emeraldEmoteFavorites")) {
                Collections.addAll(favorites, (String[]) data.readObject("emeraldEmoteFavorites"));
            }
            if (data.containsKey("emeraldEmotePairs")) {
                for (final String pair : (String[]) data.readObject("emeraldEmotePairs")) {
                    final int i = pair.indexOf('=');
                    if (i > 0) {
                        pairs.put(pair.substring(0, i), pair.substring(i + 1));
                    }
                }
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    // ---- sounds ----

    /**
     * Plays an emote sound at Forge's sound-effects volume (silent when sound effects are off).
     * Each channel ("me", "them", "preview") plays one sound at a time: a new one stops the last.
     * The background music drops to 15% while any emote sound plays.
     */
    public static void playSound(final String channel, final String soundId) {
        stopSound(channel);
        if (sound(soundId) == null) {
            return;
        }
        try {
            float volume = 1f;
            final ForgePreferences prefs = FModel.getPreferences();
            if (prefs != null) {
                if (!prefs.getPrefBoolean(ForgePreferences.FPref.UI_ENABLE_SOUNDS)) {
                    return;
                }
                volume = Math.max(0f, Math.min(1f, prefs.getPrefInt(ForgePreferences.FPref.UI_VOL_SOUNDS) / 100f));
            }
            if (volume <= 0f) {
                return;
            }
            final FileHandle f = Gdx.files.absolute(ForgeConstants.RES_DIR + DIR + "sounds/" + soundId + ".mp3");
            if (!f.exists()) {
                return;
            }
            final Music m = Gdx.audio.newMusic(f);
            m.setVolume(volume);
            m.setOnCompletionListener(done -> Gdx.app.postRunnable(() -> {
                if (playing.get(channel) == done) {
                    playing.remove(channel);
                }
                done.dispose();
                updateMusicDuck();
            }));
            playing.put(channel, m);
            m.play();
            updateMusicDuck();
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    public static void stopSound(final String channel) {
        final Music m = playing.remove(channel);
        if (m != null) {
            try {
                m.stop();
                m.dispose();
            } catch (final Exception e) {
                e.printStackTrace();
            }
            updateMusicDuck();
        }
    }

    /** The music goes quiet while any emote sound plays and comes back when they've all finished. */
    private static void updateMusicDuck() {
        try {
            SoundSystem.instance.setMusicDuck(playing.isEmpty() ? 1f : MUSIC_UNDER_EMOTE);
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    public static void stopAllSounds() {
        for (final String channel : new ArrayList<>(playing.keySet())) {
            stopSound(channel);
        }
    }
}
