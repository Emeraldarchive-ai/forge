package forge.adventure.util;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.math.MathUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Emerald's Forge titles and avatar frames. Some are bought in the Shop; others are earned by playing and can
 * never be bought. Owned and equipped ones, and the counters that earn them, are kept in the Adventure save.
 * Frames are drawn in code (a styled ring around the player's picture); titles show on a ribbon across it.
 * In online duels each player's look is sent to the other phone ({@code EmeraldLook}).
 */
public final class EmeraldCosmetics {

    /** What earns a title or frame: a counter reaching a goal. */
    public enum Goal {
        FIGHTS("Win %d Adventure fights"), BOSSES("Defeat %d bosses"), PACKS("Open %d booster packs"),
        QUESTS("Claim %d daily quests"), STREAK("Reach a %d-day login streak"), DUELS("Win %d online duels"),
        EMOTES("Own %d emotes"), CARDS("Collect %d different cards"),
        ZONE_RED("Win %d fights in the red zone"), ZONE_WHITE("Win %d fights in the white zone"),
        ZONE_BLACK("Win %d fights in the black zone"), ZONE_GREEN("Win %d fights in the green zone"),
        ZONE_BLUE("Win %d fights in the blue zone"), ZONE_WASTE("Win %d fights in the wastes"),
        CAVES("Win %d fights in caves or dungeons");

        final String text;

        Goal(final String text) {
            this.text = text;
        }
    }

    /** A title or frame. price > 0: bought; goal != null: earned (never sold). */
    public static final class Item {
        public final String id, name;
        public final boolean frame;
        public final int price;
        public final Goal goal;
        public final int target;
        public final String color; //title colour (Textra hex) or frame style

        Item(final String id, final String name, final boolean frame, final int price, final Goal goal, final int target, final String color) {
            this.id = id;
            this.name = name;
            this.frame = frame;
            this.price = price;
            this.goal = goal;
            this.target = target;
            this.color = color;
        }

        public boolean earned() {
            return goal != null;
        }

        public String goalText() {
            return goal == null ? "" : String.format(goal.text, target);
        }
    }

    private static final Map<String, Item> catalog = new LinkedHashMap<>();

    private static void title(final String id, final String name, final int price, final String color) {
        catalog.put(id, new Item(id, name, false, price, null, 0, color));
    }

    private static void earnedTitle(final String id, final String name, final Goal goal, final int target, final String color) {
        catalog.put(id, new Item(id, name, false, 0, goal, target, color));
    }

    private static void frame(final String id, final String name, final int price, final String style) {
        catalog.put(id, new Item(id, name, true, price, null, 0, style));
    }

    private static void earnedFrame(final String id, final String name, final Goal goal, final int target, final String style) {
        catalog.put(id, new Item(id, name, true, 0, goal, target, style));
    }

    static {
        //titles to buy
        title("t_card_shark", "Card Shark", 20, "#7FD3FF");
        title("t_lucky", "The Lucky", 15, "#7CFF9E");
        title("t_mana_goblin", "Mana Goblin", 15, "#9CFF57");
        title("t_big_brain", "Big Brain", 25, "#FF9EE0");
        title("t_chaos_gremlin", "Chaos Gremlin", 25, "#FF7A45");
        title("t_top_deck_king", "Top Deck King", 30, "#FFD966");
        title("t_unbothered", "Unbothered", 20, "#C9D6E3");
        title("t_emerald_royalty", "Emerald Royalty", 100, "#3DFFB0");
        title("t_legend", "Legend", 200, "#FFB347");
        //titles to earn
        earnedTitle("t_veteran", "Veteran", Goal.FIGHTS, 100, "#E9FFF5");
        earnedTitle("t_pack_ripper", "Pack Ripper", Goal.PACKS, 10, "#FFD966");
        earnedTitle("t_boss_slayer", "Boss Slayer", Goal.BOSSES, 5, "#FF5A4A");
        earnedTitle("t_questmaster", "Questmaster", Goal.QUESTS, 15, "#7CFFCB");
        earnedTitle("t_faithful", "Faithful", Goal.STREAK, 7, "#A9FFD9");
        earnedTitle("t_duelist", "Duelist", Goal.DUELS, 10, "#FF8C3A");
        earnedTitle("t_emote_lord", "Emote Lord", Goal.EMOTES, 50, "#FF9EE0");
        earnedTitle("t_collector", "Collector", Goal.CARDS, 500, "#C9A0FF");
        earnedTitle("t_mountain_king", "Mountain King", Goal.ZONE_RED, 25, "#FF6A4A");
        earnedTitle("t_sun_knight", "Sun Knight", Goal.ZONE_WHITE, 25, "#FFF3C4");
        earnedTitle("t_swamp_lord", "Swamp Lord", Goal.ZONE_BLACK, 25, "#B48CFF");
        earnedTitle("t_forest_warden", "Forest Warden", Goal.ZONE_GREEN, 25, "#6CFF6C");
        earnedTitle("t_tidecaller", "Tidecaller", Goal.ZONE_BLUE, 25, "#5AC8FF");
        earnedTitle("t_wasteland_drifter", "Wasteland Drifter", Goal.ZONE_WASTE, 25, "#D9C7A8");
        earnedTitle("t_deep_delver", "Deep Delver", Goal.CAVES, 25, "#9FB4C7");
        //frames to buy
        frame("f_emerald", "Emerald", 30, "emerald");
        frame("f_frost", "Frost", 40, "frost");
        frame("f_gold", "Gold", 50, "gold");
        frame("f_inferno", "Inferno", 80, "inferno");
        frame("f_void", "Void", 80, "void");
        frame("f_rainbow", "Rainbow", 150, "rainbow");
        //these used to be earned; their goals now earn animated exclusives (EmeraldExclusives), so they're sold
        frame("f_boss_crown", "Boss Crown", 120, "crown");
        frame("f_champion", "Champion", 150, "champion");
        frame("f_pack_master", "Pack Master", 100, "packmaster");
        frame("f_devotee", "Devotee", 100, "devotee");
        frame("f_prism", "Collector's Prism", 200, "prism");
    }

    private static final Set<String> owned = new LinkedHashSet<>();
    private static final Map<String, Integer> counters = new HashMap<>();
    private static String equippedTitle = "", equippedFrame = "";

    private EmeraldCosmetics() { }

    // ---- catalog ----

    public static List<Item> titles() {
        final List<Item> list = new ArrayList<>();
        for (final Item i : catalog.values()) {
            if (!i.frame) {
                list.add(i);
            }
        }
        return list;
    }

    /** The drawn frames (not the animated ones, which the Shop pages through separately). */
    public static List<Item> frames() {
        final List<Item> list = new ArrayList<>();
        for (final Item i : catalog.values()) {
            if (i.frame && !isAnim(i.color)) {
                list.add(i);
            }
        }
        return list;
    }

    // ---- animated frames: art in res/emerald_avatars/frames, sold like the other frames ----

    public static final int ANIM_FRAME_PRICE = 20; //gems
    private static final String ANIM = "anim:";
    /** Animated frames are Steam-style: a 224 px frame around a 184 px picture. */
    public static final float ANIM_PAD = 20f / 184f;
    private static boolean animLoaded;

    private static void loadAnimFrames() {
        if (animLoaded) {
            return;
        }
        animLoaded = true;
        for (final EmeraldAvatars.Avatar a : EmeraldAvatars.allFrameSheets()) {
            final EmeraldExclusives.Reward r = EmeraldExclusives.of(EmeraldExclusives.Kind.FRAME, a.id);
            catalog.put(a.id, r == null ? new Item(a.id, a.name, true, ANIM_FRAME_PRICE, null, 0, ANIM + a.id)
                    : new Item(a.id, a.name, true, 0, r.goal, r.target, ANIM + a.id)); //earned only
        }
    }

    public static boolean isAnim(final String style) {
        return style != null && style.startsWith(ANIM);
    }

    /** The animated frames, in catalog order. */
    public static List<Item> animFrames() {
        loadAnimFrames();
        final List<Item> list = new ArrayList<>();
        for (final Item i : catalog.values()) {
            if (i.frame && isAnim(i.color)) {
                list.add(i);
            }
        }
        return list;
    }

    /** The picture of an animated frame style at the given time, or null when the style isn't animated. */
    public static com.badlogic.gdx.graphics.g2d.TextureRegion animFrame(final String style, final float time) {
        if (!isAnim(style)) {
            return null;
        }
        final EmeraldAvatars.Avatar a = EmeraldAvatars.frameSheet(style.substring(ANIM.length()));
        return a == null ? null : a.frame(time);
    }

    /** Sheet id of the animated frame being worn, or "" (so the Shop doesn't free it). */
    public static String equippedAnimFrameId() {
        final Item f = equippedFrame();
        return f != null && isAnim(f.color) ? f.color.substring(ANIM.length()) : "";
    }

    public static Item item(final String id) {
        if (id != null && id.startsWith("fr_")) {
            loadAnimFrames();
        }
        return id == null ? null : catalog.get(id);
    }

    /** How many titles (or frames) the player owns. */
    public static int ownedCount(final boolean frames) {
        loadAnimFrames();
        int n = 0;
        for (final String id : owned) {
            final Item i = catalog.get(id);
            if (i != null && i.frame == frames) {
                n++;
            }
        }
        return n;
    }

    public static boolean owns(final String id) {
        return owned.contains(id);
    }

    public static Item equippedTitle() {
        return owns(equippedTitle) ? item(equippedTitle) : null;
    }

    public static Item equippedFrame() {
        return owns(equippedFrame) ? item(equippedFrame) : null;
    }

    /** Equips an owned title or frame; equipping the one already worn takes it off. */
    public static void toggleEquip(final Item i) {
        if (i == null || !owns(i.id)) {
            return;
        }
        if (i.frame) {
            equippedFrame = i.id.equals(equippedFrame) ? "" : i.id;
        } else {
            equippedTitle = i.id.equals(equippedTitle) ? "" : i.id;
        }
    }

    /** Buys a shop title or frame. Earned ones can't be bought. @return whether it was bought */
    public static boolean buy(final Item i) {
        if (i == null || i.earned() || owns(i.id) || !EmeraldAccount.spend(i.price)) {
            return false;
        }
        owned.add(i.id);
        return true;
    }

    /** Gives a random Shop title not owned yet (a level reward). @return its name, or null when all are owned */
    static String giveRandomTitle() {
        final List<Item> missing = new ArrayList<>();
        for (final Item i : titles()) {
            if (!i.earned() && !owned.contains(i.id)) {
                missing.add(i);
            }
        }
        if (missing.isEmpty()) {
            return null;
        }
        final Item i = missing.get(new java.util.Random().nextInt(missing.size()));
        owned.add(i.id);
        return i.name;
    }

    // ---- earning ----

    /** How far along an earned item's goal the player is. */
    public static int progress(final Goal g) {
        switch (g) {
            case DUELS: return totalDuelWins();
            case EMOTES: return EmeraldEmotes.ownedEmotes().size();
            case CARDS: return differentCards();
            case STREAK: return Math.max(counter("bestStreak"), EmeraldDaily.loginStreak());
            default: return counter(g.name());
        }
    }

    private static int totalDuelWins() {
        return counter("DUELS");
    }

    private static int differentCards() {
        try {
            final Set<String> names = new java.util.HashSet<>();
            for (final Map.Entry<forge.item.PaperCard, Integer> e : Current.player().getCollectionCards(true)) {
                names.add(e.getKey().getName());
            }
            return names.size();
        } catch (final Exception e) {
            return 0;
        }
    }

    private static int counter(final String key) {
        final Integer v = counters.get(key);
        return v == null ? 0 : v;
    }

    /** Adds to a counter and unlocks anything it earns. */
    public static void count(final Goal g) {
        if (!EmeraldEmotes.hasPlayer()) {
            return;
        }
        counters.merge(g.name(), 1, Integer::sum);
        checkUnlocks();
    }

    public static void noteStreak(final int streak) {
        counters.merge("bestStreak", streak, Math::max);
        checkUnlocks();
    }

    /** Unlocks every earned title or frame whose goal is met. @return the names unlocked now */
    public static List<String> checkUnlocks() {
        final List<String> unlocked = new ArrayList<>();
        if (!EmeraldEmotes.hasPlayer()) {
            return unlocked;
        }
        loadAnimFrames(); //so earned animated frames are checked too
        for (final Item i : catalog.values()) {
            if (i.earned() && !owns(i.id) && progress(i.goal) >= i.target) {
                owned.add(i.id);
                unlocked.add((i.frame ? "frame " : "title ") + i.name);
            }
        }
        unlocked.addAll(EmeraldExclusives.checkUnlocks()); //exclusive emotes, sounds and avatars
        for (final String u : unlocked) {
            try {
                forge.adventure.stage.GameHUD.getInstance().addNotification("Unlocked the " + u + "! It's yours in the Shop.");
            } catch (final Exception ignored) {
                //not in the world right now
            }
        }
        for (final String b : EmeraldBackgrounds.checkUnlocks()) { //a free background every 10 wins
            try {
                forge.adventure.stage.GameHUD.getInstance().addNotification("Unlocked " + b + " for your wins! Use it in the Shop's Backgrounds tab.");
            } catch (final Exception ignored) {
                //not in the world right now
            }
        }
        return unlocked;
    }

    // ---- save file ----

    public static void clear() {
        owned.clear();
        counters.clear();
        equippedTitle = "";
        equippedFrame = "";
    }

    public static void save(final SaveFileData data) {
        data.storeObject("emeraldCosmetics", owned.toArray(new String[0]));
        final List<String> list = new ArrayList<>();
        for (final Map.Entry<String, Integer> e : counters.entrySet()) {
            list.add(e.getKey() + "=" + e.getValue());
        }
        data.storeObject("emeraldCounters", list.toArray(new String[0]));
        data.store("emeraldTitle", equippedTitle);
        data.store("emeraldFrame", equippedFrame);
    }

    public static void load(final SaveFileData data) {
        clear();
        try {
            if (data.containsKey("emeraldCosmetics")) {
                Collections.addAll(owned, (String[]) data.readObject("emeraldCosmetics"));
            }
            if (data.containsKey("emeraldCounters")) {
                for (final String s : (String[]) data.readObject("emeraldCounters")) {
                    final int k = s.indexOf('=');
                    if (k > 0) {
                        counters.put(s.substring(0, k), Integer.parseInt(s.substring(k + 1)));
                    }
                }
            }
            if (data.containsKey("emeraldTitle")) {
                equippedTitle = data.readString("emeraldTitle");
            }
            if (data.containsKey("emeraldFrame")) {
                equippedFrame = data.readString("emeraldFrame");
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    // ---- frame art, drawn in code ----

    private static final Map<String, Texture[]> frameTextures = new HashMap<>();

    /** Animation frames of a frame style (rainbow cycles 8 hue steps, the rest have one). */
    public static Texture frameTexture(final String style, final float time) {
        Texture[] t = frameTextures.get(style);
        if (t == null) {
            final int steps = "rainbow".equals(style) || "prism".equals(style) ? 8 : 1;
            t = new Texture[steps];
            for (int i = 0; i < steps; i++) {
                t[i] = paint(style, i / (float) steps);
            }
            frameTextures.put(style, t);
        }
        return t[t.length == 1 ? 0 : (int) (time * 6f) % t.length];
    }

    /** The glow colour pulsing behind a frame, or null for none. */
    public static Color glowColor(final String style) {
        if (style == null || isAnim(style)) {
            return null;
        }
        switch (style) {
            case "inferno": return new Color(1f, 0.4f, 0.1f, 1f);
            case "void": return new Color(0.6f, 0.2f, 1f, 1f);
            case "champion": return new Color(1f, 0.25f, 0.2f, 1f);
            case "crown": return new Color(1f, 0.82f, 0.3f, 1f);
            case "rainbow":
            case "prism": return new Color(1f, 1f, 1f, 1f);
            case "emerald": return new Color(0.3f, 1f, 0.6f, 1f);
            default: return null;
        }
    }

    /** Frames extend past the picture by this fraction of its size on every side (crowns more on top). */
    public static final float FRAME_PAD = 0.12f;

    private static Texture paint(final String style, final float phase) {
        final int n = 160;
        final Pixmap p = new Pixmap(n, n, Pixmap.Format.RGBA8888);
        final boolean crown = "crown".equals(style);
        final float inner = crown ? 0.62f : 0.70f, outer = crown ? 0.82f : 0.96f; //square ring between these (-1..1 units)
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                final float u = (x + 0.5f) / n * 2f - 1f, v = (y + 0.5f) / n * 2f - 1f;
                final float d = Math.max(Math.abs(u), Math.abs(v)); //square distance
                //the crown: five gold points rising above the top edge
                final boolean crownSpike = crown && v < -outer && Math.abs(u) < outer
                        && Math.abs(((u + outer) / (2f * outer) * 5f) % 1f - 0.5f) < (v + 1f) / (1f - outer) * 0.5f;
                if ((d < inner || d > outer) && !crownSpike) {
                    continue;
                }
                final float across = MathUtils.clamp((d - inner) / (outer - inner), 0f, 1f); //0 inner edge, 1 outer
                final float bevel = 1f - Math.abs(across - 0.45f) * 1.4f;
                final double ang = Math.atan2(v, u);
                float r, g, b, a = 1f;
                switch (style) {
                    case "gold":
                    case "crown":
                        r = 0.75f + 0.25f * bevel; g = 0.55f + 0.3f * bevel; b = 0.15f + 0.2f * bevel;
                        break;
                    case "frost":
                        r = 0.65f + 0.35f * bevel; g = 0.85f + 0.15f * bevel; b = 1f;
                        if (((x * 7 + y * 13) % 23) == 0) { r = g = b = 1f; }
                        break;
                    case "inferno":
                        r = 1f; g = 0.25f + 0.5f * (1f - across) * bevel; b = 0.05f;
                        break;
                    case "void":
                        final float swirl = 0.5f + 0.5f * (float) Math.sin(ang * 5 + across * 6);
                        r = 0.25f + 0.35f * swirl; g = 0.05f; b = 0.45f + 0.45f * swirl;
                        break;
                    case "rainbow":
                    case "prism": {
                        final float hue = (float) ((ang / (Math.PI * 2) + 1.0 + phase) % 1.0);
                        final Color c = new Color().fromHsv(hue * 360f, "prism".equals(style) ? 0.45f : 0.85f, 0.7f + 0.3f * bevel);
                        r = c.r; g = c.g; b = c.b;
                        break;
                    }
                    case "champion": {
                        final boolean trim = across < 0.15f || across > 0.85f;
                        r = trim ? 1f : 0.65f + 0.3f * bevel; g = trim ? 0.8f : 0.08f; b = trim ? 0.3f : 0.1f;
                        break;
                    }
                    case "packmaster": {
                        final boolean stripe = ((int) ((u + v + 2f) * 8f)) % 2 == 0;
                        r = stripe ? 0.95f : 0.1f; g = stripe ? 0.78f : 0.7f; b = stripe ? 0.25f : 0.45f;
                        r *= 0.7f + 0.3f * bevel; g *= 0.7f + 0.3f * bevel; b *= 0.7f + 0.3f * bevel;
                        break;
                    }
                    case "devotee": {
                        r = 0.1f; g = 0.6f + 0.3f * bevel; b = 0.6f + 0.3f * bevel;
                        if (((x * 31 + y * 17) % 41) == 0) { r = 1f; g = 1f; b = 0.8f; }
                        break;
                    }
                    default: //emerald
                        r = 0.1f + 0.25f * bevel; g = 0.6f + 0.4f * bevel; b = 0.35f + 0.3f * bevel;
                        break;
                }
                if (crownSpike && d > outer) { //bright gold points, a red jewel on each tip
                    r = 1f; g = 0.82f; b = 0.3f;
                    if (v < -0.95f) {
                        r = 1f; g = 0.2f; b = 0.25f;
                    }
                } else if (across < 0.06f || across > 0.94f) { //dark edge lines
                    r *= 0.4f; g *= 0.4f; b *= 0.4f;
                }
                p.drawPixel(x, y, Color.rgba8888(MathUtils.clamp(r, 0f, 1f), MathUtils.clamp(g, 0f, 1f), MathUtils.clamp(b, 0f, 1f), a));
            }
        }
        final Texture t = new Texture(p);
        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        p.dispose();
        return t;
    }

    /** Textra colour code for a title, like "[#FFD966]". */
    public static String titleColor(final Item i) {
        return "[" + (i == null ? "#FFFFFF" : i.color) + "]";
    }

    /** The look sent to the other phone in duels: "frameStyle|titleName|#color" (empty parts when none). */
    public static String lookString() {
        final Item f = equippedFrame(), t = equippedTitle();
        return (f == null ? "" : f.color) + "|" + (t == null ? "" : t.name.replace("|", " ")) + "|" + (t == null ? "" : t.color)
                + "|" + EmeraldAvatars.equippedId() + "|" + EmeraldProfile.encode(EmeraldProfile.mine())
                + "|" + EmeraldSleeves.equippedId(); //added in V.10; older versions read only the first 5 parts
    }
}
