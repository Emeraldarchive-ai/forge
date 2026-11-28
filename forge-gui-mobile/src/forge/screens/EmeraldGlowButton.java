package forge.screens;

import java.util.Random;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.TimeUtils;

import forge.Graphics;
import forge.toolbox.FButton;

/**
 * Emerald's Forge animated buttons, ported from the Stars of Ruin scenario panels (ScenarioGlow.cs):
 *
 *   CAMPAIGN  cyan deep space: a drifting star field, stars that flare in bursts, shooting stars,
 *             a breathing cyan halo, a light sweep and corner flares.
 *   NEBULA    violet nebula: drifting violet and magenta clouds, sparkles, a little star system
 *             turning at the right, a breathing violet halo and a light sweep.
 *
 * Sizes are scaled from the RimWorld originals (about 64 px tall) to the button's height.
 */
public class EmeraldGlowButton extends FButton {
    public enum Style { CAMPAIGN, NEBULA }

    private static final Color CYAN = new Color(0.30f, 0.92f, 1f, 1f);
    private static final Color CYAN_HOT = new Color(0.78f, 1f, 1f, 1f);
    private static final Color VIOLET = new Color(0.70f, 0.42f, 1f, 1f);
    private static final Color VIOLET_HOT = new Color(0.92f, 0.78f, 1f, 1f);

    private static final long START = TimeUtils.millis();
    private static Texture soft, flare, fade;

    private static final class Star {
        float x, y, size, speed, phase, twinkle;
    }

    private final Style style;
    private final Star[] stars;
    private final Color scratch = new Color();

    public EmeraldGlowButton(final String text, final Style style) {
        super(text);
        this.style = style;
        this.stars = makeStars(style == Style.CAMPAIGN ? 70 : 40, style == Style.CAMPAIGN ? 1234 : 777);
    }

    // ------------------------------------------------------------ shared textures (white, shaped by alpha)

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

    private static void ensureTextures() {
        if (soft != null) {
            return;
        }
        soft = make(64, 64, (u, v) -> {
            final float a = clamp01(1f - (float) Math.sqrt(u * u + v * v));
            return a * a;
        });
        flare = make(64, 64, (u, v) -> {
            final float d = (float) Math.sqrt(u * u + v * v);
            final float core = clamp01(1f - d * 3.2f);
            final float arms = clamp01(1f - Math.abs(u) * 14f) * clamp01(1f - Math.abs(v))
                    + clamp01(1f - Math.abs(v) * 14f) * clamp01(1f - Math.abs(u));
            return core * core + arms * 0.9f;
        });
        fade = make(64, 4, (u, v) -> 1f - Math.abs(u));
    }

    private static Star[] makeStars(final int n, final long seed) {
        final Random r = new Random(seed);
        final Star[] s = new Star[n];
        for (int i = 0; i < n; i++) {
            final Star st = new Star();
            st.x = r.nextFloat();
            st.y = r.nextFloat();
            st.size = 1f + r.nextFloat() * (r.nextFloat() < 0.15f ? 2.2f : 1.1f);
            st.speed = 0.004f + r.nextFloat() * 0.018f;
            st.phase = r.nextFloat() * 100f;
            st.twinkle = 1.5f + r.nextFloat() * 3.5f;
            s[i] = st;
        }
        return s;
    }

    // ------------------------------------------------------------ helpers

    private static float clamp01(final float v) {
        return v < 0f ? 0f : v > 1f ? 1f : v;
    }

    private static float repeat(final float t, final float length) {
        return t - (float) Math.floor(t / length) * length;
    }

    private static float hash01(final int k) {
        final float s = (float) Math.sin(k * 12.9898f) * 43758.5453f;
        return s - (float) Math.floor(s);
    }

    private static float sin(final float v) {
        return (float) Math.sin(v);
    }

    private Color rgba(final Color c, final float a) {
        return scratch.set(c.r, c.g, c.b, a);
    }

    private static Color lerp(final Color a, final Color b, final float t) {
        return new Color(a.r + (b.r - a.r) * t, a.g + (b.g - a.g) * t, a.b + (b.b - a.b) * t, 1f);
    }

