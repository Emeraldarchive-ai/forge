package forge.adventure.util;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.github.tommyettinger.textra.TextraButton;
import com.github.tommyettinger.textra.TypingLabel;
import forge.Forge;
import forge.adventure.scene.RewardScene;
import forge.adventure.scene.UIScene;
import forge.sound.MusicPlaylist;
import forge.sound.SoundSystem;

import java.util.List;

/**
 * Emerald's Forge emote shop, opened from the Adventure menu's "Emotes" button. Three tabs:
 * Emotes (still 50 gold, moving 150) and Sounds (100) to buy, and My Emotes, where each owned emote
 * gets one of the owned sounds (or none), changeable any time.
 * It is a layer on the menu's stage; the menu's dialogs ask before buying.
 */
public final class EmeraldEmoteShop {
    private enum Tab { EMOTES, SOUNDS, MINE }

    private static EmeraldEmoteShop open;
    private static MusicPlaylist musicBefore;

    private final UIScene host;
    private final Stage stage;
    private final Table root = new Table();
    private final Table content = new Table();
    private final ScrollPane scroll;
    private final TypingLabel goldLabel = label("");
    private final TextraButton[] tabButtons = new TextraButton[3];
    private Tab tab = Tab.EMOTES;
    private String pickingFor; //emote whose sound is being chosen on the My Emotes tab
    private final boolean portrait;
    private final float panelW, panelH;

    private EmeraldEmoteShop(final UIScene host, final Stage stage) {
        this.host = host;
        this.stage = stage;
        portrait = stage.getHeight() > stage.getWidth();
        panelW = stage.getWidth() - (portrait ? 10 : 16);
        panelH = stage.getHeight() - (portrait ? 16 : 10);

        root.setFillParent(true);
        root.setTouchable(Touchable.enabled); //nothing behind the shop gets touches
        root.setBackground(Controls.getSkin().newDrawable("white-pixel", new Color(0f, 0.02f, 0.03f, 0.18f)));
        root.addListener(new ClickListener()); //swallow taps on the backdrop

        final Table panel = new Table();
        panel.setBackground(Controls.getSkin().newDrawable("white-pixel", new Color(0.02f, 0.08f, 0.09f, 0.58f)));
        panel.pad(portrait ? 6 : 5);

        final Table top = new Table();
        top.add(label("[%120][#7CFFCB]Emote Shop")).left().expandX();
        top.add(goldLabel).right().padRight(8);
        top.add(Controls.newTextButton("Close", EmeraldEmoteShop::close)).width(portrait ? 56 : 52).height(portrait ? 26 : 20);
        panel.add(top).width(panelW - 12).row();

        final Table tabs = new Table();
        final String[] names = {"Emotes", "Sounds", "My Emotes"};
        final Tab[] values = Tab.values();
        for (int i = 0; i < 3; i++) {
            final Tab t = values[i];
            tabButtons[i] = Controls.newTextButton(names[i], () -> {
                pickingFor = null;
                show(t);
            });
            tabs.add(tabButtons[i]).width((panelW - 24) / 3f).height(portrait ? 28 : 20).pad(2);
        }
        panel.add(tabs).padTop(3).padBottom(3).row();

        scroll = new ScrollPane(content, RewardScene.thinScrollBarStyle());
        scroll.setScrollingDisabled(true, false);
        scroll.setFadeScrollBars(false);
        panel.add(scroll).width(panelW - 10).height(panelH - (portrait ? 80 : 60)).row();

        root.add(panel).width(panelW).height(panelH);
        EmeraldGlass.apply(root);
    }

