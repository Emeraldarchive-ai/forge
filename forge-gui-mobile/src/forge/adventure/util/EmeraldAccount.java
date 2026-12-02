package forge.adventure.util;

import com.badlogic.gdx.Gdx;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.world.WorldSave;
import forge.localinstance.properties.ForgeConstants;
import forge.localinstance.properties.ForgePreferences;
import forge.model.FModel;
import forge.player.GamePlayerUtil;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Emerald's Forge user profile: one per phone, shared by every Adventure save (V.12).
 * <ul>
 * <li>Username: chosen the first time you open Adventure, changeable any time; it's your name in duels.</li>
 * <li>Gems: the Shop's money. Earned by playing, levelling up, daily rewards, milestones, or trading gold.</li>
 * <li>Level: XP from fights and daily quests; it never stops going up.</li>
 * <li>Everything bought or earned in the Shop (emotes, avatars, titles, frames, backgrounds, sleeves, menu
 * backgrounds), the daily quests and the counters behind earned items. Items from older saves are merged in
 * when the profile is made and whenever an old save is loaded.</li>
 * </ul>
 */
public final class EmeraldAccount {
    public static final int WIN_GEMS = 10, LOSS_GEMS = 2, BOSS_GEMS = 25;
    public static final int WIN_XP = 100, LOSS_XP = 25, BOSS_XP = 300, QUEST_XP = 50;
    /** Whether the Adventure fight going on now is against a boss (for the rewards on the victory screen). */
    public static volatile boolean pendingBoss;
    public static final int LEVEL_GEMS = 20, GOLD_PER_GEM = 100; //gold; $10 in the Modern world (goldPerGem())
    public static final int NAME_MAX = 16;

    private static final String FILE = "emerald_account.dat";

    //milestones: wins needed -> gems; after the last one, every 100 more wins pays 200
    private static final int[][] MILESTONES = {{1, 50}, {10, 50}, {50, 100}, {100, 200}};

    private static boolean loaded;
    private static String username = "";
    private static int gems, xp, wins, levelsPaid = 1;
    private static final Set<String> milestonesPaid = new LinkedHashSet<>();
    /** The Emerald items, in the same keys the saves use. */
    private static SaveFileData items = new SaveFileData();
    /** Whether the item classes hold this profile's items (so saving them back can't wipe it). */
    private static boolean modulesReady;
    private static boolean writePending;

    private EmeraldAccount() { }

    // ---- the profile ----

    /** Whether the player has made their profile (has a username). */
    public static boolean exists() {
        load();
        return !username.isEmpty();
    }

    public static String username() {
        load();
        return username;
    }

    /** Cleans a typed name. @return the name to use, or "" when nothing usable was typed */
    public static String cleanName(final String typed) {
        if (typed == null) {
            return "";
        }
        String s = typed.replaceAll("[\\p{Cntrl}~|\\[\\]\\{\\}]", "").replaceAll("\\s+", " ").trim();
        if (s.length() > NAME_MAX) {
            s = s.substring(0, NAME_MAX).trim();
        }
        return s;
    }

    /** Makes the profile or changes its name. The first time, items from every save on the phone come in. */
    public static boolean setUsername(final String typed) {
        load();
        final String name = cleanName(typed);
        if (name.isEmpty()) {
            return false;
        }
        final boolean first = username.isEmpty();
        username = name;
        if (first) {
            importAllSaves();
        }
        applyName();
        write();
        return true;
    }

