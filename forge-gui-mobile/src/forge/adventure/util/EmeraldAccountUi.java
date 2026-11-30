package forge.adventure.util;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.github.tommyettinger.textra.TypingLabel;

/** Emerald's Forge profile pieces: the username box, your picture button, the gem icon and the XP bar (V.12). */
public final class EmeraldAccountUi {
    private static Texture white;
    private static Table nameBox;

    private EmeraldAccountUi() { }

    static Texture white() {
        if (white == null) {
            final Pixmap p = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
            p.setColor(Color.WHITE);
            p.fill();
            white = new Texture(p);
            p.dispose();
        }
        return white;
    }

    private static TypingLabel label(final String text) {
        final TypingLabel l = Controls.newTypingLabel(text);
        l.skipToTheEnd();
        return l;
    }

    // ---- username ----

    /** Whether the username box is up. */
    public static boolean isAsking() {
        return nameBox != null;
    }

    /**
     * Asks for a username. required: the first time, with no way out until a name is set (the profile is made then).
     * after runs once a name is saved, or when an optional box is closed.
     */
    public static void askName(final Stage stage, final boolean required, final Runnable after) {
        if (nameBox != null) {
            return;
        }
        final boolean portrait = stage.getHeight() > stage.getWidth();
        final float panelW = Math.min(stage.getWidth() - 20, portrait ? 9999 : 360);
        final Table root = new Table();
        root.setFillParent(true);
        root.setTouchable(Touchable.enabled);
        root.setBackground(Controls.getSkin().newDrawable("white-pixel", new Color(0f, 0.02f, 0.03f, required ? 0.8f : 0.6f)));
        final Table panel = new Table();
        panel.setBackground(Controls.getSkin().newDrawable("white-pixel", new Color(0.02f, 0.08f, 0.09f, 0.92f)));
        panel.pad(portrait ? 14 : 10);
        panel.add(label(required ? "[%130][#7CFFCB]Make your profile" : "[%130][#7CFFCB]Change your username")).padBottom(6).row();
        final TypingLabel info = label(required
                ? "[#A9C9BE]Your profile is shared by all your Adventure saves: your username, level, gems and everything "
                + "from the Shop. Your username is your name in duels, and you can change it any time."
                : "[#A9C9BE]Your username is your name in duels. Now: [#E9FFF5]" + EmeraldAccount.username().replace("[", "[["));
        info.setWrap(true);
        info.setWidth(panelW - 20);
        info.layout();
        panel.add(info).width(panelW - 20).padBottom(8).row();
        final TypingLabel error = label("");
        panel.add(error).padBottom(4).row();
        final Runnable type = () -> Gdx.input.getTextInput(new Input.TextInputListener() {
            @Override
            public void input(final String text) {
                Gdx.app.postRunnable(() -> {
                    if (EmeraldAccount.setUsername(text)) {
                        closeName();
                        if (after != null) {
                            after.run();
                        }
                    } else {
                        error.setText("[#FF9E9E]Type a name with at least one letter or number (up to "
                                + EmeraldAccount.NAME_MAX + ").");
                        error.skipToTheEnd();
                    }
                });
            }

            @Override
            public void canceled() {
                //keep the box up
            }
        }, "Username (up to " + EmeraldAccount.NAME_MAX + " letters)", required ? "" : EmeraldAccount.username(), "Username");
        final Table buttons = new Table();
        buttons.add(Controls.newTextButton(required ? "Type your username" : "Type a new username", type))
                .width(portrait ? 200 : 160).height(portrait ? 32 : 24).pad(3);
        if (!required) {
            buttons.add(Controls.newTextButton("Cancel", () -> {
                closeName();
                if (after != null) {
                    after.run();
                }
            })).width(portrait ? 100 : 80).height(portrait ? 32 : 24).pad(3);
        }
        panel.add(buttons).row();
        root.add(panel).width(panelW);
        EmeraldGlass.apply(root);
        nameBox = root;
        stage.addActor(root);
        root.toFront();
    }