    /** Opens the shop over the given menu. */
    public static void show(final UIScene host, final Stage stage) {
        if (open != null) {
            return;
        }
        if (EmeraldEmotes.allEmotes().isEmpty() && EmeraldEmotes.allSounds().isEmpty()) {
            host.showDialog(host.createGenericDialog("", "The emotes aren't downloaded yet. Restart the app to update the card pack.",
                    Forge.getLocalizer().getMessage("lblOK"), null, host::removeDialog, null));
            return;
        }
        open = new EmeraldEmoteShop(host, stage);
        stage.addActor(open.root);
        startMusic();
        forge.screens.EmeraldAdventureBackground.setOverride(forge.localinstance.properties.ForgeConstants.ADVENTURE_COMMON_DIR
                + "emerald_shop_background.mp4"); //the arcade behind the shop
        open.show(Tab.EMOTES);
        stage.setScrollFocus(open.scroll);
    }

    /** Closes the shop. @return whether it was open */
    public static boolean close() {
        if (open == null) {
            return false;
        }
        EmeraldEmotes.stopSound("preview");
        open.root.remove();
        open = null;
        stopMusic();
        forge.screens.EmeraldAdventureBackground.setOverride(null); //back to the menu's moving backgrounds
        return true;
    }

    /** Shop music (MusicPlaylist.SHOP), shelving what was playing. */
    private static void startMusic() {
        try {
            musicBefore = SoundSystem.instance.getCurrentPlaylist();
            if (musicBefore != MusicPlaylist.SHOP) {
                SoundSystem.instance.setBackgroundMusic(MusicPlaylist.SHOP, true);
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    /** Back to the menu's music: the shelved track carries on where it stopped. */
    private static void stopMusic() {
        try {
            if (SoundSystem.instance.getCurrentPlaylist() == MusicPlaylist.SHOP) {
                if (musicBefore != null && musicBefore != MusicPlaylist.SHOP) {
                    SoundSystem.instance.setBackgroundMusic(musicBefore);
                } else {
                    SoundSystem.instance.stopBackgroundMusic();
                }
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
        musicBefore = null;
    }

    public static boolean isOpen() {
        return open != null;
    }

    private void show(final Tab t) {
        tab = t;
        for (int i = 0; i < 3; i++) {
            tabButtons[i].setText(i == t.ordinal() ? "[#7CFFCB]" + tabText(i) : tabText(i));
        }
        refresh();
        scroll.setScrollY(0);
    }

    private static String tabText(final int i) {
        return i == 0 ? "Emotes" : i == 1 ? "Sounds" : "My Emotes";
    }

    private void refresh() {
        goldLabel.setText("[+Gold] [GOLD]" + EmeraldEmotes.gold());
        goldLabel.skipToTheEnd();
        final float y = scroll.getScrollY();
        content.clearChildren();
        content.top();
        switch (tab) {
            case EMOTES: buildEmotes(); break;
            case SOUNDS: buildSounds(); break;
            default:
                if (pickingFor != null) {
                    buildSoundPicker();
                } else {
                    buildMine();
                }
        }
        EmeraldGlass.apply(content);
        scroll.layout();
        scroll.setScrollY(y);
    }

    private void buildEmotes() {
        final int cols = portrait ? 3 : 6;
        final float tileW = (panelW - 24) / cols;
        final float size = tileW * 0.72f;
        int i = 0;
        for (final EmeraldEmotes.Emote e : EmeraldEmotes.allEmotes()) {
            final Table tile = new Table();
            tile.add(new EmoteActor(e)).size(size).row();
            tile.add(wrapped(e.name, tileW - 4)).width(tileW - 4).height(portrait ? 22 : 16).padTop(1).row();
            final boolean owned = EmeraldEmotes.ownsEmote(e.id);
            final TextraButton buy = Controls.newTextButton(owned ? "Owned" : e.price() + " gold",
                    () -> confirmBuy(e.name, e.price(), () -> EmeraldEmotes.buyEmote(e.id)));
            buy.setDisabled(owned);
            tile.add(buy).width(tileW - 8).height(portrait ? 24 : 18);
            content.add(tile).width(tileW).pad(2).padBottom(6);
            if (++i % cols == 0) {
                content.row();
            }
        }
    }

    private void buildSounds() {
        final float nameW = panelW - (portrait ? 150 : 170);
        for (final EmeraldEmotes.EmoteSound s : EmeraldEmotes.allSounds()) {
            content.add(wrapped(s.name, nameW)).width(nameW).left().padLeft(4);
            content.add(Controls.newTextButton("Play", () -> EmeraldEmotes.playSound("preview", s.id)))
                    .width(50).height(portrait ? 24 : 18).padRight(4);
            final boolean owned = EmeraldEmotes.ownsSound(s.id);
            final TextraButton buy = Controls.newTextButton(owned ? "Owned" : EmeraldEmotes.SOUND_PRICE + " gold",
                    () -> confirmBuy(s.name, EmeraldEmotes.SOUND_PRICE, () -> EmeraldEmotes.buySound(s.id)));
            buy.setDisabled(owned);
            content.add(buy).width(portrait ? 76 : 80).height(portrait ? 24 : 18).padTop(2).padBottom(2).row();
        }
    }

    private void buildMine() {
        final List<EmeraldEmotes.Emote> mine = EmeraldEmotes.ownedEmotes();
        if (mine.isEmpty()) {
            content.add(wrapped("You don't own any emotes yet. Buy some on the Emotes tab, then come back here to give each one a sound.",
                    panelW - 30)).width(panelW - 30).padTop(20);
            return;
        }
        content.add(wrapped("[#A9C9BE]In a match, tap your own picture to send an emote. Pin up to "
                + EmeraldEmotes.MAX_FAVORITES + " for the one-tap bar above your picture.", panelW - 30))
                .colspan(4).width(panelW - 30).padBottom(4).row();
        final float size = portrait ? 44 : 34;
        final float textW = panelW - size - (portrait ? 170 : 180);
        for (final EmeraldEmotes.Emote e : mine) {
            final String soundId = EmeraldEmotes.soundFor(e.id);
            final EmeraldEmotes.EmoteSound sound = EmeraldEmotes.sound(soundId);
            final Table text = new Table();
            text.defaults().left();
            text.add(wrapped(e.name, textW)).width(textW).row();
            text.add(wrapped("[#A9C9BE]Sound: " + (sound == null ? "none" : sound.name), textW)).width(textW);
            content.add(new EmoteActor(e)).size(size).padLeft(4).padTop(2).padBottom(2);
            content.add(text).width(textW).left().padLeft(6);
            content.add(Controls.newTextButton("Sound", () -> {
                pickingFor = e.id;
                show(Tab.MINE);
            })).width(portrait ? 76 : 80).height(portrait ? 26 : 20);
            final boolean pinned = EmeraldEmotes.isFavorite(e.id);
            content.add(Controls.newTextButton(pinned ? "[#7CFFCB]Pinned" : "Pin", () -> {
                if (!EmeraldEmotes.toggleFavorite(e.id)) {
                    host.showDialog(host.createGenericDialog("", "You can pin " + EmeraldEmotes.MAX_FAVORITES
                            + " emotes. Unpin one first.", Forge.getLocalizer().getMessage("lblOK"), null, host::removeDialog, null));
                    return;
                }
                refresh();
            })).width(portrait ? 58 : 60).height(portrait ? 26 : 20).padLeft(4).row();
        }
    }

    private void buildSoundPicker() {
        final EmeraldEmotes.Emote e = EmeraldEmotes.emote(pickingFor);
        if (e == null) {
            pickingFor = null;
            buildMine();
            return;
        }
        final String current = EmeraldEmotes.soundFor(e.id);
        final float nameW = panelW - (portrait ? 150 : 170);
        final Table head = new Table();
        head.add(new EmoteActor(e)).size(portrait ? 40 : 30).padRight(6);
        head.add(wrapped("Pick a sound for " + e.name, panelW - 140)).width(panelW - 140).left();
        head.add(Controls.newTextButton("Back", () -> {
            pickingFor = null;
            show(Tab.MINE);
        })).width(60).height(portrait ? 26 : 20);
        content.add(head).colspan(3).padBottom(4).row();

        content.add(wrapped(current == null ? "[#7CFFCB]No sound (chosen)" : "No sound", nameW)).width(nameW).left().padLeft(4);
        content.add().width(50);
        content.add(Controls.newTextButton("Remove", () -> pick(e.id, null))).width(portrait ? 76 : 80).height(portrait ? 24 : 18).row();

        final List<EmeraldEmotes.EmoteSound> sounds = EmeraldEmotes.ownedSounds();
        if (sounds.isEmpty()) {
            content.add(wrapped("You don't own any sounds yet. Buy some on the Sounds tab.", panelW - 30))
                    .colspan(3).width(panelW - 30).padTop(10);
            return;
        }
        for (final EmeraldEmotes.EmoteSound s : sounds) {
            final boolean chosen = s.id.equals(current);
            content.add(wrapped(chosen ? "[#7CFFCB]" + s.name + " (chosen)" : s.name, nameW)).width(nameW).left().padLeft(4);
            content.add(Controls.newTextButton("Play", () -> EmeraldEmotes.playSound("preview", s.id)))
                    .width(50).height(portrait ? 24 : 18).padRight(4);
            final TextraButton use = Controls.newTextButton(chosen ? "Chosen" : "Use", () -> pick(e.id, s.id));
            use.setDisabled(chosen);
            content.add(use).width(portrait ? 76 : 80).height(portrait ? 24 : 18).padTop(2).padBottom(2).row();
        }
    }

    private void pick(final String emoteId, final String soundId) {
        EmeraldEmotes.setSound(emoteId, soundId);
        pickingFor = null;
        show(Tab.MINE);
    }

    private void confirmBuy(final String name, final int price, final java.util.function.BooleanSupplier buy) {
        if (EmeraldEmotes.gold() < price) {
            host.showDialog(host.createGenericDialog("", "You need " + price + " gold to buy " + name + ".",
                    Forge.getLocalizer().getMessage("lblOK"), null, host::removeDialog, null));
            return;
        }
        host.showDialog(host.createGenericDialog("", "Buy " + name + " for " + price + " gold?", "Buy",
                Forge.getLocalizer().getMessage("lblCancel"), () -> {
                    host.removeDialog();
                    if (buy.getAsBoolean()) {
                        refresh();
                    }
                }, host::removeDialog));
    }

    private static TypingLabel label(final String text) {
        final TypingLabel l = Controls.newTypingLabel(text);
        l.skipToTheEnd();
        return l;
    }

    private static TypingLabel wrapped(final String text, final float width) {
        final TypingLabel l = label(text);
        l.setWrap(true);
        l.setWidth(width);
        l.layout();
        return l;
    }

    /** Draws an emote's animation, kept to its shape and centred in its box. */
    static final class EmoteActor extends Widget {
        private final EmeraldEmotes.Emote emote;

        EmoteActor(final EmeraldEmotes.Emote emote) {
            this.emote = emote;
            addListener(new ClickListener() {
                @Override
                public void clicked(final InputEvent event, final float x, final float y) {
                    //tapping an owned emote plays its sound, so the pairing can be heard
                    if (EmeraldEmotes.ownsEmote(emote.id)) {
                        EmeraldEmotes.playSound("preview", EmeraldEmotes.soundFor(emote.id));
                    }
                }
            });
        }

        @Override
        public void draw(final Batch batch, final float parentAlpha) {
            final TextureRegion r = emote.frame(EmeraldEmotes.time());
            if (r == null) {
                return;
            }
            float w = getWidth(), h = getHeight();
            if (emote.aspect() > 1f) {
                h = w / emote.aspect();
            } else {
                w = h * emote.aspect();
            }
            final Color c = getColor();
            batch.setColor(c.r, c.g, c.b, c.a * parentAlpha);
            batch.draw(r, getX() + (getWidth() - w) / 2f, getY() + (getHeight() - h) / 2f, w, h);
            batch.setColor(Color.WHITE);
        }

        @Override
        public float getPrefWidth() {
            return 48;
        }

        @Override
        public float getPrefHeight() {
            return 48;
        }
    }
}