    /** Uses the username as your name in matches: Adventure fights and online duels. */
    public static void applyName() {
        if (!exists()) {
            return;
        }
        try {
            GamePlayerUtil.getGuiPlayer().setName(username);
            FModel.getPreferences().setPref(ForgePreferences.FPref.PLAYER_NAME, username);
            FModel.getPreferences().save();
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    // ---- gems ----

    public static int gems() {
        load();
        return gems;
    }

    /** Takes gems for a Shop purchase. @return whether there were enough */
    public static boolean spend(final int price) {
        load();
        if (price < 0 || gems < price) {
            return false;
        }
        gems -= price;
        changed(); //written next frame, once the item is in the owned list
        return true;
    }

    public static void addGems(final int n) {
        load();
        gems += Math.max(0, n);
        changed();
    }

    /** What one gem costs in the world being played: 100 gold, or $10 in the Modern world. */
    public static int goldPerGem() {
        return EmeraldPrices.scaled(GOLD_PER_GEM);
    }

    /** Trades Adventure gold for gems ({@link #GOLD_PER_GEM} gold each, no limit). @return gems got */
    public static int tradeGold(final int wanted) {
        final AdventurePlayer p = Current.player();
        if (p == null || wanted <= 0) {
            return 0;
        }
        final int n = Math.min(wanted, p.getGold() / goldPerGem());
        if (n <= 0) {
            return 0;
        }
        p.takeGold(n * goldPerGem());
        addGems(n);
        return n;
    }

    // ---- level ----

    /** XP needed to go from level to level + 1. */
    public static int xpToNext(final int level) {
        return 500 + 72 * (Math.max(1, level) - 1);
    }

    public static int level() {
        load();
        int level = 1;
        int left = xp;
        while (left >= xpToNext(level)) {
            left -= xpToNext(level);
            level++;
        }
        return level;
    }

    /** XP gained since the current level began. */
    public static int xpIntoLevel() {
        load();
        int level = 1;
        int left = xp;
        while (left >= xpToNext(level)) {
            left -= xpToNext(level);
            level++;
        }
        return left;
    }

    /** Badge colour for a level: bronze, silver, gold, then emerald. */
    public static String levelColor(final int level) {
        return level >= 50 ? "#3DFFB0" : level >= 25 ? "#FFD966" : level >= 10 ? "#D8E2EA" : "#E0A26A";
    }

    /** Adds XP and pays every level reached. @return what the new levels gave, one line each */
    public static List<String> addXp(final int n) {
        load();
        final List<String> news = new ArrayList<>();
        if (n <= 0) {
            return news;
        }
        xp += n;
        final int now = level();
        while (levelsPaid < now) {
            levelsPaid++;
            news.add(levelReward(levelsPaid));
        }
        changed();
        return news;
    }

    /** 20 gems each level; every 10th also a player background, every other 5th a sleeve or a title. */
    private static String levelReward(final int level) {
        gems += LEVEL_GEMS;
        String extra = null;
        try {
            if (modulesReady && level % 10 == 0) {
                extra = EmeraldBackgrounds.giveNext();
                extra = extra == null ? null : "the " + extra + " background";
            } else if (modulesReady && level % 5 == 0) {
                extra = (level / 10) % 2 == 0 ? EmeraldSleeves.giveRandom() : EmeraldCosmetics.giveRandomTitle();
                extra = extra == null ? null : ((level / 10) % 2 == 0 ? "the " + extra + " sleeve" : "the " + extra + " title");
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
        if (extra == null && level % 5 == 0) {
            gems += 50; //owns everything of that kind
            return "Level " + level + "! +" + (LEVEL_GEMS + 50) + " gems";
        }
        return "Level " + level + "! +" + LEVEL_GEMS + " gems" + (extra == null ? "" : " and " + extra);
    }

    // ---- playing ----

    /** An Adventure fight or an online duel ended. @return the lines to show (gems, levels, milestones) */
    public static List<String> onMatchEnd(final boolean won, final boolean boss) {
        load();
        final List<String> news = new ArrayList<>();
        final int g = won ? (boss ? BOSS_GEMS : WIN_GEMS) : LOSS_GEMS;
        final int x = won ? (boss ? BOSS_XP : WIN_XP) : LOSS_XP;
        gems += g;
        news.add("+" + g + " gems, +" + x + " XP");
        if (won) {
            wins++;
            final String m = milestone();
            if (m != null) {
                news.add(m);
            }
        }
        news.addAll(addXp(x));
        changed();
        return news;
    }

    private static String milestone() {
        for (final int[] m : MILESTONES) {
            if (wins == m[0] && milestonesPaid.add("w" + m[0])) {
                gems += m[1];
                return (m[0] == 1 ? "First win" : m[0] + " wins") + "! +" + m[1] + " gems";
            }
        }
        if (wins > 100 && wins % 100 == 0 && milestonesPaid.add("w" + wins)) {
            gems += 200;
            return wins + " wins! +200 gems";
        }
        return null;
    }

    /** Shows the lines as notices over the Adventure map. */
    public static void notify(final List<String> news) {
        if (news == null) {
            return;
        }
        for (final String s : news) {
            try {
                forge.adventure.stage.GameHUD.getInstance().addNotification(s);
            } catch (final Exception ignored) {
                //not in the world right now
            }
        }
    }

    // ---- items: kept here, shared by every save ----

    /** Whether the item classes hold the profile's items. */
    public static boolean itemsReady() {
        return modulesReady;
    }

    /** Fills the item classes with this profile's items (a new character, or the menu before any save loads). */
    public static void applyToModules() {
        load();
        loadModules(items);
        modulesReady = true;
    }

    /** A save was loaded (its items are in the item classes): merge it with the profile, and use the result. */
    public static void mergeLoadedSave() {
        load();
        final SaveFileData merged = merge(items, snapshotModules());
        loadModules(merged);
        items = merged;
        modulesReady = true;
        write();
    }

    /** The item classes changed (bought, equipped, earned): write them to the profile. */
    public static void saveModules() {
        load();
        if (modulesReady) {
            items = snapshotModules();
        }
        write();
    }

    private static void changed() {
        if (writePending) {
            return;
        }
        writePending = true;
        try {
            Gdx.app.postRunnable(() -> {
                writePending = false;
                saveModules();
            });
        } catch (final Exception e) {
            writePending = false;
            saveModules();
        }
    }

    private static SaveFileData snapshotModules() {
        final SaveFileData d = new SaveFileData();
        EmeraldEmotes.save(d);
        EmeraldDaily.save(d);
        EmeraldCosmetics.save(d);
        EmeraldAvatars.save(d);
        EmeraldBackgrounds.save(d);
        EmeraldSleeves.save(d);
        EmeraldMenuBackgrounds.save(d);
        EmeraldCardMusic.save(d);
        return d;
    }

    private static void loadModules(final SaveFileData d) {
        EmeraldEmotes.load(d);
        EmeraldDaily.load(d);
        EmeraldCosmetics.load(d);
        EmeraldAvatars.load(d);
        EmeraldBackgrounds.load(d);
        EmeraldSleeves.load(d);
        EmeraldMenuBackgrounds.load(d);
        EmeraldCardMusic.load(d);
    }

    private static final Set<String> SETS = new LinkedHashSet<>(Arrays.asList("emeraldEmotes", "emeraldEmoteSounds",
            "emeraldEmoteFavorites", "emeraldCosmetics", "emeraldAvatars", "emeraldBackgrounds", "emeraldSleeves",
            "emeraldMenuBackgrounds", "emeraldCardSongs"));
    private static final Set<String> COUNTS = new LinkedHashSet<>(Arrays.asList("emeraldCounters", "emeraldEmoteUse"));
    private static final Set<String> EQUIPPED = new LinkedHashSet<>(Arrays.asList("emeraldTitle", "emeraldFrame",
            "emeraldAvatar", "emeraldBackground", "emeraldSleeve", "emeraldShowcase", "emeraldCardSong"));
    private static final String[] DAILY_STRINGS = {"emeraldQuestDate", "emeraldLoginDate"};

    /** Profile items + one save's items: owned lists joined, counters at their highest, the profile's picks first. */
    static SaveFileData merge(final SaveFileData profile, final SaveFileData save) {
        final SaveFileData out = new SaveFileData();
        for (final String k : SETS) {
            final Set<String> all = new LinkedHashSet<>();
            Collections.addAll(all, strings(profile, k));
            Collections.addAll(all, strings(save, k));
            out.storeObject(k, all.toArray(new String[0]));
        }
        for (final String k : COUNTS) {
            final Map<String, Integer> all = new LinkedHashMap<>();
            for (final SaveFileData d : new SaveFileData[] {profile, save}) {
                for (final String s : strings(d, k)) {
                    final int i = s.lastIndexOf('=');
                    if (i > 0) {
                        try {
                            all.merge(s.substring(0, i), Integer.parseInt(s.substring(i + 1)), Math::max);
                        } catch (final NumberFormatException ignored) {
                            //skip a broken entry
                        }
                    }
                }
            }
            final List<String> list = new ArrayList<>();
            for (final Map.Entry<String, Integer> e : all.entrySet()) {
                list.add(e.getKey() + "=" + e.getValue());
            }
            out.storeObject(k, list.toArray(new String[0]));
        }
        final Map<String, String> pairs = new LinkedHashMap<>();
        for (final SaveFileData d : new SaveFileData[] {save, profile}) { //the profile's choice wins
            for (final String s : strings(d, "emeraldEmotePairs")) {
                final int i = s.indexOf('=');
                if (i > 0) {
                    pairs.put(s.substring(0, i), s.substring(i + 1));
                }
            }
        }
        final List<String> pairList = new ArrayList<>();
        for (final Map.Entry<String, String> e : pairs.entrySet()) {
            pairList.add(e.getKey() + "=" + e.getValue());
        }
        out.storeObject("emeraldEmotePairs", pairList.toArray(new String[0]));
        for (final String k : EQUIPPED) {
            final String p = string(profile, k);
            out.store(k, p.isEmpty() ? string(save, k) : p);
        }
        out.store("emeraldBgWinGrants", Math.max(integer(profile, "emeraldBgWinGrants"), integer(save, "emeraldBgWinGrants")));
        //daily quests and login streak: whichever is more recent
        final SaveFileData daily = latestDay(profile).compareTo(latestDay(save)) >= 0 ? profile : save;
        for (final String k : DAILY_STRINGS) {
            out.store(k, string(daily, k));
        }
        out.storeObject("emeraldQuests", strings(daily, "emeraldQuests"));
        out.store("emeraldLoginStreak", integer(daily, "emeraldLoginStreak"));
        return out;
    }

    private static String latestDay(final SaveFileData d) {
        final String a = string(d, DAILY_STRINGS[0]), b = string(d, DAILY_STRINGS[1]);
        return a.compareTo(b) >= 0 ? a : b;
    }

    private static String[] strings(final SaveFileData d, final String k) {
        try {
            if (d != null && d.containsKey(k)) {
                final Object o = d.readObject(k);
                if (o instanceof String[]) {
                    return (String[]) o;
                }
            }
        } catch (final Exception ignored) {
            //unreadable: treat as empty
        }
        return new String[0];
    }

    private static String string(final SaveFileData d, final String k) {
        try {
            if (d != null && d.containsKey(k)) {
                final String s = d.readString(k);
                return s == null ? "" : s;
            }
        } catch (final Exception ignored) {
            //unreadable: treat as empty
        }
        return "";
    }

    private static int integer(final SaveFileData d, final String k) {
        try {
            if (d != null && d.containsKey(k)) {
                return d.readInt(k);
            }
        } catch (final Exception ignored) {
            //unreadable: treat as 0
        }
        return 0;
    }

    /** Merges the items of every save on the phone into the profile (once, when it's made). */
    private static void importAllSaves() {
        SaveFileData all = items;
        try {
            final File[] files = new File(WorldSave.getSaveDir()).listFiles((dir, name) -> name.endsWith(".sav"));
            if (files != null) {
                for (final File f : files) {
                    try (FileInputStream in = new FileInputStream(f);
                         InflaterInputStream inf = new InflaterInputStream(in);
                         ObjectInputStream ois = new ObjectInputStream(inf)) {
                        ois.readObject(); //header
                        final SaveFileData main = (SaveFileData) ois.readObject();
                        all = merge(all, main.readSubData("player"));
                    } catch (final Exception e) {
                        System.err.println("Emerald profile: could not read items from " + f.getName() + ": " + e);
                    }
                }
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
        items = all;
        loadModules(items);
        modulesReady = true;
    }

    // ---- file ----

    private static File file() {
        return new File(ForgeConstants.USER_DIR, FILE);
    }

    private static synchronized void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        final File f = file();
        if (!f.exists()) {
            return;
        }
        try (FileInputStream in = new FileInputStream(f);
             InflaterInputStream inf = new InflaterInputStream(in);
             ObjectInputStream ois = new ObjectInputStream(inf)) {
            final SaveFileData d = (SaveFileData) ois.readObject();
            username = string(d, "username");
            gems = integer(d, "gems");
            xp = integer(d, "xp");
            wins = integer(d, "wins");
            levelsPaid = Math.max(1, integer(d, "levelsPaid"));
            Collections.addAll(milestonesPaid, strings(d, "milestones"));
            if (d.containsKey("items")) {
                items = d.readSubData("items");
            }
        } catch (final Exception e) {
            System.err.println("Emerald profile: could not read " + f + ": " + e);
        }
    }

    private static synchronized void write() {
        final SaveFileData d = new SaveFileData();
        d.store("username", username);
        d.store("gems", gems);
        d.store("xp", xp);
        d.store("wins", wins);
        d.store("levelsPaid", levelsPaid);
        d.storeObject("milestones", milestonesPaid.toArray(new String[0]));
        d.store("items", items);
        final File f = file();
        final File tmp = new File(f.getPath() + ".tmp");
        try {
            f.getParentFile().mkdirs();
            try (FileOutputStream out = new FileOutputStream(tmp);
                 DeflaterOutputStream def = new DeflaterOutputStream(out);
                 ObjectOutputStream oos = new ObjectOutputStream(def)) {
                oos.writeObject(d);
            }
            if (f.exists() && !f.delete()) {
                System.err.println("Emerald profile: could not replace " + f);
            }
            if (!tmp.renameTo(f)) {
                System.err.println("Emerald profile: could not write " + f);
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }
}
