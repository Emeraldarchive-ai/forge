package forge.screens;

import forge.sound.MusicPlaylist;
import forge.sound.SoundSystem;

/**
 * Emerald's Forge Adventure pause-menu music: opening the menu during a game shelves the world music and
 * plays the PAUSE playlist (adventure/common/music/emerald_pause) on the menu and any screen reached from
 * it (settings, save/load). Coming back into the game resumes the world music where it left off.
 */
public final class EmeraldPauseMusic {
    private static boolean active;
    private static MusicPlaylist previous;

    private EmeraldPauseMusic() { }

    /** The pause menu is opening from a running game. */
    public static void pause() {
        try {
            final MusicPlaylist current = SoundSystem.instance.getCurrentPlaylist();
            if (current == MusicPlaylist.PAUSE) {
                active = true;
                return;
            }
            previous = current;
            active = true;
            SoundSystem.instance.setBackgroundMusic(MusicPlaylist.PAUSE, true);
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    /** The game is showing again: bring back the world music. */
    public static void resume() {
        if (!active) {
            return;
        }
        active = false;
        try {
            if (SoundSystem.instance.getCurrentPlaylist() == MusicPlaylist.PAUSE) {
                SoundSystem.instance.setBackgroundMusic(previous); //resumes the shelved track
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
        previous = null;
    }
}
