package forge.adventure.util;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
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
 * friend opens it in a duel). Each costs {@link #PRICE} gems, or comes free with wins: every 10 Adventure fights won
 * gives the next background you don't own yet, in catalog order (so buying one never wastes a free one).
 * <p>
 * The art ships in the card pack under res/emerald_backgrounds: sheets/&lt;id&gt;.jpg is a sprite sheet (frames left
 * to right, then the next row), thumbs/&lt;id&gt;.jpg a still for the Shop grid, and catalog.txt lists them (made by
 * forge-duel/tools/backgrounds.py). Pictures load when first drawn and are freed when the Shop moves on.
 * Owned backgrounds and the one in use are kept in the Adventure save.
 */
public final class EmeraldBackgrounds {
    public static final int PRICE = 500; //gems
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
            load();
            if (regions.length == 0) {
                return null;
            }
            return regions[(int) position(seconds) % regions.length];
        }

        /** Number of frames once loaded (0 when the art isn't there). */
        public int frameCount() {
            load();
            return regions.length;
        }

        /** Frame i (wrapping), or null when the art isn't there. */
        public TextureRegion frameAt(final int i) {
            load();
            return regions.length == 0 ? null : regions[((i % regions.length) + regions.length) % regions.length];
        }

        /** Where the animation is at this time, in frames: the whole part is the frame, the rest how far to the next. */
        public float position(final float seconds) {
            if (frames <= 1 || frameMs <= 0) {
                return 0f;
            }
            return (Math.max(0f, seconds) * 1000f / frameMs) % frames;
        }

        private void load() {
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

    /** Buys a background for {@link #PRICE} gems and puts it on. @return whether it was bought */
    public static boolean buy(final Background b) {
        if (b == null || owned.contains(b.id)) {
            return false;
        }
        if (!EmeraldAccount.spend(PRICE)) {
            return false;
        }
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

    /** Gives the next background not owned yet (a level reward). @return its name, or null when all are owned */
    static String giveNext() {
        final Background next = nextFree(0);
        if (next == null) {
            return null;
        }
        owned.add(next.id);
        return next.name;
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

    // ---- drawing ----

    private static Texture vignette, white;
    private static final TextureRegion cropA = new TextureRegion(), cropB = new TextureRegion();

    /**
     * Draws a background filling the box, cut to keep its shape, each frame fading into the next so even slow loops
     * glide; with veil, a soft dark vignette on top (darkest on the left, where a card's text sits, and at the edges)
     * and a thin emerald edge. Falls back to the still while the moving picture loads. Restores the batch colour.
     */
    public static void draw(final Batch batch, final Background b, final float x, final float y, final float w, final float h,
                            final float alpha, final boolean veil) {
        if (b == null || w <= 0 || h <= 0) {
            return;
        }
        final Color old = batch.getColor().cpy();
        final float t = EmeraldEmotes.time();
        final int n = b.frameCount();
        if (n > 0) {
            final float pos = b.position(t);
            final int i = (int) pos;
            batch.setColor(1f, 1f, 1f, alpha);
            batch.draw(cover(b.frameAt(i), w, h, cropA), x, y, w, h);
            final float blend = pos - i;
            if (n > 1 && blend > 0.01f) {
                batch.setColor(1f, 1f, 1f, alpha * blend);
                batch.draw(cover(b.frameAt(i + 1), w, h, cropB), x, y, w, h);
            }
        } else if (b.thumb() != null) {
            batch.setColor(1f, 1f, 1f, alpha);
            batch.draw(cover(b.thumb(), w, h, cropA), x, y, w, h);
        }
        if (veil) {
            batch.setColor(1f, 1f, 1f, alpha);
            batch.draw(vignette(), x, y, w, h);
        }
        drawEdge(batch, x, y, w, h, alpha * (veil ? 0.75f : 0.45f));
        batch.setColor(old);
    }

    /** A thin emerald edge around a box, brighter along the top. */
    public static void drawEdge(final Batch batch, final float x, final float y, final float w, final float h, final float alpha) {
        final Texture px = white();
        final float e = Math.max(1f, Math.min(w, h) * 0.006f);
        batch.setColor(0.49f, 1f, 0.8f, alpha);
        batch.draw(px, x, y + h - e, w, e);
        batch.setColor(0.49f, 1f, 0.8f, alpha * 0.55f);
        batch.draw(px, x, y, w, e);
        batch.draw(px, x, y + e, e, h - e * 2f);
        batch.draw(px, x + w - e, y + e, e, h - e * 2f);
    }

    /** The vignette texture (dark teal; darker toward the left and every edge). Drawn stretched over the box. */
    public static Texture vignette() {
        if (vignette == null) {
            final int w = 128, h = 72;
            final Pixmap p = new Pixmap(w, h, Pixmap.Format.RGBA8888);
            p.setBlending(Pixmap.Blending.None);
            for (int py = 0; py < h; py++) {
                for (int px = 0; px < w; px++) {
                    final float u = (px + 0.5f) / w, v = (py + 0.5f) / h;
                    final float left = (float) Math.pow(1f - u, 1.6f) * 0.42f; //behind the text
                    final float ex = Math.min(u, 1f - u) * 2f, ey = Math.min(v, 1f - v) * 2f;
                    final float edge = (1f - smooth(Math.min(ex * 2.2f, 1f) * Math.min(ey * 1.8f, 1f))) * 0.45f;
                    final float a = Math.min(0.9f, 0.26f + left + edge);
                    p.drawPixel(px, py, Color.rgba8888(0.01f, 0.04f, 0.05f, a));
                }
            }
            vignette = new Texture(p);
            vignette.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            p.dispose();
        }
        return vignette;
    }

    private static Texture white() {
        if (white == null) {
            final Pixmap p = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
            p.setColor(Color.WHITE);
            p.fill();
            white = new Texture(p);
            p.dispose();
        }
        return white;
    }

    private static float smooth(final float v) {
        return v * v * (3f - 2f * v);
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
