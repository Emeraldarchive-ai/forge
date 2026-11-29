package forge.adventure.util;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.files.FileHandle;
import forge.localinstance.properties.ForgePreferences;
import forge.model.FModel;

import java.util.HashMap;
import java.util.Map;

/**
 * Emerald's Forge sound effects that ship inside the app (assets/emerald/&lt;name&gt;.mp3), played at Forge's
 * sound-effects volume and silent when sound effects are off. The pack-opening sounds were made in code
 * (forge-duel/tools/synth.py).
 */
public final class EmeraldSfx {
    public static final String PACK_RUSTLE = "pack_rustle", PACK_CHARGE = "pack_charge", PACK_BURST = "pack_burst",
            CARD_DEAL = "card_deal", RARE_REVEAL = "rare_reveal", MYTHIC_REVEAL = "mythic_reveal";

    private static final Map<String, Sound> cache = new HashMap<>();

    private EmeraldSfx() { }

    public static void play(final String name) {
        play(name, 1f, 1f);
    }

    /** volume 0-1 on top of the sound-effects setting; pitch 0.5-2. */
    public static void play(final String name, final float volume, final float pitch) {
        try {
            float v = 1f;
            final ForgePreferences prefs = FModel.getPreferences();
            if (prefs != null) {
                if (!prefs.getPrefBoolean(ForgePreferences.FPref.UI_ENABLE_SOUNDS)) {
                    return;
                }
                v = prefs.getPrefInt(ForgePreferences.FPref.UI_VOL_SOUNDS) / 100f;
            }
            v *= volume;
            if (v <= 0f) {
                return;
            }
            Sound s = cache.get(name);
            if (s == null && !cache.containsKey(name)) {
                final FileHandle f = Gdx.files.internal("emerald/" + name + ".mp3");
                s = f.exists() ? Gdx.audio.newSound(f) : null;
                cache.put(name, s);
            }
            if (s != null) {
                s.play(Math.min(1f, v), pitch, 0f);
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }
}
