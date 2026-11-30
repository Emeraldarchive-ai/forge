package forge.adventure.util;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import forge.adventure.player.AdventurePlayer;
import forge.localinstance.properties.ForgeConstants;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Emerald's Forge player backgrounds: moving pictures behind your profile card (and behind your card when your
 * friend opens it in a duel). Each costs {@link #PRICE} gold, or comes free with wins: every 10 Adventure fights won
 * gives the next background you don't own yet, in catalog order (so buying one never wastes a free one).
 * <p>
 * The art ships in the card pack under res/emerald_backgrounds: sheets/&lt;id&gt;.jpg is a sprite sheet (frames left
 * to right, then the next row), thumbs/&lt;id&gt;.jpg a still for the Shop grid, and catalog.txt lists them (made by
 * forge-duel/tools/backgrounds.py). Pictures load when first drawn and are freed when the Shop moves on.
 * Owned backgrounds and the one in use are kept in the Adventure save.
 */
public final class EmeraldBackgrounds {
    public static final int PRICE = 5000;
    /** Wins between free backgrounds. */
    public static final int WINS_PER_UNLOCK = 10;
    private static final String DIR = "emerald_backgrounds/";

    /** One background: its sprite sheet layout and place in the catalog. */
    public static final class Background {
        public final String id, name;
        /** Position in the catalog, from 0 (the order free ones are given in). */
        public final int index;
        final int frames, cols, frameMs, frameW, frameH;
        private Texture texture, thumbTexture;
        private TextureRegion[] regions;
        private TextureRegion thumb;

        Background(final int index, final String id, final String name, final int frames, final int cols, final int frameMs,
                   final int frameW, final int frameH) {
            this.index = index;
            this.id = id;
            this.name = name;
            this.frames = Math.max(1, frames);
            this.cols = Math.max(1, cols);
            this.frameMs = frameMs;
            this.frameW = frameW;
            this.frameH = frameH;
        }

        /** The moving picture's frame at the given time in seconds, or null when the art isn't there. */
        public TextureRegion frame(final float seconds) {
            if (regions == null) {
                regions = new TextureRegion[0];
                try {
                    final FileHandle f = Gdx.files.absolute(ForgeConstants.RES_DIR + DIR + "sheets/" + id + ".jpg");
                    if (f.exists()) {
                        texture = new Texture(f);
                        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                        regions = new TextureRegion[frames];
                        for (int i = 0; i < frames; i++) {
                            regions[i] = new TextureRegion(texture, (i % cols) * frameW, (i / cols) * frameH, frameW, frameH);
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
            return regions[(int) (Math.max(0f, seconds) * 1000f / frameMs) % regions.length];
        }

        /** The still picture for the Shop grid, or null when it isn't there. */
        public TextureRegion thumb() {
            if (thumb == null && thumbTexture == null) {
                try {
                    final FileHandle f = Gdx.files.absolute(ForgeConstants.RES_DIR + DIR + "thumbs/" + id + ".jpg");
                    if (f.exists()) {
                        thumbTexture = new Texture(f);
                        thumbTexture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                        thumb = new TextureRegion(thumbTexture);
                    }
                } catch (final Exception e) {
                    e.printStackTrace();
                }
            }
            return thumb;
        }

        /** Width over height. */
        public float aspect() {
            return frameH <= 0 ? 16f / 9f : (float) frameW / frameH;
        }

        /** Frees the moving picture; it loads again the next time it is drawn. */
        void unloadSheet() {
            if (texture != null) {
                texture.dispose();
                texture = null;
            }
            regions = null;
        }

        void unloadThumb() {
            if (thumbTexture != null) {
                thumbTexture.dispose();
                thumbTexture = null;
            }
            thumb = null;
        }
    }

    private static Map<String, Background> backgrounds;
    private static final Set<String> owned = new LinkedHashSet<>();
    private static String equipped = "";
    /** How many backgrounds wins have given so far (one per 10 wins). */
    private static int winGrants;

    private EmeraldBackgrounds() { }

    private static void loadCatalog() {
        if (backgrounds != null) {
            return;
        }
        backgrounds = new LinkedHashMap<>();
        try {
            final FileHandle f = Gdx.files.absolute(ForgeConstants.RES_DIR + DIR + "catalog.txt");
            if (!f.exists()) {
                return;
            }
            int index = 0;
            for (final String line : f.readString("UTF-8").split("\n")) {
                final String[] p = line.trim().split("\\|");
                if (p.length >= 8 && "background".equals(p[0])) {
                    backgrounds.put(p[1], new Background(index++, p[1], p[2], Integer.parseInt(p[3]), Integer.parseInt(p[4]),
                            Integer.parseInt(p[5]), Integer.parseInt(p[6]), Integer.parseInt(p[7])));
                }
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    /** Every background, in catalog order (the order they come free). */
    public static List<Background> all() {
        loadCatalog();
        return new ArrayList<>(backgrounds.values());
    }

    public static Background get(final String id) {
        loadCatalog();
        return id == null || id.isEmpty() ? null : backgrounds.get(id);
    }

    public static boolean owns(final String id) {
        return owned.contains(id);
    }

    public static int ownedCount() {
        int n = 0;
        for (final Background b : all()) {
            if (owned.contains(b.id)) {
                n++;
            }
        }
        return n;
    }

    /** The background in use, or null for none. */
    public static Background equipped() {
        return owned.contains(equipped) ? get(equipped) : null;
    }

    /** Id of the background in use ("" for none), as sent to the other phone in duels. */
    public static String equippedId() {
        final Background b = equipped();
        return b == null ? "" : b.id;
    }

    /** Uses an owned background; using the one already in use takes it off. */
    public static void toggleEquip(final Background b) {
        if (b == null || !owned.contains(b.id)) {
            return;
        }
        equipped = b.id.equals(equipped) ? "" : b.id;
    }

    /** Adventure fights won so far (the counter earned titles use). */
    public static int wins() {
        return EmeraldCosmetics.progress(EmeraldCosmetics.Goal.FIGHTS);
    }

    /** Buys a background for {@link #PRICE} gold and puts it on. @return whether it was bought */
    public static boolean buy(final Background b) {
        if (b == null || owned.contains(b.id)) {
            return false;
        }
        final AdventurePlayer p = Current.player();
        if (p == null || p.getGold() < PRICE) {
            return false;
        }
        p.takeGold(PRICE);
        owned.add(b.id);
        equipped = b.id;
        EmeraldDaily.onEmoteShopPurchase();
        return true;
    }

    /** Gives one background for every 10 wins not yet rewarded: the next ones not owned. @return the names given now */
    static List<String> checkUnlocks() {
        final List<String> unlocked = new ArrayList<>();
        final int earned = wins() / WINS_PER_UNLOCK;
        while (winGrants < earned) {
            final Background next = nextFree(0);
            if (next == null) {
                break; //owns them all
            }
            owned.add(next.id);
            winGrants++;
            unlocked.add(next.name);
        }
        return unlocked;
    }

    /** The k-th (from 0) background not owned yet, in catalog order: the order wins give them. */
    public static Background nextFree(final int k) {
        int n = 0;
        for (final Background b : all()) {
            if (!owned.contains(b.id) && n++ == k) {
                return b;
            }
        }
        return null;
    }

    /** Wins at which each background not owned comes free (owned ones aren't listed). */
    public static Map<String, Integer> freeAt() {
        final Map<String, Integer> map = new LinkedHashMap<>();
        int k = 0;
        for (final Background b : all()) {
            if (!owned.contains(b.id)) {
                map.put(b.id, (winGrants + ++k) * WINS_PER_UNLOCK);
            }
        }
        return map;
    }

    /** Frees loaded pictures except the ones in keep (and the one in use). */
    public static void unloadExcept(final Set<String> keep) {
        if (backgrounds == null) {
            return;
        }
        for (final Background b : backgrounds.values()) {
            if (keep == null || !keep.contains(b.id)) {
                b.unloadThumb();
                if (!b.id.equals(equipped)) {
                    b.unloadSheet();
                }
            }
        }
    }

    /**
     * The part of a frame that fills a box of the given size without stretching (cut from the sides or the top and
     * bottom), written into out.
     */
    public static TextureRegion cover(final TextureRegion frame, final float boxW, final float boxH, final TextureRegion out) {
        out.setRegion(frame);
        if (boxW <= 0 || boxH <= 0) {
            return out;
        }
        final int fw = frame.getRegionWidth(), fh = frame.getRegionHeight();
        final float frameRatio = (float) fw / Math.max(1, fh), boxRatio = boxW / boxH;
        if (frameRatio > boxRatio) {
            final int w = Math.max(1, Math.round(fh * boxRatio));
            out.setRegion(frame.getRegionX() + (fw - w) / 2, frame.getRegionY(), w, fh);
        } else {
            final int h = Math.max(1, Math.round(fw / boxRatio));
            out.setRegion(frame.getRegionX(), frame.getRegionY() + (fh - h) / 2, fw, h);
        }
        return out;
    }

    // ---- save file ----

    public static void clear() {
        owned.clear();
        equipped = "";
        winGrants = 0;
    }

    public static void save(final SaveFileData data) {
        data.storeObject("emeraldBackgrounds", owned.toArray(new String[0]));
        data.store("emeraldBackground", equipped);
        data.store("emeraldBgWinGrants", winGrants);
    }

    public static void load(final SaveFileData data) {
        clear();
        try {
            if (data.containsKey("emeraldBackgrounds")) {
                Collections.addAll(owned, (String[]) data.readObject("emeraldBackgrounds"));
            }
            if (data.containsKey("emeraldBackground")) {
                equipped = data.readString("emeraldBackground");
            }
            if (data.containsKey("emeraldBgWinGrants")) {
                winGrants = data.readInt("emeraldBgWinGrants");
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }
}