    private static void closeName() {
        if (nameBox != null) {
            nameBox.remove();
            nameBox = null;
        }
    }

    // ---- your picture, top-left of the Adventure menu ----

    /** Your picture with its frame, your level badge and your username; tapping it opens your profile card. */
    public static Table pictureButton(final Stage stage, final float pic) {
        final Table t = new Table();
        t.setTouchable(Touchable.enabled);
        final Picture p = new Picture();
        t.add(p).size(pic * (1f + 2f * EmeraldCosmetics.ANIM_PAD)).padRight(9); //room for the level badge
        final Table who = new Table();
        who.defaults().left();
        final TypingLabel name = label("");
        final TypingLabel level = label("");
        who.add(name).row();
        who.add(level).row();
        t.add(who).left();
        final Runnable refresh = () -> {
            name.setText("[#E9FFF5]" + EmeraldAccount.username().replace("[", "[["));
            name.skipToTheEnd();
            final int lv = EmeraldAccount.level();
            level.setText("[" + EmeraldAccount.levelColor(lv) + "]Lv " + lv);
            level.skipToTheEnd();
        };
        refresh.run();
        p.refresh = refresh;
        t.addListener(new ClickListener() {
            @Override
            public void clicked(final InputEvent event, final float x, final float y) {
                if (EmeraldAccount.exists()) {
                    EmeraldGlass.playClick();
                    EmeraldProfile.show(stage);
                }
            }
        });
        return t;
    }

    /** The picture: avatar (or your initial), frame, and a level badge in the corner. Keeps itself up to date. */
    static final class Picture extends Widget {
        Runnable refresh;
        private String shown = "";

        @Override
        public void draw(final Batch batch, final float parentAlpha) {
            final String now = EmeraldAccount.username() + "|" + EmeraldAccount.level();
            if (!now.equals(shown) && refresh != null) {
                shown = now;
                refresh.run();
            }
            final EmeraldCosmetics.Item f = EmeraldCosmetics.equippedFrame();
            final String style = f == null ? "" : f.color;
            final boolean anim = EmeraldCosmetics.isAnim(style);
            final float fp = anim ? EmeraldCosmetics.ANIM_PAD : EmeraldCosmetics.FRAME_PAD;
            final float size = Math.min(getWidth(), getHeight());
            final float pad = size * fp / (1f + 2f * fp);
            final float x = getX() + pad, y = getY() + pad, w = size - pad * 2f;
            final float a = parentAlpha * getColor().a;
            batch.setColor(0.02f, 0.10f, 0.10f, 0.9f * a);
            batch.draw(white(), x, y, w, w);
            batch.setColor(1f, 1f, 1f, a);
            TextureRegion avatar = null;
            try {
                avatar = EmeraldAvatars.currentFrame();
                if (avatar == null && Current.player() != null) {
                    avatar = Current.player().avatar();
                }
            } catch (final Exception ignored) {
                //no picture
            }
            if (avatar != null) {
                batch.draw(avatar, x, y, w, w);
            } else {
                //no picture yet: an emerald
                batch.setColor(0.24f, 1f, 0.69f, 0.85f * a);
                final float s = w * 0.42f;
                batch.draw(white(), x + w / 2f - s / 2f, y + w / 2f - s / 2f, s / 2f, s / 2f, s, s, 1f, 1.3f, 45f, 0, 0, 1, 1, false, false);
            }
            batch.setColor(1f, 1f, 1f, a);
            try {
                if (anim) {
                    final TextureRegion fr = EmeraldCosmetics.animFrame(style, EmeraldEmotes.time());
                    if (fr != null) {
                        batch.draw(fr, getX(), getY(), size, size);
                    }
                } else if (!style.isEmpty()) {
                    batch.draw(EmeraldCosmetics.frameTexture(style, EmeraldEmotes.time()), getX(), getY(), size, size);
                }
            } catch (final Exception ignored) {
                //no frame
            }
            //level badge: a little diamond in the level's colour, bottom-right
            final Color c = Color.valueOf(EmeraldAccount.levelColor(EmeraldAccount.level()).replace("#", ""));
            final float b = size * 0.26f;
            batch.setColor(0.02f, 0.06f, 0.07f, a);
            batch.draw(white(), getX() + size - b * 1.1f - 1.5f, getY() + 0.4f * b - 1.5f, b / 2f + 1.5f, b / 2f + 1.5f,
                    b + 3f, b + 3f, 1f, 1f, 45f, 0, 0, 1, 1, false, false);
            batch.setColor(c.r, c.g, c.b, a);
            batch.draw(white(), getX() + size - b * 1.1f, getY() + 0.4f * b, b / 2f, b / 2f, b, b, 1f, 1f, 45f, 0, 0, 1, 1, false, false);
            batch.setColor(Color.WHITE);
            if (anim) {
                Gdx.graphics.requestRendering(); //the frame moves
            }
        }
    }

