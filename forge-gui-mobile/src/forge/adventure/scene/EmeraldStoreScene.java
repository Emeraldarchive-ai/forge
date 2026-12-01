package forge.adventure.scene;

import forge.screens.FScreen;

/** Emerald's Forge: the Store / Packs screen inside Adventure (opened from the HUD's Store button). */
public class EmeraldStoreScene extends ForgeScene {
    private static EmeraldStoreScene object;
    private EmeraldStoreScreen screen;

    public static EmeraldStoreScene instance() {
        if (object == null) {
            object = new EmeraldStoreScene();
        }
        return object;
    }

    /** Opens on the Store tab, or on Packs. */
    public EmeraldStoreScene showing(final boolean packs) {
        ((EmeraldStoreScreen) getScreen()).mode = packs ? EmeraldStoreScreen.Mode.PACKS : EmeraldStoreScreen.Mode.STORE;
        return this;
    }

    @Override
    public FScreen getScreen() {
        if (screen == null) {
            screen = new EmeraldStoreScreen();
        }
        return screen;
    }

    @Override
    public boolean leave() {
        if (screen != null) {
            screen.release();
        }
        forge.Forge.clearCurrentScreen(); //back to drawing the Adventure scenes (rewards, the world)
        return super.leave();
    }
}
