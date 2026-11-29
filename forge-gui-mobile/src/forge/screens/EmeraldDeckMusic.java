package forge.screens;

import forge.deck.FDeckEditor;
import forge.sound.MusicPlaylist;
import forge.sound.SoundSystem;

/**
 * Emerald's Forge deck-building music: while a deck editor is open (Classic or Adventure), the
 * DECKBUILDING playlist (res/music/emerald_deckbuilding) plays. The music that was playing is shelved
 * and resumes where it left off when the editor closes.
 */
public final class EmeraldDeckMusic {
    private static boolean active;
    private static MusicPlaylist previous;

    private EmeraldDeckMusic() { }

    /** Called whenever Forge switches screens. */
    public static void onScreenChanged(final FScreen screen) {
        if (screen instanceof FDeckEditor) {
            enter();
        } else {
            leave();
        }
    }

    /** A deck editor opened. */
    public static void enter() {
        try {
            final MusicPlaylist current = SoundSystem.instance.getCurrentPlaylist();
            if (active || current == MusicPlaylist.DECKBUILDING) {
                active = true;
                return;
            }
            previous = current;
            active = true;
            SoundSystem.instance.setBackgroundMusic(MusicPlaylist.DECKBUILDING, true);
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    /** The deck editor closed: bring back the music that was playing before. */
    public static void leave() {
        if (!active) {
            return;
        }
        active = false;
        try {
            if (SoundSystem.instance.getCurrentPlaylist() == MusicPlaylist.DECKBUILDING) {
                SoundSystem.instance.setBackgroundMusic(previous); //resumes the shelved track
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
        previous = null;
    }
}
