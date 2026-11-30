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
 * Emerald's Forge animated avatars: bought in the Shop, they replace the character's picture on the Adventure
 * HUD and in matches (and your friend sees yours in online duels).
 * <p>
 * The art ships in the card pack under res/emerald_avatars: avatars/&lt;id&gt;.png is a sprite sheet (frames left
 * to right, then the next row) and catalog.txt lists them (made by forge-duel/tools/avatars.py). Sheets are
 * loaded when first drawn; the Shop pages through them and frees the ones it no longer shows.
 * Owned avatars and the one worn are kept in the Adventure save.
 */
public final class EmeraldAvatars {
    public static final int PRICE = 150;
    private static final String DIR = "emerald_avatars/";

    /** One avatar: its sprite sheet layout. */
    public static final class Avatar {
        public final String id, name;
        final int frames, cols, frameMs, frameW, frameH;
        private final String sub; //"avatars/" or "frames/"
        private Texture texture;
        private TextureRegion[] regions;

        Avatar(final String sub, final String id, final String name, final int frames, final int cols, final int frameMs, final int frameW, final int frameH) {
            this.sub = sub;
            this.id = id;
            this.name = name;
            this.frames = Math.max(1, frames);
            this.cols = Math.max(1, cols);
            this.frameMs = frameMs;
            this.frameW = frameW;
            this.frameH = frameH;
        }

        /** The frame to show at the given time in seconds, or null when the art isn't there. */
        public TextureRegion frame(final float seconds) {
            if (regions == null) {
                regions = new TextureRegion[0];
                try {
                    final FileHandle f = Gdx.files.absolute(ForgeConstants.RES_DIR + DIR + sub + id + ".png");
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

        /** Frees the sheet; it loads again the next time it is drawn. */
        public void unload() {
            if (texture != null) {
                texture.dispose();
                texture = null;
            }
            regions = null;
        }
    }

    private static Map<String, Avatar> avatars;
    /** Animated picture frames (sold as frames, see EmeraldCosmetics), drawn the same way. */
    private static Map<String, Avatar> frameSheets;
    private static final Set<String> owned = new LinkedHashSet<>();
    private static String equipped = "";

    private EmeraldAvatars() { }

    private static void loadCatalog() {
        if (avatars != null) {
            return;
        }
        avatars = readCatalog("catalog.txt", "avatar", "avatars/");
        frameSheets = readCatalog("frames.txt", "frame", "frames/");
    }

    private static Map<String, Avatar> readCatalog(final String file, final String kind, final String sub) {
        final Map<String, Avatar> map = new LinkedHashMap<>();
        try {
            final FileHandle f = Gdx.files.absolute(ForgeConstants.RES_DIR + DIR + file);
            if (!f.exists()) {
                return map;
            }
            for (final String line : f.readString("UTF-8").split("\n")) {
                final String[] p = line.trim().split("\\|");
                if (p.length >= 8 && kind.equals(p[0])) {
                    map.put(p[1], new Avatar(sub, p[1], p[2], Integer.parseInt(p[3]), Integer.parseInt(p[4]),
                            Integer.parseInt(p[5]), Integer.parseInt(p[6]), Integer.parseInt(p[7])));
                }
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
        return map;
    }

    /** Every animated frame sheet, in catalog order. */
    public static List<Avatar> allFrameSheets() {
        loadCatalog();
        return new ArrayList<>(frameSheets.values());
    }

    public static Avatar frameSheet(final String id) {
        loadCatalog();
        return id == null || id.isEmpty() ? null : frameSheets.get(id);
    }

    public static List<Avatar> all() {
        loadCatalog();
        return new ArrayList<>(avatars.values());
    }

    public static Avatar get(final String id) {
        loadCatalog();
        return id == null || id.isEmpty() ? null : avatars.get(id);
    }

    public static boolean owns(final String id) {
        return owned.contains(id);
    }

    /** Owned avatars in catalog order. */
    public static List<Avatar> ownedList() {
        final List<Avatar> list = new ArrayList<>();
        for (final Avatar a : all()) {
            if (owned.contains(a.id)) {
                list.add(a);
            }
        }
        return list;
    }

    /** The avatar being worn, or null for the character's own picture. */
    public static Avatar equipped() {
        return owned.contains(equipped) ? get(equipped) : null;
    }

    /** Id of the avatar being worn ("" for none), as sent to the other phone in duels. */
    public static String equippedId() {
        final Avatar a = equipped();
        return a == null ? "" : a.id;
    }

    /** Wears an owned avatar; wearing the one already worn takes it off. */
    public static void toggleEquip(final Avatar a) {
        if (a == null || !owned.contains(a.id)) {
            return;
        }
        equipped = a.id.equals(equipped) ? "" : a.id;
    }

    /** Buys an avatar for {@link #PRICE} gold and wears it. @return whether it was bought */
    public static boolean buy(final Avatar a) {
        if (a == null || owned.contains(a.id) || EmeraldExclusives.isExclusive(EmeraldExclusives.Kind.AVATAR, a.id)) {
            return false;
        }
        final AdventurePlayer p = Current.player();
        if (p == null || p.getGold() < PRICE) {
            return false;
        }
        p.takeGold(PRICE);
        owned.add(a.id);
        equipped = a.id;
        EmeraldDaily.onEmoteShopPurchase();
        return true;
    }

    /** Gives an exclusive avatar that was earned. @return whether it was new */
    static boolean grant(final String id) {
        return get(id) != null && owned.add(id);
    }

    /** The picture to show for the player right now: the worn avatar's frame, or null for the normal picture. */
    public static TextureRegion currentFrame() {
        final Avatar a = equipped();
        return a == null ? null : a.frame(EmeraldEmotes.time());
    }

    /** Frees every loaded sheet except the ones in keep (and the one being worn). */
    public static void unloadExcept(final Set<String> keep) {
        if (avatars == null) {
            return;
        }
        for (final Avatar a : avatars.values()) {
            if (!a.id.equals(equipped) && (keep == null || !keep.contains(a.id))) {
                a.unload();
            }
        }
        final String worn = EmeraldCosmetics.equippedAnimFrameId();
        for (final Avatar a : frameSheets.values()) {
            if (!a.id.equals(worn) && (keep == null || !keep.contains(a.id))) {
                a.unload();
            }
        }
    }

    // ---- save file ----

    public static void clear() {
        owned.clear();
        equipped = "";
    }

    public static void save(final SaveFileData data) {
        data.storeObject("emeraldAvatars", owned.toArray(new String[0]));
        data.store("emeraldAvatar", equipped);
    }

    public static void load(final SaveFileData data) {
        clear();
        try {
            if (data.containsKey("emeraldAvatars")) {
                Collections.addAll(owned, (String[]) data.readObject("emeraldAvatars"));
            }
            if (data.containsKey("emeraldAvatar")) {
                equipped = data.readString("emeraldAvatar");
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }
}