    // ---- small pieces ----

    private static Texture gem;
    private static boolean gemTried;

    /** The gem picture (assets/emerald/gem.png), or null when the build has none. */
    static Texture gemTexture() {
        if (!gemTried) {
            gemTried = true;
            try {
                final com.badlogic.gdx.files.FileHandle f = Gdx.files.internal("emerald/gem.png");
                if (f.exists()) {
                    gem = new Texture(f, true);
                    gem.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear);
                }
            } catch (final Exception e) {
                e.printStackTrace();
                gem = null;
            }
        }
        return gem;
    }

    private static Texture glow, sparkle;

    /** A soft round glow, white, fading to nothing at the edge. */
    private static Texture glow() {
        if (glow == null) {
            final int n = 64;
            final Pixmap p = new Pixmap(n, n, Pixmap.Format.RGBA8888);
            p.setBlending(Pixmap.Blending.None);
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    final float dx = (x + 0.5f) / n * 2f - 1f, dy = (y + 0.5f) / n * 2f - 1f;
                    final float d = Math.min(1f, (float) Math.sqrt(dx * dx + dy * dy));
                    final float a = (1f - d) * (1f - d);
                    p.setColor(1f, 1f, 1f, a);
                    p.drawPixel(x, y);
                }
            }
            glow = new Texture(p);
            glow.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            p.dispose();
        }
        return glow;
    }

    /** A four-pointed star glint with a bright centre. */
    private static Texture sparkle() {
        if (sparkle == null) {
            final int n = 64;
            final Pixmap p = new Pixmap(n, n, Pixmap.Format.RGBA8888);
            p.setBlending(Pixmap.Blending.None);
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    final float dx = Math.abs((x + 0.5f) / n * 2f - 1f), dy = Math.abs((y + 0.5f) / n * 2f - 1f);
                    final float rayX = (1f - dx) * (float) Math.exp(-dy * dy * 220f);
                    final float rayY = (1f - dy) * (float) Math.exp(-dx * dx * 220f);
                    final float core = (float) Math.exp(-(dx * dx + dy * dy) * 40f);
                    final float a = Math.min(1f, Math.max(rayX, rayY) * 0.9f + core);
                    p.setColor(1f, 1f, 1f, a);
                    p.drawPixel(x, y);
                }
            }
            sparkle = new Texture(p);
            sparkle.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            p.dispose();
        }
        return sparkle;
    }

    /**
     * The gem currency's icon: the gem picture (a drawn emerald if the picture is missing), with a clean effect:
     * a soft glow that breathes, a gentle float, and a star glint that flashes across a facet every few seconds.
     */
    public static final class GemIcon extends Widget {
        private static final float GLINT_EVERY = 3.2f, GLINT_LENGTH = 0.55f;

        @Override
        public void draw(final Batch batch, final float parentAlpha) {
            final float a = parentAlpha * getColor().a;
            final float t = (System.nanoTime() / 1_000_000L % 1_000_000L) / 1000f; //seconds, wrapping every ~16 minutes
            final Texture tex = gemTexture();
            final float s = Math.min(getWidth(), getHeight());
            final float cx = getX() + getWidth() / 2f, cy = getY() + getHeight() / 2f + s * 0.035f * (float) Math.sin(t * 1.7f);
            final int src = batch.getBlendSrcFunc(), dst = batch.getBlendDstFunc();
            //glow behind, breathing slowly, in the gem's own colours
            batch.setBlendFunction(com.badlogic.gdx.graphics.GL20.GL_SRC_ALPHA, com.badlogic.gdx.graphics.GL20.GL_ONE);
            final float g = s * 1.5f, pulse = 0.28f + 0.14f * (float) Math.sin(t * 2.1f);
            batch.setColor(0.75f, 0.55f, 1f, pulse * a);
            batch.draw(glow(), cx - g / 2f, cy - g / 2f, g, g);
            batch.setColor(0.35f, 0.95f, 0.9f, pulse * 0.7f * a);
            batch.draw(glow(), cx - g * 0.35f, cy - g * 0.42f, g * 0.7f, g * 0.7f);
            batch.setBlendFunction(src, dst);
            //the gem
            batch.setColor(1f, 1f, 1f, a);
            if (tex != null) {
                batch.draw(tex, cx - s / 2f, cy - s / 2f, s, s);
            } else {
                final float e = s * 0.62f;
                batch.setColor(0.03f, 0.35f, 0.22f, a); //dark edge
                drawDiamond(batch, cx, cy, e * 1.12f);
                batch.setColor(0.18f, 0.86f, 0.55f, a); //body
                drawDiamond(batch, cx, cy, e);
                batch.setColor(0.62f, 1f, 0.84f, a); //top facet
                drawDiamond(batch, cx - e * 0.12f, cy + e * 0.16f, e * 0.42f);
            }
            //glints: a big one on the upper-left facet, a small one on the right half a cycle later
            batch.setBlendFunction(com.badlogic.gdx.graphics.GL20.GL_SRC_ALPHA, com.badlogic.gdx.graphics.GL20.GL_ONE);
            glint(batch, t, 0f, cx - s * 0.17f, cy + s * 0.2f, s * 0.62f, a);
            glint(batch, t, GLINT_EVERY / 2f, cx + s * 0.2f, cy - s * 0.02f, s * 0.36f, a);
            batch.setBlendFunction(src, dst);
            batch.setColor(Color.WHITE);
            Gdx.graphics.requestRendering(); //keeps moving
        }

        private static void glint(final Batch batch, final float t, final float offset, final float x, final float y,
                                  final float size, final float a) {
            final float phase = ((t + offset) % GLINT_EVERY) / GLINT_LENGTH;
            if (phase >= 1f) {
                return;
            }
            final float k = (float) Math.sin(phase * Math.PI); //grows in, shrinks out
            final float w = size * k;
            batch.setColor(1f, 1f, 1f, 0.95f * k * a);
            batch.draw(sparkle(), x - w / 2f, y - w / 2f, w / 2f, w / 2f, w, w, 1f, 1f, phase * 45f,
                    0, 0, 64, 64, false, false);
        }

        private static void drawDiamond(final Batch batch, final float cx, final float cy, final float s) {
            batch.draw(white(), cx - s / 2f, cy - s / 2f, s / 2f, s / 2f, s, s, 1f, 1.3f, 45f, 0, 0, 1, 1, false, false);
        }
    }

    /** A thin bar filled to a fraction. */
    public static final class XpBar extends Widget {
        private final float fill;

        public XpBar(final float fill) {
            this.fill = Math.max(0f, Math.min(1f, fill));
        }

        @Override
        public void draw(final Batch batch, final float parentAlpha) {
            final float a = parentAlpha * getColor().a;
            batch.setColor(0.05f, 0.18f, 0.16f, 0.9f * a);
            batch.draw(white(), getX(), getY(), getWidth(), getHeight());
            batch.setColor(0.24f, 1f, 0.69f, a);
            batch.draw(white(), getX(), getY(), getWidth() * fill, getHeight());
            batch.setColor(Color.WHITE);
        }
    }
}