    /** Draws a white texture tinted with color (alpha included). */
    private static void tex(final Graphics g, final Texture t, final float x, final float y, final float w, final float h, final Color c) {
        final SpriteBatch batch = g.getBatch();
        final Color old = batch.getColor().cpy();
        batch.setColor(c.r, c.g, c.b, c.a * g.getfloatAlphaComposite());
        g.drawImage(t, x, y, w, h);
        batch.setColor(old);
    }

    private void halo(final Graphics g, final float w, final float h, final float u, final Color color, final float strength) {
        for (int i = 4; i >= 1; i--) {
            final float a = strength * (5 - i) / 4f;
            final float e = i * 1.5f * u;
            g.fillRect(rgba(color, clamp01(a * 0.18f)), -e, -e, w + 2 * e, h + 2 * e);
        }
    }

    private void sweep(final Graphics g, final float w, final float h, final float u, final Color c, final float speed, final float period, final float t) {
        final float s = repeat(t * speed, period) - 0.25f;
        if (s <= 0f || s >= 1.15f) {
            return;
        }
        final float bandW = 80f * u;
        final float cx = w * s;
        if (g.startClip(u, u, w - 2 * u, h - 2 * u)) {
            tex(g, fade, cx - bandW / 2, u, bandW, h - 2 * u, c);
        }
        g.endClip();
    }

    // ------------------------------------------------------------ drawing

    @Override
    public void draw(final Graphics g) {
        ensureTextures();
        final float w = getWidth(), h = getHeight();
        final float u = h / 64f; //the originals were about 64 px tall
        final float t = (TimeUtils.millis() - START) / 1000f;
        final boolean selected = isPressed();
        final boolean over = isHovered();
        if (style == Style.CAMPAIGN) {
            drawCampaign(g, w, h, u, t, selected, over);
        } else {
            drawNebula(g, w, h, u, t, selected, over);
        }
        drawLabel(g, w, h, u, t, selected, over);
        Gdx.graphics.requestRendering(); //keep it moving
    }

