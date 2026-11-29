package forge.sound;

import java.io.File;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public enum MusicPlaylist {
    BLACK       ("emerald_black/"), //Emerald's Forge: its own black-zone overworld music (adventure/common/music/emerald_black)
    BLUE        ("emerald_blue/"), //Emerald's Forge: its own blue-zone overworld music (adventure/common/music/emerald_blue)
    RED         ("red/"),
    GREEN       ("emerald_green/"), //Emerald's Forge: its own green-zone overworld music (adventure/common/music/emerald_green)
    WHITE       ("white/"),
    COLORLESS   ("emerald_colorless/"), //Emerald's Forge: its own wastes overworld music (adventure/common/music/emerald_colorless)
    CASTLE      ("castle/"),
    CAVE        ("emerald_cave/"), //Emerald's Forge: its own music for exploring caves and dungeons (adventure/common/music/emerald_cave)
    TOWN        ("emerald_town/"), //Emerald's Forge: its own town music (adventure/common/music/emerald_town)
    BOSS        ("emerald_boss/"), //Emerald's Forge: its own boss music (adventure/common/music/emerald_boss); only Adventure uses BOSS
    MENUS       ("menus/"),
    RED_BATTLE  ("emerald_battle_red/"), //Emerald's Forge: battles in the red zone / mountains (adventure/common/music/emerald_battle_red)
    WHITE_BATTLE("emerald_battle_white/"), //Emerald's Forge: battles in the white zone / plains (adventure/common/music/emerald_battle_white)
    BLACK_BATTLE("emerald_battle_black/"), //Emerald's Forge: battles in the black zone / swamps (adventure/common/music/emerald_battle_black)
    GREEN_BATTLE("emerald_battle_green/"), //Emerald's Forge: battles in the green zone / forests (adventure/common/music/emerald_battle_green)
    COLORLESS_BATTLE("emerald_battle_colorless/"), //Emerald's Forge: battles in the colorless wastes (adventure/common/music/emerald_battle_colorless)
    BLUE_BATTLE ("emerald_battle_blue/"), //Emerald's Forge: battles in the blue zone / islands (adventure/common/music/emerald_battle_blue)
    CAVE_BATTLE ("emerald_battle_cave/"), //Emerald's Forge: battles inside caves and dungeons (adventure/common/music/emerald_battle_cave)
    PAUSE       ("emerald_pause/"), //Emerald's Forge: Adventure pause-menu music (adventure/common/music/emerald_pause)
    SHOP        ("emerald_shop/"), //Emerald's Forge: emote shop music (adventure/common/music/emerald_shop)
    DECKBUILDING("emerald_deckbuilding/"), //Emerald's Forge: music while building decks (res/music/emerald_deckbuilding)
    MATCH       ("match/");

    private final String subDir;
    private int mostRecentTrackIdx = -1;
    /** Emerald's Forge: tracks still to play in this round of the shuffle. */
    private final List<Integer> shuffleBag = new ArrayList<>();
    /** Emerald's Forge: the music's own random numbers, so a match's random state can't repeat the same order. */
    private static final Random SHUFFLE = new SecureRandom();
    private File[] filenames;
    private static boolean isInvalidated = false;

    MusicPlaylist(String subDir0) {
        subDir = subDir0;
    }

    public static void invalidateMusicPlaylist() {
        isInvalidated = true;
    }

    public String getSubDir() {
        //Emerald's Forge: Adventure's menu music is its own (adventure/common/music/emerald_adventure_menu);
        //Classic mode keeps res/music/menus
        if (this == MENUS && forge.gui.GuiBase.getAdventureDirectory() != null) {
            return "emerald_adventure_menu/";
        }
        return this.subDir;
    }

    public String getRandomFilename() {
        if (filenames == null || isInvalidated) {
            try {
                File musicDir = SoundSystem.findMusicDirectory(this);
                if(musicDir != null)
                    filenames = musicDir.listFiles(SoundSystem.PLAYABLE_AUDIO);
                else
                    filenames = new File[0];

                if (filenames == null)
                    filenames = new File[0];
            }
            catch (Exception e) {
                e.printStackTrace();
                filenames = new File[0];
            }
            isInvalidated = false;
            shuffleBag.clear();
        }

        if (filenames.length == 0) { return null; }
        else if (filenames.length == 1) {
            mostRecentTrackIdx = 0;
        }
        else {
            //Emerald's Forge: true shuffle. Every track plays once, in random order, before any repeats,
            //and a new round never starts with the track that just ended.
            if (shuffleBag.isEmpty()) {
                for (int i = 0; i < filenames.length; i++)
                    shuffleBag.add(i);
                Collections.shuffle(shuffleBag, SHUFFLE);
                if (shuffleBag.get(0) == mostRecentTrackIdx)
                    Collections.swap(shuffleBag, 0, 1 + SHUFFLE.nextInt(shuffleBag.size() - 1));
            }
            mostRecentTrackIdx = shuffleBag.remove(0);
        }

        return filenames[mostRecentTrackIdx].getPath();
    }
}
