package forge.screens.match;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Align;

import forge.Graphics;
import forge.adventure.util.EmeraldCosmetics;
import forge.adventure.util.EmeraldEmotes;
import forge.assets.FSkinFont;
import forge.gamemodes.net.ChatMessage;
import forge.gamemodes.net.IRemote;
import forge.gamemodes.net.event.MessageEvent;
import forge.localinstance.properties.ForgePreferences;
import forge.model.FModel;
import forge.screens.match.views.VPlayerPanel;
import forge.screens.online.OnlineChatScreen;
import forge.screens.online.OnlineMenu;

import java.util.HashMap;
import java.util.Map;

/**
 * Emerald's Forge player looks in matches: your equipped frame around your picture and your title on a ribbon
 * across it. In online duels each phone sends its look through the lobby chat, so your friend's frame and title
 * show on the top picture. Hooks: {@code MatchScreen.drawOverlay} ({@link #draw}), the duel lobby
 * ({@link #broadcast}) and {@code OnlineChatScreen.addMessage} ({@link #handleIncoming}).
 */
public final class EmeraldLook {
    private static final String TAG = "§emerald-look|";
    private static String theirFrame = "", theirTitle = "", theirColor = "", theirAvatar = "", theirSleeve = "";
    private static forge.adventure.util.EmeraldProfile.Card theirCard;
    private static final Map<String, Texture> glows = new HashMap<>();

    private EmeraldLook() { }