    private void drawCampaign(final Graphics g, final float w, final float h, final float u, final float t, final boolean selected, final boolean over) {
        final float pulse = 0.5f + 0.5f * sin(t * 2.6f);
        final float boost = selected ? 1.35f : over ? 1.2f : 1f;
        halo(g, w, h, u, CYAN, (0.55f + 0.45f * pulse) * boost);

        //deep space, a little bluer toward the bottom
        g.fillRect(new Color(0.01f, 0.04f, 0.08f, 1f), 0, 0, w, h);
        g.fillRect(new Color(0.02f, 0.10f, 0.16f, 0.6f), 0, h / 2, w, h / 2);
        //a cyan nebula glow drifting behind the stars
        if (g.startClip(0, 0, w, h)) {
            final float nx = w * (0.65f + 0.12f * sin(t * 0.21f));
            tex(g, soft, nx - w * 0.28f, -h * 0.8f, w * 0.56f, h * 2.6f, rgba(CYAN, 0.16f * boost));
            tex(g, soft, w * 0.18f - w * 0.17f, -h * 0.5f, w * 0.34f, h * 2f, new Color(0.25f, 0.45f, 1f, 0.12f));

            //the star field drifts slowly left; every few seconds a burst of stars flares up
            final float burst = repeat(t, 2.8f);
            final float burstGlow = burst < 0.5f ? sin(burst / 0.5f * (float) Math.PI) : 0f;
            final int burstSeed = (int) Math.floor(t / 2.8f);
            final float ix = 2 * u, iy = 2 * u, iw = w - 4 * u, ih = h - 4 * u;
            for (int i = 0; i < stars.length; i++) {
                final Star s = stars[i];
                final float x = ix + repeat(s.x - t * s.speed, 1f) * iw;
                final float y = iy + s.y * ih;
                final float tw = 0.45f + 0.55f * (0.5f + 0.5f * sin(t * s.twinkle + s.phase));
                final boolean flares = ((i * 7 + burstSeed * 13) % 9) == 0;
                final float size = s.size * u * (flares ? 1f + 2.6f * burstGlow : 1f);
                final Color c = lerp(Color.WHITE, CYAN_HOT, (i % 3) / 2f);
                c.a = clamp01(tw * 0.9f + (flares ? burstGlow : 0f));
                if (flares && burstGlow > 0.05f) {
                    final float fs = (6f + 16f * burstGlow) * u;
                    tex(g, flare, x - fs, y - fs, fs * 2, fs * 2, rgba(CYAN_HOT, 0.85f * burstGlow));
                }
                g.fillRect(c, x - size / 2, y - size / 2, size, size);
            }

            //a shooting star every few seconds, falling right to left, its tail trailing up and to the right
            final float shoot = repeat(t + 0.9f, 4.3f);
            if (shoot < 0.75f) {
                final int k = (int) Math.floor((t + 0.9f) / 4.3f);
                final float startX = ix + iw * (0.55f + 0.4f * hash01(k));
                final float startY = iy + ih * (0.1f + 0.3f * hash01(k + 17));
                final float p = shoot / 0.75f;
                final float hx = startX - p * iw * 0.45f;
                final float hy = startY + p * ih * 0.6f;
                final float fadeA = sin(p * (float) Math.PI);
                final float dx = (float) Math.cos(Math.toRadians(35)), dy = -(float) Math.sin(Math.toRadians(35));
                final int dots = 14;
                for (int d = dots; d >= 1; d--) {
                    final float along = d / (float) dots;
                    final float dist = along * 70f * u;
                    final float a = (1f - along) * (1f - along) * (1f - along) * 0.9f * fadeA;
                    final float ds = 2.6f * u * (1f - along * 0.6f);
                    g.fillRect(rgba(CYAN_HOT, a), hx + dx * dist - ds / 2, hy + dy * dist - ds / 2, ds, ds);
                }
                tex(g, flare, hx - 5 * u, hy - 5 * u, 10 * u, 10 * u, new Color(1f, 1f, 1f, fadeA));
            }
        }
        g.endClip();

        sweep(g, w, h, u, rgba(CYAN_HOT, 0.16f * boost), 0.38f, 1.9f, t);

        //edges: a pulsing cyan frame and a thin bright inner line; brighter when pressed
        g.drawRect((selected ? 3 : 2) * u, lerp(CYAN, CYAN_HOT, selected ? 1f : pulse * 0.6f), 0, 0, w, h);
        g.drawRect(u, rgba(CYAN_HOT, 0.25f + 0.25f * pulse), 3 * u, 3 * u, w - 6 * u, h - 6 * u);
        //corner flares
        final float cf = (7f + 3f * pulse) * u;
        tex(g, flare, -cf, -cf, cf * 2, cf * 2, rgba(CYAN_HOT, 0.9f));
        tex(g, flare, w - cf, h - cf, cf * 2, cf * 2, rgba(CYAN_HOT, 0.9f));
    }

