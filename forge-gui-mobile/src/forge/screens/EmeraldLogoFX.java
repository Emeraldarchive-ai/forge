package forge.screens;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;

import forge.Graphics;

/**
 * The Emerald's Forge logo on the Classic/Adventure menu, brought to life:
 *
 *   - an entrance: the logo grows in with a little overshoot and a flash of emerald light
 *   - emerald and gold light rays turning slowly behind it, and a breathing emerald glow
 *   - the logo floats gently and breathes
 *   - embers rise from the forge, flickering and drifting
 *   - the emerald gem at its heart pulses, with a star glint now and then
 *   - sparkles twinkle around the emblem's rim
 *   - a shine sweeps across the logo itself every few seconds (a small shader adds light only where
 *     the logo is, so the shine follows its shape)
 */
final class EmeraldLogoFX {
    //where the emerald gem sits in the logo image (fractions of its width and height)
    private static final float GEM_X = 0.502f, GEM_Y = 0.40f;
    //the round emblem behind the banner (centre and radius as fractions of the logo width)
    private static final float RIM_X = 0.5f, RIM_Y = 0.43f, RIM_R = 0.40f;

    private static final Color EMERALD = new Color(0.20f, 1f, 0.55f, 1f);
    private static final Color EMERALD_HOT = new Color(0.75f, 1f, 0.85f, 1f);
    private static final Color GOLD = new Color(1f, 0.80f, 0.38f, 1f);
    private static final Color EMBER = new Color(1f, 0.55f, 0.18f, 1f);

    private static final int EMBERS = 34, SPARKLES = 12;
    private static final float INTRO = 1.3f;

    private static float introStart = -1f;
    private static ShaderProgram shine;
    private static boolean shineTried;

    private static final String SHINE_FRAG = "#ifdef GL_ES\n"
            + "precision mediump float;\n"
            + "#endif\n"
            + "varying vec4 v_color;\n"
            + "varying vec2 v_texCoords;\n"
            + "uniform sampler2D u_texture;\n"
            + "uniform float u_pos;\n"
            + "uniform float u_width;\n"
            + "uniform float u_strength;\n"
            + "void main() {\n"
            + "    vec4 c = texture2D(u_texture, v_texCoords);\n"
            + "    float d = (v_texCoords.x + v_texCoords.y * 0.45) - u_pos;\n"
            + "    float band = 1.0 - smoothstep(0.0, u_width, abs(d));\n"
            + "    c.rgb += vec3(1.0, 0.97, 0.85) * band * u_strength * c.a;\n"
            + "    gl_FragColor = c * v_color;\n"
            + "}";

    private EmeraldLogoFX() { }

    private static final Color scratch = new Color();

    private static Color rgba(final Color c, final float a) {
        return scratch.set(c.r, c.g, c.b, EmeraldFX.clamp01(a));
    }

    private static float easeOutBack(final float x) {
        final float c1 = 1.70158f, c3 = c1 + 1f;
        final float p = x - 1f;
        return 1f + c3 * p * p * p + c1 * p * p;
    }

