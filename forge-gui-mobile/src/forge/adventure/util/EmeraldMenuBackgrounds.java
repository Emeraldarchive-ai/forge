package forge.adventure.util;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import forge.adventure.player.AdventurePlayer;
import forge.localinstance.properties.ForgeConstants;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Emerald's Forge menu backgrounds: the moving videos behind the Adventure menu and pause menu. Default ones are free;
 * Shop ones are bought (kept per character, in the save). The player switches any they own on or off; with more than one
 * on, the menu shuffles through them every 5 seconds. Which ones are on is kept for the whole app (the menu shows before
 * a character is loaded), in emerald_menu_backgrounds.txt in the user folder.
 * <p>
 * Files: res/adventure/common/emerald_menu_backgrounds/ with videos/&lt;id&gt;.mp4 (960x540, 10 s, no sound),
 * thumbs/&lt;id&gt;.jpg and catalog.txt ("menubg|id|name|default" or "...|shop").
 */
public final class EmeraldMenuBackgrounds {
    public static final int PRICE = 1000;
    private static final String DIR = ForgeConstants.ADVENTURE_COMMON_DIR + "emerald_menu_backgrounds" + File.separator;
    private static final String ACTIVE_FILE = ForgeConstants.USER_DIR + "emerald_menu_backgrounds.txt";

    /** One menu background. */
    public static final class MenuBackground {
        public final String id, name;
        public final boolean free;
        private Texture thumbTexture;
        private TextureRegion thumb;

        MenuBackground(final String id, final String name, final boolean free) {
            this.id = id;
            this.name = name;
            this.free = free;
        }

        public File video() {
            return new File(DIR + "videos" + File.separator + id + ".mp4");
        }

        /** The still for the Shop, or null when it isn't there. */
        public TextureRegion thumb() {
            if (thumb == null && thumbTexture == null) {
                try {
                    final FileHandle f = Gdx.files.absolute(DIR + "thumbs/" + id + ".jpg");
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

        void unloadThumb() {
            if (thumbTexture != null) {
                thumbTexture.dispose();
                thumbTexture = null;
            }
            thumb = null;
        }
    }

    private static Map<String, MenuBackground> all;
    private static final Set<String> owned = new LinkedHashSet<>(); //bought Shop ones, per character
    private static Set<String> active; //switched on, for the whole app

    private EmeraldMenuBackgrounds() { }

    private static void loadCatalog() {
        if (all != null) {
            return;
        }
        all = new LinkedHashMap<>();
        try {
            final FileHandle f = Gdx.files.absolute(DIR + "catalog.txt");
            if (f.exists()) {
                for (final String line : f.readString("UTF-8").split("\n")) {
                    final String[] p = line.trim().split("\\|");
                    if (p.length >= 4 && "menubg".equals(p[0])) {
                        all.put(p[1], new MenuBackground(p[1], p[2], "default".equals(p[3])));
                    }
                }
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    /** Every menu background: the free ones first, then the Shop ones. */
    public static List<MenuBackground> all() {
        loadCatalog();
        final List<MenuBackground> list = new ArrayList<>();
        for (final MenuBackground b : all.values()) {
            if (b.free) {
                list.add(b);
            }
        }
        for (final MenuBackground b : all.values()) {
            if (!b.free) {
                list.add(b);
            }
        }
        return list;
    }

    public static boolean owns(final MenuBackground b) {
        return b != null && (b.free || owned.contains(b.id));
    }

    public static int ownedCount() {
        int n = 0;
        for (final MenuBackground b : all()) {
            if (owns(b)) {
                n++;
            }
        }
        return n;
    }

    // ---- switched on / off ----

    private static Set<String> active() {
        if (active == null) {
            active = new LinkedHashSet<>();
            boolean read = false;
            try {
                final File f = new File(ACTIVE_FILE);
                if (f.isFile()) {
                    for (final String line : forge.util.FileUtil.readFile(f)) {
                        if (!line.trim().isEmpty()) {
                            active.add(line.trim());
                        }
                    }
                    read = true;
                }
            } catch (final Exception e) {
                e.printStackTrace();
            }
            if (!read) { //first run: every free one on
                for (final MenuBackground b : all()) {
                    if (b.free) {
                        active.add(b.id);
                    }
                }
            }
        }
        return active;
    }

    private static void saveActive() {
        try {
            forge.util.FileUtil.writeFile(ACTIVE_FILE, new ArrayList<>(active()));
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    public static boolean isActive(final MenuBackground b) {
        return b != null && active().contains(b.id);
    }

    public static int activeCount() {
        return activeFiles().size();
    }

    /** Switches an owned background on or off. */
    public static void toggleActive(final MenuBackground b) {
        if (!owns(b)) {
            return;
        }
        if (!active().remove(b.id)) {
            active().add(b.id);
        }
        saveActive();
    }

    /**
     * The videos to shuffle through: the ones switched on that are there. Shop ones count only if this character owns
     * them (when no character is loaded yet, as on the start menu, the last choice is used as it is).
     */
    public static List<File> activeFiles() {
        loadCatalog();
        final boolean checkOwned = EmeraldEmotes.hasPlayer();
        final List<File> files = new ArrayList<>();
        for (final String id : active()) {
            final MenuBackground b = all.get(id);
            if (b == null || checkOwned && !owns(b)) {
                continue;
            }
            final File f = b.video();
            if (f.isFile()) {
                files.add(f);
            }
        }
        return files;
    }

    /** Buys a Shop background and switches it on. @return whether it was bought */
    public static boolean buy(final MenuBackground b) {
        if (b == null || owns(b)) {
            return false;
        }
        final AdventurePlayer p = Current.player();
        if (p == null || p.getGold() < PRICE) {
            return false;
        }
        p.takeGold(PRICE);
        owned.add(b.id);
        active().add(b.id);
        saveActive();
        EmeraldDaily.onEmoteShopPurchase();
        return true;
    }

    /** Frees Shop stills except the ones in keep. */
    public static void unloadExcept(final Set<String> keep) {
        if (all == null) {
            return;
        }
        for (final MenuBackground b : all.values()) {
            if (keep == null || !keep.contains(b.id)) {
                b.unloadThumb();
            }
        }
    }

    // ---- save file ----

    public static void clear() {
        owned.clear();
    }

    public static void save(final SaveFileData data) {
        data.storeObject("emeraldMenuBackgrounds", owned.toArray(new String[0]));
    }

    public static void load(final SaveFileData data) {
        clear();
        try {
            if (data.containsKey("emeraldMenuBackgrounds")) {
                Collections.addAll(owned, (String[]) data.readObject("emeraldMenuBackgrounds"));
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }
}
