package forge.adventure.util;

import forge.localinstance.properties.ForgeConstants;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Properties;

/**
 * Emerald's Forge duel stats: each phone keeps its own record against every opponent it has duelled online
 * (wins, losses, draws and the current streak), in emerald_duel_stats.properties in Forge's user folder.
 * The duel lobby shows the rivalry line; {@code AdventureDuel.onGameFinished} records each finished match.
 */
public final class EmeraldDuelStats {
    private static final String FILE = "emerald_duel_stats.properties";
    private static Properties props;

    private EmeraldDuelStats() { }

    private static File file() {
        return new File(ForgeConstants.USER_DIR, FILE);
    }

    private static synchronized Properties load() {
        if (props == null) {
            props = new Properties();
            final File f = file();
            if (f.exists()) {
                try (InputStream in = new FileInputStream(f)) {
                    props.load(in);
                } catch (final Exception e) {
                    e.printStackTrace();
                }
            }
        }
        return props;
    }

    private static String key(final String opponent) {
        return opponent == null ? "?" : opponent.trim().toLowerCase().replaceAll("[^a-z0-9]+", "_");
    }

    private static int get(final String opponent, final String field) {
        try {
            return Integer.parseInt(load().getProperty(key(opponent) + "." + field, "0"));
        } catch (final NumberFormatException e) {
            return 0;
        }
    }

    /** Records a finished match against this opponent. won: true win, false loss, null draw. */
    public static synchronized void record(final String opponent, final Boolean won) {
        if (opponent == null || opponent.isEmpty()) {
            return;
        }
        final Properties p = load();
        final String k = key(opponent);
        p.setProperty(k + ".name", opponent);
        int streak = get(opponent, "streak");
        if (won == null) {
            p.setProperty(k + ".d", String.valueOf(get(opponent, "d") + 1));
            streak = 0;
        } else if (won) {
            p.setProperty(k + ".w", String.valueOf(get(opponent, "w") + 1));
            streak = streak > 0 ? streak + 1 : 1;
        } else {
            p.setProperty(k + ".l", String.valueOf(get(opponent, "l") + 1));
            streak = streak < 0 ? streak - 1 : -1;
        }
        p.setProperty(k + ".streak", String.valueOf(streak));
        if (streak > getBest()) {
            p.setProperty("_best.streak", String.valueOf(streak)); //best win streak against anyone, for the profile card
        }
        try (OutputStream out = new FileOutputStream(file())) {
            p.store(out, "Emerald's Forge duel stats");
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    private static int getBest() {
        try {
            return Integer.parseInt(load().getProperty("_best.streak", "0"));
        } catch (final NumberFormatException e) {
            return 0;
        }
    }

    /** Duel totals against everyone on this phone: {wins, losses, draws, best win streak}. */
    public static synchronized int[] totals() {
        int w = 0, l = 0, d = 0;
        for (final String key : load().stringPropertyNames()) {
            if (key.startsWith("_")) {
                continue;
            }
            try {
                final int v = Integer.parseInt(load().getProperty(key, "0"));
                if (key.endsWith(".w")) {
                    w += v;
                } else if (key.endsWith(".l")) {
                    l += v;
                } else if (key.endsWith(".d")) {
                    d += v;
                }
            } catch (final NumberFormatException ignored) {
                //a name, not a number
            }
        }
        return new int[] {w, l, d, getBest()};
    }

    /**
     * The rivalry line for the lobby, like "Rivalry vs Sam: 5 W - 3 L | you lead | 2 win streak", or a first-duel
     * line when you haven't played them yet.
     */
    public static String rivalry(final String opponent) {
        if (opponent == null || opponent.isEmpty()) {
            return "";
        }
        final int w = get(opponent, "w"), l = get(opponent, "l"), d = get(opponent, "d"), s = get(opponent, "streak");
        if (w + l + d == 0) {
            return "First duel vs " + opponent + "!";
        }
        final StringBuilder sb = new StringBuilder("Rivalry vs ").append(opponent).append(": ")
                .append(w).append(" W - ").append(l).append(" L");
        if (d > 0) {
            sb.append(" - ").append(d).append(" D");
        }
        sb.append(w > l ? "  |  ★ you lead" : w < l ? "  |  they lead" : "  |  tied");
        if (s >= 2) {
            sb.append("  |  ").append(s).append(" win streak");
        } else if (s <= -2) {
            sb.append("  |  ").append(-s).append(" loss streak");
        }
        return sb.toString();
    }
}
