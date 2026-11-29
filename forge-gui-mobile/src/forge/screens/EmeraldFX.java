package forge.screens;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.TimeUtils;

import forge.Graphics;

/**
 * Shared pieces for Emerald's Forge effects: small white textures shaped by alpha (soft glow, four-pointed
 * flare, light rays, horizontal fade), tinted drawing and additive ("add light") blending.
 */
final class EmeraldFX {
    private static final long START = TimeUtils.millis();
    private static Texture soft, flare, rays, fade;

    private EmeraldFX() { }

    /** Seconds since the app started; drives every animation. */
    static float time() {
        return (TimeUtils.millis() - START) / 1000f;
    }

    private interface AlphaFn { float alpha(float u, float v); }

    private static Texture make(final int w, final int h, final AlphaFn fn) {
        final Pixmap p = new Pixmap(w, h, Pixmap.Format.RGBA8888);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                final float u = (x + 0.5f) / w * 2f - 1f;
                final float v = (y + 0.5f) / h * 2f - 1f;
                p.drawPixel(x, y, Color.rgba8888(1f, 1f, 1f, clamp01(fn.alpha(u, v))));
            }
        }
        final Texture t = new Texture(p);
        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        p.dispose();
        return t;
    }

    /** Round soft glow, brightest in the middle. */
    static Texture soft() {
        if (soft == null) {
            soft = make(64, 64, (u, v) -> {
                final float a = clamp01(1f - (float) Math.sqrt(u * u + v * v));
                return a * a;
            });
        }
        return soft;
    }

    /** Four-pointed star flare. */
    static Texture flare() {
        if (flare == null) {
            flare = make(64, 64, (u, v) -> {
                final float d = (float) Math.sqrt(u * u + v * v);
                final float core = clamp01(1f - d * 3.2f);
                final float arms = clamp01(1f - Math.abs(u) * 14f) * clamp01(1f - Math.abs(v))
                        + clamp01(1f - Math.abs(v) * 14f) * clamp01(1f - Math.abs(u));
                return core * core + arms * 0.9f;
            });
        }
        return flare;
    }

    /** A starburst of soft light rays fading out from the centre. */
    static Texture rays() {
        if (rays == null) {
            rays = make(256, 256, (u, v) -> {
                final float r = (float) Math.sqrt(u * u + v * v);
                if (r >= 1f) {
                    return 0f;
                }
                final double ang = Math.atan2(v, u);
                final float beam = (float) Math.pow(0.5 + 0.5 * Math.cos(ang * 14), 5.0);
                final float thin = (float) Math.pow(0.5 + 0.5 * Math.cos(ang * 9 + 0.7), 9.0) * 0.6f;
                final float falloff = (1f - r) * (1f - r);
                final float core = clamp01(1f - r * 4f);
                return (beam + thin) * falloff * clamp01(r * 6f) + core * 0.4f;
            });
        }
        return rays;
    }

    /** Horizontal fade: bright in the middle, clear at both sides. */
    static Texture fade() {
        if (fade == null) {
            fade = make(64, 4, (u, v) -> 1f - Math.abs(u));
        }
        return fade;
    }

    static float clamp01(final float v) {
        return v < 0f ? 0f : v > 1f ? 1f : v;
    }

    static float repeat(final float t, final float length) {
        return t - (float) Math.floor(t / length) * length;
    }

    static float hash01(final int k) {
        final float s = (float) Math.sin(k * 12.9898f + 78.233f) * 43758.5453f;
        return s - (float) Math.floor(s);
    }

    static float sin(final float v) {
        return (float) Math.sin(v);
    }

    /** Draws a white texture tinted with color (alpha included, times the current alpha). */
    static void tex(final Graphics g, final Texture t, final float x, final float y, final float w, final float h, final Color c) {
        final SpriteBatch batch = g.getBatch();
        final Color old = batch.getColor().cpy();
        batch.setColor(c.r, c.g, c.b, c.a * g.getfloatAlphaComposite());
        g.drawImage(t, x, y, w, h);
        batch.setColor(old);
    }

    /** Same, centred on (cx, cy) and turned by rotation degrees. */
    static void texRotated(final Graphics g, final Texture t, final float cx, final float cy, final float size, final float rotation, final Color c) {
        final SpriteBatch batch = g.getBatch();
        final Color old = batch.getColor().cpy();
        batch.setColor(c.r, c.g, c.b, c.a * g.getfloatAlphaComposite());
        g.drawRotatedImage(t, cx - size / 2, cy - size / 2, size, size, cx, cy, rotation);
        batch.setColor(old);
    }

    /** Switches to additive blending (light adds up; black is invisible). Returns the old blend to restore. */
    static int[] additive(final Graphics g) {
        final SpriteBatch batch = g.getBatch();
        final int[] old = { batch.getBlendSrcFunc(), batch.getBlendDstFunc() };
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE);
        return old;
    }

    static void restoreBlend(final Graphics g, final int[] old) {
        g.getBatch().setBlendFunction(old[0], old[1]);
    }
}
