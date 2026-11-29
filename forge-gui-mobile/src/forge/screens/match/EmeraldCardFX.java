package forge.screens.match;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;

import forge.Graphics;
import forge.adventure.util.EmeraldEmotes;
import forge.adventure.util.EmeraldSfx;
import forge.card.CardRarity;
import forge.game.GameView;
import forge.game.card.CardView;
import forge.game.player.PlayerView;
import forge.screens.match.views.VAvatar;
import forge.screens.match.views.VCardDisplayArea.CardAreaPanel;
import forge.screens.match.views.VPlayerPanel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Emerald's Forge battlefield effects:
 * <ul>
 * <li>A rare landing on the battlefield bursts with gold light; a mythic with orange fire and a deeper sound.</li>
 * <li>A creature with power 5 or more slams down: a shock ring and the screen shakes, harder the bigger it is.</li>
 * <li>A player taking 5 or more damage at once: the screen shakes and their picture flashes red.
 * Gaining 5 or more life glows green.</li>
 * </ul>
 * Each frame {@link #update} compares the battlefield and life totals with the last frame, from
 * {@code MatchScreen.drawOverlay}; {@code MatchScreen.draw} tilts the whole screen by {@link #shakeAngle}.
 */
public final class EmeraldCardFX {
    private static final Color GOLD = new Color(1f, 0.82f, 0.3f, 1f);
    private static final Color FIRE = new Color(1f, 0.45f, 0.12f, 1f);
    private static final Color RED = new Color(1f, 0.15f, 0.1f, 1f);
    private static final Color HEAL = new Color(0.35f, 1f, 0.55f, 1f);
    private static final Color SHOCK = new Color(0.85f, 0.95f, 1f, 1f);

    private static GameView game;
    private static final Set<Integer> seen = new HashSet<>();
    private static final Map<Integer, Integer> lives = new HashMap<>();
    private static final List<Fx> effects = new ArrayList<>();
    private static float shakeStart = -10f, shakePower;
    private static final Map<String, Texture> textures = new HashMap<>();

    private enum Kind { RARE, MYTHIC, SLAM, HURT, HEAL }

    private static final class Fx {
        Kind kind;
        CardView card;
        PlayerView player;
        float start, length;
        float power;
    }

    private EmeraldCardFX() { }

    public static void reset() {
        game = null;
        seen.clear();
        lives.clear();
        effects.clear();
        shakePower = 0f;
    }

    private static float now() {
        return EmeraldEmotes.time();
    }

    /** Looks for cards that just landed and big life swings. */
    public static void update(final GameView view) {
        if (view == null) {
            return;
        }
        final boolean fresh = view != game;
        if (fresh) {
            reset();
            game = view;
        }
        try {
            final Set<Integer> current = new HashSet<>();
            for (final PlayerView p : view.getPlayers()) {
                if (p == null) {
                    continue;
                }
                final int life = p.getLife();
                final Integer before = lives.put(p.getId(), life);
                if (!fresh && before != null) {
                    if (before - life >= 5) {
                        add(Kind.HURT, null, p, 0.9f, before - life);
                        shake(Math.min(1.6f, 0.5f + (before - life) / 10f));
                    } else if (life - before >= 5) {
                        add(Kind.HEAL, null, p, 1.1f, life - before);
                    }
                }
                if (p.getBattlefield() == null) {
                    continue;
                }
                for (final CardView c : p.getBattlefield().threadSafeIterable()) {
                    if (c == null) {
                        continue;
                    }
                    current.add(c.getId());
                    if (fresh || seen.contains(c.getId())) {
                        continue;
                    }
                    landed(c, p);
                }
            }
            seen.clear();
            seen.addAll(current);
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    private static void landed(final CardView c, final PlayerView p) {
        final CardView.CardStateView state = c.getCurrentState();
        if (state == null || c.isToken() || c.isFaceDown()) {
            return;
        }
        final CardRarity r = state.getRarity();
        if (r == CardRarity.MythicRare) {
            add(Kind.MYTHIC, c, p, 1.3f, 1f);
            EmeraldSfx.play(EmeraldSfx.MYTHIC_REVEAL, 0.55f, 1f);
        } else if (r == CardRarity.Rare) {
            add(Kind.RARE, c, p, 1.1f, 1f);
            EmeraldSfx.play(EmeraldSfx.RARE_REVEAL, 0.45f, 1f);
        }
        if (state.isCreature() && state.getPower() >= 5) {
            final float power = Math.min(1f, (state.getPower() - 4) / 6f);
            add(Kind.SLAM, c, p, 0.8f, power);
            shake(0.6f + power);
            EmeraldSfx.play(EmeraldSfx.PACK_BURST, 0.35f + 0.3f * power, 0.6f);
        }
    }

    private static void add(final Kind kind, final CardView card, final PlayerView player, final float length, final float power) {
        final Fx f = new Fx();
        f.kind = kind;
        f.card = card;
        f.player = player;
        f.start = now() + (card != null ? 0.3f : 0f); //let the card finish flying onto the battlefield
        f.length = length;
        f.power = power;
        effects.add(f);
        Gdx.graphics.requestRendering();
    }

    private static void shake(final float power) {
        final float left = shakeLeft();
        shakePower = Math.max(power, left > 0f ? shakePower : 0f);
        shakeStart = now() + 0.3f;
    }

    private static float shakeLeft() {
        return Math.max(0f, 0.5f - (now() - shakeStart));
    }

    /** How far to tilt the screen this frame, in degrees (0 when still). */
    public static float shakeAngle() {
        final float t = now() - shakeStart;
        if (t < 0f || t > 0.5f || shakePower <= 0f) {
            return 0f;
        }
        Gdx.graphics.requestRendering();
        final float decay = 1f - t / 0.5f;
        return MathUtils.sin(t * 70f) * 0.9f * shakePower * decay * decay;
    }

    // ---- drawing ----

    public static void draw(final Graphics g, final MatchScreen screen) {
        if (effects.isEmpty()) {
            return;
        }
        final float tNow = now();
        final SpriteBatch batch = g.getBatch();
        final int src = batch.getBlendSrcFunc(), dst = batch.getBlendDstFunc();
        final float old = g.getfloatAlphaComposite();
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE);
        for (int i = effects.size() - 1; i >= 0; i--) {
            final Fx f = effects.get(i);
            final float t = tNow - f.start;
            if (t > f.length) {
                effects.remove(i);
                continue;
            }
            if (t < 0f) {
                continue;
            }
            final float k = t / f.length;
            final float fade = (1f - k) * (1f - k);
            final Rectangle r = f.card != null ? cardRect(f.card) : avatarRect(screen, f.player);
            if (r == null) {
                continue;
            }
            final float cx = r.x + r.width / 2f, cy = r.y + r.height / 2f;
            final float size = Math.max(r.width, r.height);
            switch (f.kind) {
                case RARE:
                case MYTHIC: {
                    final boolean mythic = f.kind == Kind.MYTHIC;
                    final Texture rays = tex(mythic ? "raysFire" : "raysGold", mythic ? FIRE : GOLD, true);
                    g.setAlphaComposite(old * fade);
                    final float rs = size * (1.6f + k * 1.2f);
                    g.startRotateTransform(cx, cy, t * (mythic ? 60f : 35f));
                    g.drawImage(rays, cx - rs / 2f, cy - rs / 2f, rs, rs);
                    g.endTransform();
                    final float gs = size * (1.1f + 0.3f * k);
                    g.setAlphaComposite(old * fade * 0.9f);
                    g.drawImage(tex(mythic ? "softFire" : "softGold", mythic ? FIRE : GOLD, false), cx - gs / 2f, cy - gs / 2f, gs, gs);
                    if (mythic) { //embers rising off the card
                        for (int e = 0; e < 10; e++) {
                            final float ex = r.x + r.width * ((e * 0.37f) % 1f);
                            final float ey = r.y + r.height - t * r.height * (0.8f + (e % 3) * 0.3f);
                            final float es = size * 0.08f;
                            g.drawImage(tex("softFire", FIRE, false), ex - es, ey - es, es * 2f, es * 2f);
                        }
                    }
                    break;
                }
                case SLAM: {
                    final float rs = size * (0.6f + k * (2.2f + f.power * 1.5f));
                    g.setAlphaComposite(old * fade);
                    g.drawImage(tex("ring", SHOCK, false), cx - rs / 2f, cy - rs / 2f, rs, rs);
                    g.setAlphaComposite(old * fade * 0.5f);
                    g.drawImage(tex("softShock", SHOCK, false), cx - size * 0.6f, cy - size * 0.6f, size * 1.2f, size * 1.2f);
                    break;
                }
                case HURT: {
                    final float pulse = fade * (0.6f + 0.4f * MathUtils.sin(t * 30f));
                    g.setAlphaComposite(old * pulse);
                    final float gs = size * 2.2f;
                    g.drawImage(tex("softRed", RED, false), cx - gs / 2f, cy - gs / 2f, gs, gs);
                    break;
                }
                case HEAL: {
                    g.setAlphaComposite(old * fade);
                    final float gs = size * (1.6f + k);
                    g.drawImage(tex("softHeal", HEAL, false), cx - gs / 2f, cy - gs / 2f - k * size * 0.5f, gs, gs);
                    break;
                }
                default:
                    break;
            }
        }
        g.setAlphaComposite(old);
        batch.setBlendFunction(src, dst);
        Gdx.graphics.requestRendering();
    }

    private static Rectangle cardRect(final CardView c) {
        try {
            final CardAreaPanel panel = CardAreaPanel.get(c);
            return panel == null || panel.screenPos.width <= 0 ? null : panel.screenPos;
        } catch (final Exception e) {
            return null;
        }
    }

    private static Rectangle avatarRect(final MatchScreen screen, final PlayerView p) {
        final VPlayerPanel panel = MatchScreen.getPlayerPanel(p);
        final VAvatar a = panel == null ? null : panel.getAvatar();
        return a == null ? null : a.screenPos;
    }

    // ---- textures, coloured at creation ----

    private interface AlphaFn { float alpha(float u, float v); }

    private static Texture tex(final String key, final Color c, final boolean rays) {
        Texture t = textures.get(key);
        if (t != null) {
            return t;
        }
        final AlphaFn fn;
        if (rays) {
            fn = (u, v) -> {
                final float r = (float) Math.sqrt(u * u + v * v);
                if (r >= 1f) {
                    return 0f;
                }
                final double ang = Math.atan2(v, u);
                return (float) Math.pow(0.5 + 0.5 * Math.cos(ang * 10), 6.0) * (1f - r) * (1f - r) * MathUtils.clamp(r * 5f, 0f, 1f);
            };
        } else if (key.equals("ring")) {
            fn = (u, v) -> {
                final float r = (float) Math.sqrt(u * u + v * v);
                return MathUtils.clamp(1f - Math.abs(r - 0.85f) * 12f, 0f, 1f);
            };
        } else {
            fn = (u, v) -> {
                final float a = MathUtils.clamp(1f - (float) Math.sqrt(u * u + v * v), 0f, 1f);
                return a * a;
            };
        }
        final int n = rays || key.equals("ring") ? 256 : 64;
        final Pixmap p = new Pixmap(n, n, Pixmap.Format.RGBA8888);
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                final float u = (x + 0.5f) / n * 2f - 1f, v = (y + 0.5f) / n * 2f - 1f;
                p.drawPixel(x, y, Color.rgba8888(c.r, c.g, c.b, MathUtils.clamp(fn.alpha(u, v), 0f, 1f)));
            }
        }
        t = new Texture(p);
        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        p.dispose();
        textures.put(key, t);
        return t;
    }
}