    /**
     * Draws the logo with all its effects, fitted between top and bottom like EmeraldSplash.drawLogo.
     * alpha fades everything (the menu fading out).
     */
    static void draw(final Graphics g, final float screenW, final float top, final float bottom, final float alpha, final Texture logo) {
        if (logo == null) {
            return;
        }
        final float t = EmeraldFX.time();
        if (introStart < 0f) {
            introStart = t;
        }
        final float intro = EmeraldFX.clamp01((t - introStart) / INTRO);

        //logo size and place (same fit as the loading screen)
        final float ratio = (float) logo.getWidth() / logo.getHeight();
        float w = screenW * 0.85f;
        float h = w / ratio;
        final float room = Math.max(1f, bottom - top);
        if (h > room) {
            h = room;
            w = h * ratio;
        }
        final float cx = screenW / 2;
        final float bob = EmeraldFX.sin(t * 1.6f) * h * 0.012f;
        final float cy = top + room / 2 + bob;
        final float breathe = 1f + 0.012f * EmeraldFX.sin(t * 2.1f);
        final float scale = (intro < 1f ? 0.82f + 0.18f * easeOutBack(intro) : 1f) * breathe;
        final float lw = w * scale, lh = h * scale;
        final float lx = cx - lw / 2, ly = cy - lh / 2;
        final float gemX = lx + lw * GEM_X, gemY = ly + lh * GEM_Y;
        final float fadeIn = EmeraldFX.clamp01(intro * 2.2f) * alpha;
        final float oldAlpha = g.getfloatAlphaComposite();

        // ---- behind the logo: rays, glow, embers (additive light)
        int[] blend = EmeraldFX.additive(g);
        g.setAlphaComposite(fadeIn);
        final float pulse = 0.5f + 0.5f * EmeraldFX.sin(t * 2.4f);
        final float raySize = lw * 1.9f;
        EmeraldFX.texRotated(g, EmeraldFX.rays(), gemX, gemY, raySize, t * 6f, rgba(EMERALD, 0.26f + 0.10f * pulse));
        EmeraldFX.texRotated(g, EmeraldFX.rays(), gemX, gemY, raySize * 0.8f, -t * 4f + 11f, rgba(GOLD, 0.13f + 0.06f * pulse));
        EmeraldFX.tex(g, EmeraldFX.soft(), cx - lw * 0.75f, cy - lh * 0.75f, lw * 1.5f, lh * 1.5f, rgba(EMERALD, 0.22f + 0.12f * pulse));
        drawEmbers(g, t, lx, ly, lw, lh, true);
        EmeraldFX.restoreBlend(g, blend);

        // ---- the logo, with the shine sweeping across it
        g.setAlphaComposite(fadeIn);
        drawLogoWithShine(g, logo, lx, ly, lw, lh, t);

        // ---- in front: gem pulse, rim sparkles, a few embers, the entrance flash
        blend = EmeraldFX.additive(g);
        final float gemPulse = 0.5f + 0.5f * EmeraldFX.sin(t * 3.1f);
        final float gemGlow = lw * (0.10f + 0.03f * gemPulse);
        EmeraldFX.tex(g, EmeraldFX.soft(), gemX - gemGlow, gemY - gemGlow, gemGlow * 2, gemGlow * 2, rgba(EMERALD, 0.35f + 0.25f * gemPulse));
        //a star glint on the gem every few seconds
        final float glint = EmeraldFX.repeat(t + 1.1f, 3.7f);
        if (glint < 0.6f) {
            final float k = EmeraldFX.sin(glint / 0.6f * (float) Math.PI);
            final float gs = lw * 0.09f * (0.6f + 0.6f * k);
            EmeraldFX.texRotated(g, EmeraldFX.flare(), gemX, gemY, gs * 2, 45f * glint, rgba(EMERALD_HOT, 0.95f * k));
        }
        drawSparkles(g, t, lx, ly, lw, lh);
        drawEmbers(g, t, lx, ly, lw, lh, false);
        if (intro < 1f) { //entrance flash
            final float flash = intro < 0.25f ? intro / 0.25f : 1f - (intro - 0.25f) / 0.75f;
            final float fs = lw * (0.45f + 0.6f * intro);
            g.setAlphaComposite(alpha);
            EmeraldFX.tex(g, EmeraldFX.soft(), gemX - fs, gemY - fs, fs * 2, fs * 2, rgba(EMERALD_HOT, 0.55f * EmeraldFX.clamp01(flash)));
            EmeraldFX.texRotated(g, EmeraldFX.flare(), gemX, gemY, fs * 1.4f, 20f * intro, rgba(Color.WHITE, 0.65f * EmeraldFX.clamp01(flash)));
        }
        EmeraldFX.restoreBlend(g, blend);
        g.setAlphaComposite(oldAlpha);
        Gdx.graphics.requestRendering(); //keep it moving
    }

