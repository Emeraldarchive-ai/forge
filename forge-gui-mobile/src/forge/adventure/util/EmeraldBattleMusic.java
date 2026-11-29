package forge.adventure.util;

import forge.adventure.scene.GameScene;
import forge.adventure.stage.MapStage;
import forge.sound.MusicPlaylist;

/**
 * Emerald's Forge zone battle music: a fight on the overworld plays the battle playlist of the zone the
 * player is standing in (red zone / mountains: RED_BATTLE, emerald_battle_red; white zone / plains: WHITE_BATTLE,
 * emerald_battle_white; black zone / swamps: BLACK_BATTLE, emerald_battle_black;
 * green zone / forests: GREEN_BATTLE, emerald_battle_green;
 * colorless wastes ("waste"): COLORLESS_BATTLE, emerald_battle_colorless;
 * blue zone / islands: BLUE_BATTLE, emerald_battle_blue; all under adventure/common/music).
 * Fights inside caves and dungeons play CAVE_BATTLE (emerald_battle_cave). Fights in towns and castles, and boss
 * fights (BOSS, emerald_boss), don't use this.
 * To give another zone battle music, add its playlist to MusicPlaylist and a case below.
 */
public final class EmeraldBattleMusic {
    private EmeraldBattleMusic() { }

    /** The battle playlist for where the player is now, or fallback. */
    public static MusicPlaylist forCurrentZone(final MusicPlaylist fallback) {
        try {
            if (MapStage.getInstance().isInMap()) {
                //inside a place: caves and dungeons (side-boss lairs too) have their own fight music
                switch (GameScene.instance().getAdventurePlayerLocation(false, false)) {
                    case "dungeon":
                    case "cave":
                    case "sidebosseasy":
                    case "sidebossmoderate":
                    case "sidebosshard":
                        return MusicPlaylist.CAVE_BATTLE;
                    default:
                        return fallback; //towns, castles and other places
                }
            }
            final String zone = GameScene.instance().getAdventurePlayerLocation(false, true);
            if ("red".equals(zone)) {
                return MusicPlaylist.RED_BATTLE;
            }
            if ("white".equals(zone)) {
                return MusicPlaylist.WHITE_BATTLE;
            }
            if ("black".equals(zone)) {
                return MusicPlaylist.BLACK_BATTLE;
            }
            if ("green".equals(zone)) {
                return MusicPlaylist.GREEN_BATTLE;
            }
            if ("waste".equals(zone)) {
                return MusicPlaylist.COLORLESS_BATTLE;
            }
            if ("blue".equals(zone)) {
                return MusicPlaylist.BLUE_BATTLE;
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
        return fallback;
    }
}
