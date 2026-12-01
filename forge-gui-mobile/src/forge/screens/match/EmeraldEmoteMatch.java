package forge.screens.match;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Align;

import forge.Forge;
import forge.Graphics;
import forge.adventure.util.EmeraldEmotes;
import forge.assets.FSkinFont;
import forge.game.player.PlayerView;
import forge.gamemodes.match.input.Input;
import forge.gamemodes.match.input.InputAttack;
import forge.gamemodes.match.input.InputBlock;
import forge.gamemodes.match.input.InputChooseStartingHand;
import forge.gamemodes.match.input.InputConfirmMulligan;
import forge.gamemodes.match.input.InputLockUI;
import forge.gamemodes.match.input.InputLondonMulligan;
import forge.gamemodes.match.input.InputPassPriority;
import forge.gamemodes.net.ChatMessage;
import forge.gamemodes.net.IRemote;
import forge.gamemodes.net.event.MessageEvent;
import forge.gui.GuiBase;
import forge.interfaces.IGameController;
import forge.localinstance.properties.ForgePreferences;
import forge.model.FModel;
import forge.player.PlayerControllerHuman;
import forge.screens.match.views.VAvatar;
import forge.screens.match.views.VPlayerPanel;
import forge.screens.online.OnlineChatScreen;
import forge.screens.online.OnlineMenu;
import forge.toolbox.FDisplayObject;
import forge.toolbox.FOverlay;
import forge.toolbox.FScrollPane;
import forge.util.ThreadUtil;
import forge.util.Utils;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Emerald's Forge emotes in a match.
 * <ul>
 * <li>Tapping your own picture opens a list of every emote you own (bought in Adventure's emote shop);
 * picking one shows it over your picture for a few seconds and plays the sound you paired with it.
 * While the game is asking you to choose a target, the tap selects you as usual instead.</li>
 * <li>Online duels: the emote is sent through the duel's chat connection as a tagged message, so it pops up
 * over your picture on your friend's phone too (and theirs over the top picture on yours). The tagged
 * messages never show in the chat. The AI never sends emotes.</li>
 * </ul>
 * Hooks: {@code VAvatar.tap}, {@code MatchScreen.drawOverlay}, {@code OnlineChatScreen.addMessage}.
 */
public final class EmeraldEmoteMatch {
    /** Start of an emote's chat message: tag|nonce|emoteId|soundId. */
    private static final String TAG = "§emerald-emote";
    /** A quick phrase's chat message: tag|nonce|phrase. */
    private static final String PHRASE_TAG = "§emerald-phrase";
    /** Arena's quick phrases. */
    public static final String[] PHRASES = {"Hello!", "Nice!", "Your go.", "Thinking...", "Oops.", "Good game."};
    private static final float MIN_SHOW = 3.2f, MAX_SHOW = 5f, POP = 0.25f, FADE = 0.45f;
    private static final Color PANEL = new Color(0.02f, 0.09f, 0.08f, 0.88f);
    private static final Color EDGE = new Color(0.35f, 1f, 0.75f, 0.85f);
    private static final Color TEXT = new Color(0.9f, 1f, 0.95f, 1f);
    private static final Color DIM_TEXT = new Color(0.66f, 0.8f, 0.75f, 1f);

    private static final Set<String> sentNonces = new HashSet<>();
    private static Shown mine, theirs;
    /** Seconds between your own emotes, so nobody floods a turn with sounds. */
    public static final float COOLDOWN = 4f;
    private static float lastSent = -100f;

    /** An emote on screen. */
    private static final class Shown {
        final EmeraldEmotes.Emote emote;
        final String phrase;
        final float start = EmeraldEmotes.time();
        final float duration;

        Shown(final EmeraldEmotes.Emote emote) {
            this.emote = emote;
            this.phrase = null;
            duration = Math.max(MIN_SHOW, Math.min(MAX_SHOW, emote.loopSeconds()));
        }

        Shown(final String phrase) {
            this.emote = null;
            this.phrase = phrase;
            duration = 3f;
        }
    }

    /** Says a quick phrase in a speech bubble (sent to your opponent online), on the same cooldown as emotes. */
    public static boolean trySendPhrase(final String phrase) {
        if (phrase == null || cooldownLeft() > 0f) {
            return false;
        }
        lastSent = EmeraldEmotes.time();
        mine = new Shown(phrase);
        Gdx.graphics.requestRendering();
        try {
            if (GuiBase.isNetPlay(MatchController.instance)) {
                final IRemote client = ((OnlineChatScreen) OnlineMenu.OnlineScreen.Chat.getScreen()).getGameClient();
                if (client != null) {
                    final String nonce = UUID.randomUUID().toString().substring(0, 8);
                    sentNonces.add(nonce);
                    final String source = FModel.getPreferences().getPref(ForgePreferences.FPref.PLAYER_NAME);
                    client.send(new MessageEvent(source, PHRASE_TAG + "|" + nonce + "|" + phrase));
                }
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
        return true;
    }

    private EmeraldEmoteMatch() { }

    // ---- tapping your picture ----

    /** Called when an avatar is tapped. @return whether the emote list handled it */
    public static boolean onAvatarTap(final PlayerView player) {
        try {
            final MatchController mc = MatchController.instance;
            if (player == null || mc == null || !mc.isLocalPlayer(player) || mc.getGameView() == null || mc.getGameView().isGameOver()) {
                return false;
            }
            final IGameController gc = mc.getGameController(player);
            if (gc instanceof PlayerControllerHuman) {
                if (!isPassive(((PlayerControllerHuman) gc).getInputProxy().getInput())) {
                    return false; //the game wants a choice: let the tap select the player
                }
                new Picker(player, false).show();
            } else {
                //joined an online duel: this phone can't see what the host's game is asking, so offer both
                new Picker(player, true).show();
            }
            return true;
        } catch (final Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    private static boolean isPassive(final Input input) {
        return input == null || input instanceof InputPassPriority || input instanceof InputLockUI
                || input instanceof InputAttack || input instanceof InputBlock || input instanceof InputConfirmMulligan
                || input instanceof InputLondonMulligan || input instanceof InputChooseStartingHand;
    }

    // ---- sending and receiving ----

    /** Seconds until you can send another emote (0 = ready). */
    public static float cooldownLeft() {
        return Math.max(0f, COOLDOWN - (EmeraldEmotes.time() - lastSent));
    }

    /** Sends an emote unless you're still on cooldown. @return whether it was sent */
    public static boolean trySend(final EmeraldEmotes.Emote emote) {
        if (emote == null || cooldownLeft() > 0f) {
            return false;
        }
        send(emote);
        return true;
    }

    /** Sends your first pinned emote, ignoring the cooldown (the victory screen's celebration). */
    public static void sendCelebration() {
        final java.util.List<EmeraldEmotes.Emote> favs = EmeraldEmotes.favorites();
        if (!favs.isEmpty()) {
            send(favs.get(0));
        }
    }

    private static void send(final EmeraldEmotes.Emote emote) {
        lastSent = EmeraldEmotes.time();
        forge.adventure.util.EmeraldDaily.onEmoteSent(); //daily quest
        EmeraldEmotes.noteSent(emote.id); //the profile's favourite emote
        final String soundId = EmeraldEmotes.soundFor(emote.id);
        show(true, emote, soundId);
        try {
            if (!GuiBase.isNetPlay(MatchController.instance)) {
                return;
            }
            final IRemote client = ((OnlineChatScreen) OnlineMenu.OnlineScreen.Chat.getScreen()).getGameClient();
            if (client == null) {
                return;
            }
            final String nonce = UUID.randomUUID().toString().substring(0, 8);
            sentNonces.add(nonce);
            final String source = FModel.getPreferences().getPref(ForgePreferences.FPref.PLAYER_NAME);
            client.send(new MessageEvent(source, TAG + "|" + nonce + "|" + emote.id + "|" + (soundId == null ? "-" : soundId)));
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    /** Called for every online chat message. @return whether it was an emote (keep it out of the chat) */
    public static boolean handleIncoming(final ChatMessage message) {
        final String text = message == null ? null : message.getMessage();
        if (text != null && text.startsWith(PHRASE_TAG + "|")) {
            final String[] p = text.split("\\|", 3);
            if (p.length == 3 && !sentNonces.remove(p[1]) && Gdx.app != null) {
                final String said = p[2];
                Gdx.app.postRunnable(() -> {
                    theirs = new Shown(said);
                    Gdx.graphics.requestRendering();
                });
            }
            return true;
        }
        if (text == null || !text.startsWith(TAG + "|")) {
            return false;
        }
        final String[] p = text.split("\\|");
        if (p.length >= 4 && !sentNonces.remove(p[1])) { //our own emote comes back too: it's already showing
            final EmeraldEmotes.Emote emote = EmeraldEmotes.emote(p[2]);
            if (emote != null) {
                final String soundId = "-".equals(p[3]) ? null : p[3];
                if (Gdx.app != null) {
                    Gdx.app.postRunnable(() -> show(false, emote, soundId));
                }
            }
        }
        return true;
    }

    private static void show(final boolean isMine, final EmeraldEmotes.Emote emote, final String soundId) {
        final Shown s = new Shown(emote);
        if (isMine) {
            mine = s;
        } else {
            theirs = s;
        }
        EmeraldEmotes.playSound(isMine ? "me" : "them", soundId);
        Gdx.graphics.requestRendering();
    }

    /** Stops emote sounds and clears the screen, when a match screen goes away. */
    public static void reset() {
        mine = null;
        theirs = null;
        EmeraldEmotes.stopSound("me");
        EmeraldEmotes.stopSound("them");
    }

    // ---- drawing ----

    /** Draws the emotes showing over the players' pictures (from MatchScreen.drawOverlay). */
    public static void draw(final Graphics g, final MatchScreen screen) {
        if (mine == null && theirs == null) {
            return;
        }
        try {
            mine = drawOne(g, screen, mine, screen.getBottomPlayerPanel(), true);
            theirs = drawOne(g, screen, theirs, screen.getTopPlayerPanel(), false);
            if (mine != null || theirs != null) {
                Gdx.graphics.requestRendering();
            }
        } catch (final Exception e) {
            e.printStackTrace();
            mine = null;
            theirs = null;
        }
    }

    private static Shown drawOne(final Graphics g, final MatchScreen screen, final Shown s, final VPlayerPanel panel, final boolean below) {
        if (s == null) {
            return null;
        }
        final float t = EmeraldEmotes.time() - s.start;
        if (t >= s.duration) {
            return null;
        }
        if (panel == null || panel.getAvatar() == null) {
            return s;
        }
        final VAvatar avatar = panel.getAvatar();
        final Rectangle a = avatar.screenPos;
        final float sw = screen.getWidth(), sh = screen.getHeight();
        final float size = Math.max(a.height * 2.1f, Math.min(sw, sh) * 0.26f);
        final float pad = Utils.scale(6);
        float x = a.x + a.width + pad;
        if (x + size > sw - pad) {
            x = a.x - size - pad; //no room beside the picture: use the other side
        }
        float y = below ? a.y + a.height - size : a.y;
        x = Math.max(pad, Math.min(x, sw - size - pad));
        y = Math.max(pad, Math.min(y, sh - size - pad));

        //pop in with a little overshoot, fade out at the end
        float scale = 1f;
        if (t < POP) {
            final float k = t / POP - 1f;
            scale = 1f + 2.2f * k * k * k + 1.2f * k * k;
        }
        final float alpha = t > s.duration - FADE ? Math.max(0f, (s.duration - t) / FADE) : 1f;
        final float w = size * scale, h = size * scale;
        final float cx = x + size / 2f, cy = y + size / 2f;
        final float bx = cx - w / 2f, by = cy - h / 2f;

        final float oldAlpha = g.getfloatAlphaComposite();
        g.setAlphaComposite(oldAlpha * alpha);
        if (s.phrase != null) { //a speech bubble beside the picture
            final FSkinFont pf = FSkinFont.get(16);
            final float tw = pf.getBounds(s.phrase).width + Utils.scale(28) * scale, th = pf.getLineHeight() + Utils.scale(18) * scale;
            final float px = a.x + a.width + pad, py = below ? a.y + a.height * 0.15f : a.y + a.height * 0.35f;
            g.fillRoundRect(new Color(0.97f, 0.96f, 0.92f, 0.96f), px, py, tw, th, th * 0.4f);
            g.fillTriangle(new Color(0.97f, 0.96f, 0.92f, 0.96f), px, py + th * 0.35f, px, py + th * 0.75f, px - Utils.scale(10), py + th * 0.55f);
            g.drawText(s.phrase, pf, new Color(0.08f, 0.09f, 0.1f, 1f), px, py, tw, th, false, Align.center, true);
            g.setAlphaComposite(oldAlpha);
            return s;
        }
        final float r = w * 0.12f;
        g.fillRoundRect(PANEL, bx, by, w, h, r);
        g.drawRoundRect(Utils.scale(2), EDGE, bx, by, w, h, r);
        final TextureRegion frame = s.emote.frame(t);
        if (frame != null) {
            final float inner = w * 0.86f;
            float fw = inner, fh = inner;
            if (s.emote.aspect() > 1f) {
                fh = inner / s.emote.aspect();
            } else {
                fw = inner * s.emote.aspect();
            }
            g.drawImage(frame, cx - fw / 2f, cy - fh / 2f, fw, fh);
        }
        g.setAlphaComposite(oldAlpha);
        return s;
    }

    // ---- the one-tap bar of pinned emotes ----

    /** The row of pinned emotes above your picture. Added to the match screen as its top child. */
    public static FDisplayObject newQuickBar(final MatchScreen screen) {
        return new QuickBar(screen);
    }

    private static final class QuickBar extends FDisplayObject {
        private final MatchScreen screen;
        private List<EmeraldEmotes.Emote> favs = java.util.Collections.emptyList();
        private float cell;

        QuickBar(final MatchScreen screen) {
            this.screen = screen;
        }

        private boolean active() {
            final MatchController mc = MatchController.instance;
            if (mc == null || mc.getGameView() == null || mc.getGameView().isGameOver()) {
                return false;
            }
            final VPlayerPanel panel = screen.getBottomPlayerPanel();
            return panel != null && panel.getAvatar() != null && mc.isLocalPlayer(panel.getPlayer());
        }

        /** Called every frame even while the bar has no size (Graphics skips drawing zero-size objects,
         *  so sizing it inside draw() alone would never get it started). */
        @Override
        public void drawOnContainer(final Graphics g) {
            place();
        }

        private void place() {
            favs = active() ? EmeraldEmotes.favorites() : java.util.Collections.<EmeraldEmotes.Emote>emptyList();
            if (favs.isEmpty()) {
                if (getWidth() > 0) {
                    setBounds(0, 0, 0, 0);
                }
                return;
            }
            //sit just above your picture, one small square per pinned emote
            final Rectangle a = screen.getBottomPlayerPanel().getAvatar().screenPos;
            final float pad = Utils.scale(3);
            cell = Math.max(Utils.scale(26), a.width * 0.5f);
            final float w = favs.size() * (cell + pad) + pad, h = cell + pad * 2;
            final float x = Math.max(0, Math.min(a.x, screen.getWidth() - w));
            final float y = Math.max(0, a.y - h - pad);
            if (getLeft() != x || getTop() != y || getWidth() != w || getHeight() != h) {
                setBounds(x, y, w, h); //takes effect on the next frame
            }
        }

        @Override
        public void draw(final Graphics g) {
            if (favs.isEmpty()) {
                return;
            }
            final float pad = Utils.scale(3);
            final float w = getWidth(), h = getHeight();
            final float cd = cooldownLeft();
            g.fillRoundRect(new Color(0.02f, 0.09f, 0.08f, 0.55f), 0, 0, w, h, Utils.scale(6));
            for (int i = 0; i < favs.size(); i++) {
                final float cx = pad + i * (cell + pad);
                final TextureRegion frame = favs.get(i).frame(EmeraldEmotes.time());
                if (frame != null) {
                    float fw = cell, fh = cell;
                    if (favs.get(i).aspect() > 1f) {
                        fh = cell / favs.get(i).aspect();
                    } else {
                        fw = cell * favs.get(i).aspect();
                    }
                    final float old = g.getfloatAlphaComposite();
                    g.setAlphaComposite(old * (cd > 0f ? 0.35f : 1f));
                    g.drawImage(frame, cx + (cell - fw) / 2f, pad + (cell - fh) / 2f, fw, fh);
                    g.setAlphaComposite(old);
                }
                if (cd > 0f) { //cooldown: a shade that shrinks away as it runs out
                    final float k = cd / COOLDOWN;
                    g.fillRect(new Color(0f, 0f, 0f, 0.45f), cx, pad, cell, cell * k);
                }
            }
            Gdx.graphics.requestRendering(); //keep animating
        }

        @Override
        public boolean tap(final float x, final float y, final int count) {
            if (favs.isEmpty() || cell <= 0) {
                return false;
            }
            final int i = (int) ((x - Utils.scale(3)) / (cell + Utils.scale(3)));
            if (i >= 0 && i < favs.size()) {
                trySend(favs.get(i));
            }
            return true;
        }
    }

    // ---- the emote list ----

    /** The list of owned emotes, over the match. Tap one to send it, tap outside to close. */
    private static final class Picker extends FOverlay {
        private final PlayerView player;
        private final boolean offerTargetSelf;
        private final Grid grid = add(new Grid());
        private final Rectangle panel = new Rectangle();
        private final Rectangle targetButton = new Rectangle();
        private final List<EmeraldEmotes.Emote> owned;
        private final FSkinFont titleFont = FSkinFont.get(16);
        private final FSkinFont font = FSkinFont.get(12);
        private final List<Rectangle> phraseRects = new java.util.ArrayList<>();

        Picker(final PlayerView player, final boolean offerTargetSelf) {
            super(null); //no dimming: the board stays visible
            this.player = player;
            this.offerTargetSelf = offerTargetSelf;
            owned = EmeraldEmotes.ownedEmotes();
        }

        private float headerHeight() {
            return titleFont.getLineHeight() + Utils.scale(12);
        }

        @Override
        protected void doLayout(final float width, final float height) {
            final float pw = Math.min(width * 0.94f, Utils.scale(460));
            final float ph = Math.min(height * 0.55f, Utils.scale(380));
            panel.set((width - pw) / 2f, height - ph - Utils.scale(70), pw, ph);
            if (panel.y < Utils.scale(8)) {
                panel.y = Utils.scale(8);
            }
            final float head = headerHeight();
            final float bw = offerTargetSelf ? Utils.scale(120) : 0;
            targetButton.set(panel.x + panel.width - bw - Utils.scale(8), panel.y + Utils.scale(5), bw, head - Utils.scale(10));
            //Arena's quick phrases down the left, your emotes on the right
            final float colW = Math.min(Utils.scale(130), panel.width * 0.34f);
            phraseRects.clear();
            final float rowH = (panel.height - head - Utils.scale(10)) / PHRASES.length;
            for (int i = 0; i < PHRASES.length; i++) {
                phraseRects.add(new Rectangle(panel.x + Utils.scale(8), panel.y + head + i * rowH + Utils.scale(2), colW, rowH - Utils.scale(6)));
            }
            grid.setBounds(panel.x + colW + Utils.scale(14), panel.y + head, panel.width - colW - Utils.scale(20), panel.height - head - Utils.scale(6));
        }

        @Override
        protected void drawBackground(final Graphics g) {
            g.fillRect(new Color(0f, 0f, 0f, 0.35f), 0, 0, getWidth(), getHeight());
            final float r = Utils.scale(12);
            g.fillRoundRect(PANEL, panel.x, panel.y, panel.width, panel.height, r);
            g.drawRoundRect(Utils.scale(2), EDGE, panel.x, panel.y, panel.width, panel.height, r);
            g.drawText("Emotes", titleFont, EDGE, panel.x + Utils.scale(12), panel.y, panel.width, headerHeight(), false, Align.left, true);
            if (offerTargetSelf) {
                g.fillRoundRect(new Color(0.1f, 0.35f, 0.28f, 0.9f), targetButton.x, targetButton.y, targetButton.width, targetButton.height, Utils.scale(6));
                g.drawText("Target myself", font, TEXT, targetButton.x, targetButton.y, targetButton.width, targetButton.height, false, Align.center, true);
            }
            for (int i = 0; i < phraseRects.size() && i < PHRASES.length; i++) {
                final Rectangle pr = phraseRects.get(i);
                g.fillRoundRect(new Color(0.05f, 0.06f, 0.07f, 0.95f), pr.x, pr.y, pr.width, pr.height, pr.height / 2f);
                g.drawRoundRect(Utils.scale(1.5f), new Color(1f, 1f, 1f, 0.35f), pr.x, pr.y, pr.width, pr.height, pr.height / 2f);
                g.drawText(PHRASES[i], font, TEXT, pr.x, pr.y, pr.width, pr.height, false, Align.center, true);
            }
            if (owned.isEmpty()) {
                final String msg = EmeraldEmotes.hasPlayer()
                        ? "You don't own any emotes yet. Buy them in Adventure: menu → Emotes."
                        : "Emotes come from Adventure: load your Adventure game and buy them in menu → Emotes.";
                g.drawText(msg, font, DIM_TEXT, grid.getLeft() + Utils.scale(8), grid.getTop(), grid.getWidth() - Utils.scale(16), grid.getHeight(), true, Align.center, true);
            }
        }

        @Override
        public boolean tap(final float x, final float y, final int count) {
            if (offerTargetSelf && targetButton.contains(x, y)) {
                hide();
                ThreadUtil.invokeInGameThread(() -> MatchController.instance.getGameController().selectPlayer(player, null));
                return true;
            }
            for (int i = 0; i < phraseRects.size() && i < PHRASES.length; i++) {
                if (phraseRects.get(i).contains(x, y)) {
                    hide();
                    trySendPhrase(PHRASES[i]);
                    return true;
                }
            }
            if (!panel.contains(x, y)) {
                hide();
            }
            return true;
        }

        private final class Grid extends FScrollPane {
            Grid() {
                for (final EmeraldEmotes.Emote e : owned()) {
                    add(new Tile(e));
                }
            }

            private List<EmeraldEmotes.Emote> owned() {
                return EmeraldEmotes.ownedEmotes();
            }

            @Override
            protected ScrollBounds layoutAndGetScrollBounds(final float visibleWidth, final float visibleHeight) {
                final float target = Utils.scale(84);
                final int cols = Math.max(2, (int) (visibleWidth / target));
                final float cell = visibleWidth / cols;
                float x = 0, y = 0;
                int i = 0;
                for (final FDisplayObject child : getChildren()) {
                    child.setBounds(x, y, cell, cell + font.getLineHeight());
                    if (++i % cols == 0) {
                        x = 0;
                        y += cell + font.getLineHeight();
                    } else {
                        x += cell;
                    }
                }
                if (i % cols != 0) {
                    y += cell + font.getLineHeight();
                }
                return new ScrollBounds(visibleWidth, y);
            }
        }

        private final class Tile extends FDisplayObject {
            private final EmeraldEmotes.Emote emote;

            Tile(final EmeraldEmotes.Emote emote) {
                this.emote = emote;
            }

            @Override
            public boolean tap(final float x, final float y, final int count) {
                hide();
                trySend(emote);
                return true;
            }

            @Override
            public void draw(final Graphics g) {
                final float w = getWidth();
                final float imgArea = getHeight() - font.getLineHeight();
                final float m = Utils.scale(5);
                g.fillRoundRect(new Color(1f, 1f, 1f, isHovered() ? 0.14f : 0.06f), m / 2f, m / 2f, w - m, getHeight() - m, Utils.scale(8));
                final TextureRegion frame = emote.frame(EmeraldEmotes.time());
                if (frame != null) {
                    final float box = Math.min(w, imgArea) - 2 * m;
                    float fw = box, fh = box;
                    if (emote.aspect() > 1f) {
                        fh = box / emote.aspect();
                    } else {
                        fw = box * emote.aspect();
                    }
                    g.drawImage(frame, (w - fw) / 2f, m + (box - fh) / 2f, fw, fh);
                }
                final String sound = EmeraldEmotes.soundFor(emote.id) == null ? "" : " ♪";
                g.drawText(emote.name + sound, font, TEXT, m, imgArea - m, w - 2 * m, font.getLineHeight(), false, Align.center, true);
                Gdx.graphics.requestRendering(); //keep the animations moving
            }
        }

        @Override
        public void setVisible(final boolean visible0) {
            super.setVisible(visible0);
            if (visible0 && Forge.getCurrentScreen() != null) {
                setSize(Forge.getScreenWidth(), Forge.getScreenHeight());
            }
        }
    }
}