    //embers rise from the forge at the bottom of the emblem, flickering and drifting sideways
    private static void drawEmbers(final Graphics g, final float t, final float lx, final float ly, final float lw, final float lh, final boolean behind) {
        for (int i = 0; i < EMBERS; i++) {
            if ((i % 4 == 0) == behind) {
                continue; //a quarter of them pass in front of the logo
            }
            final float life = 2.6f + 1.8f * EmeraldFX.hash01(i * 3 + 1);
            final float local = EmeraldFX.repeat(t + EmeraldFX.hash01(i * 7 + 2) * life, life);
            final int cycle = (int) Math.floor((t + EmeraldFX.hash01(i * 7 + 2) * life) / life);
            final float p = local / life;
            final float startX = lx + lw * (0.18f + 0.64f * EmeraldFX.hash01(i * 11 + cycle * 5));
            final float startY = ly + lh * (0.72f + 0.12f * EmeraldFX.hash01(i * 13 + cycle * 3));
            final float rise = lh * (0.55f + 0.35f * EmeraldFX.hash01(i * 17 + 4));
            final float x = startX + EmeraldFX.sin(t * (1.2f + EmeraldFX.hash01(i)) + i) * lw * 0.025f + (EmeraldFX.hash01(i * 19) - 0.5f) * lw * 0.12f * p;
            final float y = startY - rise * p;
            final float flicker = 0.65f + 0.35f * EmeraldFX.sin(t * (9f + 5f * EmeraldFX.hash01(i * 23)) + i);
            final float life01 = EmeraldFX.sin(p * (float) Math.PI); //fade in, then out
            final float a = life01 * flicker * (behind ? 1f : 0.8f);
            final float size = lw * (0.014f + 0.014f * EmeraldFX.hash01(i * 29)) * (1f - 0.4f * p);
            final Color c = (i % 3 == 0) ? GOLD : EMBER;
            EmeraldFX.tex(g, EmeraldFX.soft(), x - size * 2.5f, y - size * 2.5f, size * 5, size * 5, rgba(c, a * 0.55f));
            EmeraldFX.tex(g, EmeraldFX.soft(), x - size, y - size, size * 2, size * 2, rgba(Color.WHITE, a * 0.7f));
        }
    }

    //sparkles twinkling around the emblem's rim
    private static void drawSparkles(final Graphics g, final float t, final float lx, final float ly, final float lw, final float lh) {
        final float rx = lx + lw * RIM_X, ry = ly + lh * RIM_Y;
        for (int i = 0; i < SPARKLES; i++) {
            final float period = 2.2f + 1.6f * EmeraldFX.hash01(i * 31);
            final float local = EmeraldFX.repeat(t + EmeraldFX.hash01(i * 37) * period, period);
            if (local > 0.7f) {
                continue;
            }
            final int cycle = (int) Math.floor((t + EmeraldFX.hash01(i * 37) * period) / period);
            final float k = EmeraldFX.sin(local / 0.7f * (float) Math.PI);
            final double ang = EmeraldFX.hash01(i * 41 + cycle * 7) * Math.PI * 2;
            final float r = lw * RIM_R * (0.92f + 0.12f * EmeraldFX.hash01(i * 43 + cycle));
            final float x = rx + (float) Math.cos(ang) * r;
            final float y = ry + (float) Math.sin(ang) * r * 0.98f;
            final float s = lw * (0.035f + 0.03f * EmeraldFX.hash01(i * 47)) * k;
            EmeraldFX.texRotated(g, EmeraldFX.flare(), x, y, s * 2, 30f * local, rgba(i % 2 == 0 ? EMERALD_HOT : GOLD, 0.9f * k));
        }
    }

    //the logo, drawn through a small shader that adds a band of light moving across it
    private static void drawLogoWithShine(final Graphics g, final Texture logo, final float x, final float y, final float w, final float h, final float t) {
        if (!shineTried) {
            shineTried = true;
            try {
                final ShaderProgram p = new ShaderProgram(forge.util.Shaders.grayscaleVert, SHINE_FRAG);
                if (p.isCompiled()) {
                    shine = p;
                } else {
                    System.err.println("Emerald's Forge logo shine shader: " + p.getLog());
                    p.dispose();
                }
            } catch (final Exception e) {
                e.printStackTrace();
            }
        }
        final float sweep = EmeraldFX.repeat(t, 4.6f);
        final boolean shining = shine != null && sweep < 1.4f;
        if (!shining) {
            g.drawImage(logo, x, y, w, h);
            return;
        }
        final SpriteBatch batch = g.getBatch();
        batch.flush();
        shine.bind();
        shine.setUniformf("u_pos", -0.3f + sweep / 1.4f * 1.9f);
        shine.setUniformf("u_width", 0.16f);
        shine.setUniformf("u_strength", 0.55f);
        batch.setShader(shine);
        g.drawImage(logo, x, y, w, h);
        batch.setShader(null);
    }

    /** Called when the menu closes, so a later menu plays the entrance again. */
    static void reset() {
        introStart = -1f;
    }
}
