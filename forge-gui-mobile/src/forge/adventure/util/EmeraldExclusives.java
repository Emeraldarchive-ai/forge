package forge.adventure.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Emerald's Forge exclusives: emotes, sounds, avatars and animated frames that can't be bought, only earned by
 * playing (the same goals as earned titles). The Shop shows them first, with a star and their goal; reaching the
 * goal unlocks them with a notification. Earned frames live in {@link EmeraldCosmetics} (they're frames); the
 * rest are granted into {@link EmeraldEmotes} and {@link EmeraldAvatars}.
 */
public final class EmeraldExclusives {

    public enum Kind { EMOTE, SOUND, AVATAR, FRAME }

    public static final class Reward {
        public final Kind kind;
        public final String id;
        public final EmeraldCosmetics.Goal goal;
        public final int target;

        Reward(final Kind kind, final String id, final EmeraldCosmetics.Goal goal, final int target) {
            this.kind = kind;
            this.id = id;
            this.goal = goal;
            this.target = target;
        }

        public String goalText() {
            return String.format(goal.text, target);
        }

        public int progress() {
            return Math.min(EmeraldCosmetics.progress(goal), target);
        }
    }

    private static final Map<String, Reward> rewards = new LinkedHashMap<>();

    private static void add(final Kind kind, final String id, final EmeraldCosmetics.Goal goal, final int target) {
        rewards.put(kind + ":" + id, new Reward(kind, id, goal, target));
    }

    static {
        //avatars
        add(Kind.AVATAR, "av_896b58afcadec32c43592701b6353d2ef666e169", EmeraldCosmetics.Goal.BOSSES, 10); //Inferno Knight
        add(Kind.AVATAR, "av_65da92f5f8236753459292855e3f2a9fd9e6ea71", EmeraldCosmetics.Goal.DUELS, 25); //Storm Dragon
        add(Kind.AVATAR, "av_658d7a42b02f59a94b0ea2a97ee46b4323b66c78", EmeraldCosmetics.Goal.CAVES, 50); //Plague Doctor
        add(Kind.AVATAR, "av_a838f42682174acb36258c50ba423e705308a8a4", EmeraldCosmetics.Goal.ZONE_BLACK, 50); //Lich King
        add(Kind.AVATAR, "av_b2923198b1f4da21ac85d840f58df7456254c585", EmeraldCosmetics.Goal.ZONE_BLUE, 50); //The Old One
        add(Kind.AVATAR, "av_650ec7eb7a4d13638c5357b562ac519ebe5af961", EmeraldCosmetics.Goal.CARDS, 1000); //Event Horizon
        //animated frames (the goals the old drawn earned frames had, plus three zones)
        add(Kind.FRAME, "fr_cb31a11d998a5e53b35fb802a839eab6745f83aa", EmeraldCosmetics.Goal.BOSSES, 10); //Boss Throne
        add(Kind.FRAME, "fr_beaee5e90d93bfafa5f5f55acb23abfd28ad180c", EmeraldCosmetics.Goal.DUELS, 25); //Champion's Blaze
        add(Kind.FRAME, "fr_2a5d8ec3799257e31041791d4e8f6b8de9f47abb", EmeraldCosmetics.Goal.PACKS, 50); //Starlight
        add(Kind.FRAME, "fr_1b8423b15f6dcae14df12eed0f63f0916a8e257b", EmeraldCosmetics.Goal.QUESTS, 30); //Devoted Gold
        add(Kind.FRAME, "fr_ff0e949ff66f2208a005ed51244ad145f0b68904", EmeraldCosmetics.Goal.CARDS, 1000); //Prismatic
        add(Kind.FRAME, "fr_ec33956c92fc0c71ed29e1ae7e09630a604ce6d0", EmeraldCosmetics.Goal.ZONE_GREEN, 50); //Toxic Works
        add(Kind.FRAME, "fr_c30260bb120bf1379f075802653c8eb86da7a7e9", EmeraldCosmetics.Goal.ZONE_RED, 50); //Dragon Hoard
        add(Kind.FRAME, "fr_fa436a2fe1eed769337795b27e30c4581627a36b", EmeraldCosmetics.Goal.ZONE_WHITE, 50); //Thunderclap
        //emotes
        add(Kind.EMOTE, "em_bc17bf51da51caf7c402f9ac1063f334a1bb2024", EmeraldCosmetics.Goal.FIGHTS, 250); //Nuke
        add(Kind.EMOTE, "em_bb0f61fedbaa52bfcea86ca1a6ca35d114c01a50", EmeraldCosmetics.Goal.STREAK, 14); //Diamond
        add(Kind.EMOTE, "em_627bc54e4e83f41fb71ee4e04982d71a31816fc7", EmeraldCosmetics.Goal.PACKS, 25); //Lucky Coins
        add(Kind.EMOTE, "em_8095e6f89e38b7f25fd9c79b25e1364cfc32d104", EmeraldCosmetics.Goal.QUESTS, 50); //Stacks
        add(Kind.EMOTE, "em_c6eca283f046211ce26719d72961414a0542ad05", EmeraldCosmetics.Goal.EMOTES, 100); //Cosmic Cat
        add(Kind.EMOTE, "em_d709733e175c5bcbe730a33626cf2dc9ee1e731c", EmeraldCosmetics.Goal.ZONE_WASTE, 50); //All-Seeing Eye
        //sounds
        add(Kind.SOUND, "x_files_theme_song", EmeraldCosmetics.Goal.BOSSES, 25);
        add(Kind.SOUND, "spiderman_meme_song", EmeraldCosmetics.Goal.DUELS, 50);
        add(Kind.SOUND, "sad_violin", EmeraldCosmetics.Goal.FIGHTS, 500);
        add(Kind.SOUND, "minecraft_eerie_noise", EmeraldCosmetics.Goal.CAVES, 100);
        add(Kind.SOUND, "metal_pipe", EmeraldCosmetics.Goal.STREAK, 30);
    }

    private EmeraldExclusives() { }

    /** The reward for this item, or null when it's a normal Shop item. */
    public static Reward of(final Kind kind, final String id) {
        return id == null ? null : rewards.get(kind + ":" + id);
    }

    public static boolean isExclusive(final Kind kind, final String id) {
        return of(kind, id) != null;
    }

    public static List<Reward> all() {
        return new ArrayList<>(rewards.values());
    }

    /** "Defeat 10 bosses (3/10)" for the Shop. */
    public static String goalLine(final Reward r) {
        return r.goalText() + " (" + r.progress() + "/" + r.target + ")";
    }

    /**
     * Unlocks the exclusive emotes, sounds and avatars whose goals are reached (frames are unlocked by
     * EmeraldCosmetics). @return what was unlocked, like "emote Nuke"
     */
    static List<String> checkUnlocks() {
        final List<String> unlocked = new ArrayList<>();
        for (final Reward r : rewards.values()) {
            if (EmeraldCosmetics.progress(r.goal) < r.target) {
                continue;
            }
            switch (r.kind) {
                case EMOTE:
                    if (EmeraldEmotes.grantEmote(r.id)) {
                        unlocked.add("emote " + EmeraldEmotes.emote(r.id).name);
                    }
                    break;
                case SOUND:
                    if (EmeraldEmotes.grantSound(r.id)) {
                        unlocked.add("sound " + EmeraldEmotes.sound(r.id).name);
                    }
                    break;
                case AVATAR:
                    if (EmeraldAvatars.grant(r.id)) {
                        unlocked.add("avatar " + EmeraldAvatars.get(r.id).name);
                    }
                    break;
                default:
                    break;
            }
        }
        return unlocked;
    }
}
