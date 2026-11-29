package forge.screens;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.Align;

import forge.Graphics;
import forge.assets.FSkinFont;

/**
 * The Emerald's Forge loading bar: a slim pill of dark glass with an emerald fill that eases forward,
 * a gold-tinted gradient and gloss, a shimmer gliding along it, a glowing leading edge that throws
 * sparks, the loading message on the left and the percentage on the right. While nothing measurable
 * is loading, a bright segment glides back and forth instead.
 */
final class EmeraldLoadingBar {
    private static final Color TRACK = new Color(0.02f, 0.07f, 0.05f, 0.80f);
    private static final Color TRACK_EDGE = new Color(1f, 1f, 1f, 0.16f);
    private static final Color FILL_DEEP = new Color(0.03f, 0.42f, 0.24f, 1f);
    private static final Color FILL_LEFT = new Color(0.08f, 0.62f, 0.36f, 1f);
    private static final Color FILL_RIGHT = new Color(0.42f, 1f, 0.66f, 1f);
    private static final Color EMERALD = new Color(0.20f, 1f, 0.55f, 1f);
    private static final Color EMERALD_HOT = new Color(0.78f, 1f, 0.88f, 1f);
    private static final Color GOLD = new Color(1f, 0.84f, 0.45f, 1f);
    private static final Color TEXT = new Color(0.86f, 1f, 0.92f, 0.92f);
    private static final Color CLEAR = new Color(1f, 1f, 1f, 0f);
    private static final int SPARKS = 12;

    private static float shown;
    private static final Color scratch = new Color();

    private EmeraldLoadingBar() { }

    private static Color rgba(final Color c, final float a) {
        return scratch.set(c.r, c.g, c.b, EmeraldFX.clamp01(a));
    }

