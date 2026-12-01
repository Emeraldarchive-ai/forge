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
    //Arena-style rewards under the banner (Adventure fights and online duels): gems and the XP bar filling
    private static boolean rewards;
    private static int gemsGain, xpGain, level0, into0;
    private static Texture gem;

    /** How long the results box waits: longer when the rewards are showing. */
    public static float delay() {
        return rewards ? DELAY + 1.8f : DELAY;
    }
    private static float start;
    private static Texture rays, soft;
    private static final List<float[]> bits = new ArrayList<>(); //x, y, vx, vy, life

    private EmeraldVictory() { }

    //Arena battles: the banner stays up with Continue (and a small Game Log link) instead of Forge's results box
    private static forge.screens.match.winlose.ViewWinLose winLose;
    private static boolean hold;
    private static com.badlogic.gdx.math.Rectangle continueRect, logRect;

    /** In Arena battles, takes over from Forge's results box. @return true when the banner will handle it */
    public static boolean attach(final forge.screens.match.winlose.ViewWinLose v) {
        if (!hold || result == null) {
            return false;
        }
        winLose = v;
        Gdx.graphics.requestRendering();
        return true;
    }

    /** Whether the Arena end screen is up and waiting for Continue. */
    public static boolean holding() {
        return hold && result != null;
    }

    /** Taps on the end screen. */
    public static boolean tap(final float x, final float y) {
        if (!holding()) {
            return false;
        }
        if (continueRect != null && continueRect.contains(x, y) && winLose != null) {
            final forge.screens.match.winlose.ViewWinLose v = winLose;
            reset();
            //next game of a match, or back to Adventure / the menu
            if (v.getBtnContinue().isVisible() && v.getBtnContinue().isEnabled()) {
                v.getBtnContinue().trigger();
            } else {
                v.getBtnQuit().trigger();
            }
            return true;
        }
        if (logRect != null && logRect.contains(x, y) && winLose != null) {
            final forge.screens.match.winlose.ViewWinLose v = winLose;
            reset();
            v.setVisible(true); //Forge's results box, with the game log
            return true;
        }
        return true; //the end screen takes every tap
    }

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
            rewards = false;
            winLose = null;
            continueRect = logRect = null;
            final MatchScreen view = MatchController.getView();
            hold = view != null && view.isArena();
            if (view != null && view.isArena() && forge.adventure.util.EmeraldAccount.exists()) {
                final boolean won = r == Result.VICTORY;
                final boolean boss = won && !forge.gui.GuiBase.isNetPlay(MatchController.instance) && forge.adventure.util.EmeraldAccount.pendingBoss;
                gemsGain = won ? (boss ? forge.adventure.util.EmeraldAccount.BOSS_GEMS : forge.adventure.util.EmeraldAccount.WIN_GEMS)
                        : forge.adventure.util.EmeraldAccount.LOSS_GEMS;
                xpGain = won ? (boss ? forge.adventure.util.EmeraldAccount.BOSS_XP : forge.adventure.util.EmeraldAccount.WIN_XP)
                        : forge.adventure.util.EmeraldAccount.LOSS_XP;
                level0 = forge.adventure.util.EmeraldAccount.level();
                into0 = forge.adventure.util.EmeraldAccount.xpIntoLevel();
                rewards = true;
            }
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
        hold = false;
        winLose = null;
        continueRect = logRect = null;
        bits.clear();
    }

    public static void draw(final Graphics g, final float w, final float h) {
        if (result == null) {
            return;
        }
        final float t = EmeraldEmotes.time() - start;
        final float length = rewards ? LENGTH + 1.8f : LENGTH;
        if (t > length && !hold) {
            result = null;
            return;
        }
        final float in = MathUtils.clamp(t / 0.35f, 0f, 1f);
        final float out = hold ? 1f : t > length - 0.6f ? MathUtils.clamp((length - t) / 0.6f, 0f, 1f) : 1f;
        final float a = in * out;
        final Color main = result == Result.VICTORY ? GOLD : result == Result.DEFEAT ? RED : SILVER;
        final float cx = w / 2f, cy = hold && rewards ? h * 0.38f : h / 2f; //room below for rewards and Continue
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
        if (rewards && t > 0.9f) {
            drawRewards(g, w, h, cy + boxH / 2f + small.getLineHeight() * 1.6f, t - 0.9f, a);
        }
        //Arena: a big Continue once the banner has played, and a small link to the game log
        final float ready = rewards ? 2.4f : 1.2f;
        if (hold && winLose != null && t > ready) {
            final float bin = MathUtils.clamp((t - ready) / 0.3f, 0f, 1f);
            final float bw = h * 0.40f, bh = h * 0.086f;
            continueRect = new com.badlogic.gdx.math.Rectangle(w / 2f - bw / 2f, h * 0.87f - bh / 2f, bw, bh);
            g.setAlphaComposite(old * bin);
            EmeraldArenaBoard.pill(g, false, 0f, 0f, 0f, 0.5f, continueRect.x, continueRect.y + bh * 0.06f, bw, bh);
            EmeraldArenaBoard.pill(g, false, 0.95f, 0.45f, 0.12f, 1f, continueRect.x, continueRect.y, bw, bh);
            EmeraldArenaBoard.pill(g, false, 1f, 1f, 1f, 0.18f, continueRect.x + bh * 0.1f, continueRect.y + bh * 0.06f, bw - bh * 0.2f, bh * 0.4f);
            EmeraldArenaBoard.pill(g, true, 1f, 1f, 1f, 0.3f, continueRect.x, continueRect.y, bw, bh);
            g.drawText(winLose.getBtnContinue().isVisible() && winLose.getBtnContinue().isEnabled() ? "Next Game" : "Continue",
                    FSkinFont.forHeight(bh * 0.42f), Color.WHITE, continueRect.x, continueRect.y, bw, bh, false, Align.center, true);
            final float lw = h * 0.2f, lh = h * 0.05f;
            logRect = new com.badlogic.gdx.math.Rectangle(w - h * 0.04f - lw, h * 0.14f, lw, lh); //under the gear, clear of the board's buttons
            EmeraldArenaBoard.pill(g, false, 0f, 0f, 0f, 0.55f, logRect.x, logRect.y, lw, lh);
            EmeraldArenaBoard.pill(g, true, 1f, 1f, 1f, 0.3f, logRect.x, logRect.y, lw, lh);
            g.drawText("Game Log", FSkinFont.forHeight(lh * 0.5f), new Color(0.85f, 0.88f, 0.9f, 1f), logRect.x, logRect.y, lw, lh, false, Align.center, true);
            g.setAlphaComposite(old);
        }
        Gdx.graphics.requestRendering();
    }

    /** Gems earned and the XP bar filling up, Arena's end-of-match rewards. */
    private static void drawRewards(final Graphics g, final float w, final float h, final float top, final float t, final float a) {
        final float old = g.getfloatAlphaComposite();
        final float pw = Math.min(w * 0.42f, h * 0.95f), ph = h * 0.17f;
        final float px = w / 2f - pw / 2f, py = top;
        final float in = MathUtils.clamp(t / 0.3f, 0f, 1f);
        g.setAlphaComposite(old * a * in);
        EmeraldArenaBoard.pill(g, false, 0.03f, 0.05f, 0.06f, 0.85f, px, py, pw, ph);
        EmeraldArenaBoard.pill(g, true, 1f, 0.84f, 0.3f, 0.6f, px, py, pw, ph);
        //gems
        final float gs = ph * 0.42f, gx = px + ph * 0.45f, gy = py + ph * 0.10f;
        if (gem == null) {
            try {
                gem = new Texture(Gdx.files.internal("emerald/gem.png"));
                gem.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            } catch (final Exception e) {
                gem = null;
            }
        }
        if (gem != null) {
            g.drawImage(gem, gx, gy, gs, gs);
        }
        final int shownGems = Math.round(gemsGain * MathUtils.clamp(t / 0.8f, 0f, 1f));
        g.drawOutlinedText("+" + shownGems + " gems", FSkinFont.get(16), GOLD, Color.BLACK, gx + gs * 1.2f, gy, pw * 0.4f, gs, false, Align.left, true);
        g.drawOutlinedText("+" + xpGain + " XP", FSkinFont.get(16), Color.WHITE, Color.BLACK, px + pw * 0.55f, gy, pw * 0.4f, gs, false, Align.right, true);
        //the XP bar: fills from where you were, rolls over on a level up
        final float bx = px + ph * 0.45f, by = py + ph * 0.62f, bw = pw - ph * 0.9f, bh = ph * 0.18f;
        final float fill = MathUtils.clamp((t - 0.3f) / 1.3f, 0f, 1f);
        final int need = forge.adventure.util.EmeraldAccount.xpToNext(level0);
        final float now = into0 + xpGain * fill;
        final boolean up = now >= need;
        final float frac = up ? MathUtils.clamp((now - need) / Math.max(1, forge.adventure.util.EmeraldAccount.xpToNext(level0 + 1)), 0f, 1f) : now / need;
        final int lvl = up ? level0 + 1 : level0;
        EmeraldArenaBoard.pill(g, false, 0.12f, 0.13f, 0.15f, 1f, bx, by, bw, bh);
        if (frac > 0.01f) {
            EmeraldArenaBoard.pill(g, false, 0.35f, 0.85f, 0.55f, 1f, bx, by, Math.max(bh, bw * frac), bh);
        }
        g.drawOutlinedText("Level " + lvl, FSkinFont.get(12), Color.WHITE, Color.BLACK, bx, by - bh * 1.5f, bw * 0.5f, bh * 1.4f, false, Align.left, true);
        if (up) {
            final float pulse = 0.6f + 0.4f * (float) Math.sin(t * 10f);
            g.drawOutlinedText("LEVEL UP!", FSkinFont.get(14), new Color(GOLD.r, GOLD.g, GOLD.b, pulse), Color.BLACK, bx + bw * 0.5f, by - bh * 1.5f, bw * 0.5f, bh * 1.4f, false, Align.right, true);
        }
        g.setAlphaComposite(old);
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