    /** Sends my look to the other phone (the duel lobby calls this when someone joins). */
    public static void broadcast() {
        try {
            final IRemote client = ((OnlineChatScreen) OnlineMenu.OnlineScreen.Chat.getScreen()).getGameClient();
            if (client != null) {
                final String me = FModel.getPreferences().getPref(ForgePreferences.FPref.PLAYER_NAME);
                client.send(new MessageEvent(me, TAG + EmeraldCosmetics.lookString()));
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    /** @return whether the message was a look (keep it out of the chat) */
    public static boolean handleIncoming(final ChatMessage message) {
        final String text = message == null ? null : message.getMessage();
        if (text == null || !text.startsWith(TAG)) {
            return false;
        }
        final String me = FModel.getPreferences().getPref(ForgePreferences.FPref.PLAYER_NAME);
        if (message.getSource() != null && message.getSource().equals(me)) {
            return true; //my own look coming back
        }
        final String[] p = text.substring(TAG.length()).split("\\|", -1);
        theirFrame = p.length > 0 ? p[0] : "";
        theirTitle = p.length > 1 ? p[1] : "";
        theirColor = p.length > 2 ? p[2] : "";
        theirAvatar = p.length > 3 ? p[3] : ""; //an older version sends no avatar
        theirCard = p.length > 4 ? forge.adventure.util.EmeraldProfile.decode(p[4]) : null;
        theirSleeve = p.length > 5 ? p[5] : ""; //an older version sends no sleeve
        return true;
    }

    public static void draw(final Graphics g, final MatchScreen screen) {
        try {
            final VPlayerPanel bottom = screen.getBottomPlayerPanel();
            if (bottom != null && bottom.getAvatar() != null && MatchController.instance.isLocalPlayer(bottom.getPlayer())) {
                final EmeraldCosmetics.Item f = EmeraldCosmetics.equippedFrame(), t = EmeraldCosmetics.equippedTitle();
                drawLook(g, bottom.getAvatar().screenPos, forge.adventure.util.EmeraldAvatars.equippedId(),
                        f == null ? "" : f.color, t == null ? "" : t.name, t == null ? "" : t.color);
            }
            final VPlayerPanel top = screen.getTopPlayerPanel();
            if (top != null && top.getAvatar() != null && forge.gui.GuiBase.isNetPlay(MatchController.instance)
                    && !MatchController.instance.isLocalPlayer(top.getPlayer())) {
                drawLook(g, top.getAvatar().screenPos, theirAvatar, theirFrame, theirTitle, theirColor);
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    private static final Map<String, SleeveImage> sleeveImages = new HashMap<>();

    /**
     * The Shop sleeve to draw on this player's card backs: mine on my cards (Adventure fights and duels), my friend's on
     * theirs in online duels. Null means Forge's own sleeve (the AI, or no sleeve chosen).
     */
    public static forge.assets.FImage sleeveFor(final forge.game.player.PlayerView player) {
        try {
            final MatchController mc = MatchController.instance;
            if (player == null || mc == null) {
                return null;
            }
            final String id;
            if (mc.isLocalPlayer(player)) {
                if (!forge.adventure.util.EmeraldEmotes.hasPlayer()) {
                    return null; //Classic mode keeps its own sleeves
                }
                id = forge.adventure.util.EmeraldSleeves.equippedId();
            } else if (forge.gui.GuiBase.isNetPlay(mc)) {
                id = theirSleeve;
            } else {
                return null;
            }
            final forge.adventure.util.EmeraldSleeves.Sleeve s = forge.adventure.util.EmeraldSleeves.get(id);
            if (s == null || s.picture() == null) {
                return null;
            }
            return sleeveImages.computeIfAbsent(s.id, k -> new SleeveImage(s));
        } catch (final Exception e) {
            return null;
        }
    }

    /** A Shop sleeve as a card back. */
    private static final class SleeveImage implements forge.assets.FImage {
        private final forge.adventure.util.EmeraldSleeves.Sleeve sleeve;

        SleeveImage(final forge.adventure.util.EmeraldSleeves.Sleeve sleeve) {
            this.sleeve = sleeve;
        }

        @Override
        public float getWidth() {
            return 360f;
        }

        @Override
        public float getHeight() {
            return 500f;
        }

        @Override
        public void draw(final Graphics g, final float x, final float y, final float w, final float h) {
            final com.badlogic.gdx.graphics.g2d.TextureRegion r = sleeve.picture();
            if (r != null) {
                g.drawImage(r, x, y, w, h);
            }
        }
    }

    /** Long-pressing a picture in an online duel. @return whether a profile card opened */
    public static boolean onAvatarLongPress(final forge.game.player.PlayerView player) {
        try {
            final MatchController mc = MatchController.instance;
            if (player == null || mc == null || !forge.gui.GuiBase.isNetPlay(mc)) {
                return false;
            }
            final boolean mine = mc.isLocalPlayer(player);
            final forge.adventure.util.EmeraldProfile.Card card = mine ? forge.adventure.util.EmeraldProfile.mine() : theirCard;
            if (card == null) {
                return false; //they're on an older version: keep the normal long-press
            }
            new EmeraldProfileOverlay(card, MatchController.getPlayerAvatar(player), player.getName()).show();
            return true;
        } catch (final Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    /** Draws a picture with its avatar, frame and title (the profile card uses it too). */
    static void drawPicture(final Graphics g, final Rectangle a, final String avatarId, final String frame, final String title, final String color) {
        drawLook(g, a, avatarId, frame, title, color);
    }

    private static void drawLook(final Graphics g, final Rectangle a, final String avatarId, final String frame, final String title, final String color) {
        if (a == null || a.width <= 0) {
            return;
        }
        final float time = EmeraldEmotes.time();
        //an animated avatar covers the normal picture
        final forge.adventure.util.EmeraldAvatars.Avatar av = forge.adventure.util.EmeraldAvatars.get(avatarId);
        final com.badlogic.gdx.graphics.g2d.TextureRegion pic = av == null ? null : av.frame(time);
        if (pic != null) {
            g.fillRect(Color.BLACK, a.x, a.y, a.width, a.height);
            float w = a.width, h = a.height; //kept to its shape
            final float ratio = pic.getRegionHeight() <= 0 ? 1f : (float) pic.getRegionWidth() / pic.getRegionHeight();
            if (ratio > w / h) {
                h = w / ratio;
            } else {
                w = h * ratio;
            }
            g.drawImage(pic, a.x + (a.width - w) / 2f, a.y + (a.height - h) / 2f, w, h);
            Gdx.graphics.requestRendering();
        }
        final com.badlogic.gdx.graphics.g2d.TextureRegion anim = EmeraldCosmetics.animFrame(frame, time);
        if (anim != null) { //an animated frame from the Shop
            final float pad = a.width * EmeraldCosmetics.ANIM_PAD;
            g.drawImage(anim, a.x - pad, a.y - pad, a.width + pad * 2f, a.height + pad * 2f);
            Gdx.graphics.requestRendering();
        } else if (frame != null && !frame.isEmpty() && !EmeraldCosmetics.isAnim(frame)) {
            final float pad = a.width * EmeraldCosmetics.FRAME_PAD;
            final Color glow = EmeraldCosmetics.glowColor(frame);
            if (glow != null) {
                final SpriteBatch batch = g.getBatch();
                final int src = batch.getBlendSrcFunc(), dst = batch.getBlendDstFunc();
                final float old = g.getfloatAlphaComposite();
                batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE);
                g.setAlphaComposite(old * (0.35f + 0.25f * MathUtils.sin(time * 3f)));
                final float gs = a.width * 1.9f;
                g.drawImage(glow(frame, glow), a.x + a.width / 2f - gs / 2f, a.y + a.height / 2f - gs / 2f, gs, gs);
                g.setAlphaComposite(old);
                batch.setBlendFunction(src, dst);
            }
            g.drawImage(EmeraldCosmetics.frameTexture(frame, time), a.x - pad, a.y - pad, a.width + pad * 2f, a.height + pad * 2f);
            Gdx.graphics.requestRendering();
        }
        if (title != null && !title.isEmpty()) {
            final FSkinFont font = FSkinFont.get(10);
            final float h = font.getLineHeight() * 1.25f;
            final float y = a.y + a.height - h;
            g.fillRect(new Color(0f, 0f, 0f, 0.6f), a.x, y, a.width, h);
            Color c = Color.WHITE;
            try {
                c = Color.valueOf(color.replace("#", ""));
            } catch (final Exception ignored) {
                //keep white
            }
            g.drawOutlinedText(title, font, c, Color.BLACK, a.x - a.width * 0.25f, y, a.width * 1.5f, h, false, Align.center, true);
        }
    }

    private static Texture glow(final String key, final Color c) {
        Texture t = glows.get(key);
        if (t == null) {
            final Pixmap p = new Pixmap(64, 64, Pixmap.Format.RGBA8888);
            for (int y = 0; y < 64; y++) {
                for (int x = 0; x < 64; x++) {
                    final float u = (x + 0.5f) / 32f - 1f, v = (y + 0.5f) / 32f - 1f;
                    final float d = MathUtils.clamp(1f - (float) Math.sqrt(u * u + v * v), 0f, 1f);
                    p.drawPixel(x, y, Color.rgba8888(c.r, c.g, c.b, d * d));
                }
            }
            t = new Texture(p);
            t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            p.dispose();
            glows.put(key, t);
        }
        return t;
    }
}