    private void drawNebula(final Graphics g, final float w, final float h, final float u, final float t, final boolean selected, final boolean over) {
        final float pulse = 0.5f + 0.5f * sin(t * 2.1f + 1.3f);
        final float boost = selected ? 1.35f : over ? 1.2f : 1f;
        halo(g, w, h, u, VIOLET, (0.55f + 0.45f * pulse) * boost);

        g.fillRect(new Color(0.05f, 0.02f, 0.09f, 1f), 0, 0, w, h);
        if (g.startClip(0, 0, w, h)) {
            //violet and magenta clouds, slowly drifting
            final float a = t * 0.17f;
            tex(g, soft, w * (0.25f + 0.1f * sin(a)) - w * 0.26f, -h * 0.65f, w * 0.52f, h * 2.3f, rgba(VIOLET, 0.20f * boost));
            tex(g, soft, w * (0.55f + 0.1f * (float) Math.cos(a * 1.3f)) - w * 0.2f, -h * 0.5f, w * 0.4f, h * 2f, new Color(1f, 0.35f, 0.85f, 0.10f * boost));

            //sparkles
            final float ix = 2 * u, iy = 2 * u, iw = w - 4 * u, ih = h - 4 * u;
            for (int i = 0; i < stars.length; i++) {
                final Star s = stars[i];
                final float x = ix + repeat(s.x + t * s.speed * 0.5f, 1f) * iw * 0.78f;
                final float y = iy + s.y * ih;
                final float tw = 0.5f + 0.5f * sin(t * s.twinkle + s.phase);
                final Color c = (i % 2) == 0 ? new Color(Color.WHITE) : new Color(VIOLET_HOT);
                c.a = clamp01(0.25f + 0.75f * tw);
                final float size = s.size * u;
                g.fillRect(c, x - size / 2, y - size / 2, size, size);
                if (tw > 0.93f && s.size > 1.6f) {
                    final float fs = (4f + 10f * (tw - 0.93f) / 0.07f) * u;
                    tex(g, flare, x - fs, y - fs, fs * 2, fs * 2, rgba(VIOLET_HOT, 0.7f));
                }
            }

            //a little star system turning at the right-hand end: a star and three worlds on their rings
            final float cx = w - 34f * u, cy = h / 2 + 4f * u;
            final float glow = (8f + 2f * pulse) * u;
            tex(g, soft, cx - glow * 2, cy - glow * 2, glow * 4, glow * 4, new Color(1f, 0.85f, 1f, 0.55f));
            tex(g, soft, cx - 4 * u, cy - 4 * u, 8 * u, 8 * u, Color.WHITE);
            final float[] radii = { 7f, 12f, 17f };
            final float[] speeds = { 1.4f, 0.8f, 0.45f };
            final Color[] cols = { new Color(0.55f, 0.9f, 1f, 1f), new Color(0.75f, 1f, 0.6f, 1f), new Color(1f, 0.65f, 0.4f, 1f) };
            for (int i = 0; i < radii.length; i++) {
                final float rr = radii[i] * u;
                for (int k = 0; k < 28; k++) { //the ring, dotted, flattened like it's seen at an angle
                    final double ang = k / 28.0 * Math.PI * 2;
                    g.fillRect(rgba(VIOLET_HOT, 0.35f), cx + (float) Math.cos(ang) * rr * 1.5f - u / 2, cy + (float) Math.sin(ang) * rr * 0.55f - u / 2, u, u);
                }
                final float pa = t * speeds[i] + i * 2.1f;
                final float px = cx + (float) Math.cos(pa) * rr * 1.5f, py = cy + (float) Math.sin(pa) * rr * 0.55f;
                tex(g, soft, px - 5 * u, py - 5 * u, 10 * u, 10 * u, new Color(cols[i].r, cols[i].g, cols[i].b, 0.6f));
                g.fillRect(cols[i], px - 1.5f * u, py - 1.5f * u, 3 * u, 3 * u);
            }
        }
        g.endClip();

        sweep(g, w, h, u, rgba(VIOLET_HOT, 0.14f * boost), 0.33f, 2.2f, t);
        g.drawRect((selected ? 3 : 2) * u, lerp(VIOLET, VIOLET_HOT, selected ? 1f : pulse * 0.6f), 0, 0, w, h);
        g.drawRect(u, rgba(VIOLET_HOT, 0.22f + 0.22f * pulse), 3 * u, 3 * u, w - 6 * u, h - 6 * u);
    }

    //the name, with a soft glow behind it and a drop shadow
    private void drawLabel(final Graphics g, final float w, final float h, final float u, final float t, final boolean selected, final boolean over) {
        final String text = getText();
        if (text == null || text.isEmpty() || getFont() == null) {
            return;
        }
        final boolean campaign = style == Style.CAMPAIGN;
        final Color main = campaign ? CYAN : VIOLET;
        final Color hot = campaign ? CYAN_HOT : VIOLET_HOT;
        final float pulse = 0.5f + 0.5f * sin(t * (campaign ? 2.6f : 2.1f));
        final float textW = Math.min(getFont().getBounds(text).width, w * 0.8f);
        final float textH = getFont().getLineHeight();
        tex(g, soft, (w - textW) / 2 - 24 * u, (h - textH) / 2 - 10 * u, textW + 48 * u, textH + 20 * u,
                rgba(main, (0.20f + 0.15f * pulse) * (over || selected ? 1.4f : 1f)));
        g.drawText(text, getFont(), new Color(0f, 0f, 0f, 0.7f), u * 1.5f, u * 1.5f, w, h, false, Align.center, true);
        g.drawText(text, getFont(), over || selected ? Color.WHITE : lerp(hot, Color.WHITE, 0.35f), 0, 0, w, h, false, Align.center, true);
    }
}
