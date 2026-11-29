package forge.gamemodes.net;

/**
 * Emerald's Forge: hooks from the shared game code into the Adventure Duel mode (which lives in the
 * mobile module). Used to void the coin reward when someone quits a duel.
 */
public final class EmeraldDuelHooks {
    /** Runs when a player on this device concedes (from the game menu or the back button). */
    public static volatile Runnable onLocalConcede;

    private EmeraldDuelHooks() {
    }

    public static void conceded() {
        final Runnable r = onLocalConcede;
        if (r != null) {
            try {
                r.run();
            } catch (final Exception e) {
                e.printStackTrace();
            }
        }
    }
}
