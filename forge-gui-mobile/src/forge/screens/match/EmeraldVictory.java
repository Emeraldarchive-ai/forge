package forge.screens.match;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.Align;

import forge.Graphics;
import forge.adventure.util.EmeraldEmotes;
import forge.assets.FSkinFont;
import forge.game.GameView;
import forge.game.player.PlayerView;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Emerald's Forge victory and defeat screens: when a game ends, a big animated VICTORY (gold, light rays,
 * rising sparks), DEFEAT (dark red, falling embers) or DRAW (silver) plays over the board for a few seconds
 * before Forge's results box appears. Winning also sends your first pinned emote.
 * Hooks: {@code MatchController.finishGame} calls {@link #show}, {@code MatchScreen.drawOverlay} calls {@link #draw}.
 */
public final class EmeraldVictory {
    public enum Result { VICTORY, DEFEAT, DRAW }

    /** How long the banner plays before the results box comes up, in seconds. */
    public static final float DELAY = 2.6f;
    private static final float LENGTH = 3.4f;
    private static final Color GOLD = new Color(1f, 0.84f, 0.3f, 1f);
    private static final Color RED = new Color(0.85f, 0.14f, 0.12f, 1f);
    private static final Color SILVER = new Color(0.82f, 0.88f, 0.92f, 1f);

    private static Result result;
    private static float start;
    private static Texture rays, soft;
    private static final List<float[]> bits = new ArrayList<>(); //x, y, vx, vy, life

    private EmeraldVictory() { }

    /** Works out whether the local player won this game and starts the banner. */
    public static void show(final GameView game, final Collection<PlayerView> localPlayers) {
        try {
            if (game == null || !game.isGameOver() || localPlayers == null || localPlayers.isEmpty()) {
                return;
            }
            final String winner = game.getWinningPlayerName();
            Result r = Result.DRAW;
            if (winner != null) {
                r = Result.DEFEAT;
                for (final PlayerView p : localPlayers) {
                    if (winner.equals(p.getName())) {
                        r = Result.VICTORY;
                    }
                }
            }
            result = r;
            start = EmeraldEmotes.time();
            bits.clear();
            if (r == Result.VICTORY) {
                EmeraldEmoteMatch.sendCelebration();
            }
            Gdx.graphics.requestRendering();
        } catch (final Exception e) {
            e.printStackTrace();
            result = null;
        }
    }

    public static void reset() {
        result = null;
        bits.clear();
    }

    public static void draw(final Graphics g, final float w, final float h) {
        if (result == null) {
            return;
        }
        final float t = EmeraldEmotes.time() - start;
        if (t > LENGTH) {
            result = null;
            return;
        }
        final float in = MathUtils.clamp(t / 0.35f, 0f, 1f);
        final float out = t > LENGTH - 0.6f ? MathUtils.clamp((LENGTH - t) / 0.6f, 0f, 1f) : 1f;
        final float a = in * out;
        final Color main = result == Result.VICTORY ? GOLD : result == Result.DEFEAT ? RED : SILVER;
        final float cx = w / 2f, cy = h / 2f;
        final float old = g.getfloatAlphaComposite();

        //shade the board: dark for defeat, lighter for victory
        g.fillRect(new Color(0f, 0f, 0f, (result == Result.DEFEAT ? 0.6f : 0.4f) * a), 0, 0, w, h);

        //light behind the word
        g.setAlphaComposite(old * a);
        final float glow = Math.min(w, h) * (result == Result.VICTORY ? 1.5f : 1.0f);
        if (result == Result.VICTORY) {
            g.startRotateTransform(cx, cy, t * 20f);
            g.drawImage(rays(), cx - glow / 2f, cy - glow / 2f, glow, glow);
            g.endTransform();
        }
        g.setAlphaComposite(old * a * 0.8f);
        g.drawImage(soft(), cx - glow * 0.45f, cy - glow * 0.18f, glow * 0.9f, glow * 0.36f);
        g.setAlphaComposite(old);

        //sparks rising for a win, embers falling for a loss
        if (bits.size() < 70 && result != Result.DRAW) {
            for (int i = 0; i < 2; i++) {
                final boolean up = result == Result.VICTORY;
                bits.add(new float[] {MathUtils.random(w), up ? cy - MathUtils.random(h * 0.1f) : 0f,
                        MathUtils.random(-20f, 20f), up ? -MathUtils.random(60f, 160f) : MathUtils.random(30f, 90f), MathUtils.random(1f, 2f)});
            }
        }
        final float dt = Math.min(Gdx.graphics.getDeltaTime(), 0.05f);
        for (int i = bits.size() - 1; i >= 0; i--) {
            final float[] b = bits.get(i);
            b[4] -= dt;
            if (b[4] <= 0) {
                bits.remove(i);
                continue;
            }
            b[0] += b[2] * dt;
            b[1] += b[3] * dt;
            final float s = 6f;
            g.setAlphaComposite(old * a * Math.min(1f, b[4]));
            g.drawImage(soft(), b[0] - s, b[1] - s, s * 2f, s * 2f);
        }
        g.setAlphaComposite(old);

        //the word: drops in with a little bounce
        final String word = result == Result.VICTORY ? "VICTORY" : result == Result.DEFEAT ? "DEFEAT" : "DRAW";
        final FSkinFont font = FSkinFont.get(72);
        final float bounce = t < 0.45f ? (1f - t / 0.45f) * (1f - t / 0.45f) * -h * 0.12f : 0f;
        final float drift = result == Result.DEFEAT ? t * 6f : 0f;
        final float boxH = font.getLineHeight() * 1.2f;
        g.setAlphaComposite(old * a);
        g.drawOutlinedText(word, font, main, Color.BLACK, 0, cy - boxH / 2f + bounce + drift, w, boxH, false, Align.center, true);
        final FSkinFont small = FSkinFont.get(16);
        final String sub = result == Result.VICTORY ? "Well played!" : result == Result.DEFEAT ? "Better luck next time" : "Nobody wins this one";
        g.drawOutlinedText(sub, small, Color.WHITE, Color.BLACK, 0, cy + boxH / 2f + drift, w, small.getLineHeight() * 1.3f, false, Align.center, true);
        g.setAlphaComposite(old);
        Gdx.graphics.requestRendering();
    }

    // ---- textures (white, tinted by drawing them over the coloured scene) ----

    private interface AlphaFn { float alpha(float u, float v); }

    private static Texture make(final int size, final Color tint, final AlphaFn fn) {
        final Pixmap p = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                final float u = (x + 0.5f) / size * 2f - 1f, v = (y + 0.5f) / size * 2f - 1f;
                p.drawPixel(x, y, Color.rgba8888(tint.r, tint.g, tint.b, MathUtils.clamp(fn.alpha(u, v), 0f, 1f)));
            }
        }
        final Texture t = new Texture(p);
        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        p.dispose();
        return t;
    }

    private static Texture rays() {
        if (rays == null) {
            rays = make(256, GOLD, (u, v) -> {
                final float r = (float) Math.sqrt(u * u + v * v);
                if (r >= 1f) {
                    return 0f;
                }
                final double ang = Math.atan2(v, u);
                final float beam = (float) Math.pow(0.5 + 0.5 * Math.cos(ang * 12), 6.0);
                return beam * (1f - r) * (1f - r) * MathUtils.clamp(r * 5f, 0f, 1f) * 0.8f;
            });
        }
        return rays;
    }

    private static Texture soft() {
        if (soft == null) {
            soft = make(64, new Color(1f, 0.9f, 0.6f, 1f), (u, v) -> {
                final float a = MathUtils.clamp(1f - (float) Math.sqrt(u * u + v * v), 0f, 1f);
                return a * a;
            });
        }
        return soft;
    }
}
