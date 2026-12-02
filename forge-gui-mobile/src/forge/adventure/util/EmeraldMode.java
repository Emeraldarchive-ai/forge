package forge.adventure.util;

/**
 * Emerald's Forge has two Adventure experiences on one engine:
 * <ul>
 * <li>the original fantasy Adventure (Shandalar and the other planes): gold, town shops, free basic lands;</li>
 * <li>Modern Adventure (the "Modern" plane): dollars and cents, the Store and Packs screens, real TCGplayer
 * prices, sealed products with their real contents, basic lands you have to buy.</li>
 * </ul>
 * Each plane keeps its own saves (Forge stores them per plane), so the two never share a wallet or a collection.
 * The cosmetics account (emotes, sleeves, titles, backgrounds, profile cards, gems) is shared by both.
 */
public final class EmeraldMode {
    private EmeraldMode() { }

    /** The plane folder (res/adventure/Modern) that holds the Modern world. */
    public static final String MODERN_PLANE = "Modern";

    /** True while the Modern world is the plane being played. */
    public static boolean modern() {
        try {
            final String plane = Config.instance().getPlane();
            return plane != null && MODERN_PLANE.equalsIgnoreCase(plane.trim());
        } catch (final RuntimeException e) {
            return false;
        }
    }
}
