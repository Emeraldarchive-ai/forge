package forge.screens.match;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.math.Rectangle;

import forge.Graphics;

/**
 * Emerald's Forge Arena battles: the little effects shared by the board. Sparks where something gets hit,
 * lightning for attacks and blocks, and glowing curved arrows from spells to their targets.
 */
public final class EmeraldArenaFx {
    /** Battle text, a size up from Forge's own so it reads on a phone held sideways. */
    public static forge.assets.FSkinFont font(final int size) {
        return forge.assets.FSkinFont._get(Math.round(forge.util.Utils.scale(size) * 1.25f));
    }

    /** One spark: position, speed, age and colour. */
    private static final class Spark {
        float x, y, vx, vy, age;
        final float life;
        final Color color;

        Spark(final float x, final float y, final float vx, final float vy, final float life, final Color color) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.life = life;
            this.color = color;
        }
    }

    private final List<Spark> sparks = new ArrayList<>();
    private final Random random = new Random();
    private long lastTick = System.currentTimeMillis();
    private float scale = 1f; //screen height, so sizes follow the screen

    public void setScale(final float screenHeight) {
        scale = screenHeight;
    }

    /** A burst of sparks flying out from a point. */
    public void sparks(final float x, final float y, final int n, final Color color) {
        for (int i = 0; i < n; i++) {
            final double a = random.nextDouble() * Math.PI * 2d;
            final float sp = scale * (0.35f + random.nextFloat() * 0.75f);
            final Color c = random.nextFloat() < 0.35f ? new Color(1f, 1f, 0.92f, 1f) : color;
            sparks.add(new Spark(x, y, (float) Math.cos(a) * sp, (float) Math.sin(a) * sp, 0.35f + random.nextFloat() * 0.35f, c));
        }
    }

    /** A bright flash ring and sparks: the hit of an attack. */
    public void impact(final float x, final float y) {
        sparks(x, y, 30, new Color(1f, 0.78f, 0.3f, 1f));
        flashes.add(new float[] {x, y, 0f});
    }

    private final List<float[]> flashes = new ArrayList<>(); //x, y, age

    /** Moves and draws the sparks and flashes. Call once a frame, over the board. */
    public void draw(final Graphics g) {
        final long now = System.currentTimeMillis();
        final float dt = Math.min(0.05f, (now - lastTick) / 1000f);
        lastTick = now;
        for (int i = flashes.size() - 1; i >= 0; i--) {
            final float[] f = flashes.get(i);
            f[2] += dt;
            final float t = f[2] / 0.35f;
            if (t >= 1f) {
                flashes.remove(i);
                continue;
            }
            final float r = scale * (0.03f + 0.12f * t);
            g.fillCircle(new Color(1f, 0.95f, 0.75f, 0.55f * (1f - t)), f[0], f[1], r);
            g.drawCircle(Math.max(2f, scale * 0.006f), new Color(1f, 0.8f, 0.35f, 1f - t), f[0], f[1], r * 1.3f);
        }
        for (int i = sparks.size() - 1; i >= 0; i--) {
            final Spark s = sparks.get(i);
            s.age += dt;
            if (s.age >= s.life) {
                sparks.remove(i);
                continue;
            }
            s.vx *= 0.92f;
            s.vy = s.vy * 0.92f + scale * 0.9f * dt; //a little gravity
            final float px = s.x, py = s.y;
            s.x += s.vx * dt;
            s.y += s.vy * dt;
            final float a = 1f - s.age / s.life;
            line(g, Math.max(1.5f, scale * 0.004f), new Color(s.color.r, s.color.g, s.color.b, a), px, py, s.x, s.y);
        }
    }

    public boolean busy() {
        return !sparks.isEmpty() || !flashes.isEmpty();
    }

    // ---- lightning ----

    /** A crackling bolt from one point to another, with a glow and an arrow head. */
    public static void bolt(final Graphics g, final float x1, final float y1, final float x2, final float y2, final Color color,
                            final float thick, final int seed, final boolean head) {
        final float dx = x2 - x1, dy = y2 - y1;
        final float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 2f) {
            return;
        }
        final float nx = -dy / len, ny = dx / len; //normal
        final int segs = Math.max(6, (int) (len / (thick * 9f)));
        //the shape flickers about 14 times a second
        final Random r = new Random(seed * 31L + System.currentTimeMillis() / 70L);
        final float[] px = new float[segs + 1], py = new float[segs + 1];
        for (int i = 0; i <= segs; i++) {
            final float t = (float) i / segs;
            final float amp = (i == 0 || i == segs) ? 0f : (r.nextFloat() - 0.5f) * Math.min(len * 0.09f, thick * 7f);
            px[i] = x1 + dx * t + nx * amp;
            py[i] = y1 + dy * t + ny * amp;
        }
        final Color glow = new Color(color.r, color.g, color.b, 0.22f * color.a);
        final Color mid = new Color(color.r, color.g, color.b, 0.6f * color.a);
        final Color core = new Color(Math.min(1f, color.r + 0.35f), Math.min(1f, color.g + 0.35f), Math.min(1f, color.b + 0.35f), color.a);
        for (int i = 0; i < segs; i++) {
            line(g, thick * 3.2f, glow, px[i], py[i], px[i + 1], py[i + 1]);
        }
        for (int i = 0; i < segs; i++) {
            line(g, thick * 1.6f, mid, px[i], py[i], px[i + 1], py[i + 1]);
        }
        for (int i = 0; i < segs; i++) {
            line(g, Math.max(1f, thick * 0.6f), core, px[i], py[i], px[i + 1], py[i + 1]);
        }
        //a little fork now and then
        if (r.nextFloat() < 0.5f) {
            final int k = 1 + r.nextInt(Math.max(1, segs - 2));
            final float fx = px[k] + nx * thick * 6f * (r.nextBoolean() ? 1f : -1f) + dx / segs * 0.8f;
            final float fy = py[k] + ny * thick * 6f * (r.nextBoolean() ? 1f : -1f) + dy / segs * 0.8f;
            line(g, thick, mid, px[k], py[k], fx, fy);
        }
        if (head) {
            final float hs = thick * 4.2f;
            final float bx = x2 - dx / len * hs * 1.3f, by = y2 - dy / len * hs * 1.3f;
            g.fillTriangle(core, x2, y2, bx + nx * hs * 0.7f, by + ny * hs * 0.7f, bx - nx * hs * 0.7f, by - ny * hs * 0.7f);
        }
    }

    // ---- glowing curved arrows ----

    /** A thick glowing arc from a spell to its target, with a bright pulse running along it. */
    public static void arc(final Graphics g, final float x1, final float y1, final float x2, final float y2, final Color color, final float thick) {
        final float dx = x2 - x1, dy = y2 - y1;
        final float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 2f) {
            return;
        }
        //bend upward like Arena's arcs
        final float bend = len * 0.35f;
        final float cx = (x1 + x2) / 2f - dy / len * bend * (dx >= 0 ? 1f : -1f) * 0.6f;
        final float cy = (y1 + y2) / 2f - bend;
        final int n = 28;
        final float[] px = new float[n + 1], py = new float[n + 1];
        for (int i = 0; i <= n; i++) {
            final float t = (float) i / n, u = 1f - t;
            px[i] = u * u * x1 + 2f * u * t * cx + t * t * x2;
            py[i] = u * u * y1 + 2f * u * t * cy + t * t * y2;
        }
        final Color glow = new Color(color.r, color.g, color.b, 0.18f);
        final Color mid = new Color(color.r, color.g, color.b, 0.55f);
        final Color core = new Color(Math.min(1f, color.r + 0.4f), Math.min(1f, color.g + 0.4f), Math.min(1f, color.b + 0.4f), 0.95f);
        for (int i = 0; i < n; i++) {
            final float taper = 0.55f + 0.45f * i / n; //thin at the source, thick at the target
            line(g, thick * 3.4f * taper, glow, px[i], py[i], px[i + 1], py[i + 1]);
        }
        for (int i = 0; i < n; i++) {
            final float taper = 0.55f + 0.45f * i / n;
            line(g, thick * 1.5f * taper, mid, px[i], py[i], px[i + 1], py[i + 1]);
            line(g, Math.max(1f, thick * 0.55f * taper), core, px[i], py[i], px[i + 1], py[i + 1]);
        }
        //the pulse
        final float t = (System.currentTimeMillis() % 900L) / 900f;
        final int k = Math.min(n, (int) (t * n));
        g.fillCircle(new Color(1f, 1f, 1f, 0.9f), px[k], py[k], thick * 1.1f);
        g.fillCircle(new Color(color.r, color.g, color.b, 0.35f), px[k], py[k], thick * 2.4f);
        //the head
        final float hx = px[n] - px[n - 2], hy = py[n] - py[n - 2];
        final float hl = (float) Math.sqrt(hx * hx + hy * hy);
        if (hl > 0f) {
            final float ux = hx / hl, uy = hy / hl, hs = thick * 3.6f;
            final float bx = px[n] - ux * hs * 1.4f, by = py[n] - uy * hs * 1.4f;
            g.fillTriangle(core, px[n], py[n], bx - uy * hs, by + ux * hs, bx + uy * hs, by - ux * hs);
        }
        //a ring where it lands
        g.drawCircle(Math.max(2f, thick * 0.6f), mid, x2, y2, thick * 4f);
    }

    // ---- thick lines: GL line widths are stuck at 1px on phones, so lines are soft quads ----
    private static Texture lineTex;

    private static Texture lineTex() {
        if (lineTex == null) {
            final int w = 4, h = 32;
            final Pixmap p = new Pixmap(w, h, Pixmap.Format.RGBA8888);
            p.setBlending(Pixmap.Blending.None);
            for (int y = 0; y < h; y++) {
                final float d = Math.abs((y + 0.5f) / h * 2f - 1f); //0 in the middle, 1 at the edge
                final float a = d < 0.55f ? 1f : Math.max(0f, 1f - (d - 0.55f) / 0.45f);
                for (int x = 0; x < w; x++) {
                    p.drawPixel(x, y, Color.rgba8888(1f, 1f, 1f, a));
                }
            }
            lineTex = new Texture(p);
            lineTex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            p.dispose();
        }
        return lineTex;
    }

    /** A line of any thickness, with soft edges. */
    public static void line(final Graphics g, final float thick, final Color c, final float x1, final float y1, final float x2, final float y2) {
        final float dx = x2 - x1, dy = y2 - y1;
        final float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 0.5f || c.a <= 0f) {
            return;
        }
        final float t = Math.max(1.5f, thick * 1.35f); //the soft edge eats a little
        final float deg = (float) Math.toDegrees(Math.atan2(dy, dx));
        final float old = g.getfloatAlphaComposite();
        g.setColorRGBA(c.r, c.g, c.b, c.a * old);
        g.drawRotatedImage(lineTex(), x1, y1 - t / 2f, len + t * 0.3f, t, x1, y1, -deg);
        g.resetColorRGBA(old);
        g.setAlphaComposite(old);
    }

    /** The middle of a rectangle, for aiming. */
    public static float cx(final Rectangle r) {
        return r.x + r.width / 2f;
    }

    public static float cy(final Rectangle r) {
        return r.y + r.height / 2f;
    }
}
