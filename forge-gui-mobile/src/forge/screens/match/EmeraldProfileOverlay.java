package forge.screens.match;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Align;

import forge.Graphics;
import forge.adventure.util.EmeraldBackgrounds;
import forge.adventure.util.EmeraldEmotes;
import forge.adventure.util.EmeraldProfile;
import forge.assets.FImage;
import forge.assets.FSkinFont;
import forge.toolbox.FOverlay;
import forge.util.Utils;

/**
 * Emerald's Forge: a player's profile card over an online duel (long-press their picture). Tap anywhere to close.
 */
final class EmeraldProfileOverlay extends FOverlay {
    private static final Color PANEL = new Color(0.02f, 0.09f, 0.08f, 0.94f);
    private static final Color EDGE = new Color(0.35f, 1f, 0.75f, 0.85f);
    private static final Color TEXT = new Color(0.9f, 1f, 0.95f, 1f);
    private static final Color DIM = new Color(0.66f, 0.8f, 0.75f, 1f);

    private final EmeraldProfile.Card card;
    private final FImage picture;
    private final String fallbackName;
    private final Rectangle panel = new Rectangle();
    private static final Color VEIL = new Color(0.01f, 0.05f, 0.06f, 0.94f);
    private final FSkinFont nameFont = FSkinFont.get(18), font = FSkinFont.get(12), small = FSkinFont.get(10);

    EmeraldProfileOverlay(final EmeraldProfile.Card card, final FImage picture, final String fallbackName) {
        super(null); //dims the board itself in drawBackground
        this.card = card;
        this.picture = picture;
        this.fallbackName = fallbackName;
    }

    @Override
    protected void doLayout(final float width, final float height) {
        final float pw = Math.min(width * 0.94f, Utils.scale(440));
        final float ph = Math.min(height * 0.9f, Utils.scale(360));
        panel.set((width - pw) / 2f, (height - ph) / 2f, pw, ph);
    }

    @Override
    protected void drawBackground(final Graphics g) {
        g.fillRect(new Color(0f, 0f, 0f, 0.5f), 0, 0, getWidth(), getHeight());
        final float r = Utils.scale(12), pad = Utils.scale(12);
        final EmeraldBackgrounds.Background bg = EmeraldBackgrounds.get(card.background);
        if (bg != null) { //their moving background, under a soft vignette so the text stays readable
            g.fillRoundRect(VEIL, panel.x, panel.y, panel.width, panel.height, r);
            final float in = r * 0.3f, bw = panel.width - in * 2f, bh = panel.height - in * 2f;
            EmeraldBackgrounds.draw(g.getBatch(), bg, g.adjustX(panel.x + in), g.adjustY(panel.y + in, bh), bw, bh, 1f, true);
        } else {
            g.fillRoundRect(PANEL, panel.x, panel.y, panel.width, panel.height, r);
        }
        g.drawRoundRect(Utils.scale(2), EDGE, panel.x, panel.y, panel.width, panel.height, r);

        //the picture, with avatar, frame and title like in the match
        final float pic = Math.min(Utils.scale(88), panel.height * 0.32f);
        final float framePad = pic * 0.12f;
        final Rectangle a = new Rectangle(panel.x + pad + framePad, panel.y + pad + framePad, pic, pic);
        if (picture != null) {
            picture.draw(g, a.x, a.y, a.width, a.height);
        }
        EmeraldLook.drawPicture(g, a, card.avatar, card.frame, "", "");

        //their sleeve in the top-right corner
        final forge.adventure.util.EmeraldSleeves.Sleeve sleeve = forge.adventure.util.EmeraldSleeves.get(card.sleeve);
        final TextureRegion sleeveArt = sleeve == null ? null : sleeve.picture();
        final float sh = pic * 0.9f, sw = sleeveArt == null ? 0f : sh * 360f / 500f;
        if (sleeveArt != null) {
            g.drawImage(sleeveArt, panel.x + panel.width - pad - sw, panel.y + pad, sw, sh);
        }

        //name, title and showcased emote beside the picture
        final float tx = a.x + pic + framePad + pad, tw = panel.x + panel.width - pad - tx - (sw > 0 ? sw + pad : 0);
        float y = panel.y + pad;
        final String name = (card.name.isEmpty() ? fallbackName : card.name) + (card.level > 0 ? "   Lv " + card.level : "");
        g.drawText(name, nameFont, TEXT, tx, y, tw, nameFont.getLineHeight(), false, Align.left, false);
        y += nameFont.getLineHeight() + Utils.scale(2);
        Color tc = DIM;
        try {
            if (!card.titleColor.isEmpty()) {
                tc = Color.valueOf(card.titleColor.replace("#", ""));
            }
        } catch (final Exception ignored) {
            //keep dim
        }
        g.drawText(card.title.isEmpty() ? "No title" : card.title, font, tc, tx, y, tw, font.getLineHeight(), false, Align.left, false);
        y += font.getLineHeight() + Utils.scale(6);
        if (nowPlaying != null) {
            g.drawText("Now playing - " + nowPlaying, small, EDGE, tx, y, tw, small.getLineHeight(), false, Align.left, false);
            y += small.getLineHeight() + Utils.scale(4);
        }
        final EmeraldEmotes.Emote fav = EmeraldEmotes.emote(card.favEmote);
        final TextureRegion favFrame = fav == null ? null : fav.frame(EmeraldEmotes.time());
        if (favFrame != null) {
            final float es = Utils.scale(30);
            g.drawText("Showcase", small, DIM, tx, y, tw, es, false, Align.left, true);
            final float fw = small.getBounds("Showcase ").width;
            g.drawImage(favFrame, tx + fw + Utils.scale(4), y, es * fav.aspect(), es);
        }

        //stats
        float sy = panel.y + pad + pic + framePad * 2f + Utils.scale(8);
        final float rowH = font.getLineHeight() + Utils.scale(4);
        final float labelW = (panel.width - pad * 2f) * 0.45f;
        for (final String[] line : EmeraldProfile.statLines(card)) {
            if (sy + rowH > panel.y + panel.height - pad - small.getLineHeight()) {
                break;
            }
            g.drawText(line[0], font, DIM, panel.x + pad, sy, labelW, rowH, false, Align.left, true);
            g.drawText(line[1], font, TEXT, panel.x + pad + labelW, sy, panel.width - pad * 2f - labelW, rowH, false, Align.right, true);
            sy += rowH;
        }
        g.drawText("Tap to close", small, DIM, panel.x, panel.y + panel.height - pad - small.getLineHeight(), panel.width,
                small.getLineHeight(), false, Align.center, true);
        Gdx.graphics.requestRendering(); //the avatar, frame and emote move
    }

    @Override
    public boolean tap(final float x, final float y, final int count) {
        hide();
        return true;
    }

    private String nowPlaying;

    @Override
    public void show() {
        nowPlaying = forge.adventure.util.EmeraldCardMusic.play(card.song); //their card's song, if this phone has it
        super.show();
    }

    @Override
    public void hide() {
        forge.adventure.util.EmeraldCardMusic.stop();
        super.hide();
    }
}
