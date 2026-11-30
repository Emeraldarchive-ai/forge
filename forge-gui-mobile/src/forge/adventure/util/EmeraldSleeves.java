package forge.adventure.util;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;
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
 * Emerald's Forge card sleeves: the back of your cards in matches (library, face-down cards, cards flipping in),
 * bought in the Shop. In online duels your friend sees yours, and you see theirs.
 * <p>
 * The art ships in the card pack under res/emerald_sleeves: sleeves/&lt;id&gt;.png (360x500, rounded corners and
 * rim baked in) and catalog.txt, made by forge-duel/tools/sleeves.py. Pictures load when first drawn; the Shop
 * frees the pages it moves away from. Owned sleeves and the one in use are kept in the Adventure save.
 */
public final class EmeraldSleeves {
    public static final int PRICE = 25; //gems
    private static final String DIR = "emerald_sleeves/";

    /** One sleeve. */
    public static final class Sleeve {
        public final String id, name;
        private Texture texture;
        private TextureRegion region;
        private boolean tried;

        Sleeve(final String id, final String name) {
            this.id = id;
            this.name = name;
        }

        /** The picture, or null when it isn't there. */
        public TextureRegion picture() {
            if (!tried) {
                tried = true;
                try {
                    final FileHandle f = Gdx.files.absolute(ForgeConstants.RES_DIR + DIR + "sleeves/" + id + ".png");
                    if (f.exists()) {
                        texture = new Texture(f, true);
                        texture.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear);
                        region = new TextureRegion(texture);
                    }
                } catch (final Exception e) {
                    e.printStackTrace();
                }
            }
            return region;
        }

        void unload() {
            if (texture != null) {
                texture.dispose();
                texture = null;
            }
            region = null;
            tried = false;
        }
    }

    private static Map<String, Sleeve> sleeves;
    private static final Set<String> owned = new LinkedHashSet<>();
    private static String equipped = "";

    private EmeraldSleeves() { }

    private static void loadCatalog() {
        if (sleeves != null) {
            return;
        }
        sleeves = new LinkedHashMap<>();
        try {
            final FileHandle f = Gdx.files.absolute(ForgeConstants.RES_DIR + DIR + "catalog.txt");
            if (!f.exists()) {
                return;
            }
            for (final String line : f.readString("UTF-8").split("\n")) {
                final String[] p = line.trim().split("\\|");
                if (p.length >= 3 && "sleeve".equals(p[0])) {
                    sleeves.put(p[1], new Sleeve(p[1], p[2]));
                }
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    public static List<Sleeve> all() {
        loadCatalog();
        return new ArrayList<>(sleeves.values());
    }

    public static Sleeve get(final String id) {
        loadCatalog();
        return id == null || id.isEmpty() ? null : sleeves.get(id);
    }

    public static boolean owns(final String id) {
        return owned.contains(id);
    }

    public static int ownedCount() {
        int n = 0;
        for (final Sleeve s : all()) {
            if (owned.contains(s.id)) {
                n++;
            }
        }
        return n;
    }

    /** The sleeve in use, or null for Forge's own card backs. */
    public static Sleeve equipped() {
        return owned.contains(equipped) ? get(equipped) : null;
    }

    /** Id of the sleeve in use ("" for none), as sent to the other phone in duels. */
    public static String equippedId() {
        final Sleeve s = equipped();
        return s == null ? "" : s.id;
    }

    /** Uses an owned sleeve; using the one already in use takes it off. */
    public static void toggleEquip(final Sleeve s) {
        if (s == null || !owned.contains(s.id)) {
            return;
        }
        equipped = s.id.equals(equipped) ? "" : s.id;
    }

    /** Buys a sleeve for {@link #PRICE} gems and puts it on. @return whether it was bought */
    public static boolean buy(final Sleeve s) {
        if (s == null || owned.contains(s.id)) {
            return false;
        }
        if (!EmeraldAccount.spend(PRICE)) {
            return false;
        }
        owned.add(s.id);
        equipped = s.id;
        EmeraldDaily.onEmoteShopPurchase();
        return true;
    }

    /** Gives a random sleeve not owned yet (a level reward). @return its name, or null when all are owned */
    static String giveRandom() {
        final List<Sleeve> missing = new ArrayList<>();
        for (final Sleeve s : all()) {
            if (!owned.contains(s.id)) {
                missing.add(s);
            }
        }
        if (missing.isEmpty()) {
            return null;
        }
        final Sleeve s = missing.get(new java.util.Random().nextInt(missing.size()));
        owned.add(s.id);
        return s.name;
    }

    /** Frees loaded pictures except the ones in keep, the one in use and theirs (keepAlso). */
    public static void unloadExcept(final Set<String> keep, final String keepAlso) {
        if (sleeves == null) {
            return;
        }
        for (final Sleeve s : sleeves.values()) {
            if (!s.id.equals(equipped) && !s.id.equals(keepAlso) && (keep == null || !keep.contains(s.id))) {
                s.unload();
            }
        }
    }

    // ---- save file ----

    public static void clear() {
        owned.clear();
        equipped = "";
    }

    public static void save(final SaveFileData data) {
        data.storeObject("emeraldSleeves", owned.toArray(new String[0]));
        data.store("emeraldSleeve", equipped);
    }

    public static void load(final SaveFileData data) {
        clear();
        try {
            if (data.containsKey("emeraldSleeves")) {
                Collections.addAll(owned, (String[]) data.readObject("emeraldSleeves"));
            }
            if (data.containsKey("emeraldSleeve")) {
                equipped = data.readString("emeraldSleeve");
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }
}