    /**
     * @param target  0..1 progress as shown (already eased), or a negative value when nothing measurable is loading
     * @param barH    the bar's thickness; text goes above it
     */
    static void draw(final Graphics g, final float x, final float y, final float w, final float barH, final float target, final String message) {
        final float t = EmeraldFX.time();
        final float r = barH / 2;
        final boolean indeterminate = target < 0f;

        //the caller passes the already-eased value (SplashScreen's shownFraction, which startup waits on)
        if (!indeterminate) {
            shown = EmeraldFX.clamp01(target);
        }

        //a faint emerald aura under the whole bar
        int[] blend = EmeraldFX.additive(g);
        EmeraldFX.tex(g, EmeraldFX.fade(), x - barH, y - barH * 1.5f, w + barH * 2, barH * 4, rgba(EMERALD, 0.10f));
        EmeraldFX.restoreBlend(g, blend);

        //the glass track
        g.fillRoundRect(TRACK, x, y, w, barH, r);
        g.fillRect(rgba(Color.WHITE, 0.07f), x + r, y + barH * 0.12f, w - 2 * r, barH * 0.22f);
        g.drawRoundRect(Math.max(1f, barH * 0.06f), TRACK_EDGE, x, y, w, barH, r);

        final float pad = Math.max(1f, barH * 0.14f);
        final float ix = x + pad, iy = y + pad, iw = w - 2 * pad, ih = barH - 2 * pad, ir = ih / 2;
        float headX;
        if (indeterminate) {
            //a bright segment gliding back and forth
            final float seg = iw * 0.28f;
            final float p = 0.5f - 0.5f * (float) Math.cos(t * 2.2f);
            final float sx = ix + (iw - seg) * p;
            g.fillRoundRect(FILL_DEEP, sx, iy, seg, ih, ir);
            g.fillGradientRect(rgba(FILL_RIGHT, 0f), FILL_RIGHT, false, sx + ir, iy, seg / 2 - ir, ih);
            g.fillGradientRect(FILL_RIGHT, rgba(FILL_RIGHT, 0f), false, sx + seg / 2, iy, seg / 2 - ir, ih);
            headX = sx + seg / 2;
        } else {
            final float fw = shown > 0f ? Math.max(ih, iw * shown) : 0f;
            headX = ix + fw;
            if (fw > 0f) {
                //the fill: deep emerald pill, a gradient toward bright emerald, and a glossy top
                g.fillRoundRect(FILL_DEEP, ix, iy, fw, ih, ir);
                if (fw > 2 * ir) {
                    g.fillGradientRect(FILL_LEFT, FILL_RIGHT, false, ix + ir * 0.5f, iy + ih * 0.12f, fw - ir, ih * 0.76f);
                    g.fillGradientRect(rgba(Color.WHITE, 0.32f), CLEAR, true, ix + ir * 0.6f, iy + ih * 0.10f, fw - ir * 1.2f, ih * 0.42f);
                }
                //a shimmer gliding along the fill
                final float s = EmeraldFX.repeat(t, 2.0f) / 1.3f;
                if (s < 1f && g.startClip(ix, iy, fw, ih)) {
                    blend = EmeraldFX.additive(g);
                    final float band = Math.max(ih * 3f, iw * 0.16f);
                    EmeraldFX.tex(g, EmeraldFX.fade(), ix - band + (fw + band) * s, iy, band, ih, rgba(EMERALD_HOT, 0.55f));
                    EmeraldFX.restoreBlend(g, blend);
                }
                g.endClip();
            }
        }

        //the glowing leading edge and its sparks
        if (indeterminate || shown > 0f) {
            final float hy = y + barH / 2;
            final float pulse = 0.5f + 0.5f * EmeraldFX.sin(t * 6f);
            blend = EmeraldFX.additive(g);
            final float glow = barH * (2.2f + 0.4f * pulse);
            EmeraldFX.tex(g, EmeraldFX.soft(), headX - glow, hy - glow, glow * 2, glow * 2, rgba(EMERALD, 0.55f));
            EmeraldFX.texRotated(g, EmeraldFX.flare(), headX, hy, barH * (2.4f + 0.6f * pulse), t * 40f, rgba(EMERALD_HOT, 0.85f));
            EmeraldFX.tex(g, EmeraldFX.soft(), headX - barH * 0.5f, hy - barH * 0.5f, barH, barH, rgba(Color.WHITE, 0.9f));
            for (int i = 0; i < SPARKS; i++) {
                final float life = 0.55f + 0.5f * EmeraldFX.hash01(i * 5 + 1);
                final float local = EmeraldFX.repeat(t + EmeraldFX.hash01(i * 9 + 3) * life, life);
                final int cycle = (int) Math.floor((t + EmeraldFX.hash01(i * 9 + 3) * life) / life);
                final float p = local / life;
                final double ang = Math.PI * (0.62 + 0.76 * EmeraldFX.hash01(i * 13 + cycle * 7)); //backwards, up or down
                final float speed = barH * (2.5f + 3.5f * EmeraldFX.hash01(i * 17 + cycle));
                final float dist = speed * (1f - (1f - p) * (1f - p)); //slowing down
                final float sx = headX + (float) Math.cos(ang) * dist;
                final float sy = hy - (float) Math.sin(ang - Math.PI) * dist * 0.9f + barH * 0.8f * p * p; //a little gravity
                final float a = (1f - p) * (0.6f + 0.4f * EmeraldFX.sin(t * 30f + i));
                final float ss = barH * (0.16f + 0.12f * EmeraldFX.hash01(i * 19)) * (1f - 0.5f * p);
                EmeraldFX.tex(g, EmeraldFX.soft(), sx - ss * 2, sy - ss * 2, ss * 4, ss * 4, rgba(i % 3 == 0 ? GOLD : EMERALD, a * 0.6f));
                g.fillRect(rgba(EMERALD_HOT, a), sx - ss / 2, sy - ss / 2, ss, ss);
            }
            EmeraldFX.restoreBlend(g, blend);
        }

        //the message on the left and the percentage on the right, above the bar
        final FSkinFont font = FSkinFont.get(11);
        final float textH = font.getLineHeight() * 1.2f;
        final float ty = y - textH - barH * 0.45f;
        if (message != null && !message.isEmpty()) {
            g.drawText(message, font, TEXT, x + r * 0.5f, ty, w * 0.75f, textH, false, Align.left, true);
        }
        if (!indeterminate) {
            final String percent = Math.round(shown * 100f) + "%";
            final float glowA = 0.75f + 0.25f * EmeraldFX.sin(t * 3f);
            g.drawText(percent, FSkinFont.get(12), rgba(GOLD, glowA), x + w * 0.5f, ty, w * 0.5f - r * 0.5f, textH, false, Align.right, true);
        }
        Gdx.graphics.requestRendering();
    }
}
