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
 * Emotes (still 5 gems, moving 15) and Sounds (10) to buy, and My Emotes, where each owned emote
 * gets one of the owned sounds (or none), changeable any time.
 * It is a layer on the menu's stage; the menu's dialogs ask before buying.
 */
public final class EmeraldEmoteShop {
    private enum Tab { EMOTES, SOUNDS, AVATARS, TITLES, FRAMES, BACKGROUNDS, SLEEVES, MENUS, MINE, MUSIC }
    private static final String[] TAB_NAMES = {"Emotes", "Sounds", "Avatars", "Titles", "Frames", "Backgrounds", "Sleeves", "Menus", "Mine", "Music"};
    /** The Shop's tabs (card music has no shop songs yet). */
    private static final Tab[] SHOP_TABS = {Tab.EMOTES, Tab.SOUNDS, Tab.AVATARS, Tab.TITLES, Tab.FRAMES, Tab.BACKGROUNDS, Tab.SLEEVES, Tab.MENUS, Tab.MINE};
    /** Menu backgrounds per page: their stills are freed when the page changes. */
    private static final int MENUS_PER_PAGE = 12;
    private int menuPage;
    /** Sleeves per page: their pictures are freed when the page changes. */
    private static final int SLEEVES_PER_PAGE = 12;
    private int sleevePage;
    /** Backgrounds per page: their stills are freed when the page changes. */
    private static final int BACKGROUNDS_PER_PAGE = 12;
    private int backgroundPage;
    private Table preview; //a background shown big and moving, over the shop
    /** Avatars per page: their sheets are freed when the page changes, so memory stays small. */
    private static final int AVATARS_PER_PAGE = 18;
    private int avatarPage;

    /** Customize (V.12): the same screen with only your own items, to put them on; opened from the profile card. */
    private static final Tab[] CUSTOMIZE_TABS = {Tab.AVATARS, Tab.FRAMES, Tab.TITLES, Tab.SLEEVES, Tab.BACKGROUNDS, Tab.MENUS, Tab.MINE, Tab.MUSIC};
    private static final String[] CUSTOMIZE_NAMES = {"Avatar", "Frame", "Title", "Sleeve", "Background", "Menus", "Emotes", "Music"};
    private final boolean customize;
    private Runnable afterClose;

    private static EmeraldEmoteShop open;
    private static MusicPlaylist musicBefore;

    private final UIScene host;
    private final Stage stage;
    private final Table root = new Table();
    private final Table content = new Table();
    private final ScrollPane scroll;
    private final TypingLabel goldLabel = label("");
    private final TextraButton[] tabButtons = new TextraButton[TAB_NAMES.length];
    private Tab tab = Tab.EMOTES;
    private String pickingFor; //emote whose sound is being chosen on the My Emotes tab
    private final boolean portrait;
    private final float panelW, panelH;

    private EmeraldEmoteShop(final UIScene host, final Stage stage, final boolean customize) {
        this.host = host;
        this.customize = customize;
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
        if (customize) {
            top.add(label("[%120][#7CFFCB]Customize")).left().expandX();
            top.add(Controls.newTextButton("Change name", () -> EmeraldAccountUi.askName(stage, false, null)))
                    .width(portrait ? 110 : 90).height(portrait ? 26 : 20).padRight(6);
        } else {
            top.add(label("[%120][#7CFFCB]Shop")).left().expandX();
            top.add(new EmeraldAccountUi.GemIcon()).size(portrait ? 26 : 20).right().padRight(2);
            top.add(goldLabel).right().padRight(8);
            top.add(Controls.newTextButton("Trade gold", this::showTrade)).width(portrait ? 90 : 76).height(portrait ? 26 : 20).padRight(6);
        }
        top.add(Controls.newTextButton("Close", EmeraldEmoteShop::close)).width(portrait ? 56 : 52).height(portrait ? 26 : 20);
        panel.add(top).width(panelW - 12).row();

        final Table tabs = new Table();
        final Tab[] values = customize ? CUSTOMIZE_TABS : SHOP_TABS;
        final int perRow = customize ? (portrait ? 4 : 8) : (portrait ? 4 : 5); //Shop: 9 tabs in two rows; Customize: 8 in one
        final int tabRows = (values.length + perRow - 1) / perRow;
        for (int i = 0; i < values.length; i++) {
            final Tab t = values[i];
            tabButtons[t.ordinal()] = Controls.newTextButton(tabName(t), () -> {
                pickingFor = null;
                show(t);
            });
            tabs.add(tabButtons[t.ordinal()]).width((panelW - 30) / perRow).height(portrait ? 28 : 20).pad(2);
            if ((i + 1) % perRow == 0) {
                tabs.row();
            }
        }
        panel.add(tabs).padTop(3).padBottom(3).row();

        scroll = new ScrollPane(content, RewardScene.thinScrollBarStyle());
        scroll.setScrollingDisabled(true, false);
        scroll.setFadeScrollBars(false);
        panel.add(scroll).width(panelW - 10).height(panelH - (portrait ? 50 + tabRows * 32 : 36 + tabRows * 24)).row();

        root.add(panel).width(panelW).height(panelH);
        EmeraldGlass.apply(root);
    }

    /**
     * Opens Customize: your own avatars, frames, titles, sleeves, backgrounds, menu backgrounds and emotes, to put on,
     * plus Change name. host may be null (the Adventure map); then messages show as notices. after runs when it closes.
     */
    public static void showCustomize(final UIScene host, final Stage stage, final Runnable after) {
        if (open != null) {
            return;
        }
        final EmeraldEmoteShop shop;
        try {
            shop = new EmeraldEmoteShop(host, stage, true);
        } catch (final Exception e) {
            e.printStackTrace();
            return;
        }
        shop.afterClose = after;
        open = shop;
        stage.addActor(open.root);
        try {
            open.show(Tab.AVATARS);
            stage.setScrollFocus(open.scroll);
        } catch (final Exception e) {
            e.printStackTrace();
            close();
        }
    }

    /** A message: a dialog over the menu, or a notice on the map. */
    private void say(final String text) {
        if (host != null) {
            host.showDialog(host.createGenericDialog("", text, Forge.getLocalizer().getMessage("lblOK"), null, host::removeDialog, null));
        } else {
            EmeraldAccount.notify(java.util.Collections.singletonList(text));
        }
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
        EmeraldCosmetics.checkUnlocks(); //anything earned since last time
        final EmeraldEmoteShop shop;
        try {
            shop = new EmeraldEmoteShop(host, stage, false);
        } catch (final Exception e) {
            e.printStackTrace();
            return;
        }
        open = shop;
        stage.addActor(open.root);
        startMusic();
        forge.screens.EmeraldAdventureBackground.setOverride(forge.localinstance.properties.ForgeConstants.ADVENTURE_COMMON_DIR
                + "emerald_shop_background.mp4"); //the arcade behind the shop
        try {
            open.show(Tab.EMOTES);
            stage.setScrollFocus(open.scroll);
        } catch (final Exception e) {
            e.printStackTrace();
            close(); //never leave a broken shop on screen
        }
    }

    /** Closes the shop. @return whether it was open */
    public static boolean close() {
        if (open == null) {
            return false;
        }
        if (open.preview != null) { //back closes a background preview first
            open.closePreview();
            return true;
        }
        if (open.menuPreview != null) { //and a menu background preview
            open.endMenuPreview();
            return true;
        }
        EmeraldEmotes.stopSound("preview");
        EmeraldCardMusic.stop(); //a song preview
        EmeraldBackgrounds.unloadExcept(null); //free the background pictures (keeps the one in use)
        EmeraldSleeves.unloadExcept(null, null); //and the sleeves (keeps the one in use)
        EmeraldMenuBackgrounds.unloadExcept(null);
        EmeraldAvatars.unloadExcept(null); //free the avatar pictures the shop loaded (keeps the one worn)
        EmeraldEmotes.unloadExcept(null); //and the emote pictures (keeps the pinned ones)
        if (open.trade != null) {
            open.trade.remove();
        }
        open.root.remove();
        final EmeraldEmoteShop closed = open;
        open = null;
        EmeraldAccount.saveModules(); //what was bought or put on goes into the profile
        if (!closed.customize) {
            stopMusic();
            forge.screens.EmeraldAdventureBackground.setOverride(null); //back to the menu's moving backgrounds
        }
        if (closed.afterClose != null) {
            closed.afterClose.run();
        }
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

    private String tabName(final Tab t) {
        if (customize) {
            for (int i = 0; i < CUSTOMIZE_TABS.length; i++) {
                if (CUSTOMIZE_TABS[i] == t) {
                    return CUSTOMIZE_NAMES[i];
                }
            }
        }
        return TAB_NAMES[t.ordinal()];
    }

    private void show(final Tab t) {
        if (t != Tab.MUSIC) {
            EmeraldCardMusic.stop(); //a song preview ends when you leave the Card music tab
        }
        tab = t;
        for (int i = 0; i < TAB_NAMES.length; i++) {
            if (tabButtons[i] != null) {
                tabButtons[i].setText(i == t.ordinal() ? "[#7CFFCB]" + tabName(Tab.values()[i]) : tabName(Tab.values()[i]));
            }
        }
        refresh();
        scroll.setScrollY(0);
    }


    private void refresh() {
        goldLabel.setText("[#7CFFCB]" + EmeraldEmotes.gold() + " gems");
        goldLabel.skipToTheEnd();
        final float y = scroll.getScrollY();
        content.clearChildren();
        content.top();
        switch (tab) {
            case EMOTES: buildEmotes(); break;
            case SOUNDS: buildSounds(); break;
            case AVATARS: buildAvatars(); break;
            case TITLES: buildCosmetics(false); break;
            case FRAMES: buildCosmetics(true); break;
            case BACKGROUNDS: buildBackgrounds(); break;
            case SLEEVES: buildSleeves(); break;
            case MENUS: buildMenus(); break;
            case MUSIC: buildMusic(); break;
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

    private int emotePage;

    private void buildEmotes() {
        final int cols = portrait ? 3 : 6;
        //each tile is padded 2 on both sides; the scroll area is panelW - 10 wide, minus room for its scroll bar
        final float tileW = (panelW - 10 - 14 - cols * 4f) / cols;
        final float size = tileW * 0.72f;
        //pages of 24, freeing the pictures of other pages, so hundreds of emotes stay light on memory
        final List<EmeraldEmotes.Emote> all = EmeraldEmotes.allEmotes();
        all.sort((a, b) -> Boolean.compare(!isEx(EmeraldExclusives.Kind.EMOTE, a.id), !isEx(EmeraldExclusives.Kind.EMOTE, b.id))); //exclusives first
        final int perPage = 24;
        final int pages = Math.max(1, (all.size() + perPage - 1) / perPage);
        emotePage = Math.max(0, Math.min(emotePage, pages - 1));
        final Table head = new Table();
        head.add(label("[#A9C9BE]" + all.size() + " emotes")).width(panelW - 200).left();
        final TextraButton prev = Controls.newTextButton("<", () -> {
            emotePage--;
            refresh();
            scroll.setScrollY(0);
        });
        prev.setDisabled(emotePage == 0);
        final TextraButton next = Controls.newTextButton(">", () -> {
            emotePage++;
            refresh();
            scroll.setScrollY(0);
        });
        next.setDisabled(emotePage >= pages - 1);
        head.add(prev).width(34).height(portrait ? 26 : 20);
        head.add(label("[#E9FFF5]" + (emotePage + 1) + "/" + pages)).width(52).center();
        head.add(next).width(34).height(portrait ? 26 : 20);
        content.add(head).colspan(cols).padBottom(6).row();
        final java.util.Set<String> shown = new java.util.HashSet<>();
        int i = 0;
        for (final EmeraldEmotes.Emote e : all.subList(emotePage * perPage, Math.min(all.size(), (emotePage + 1) * perPage))) {
            shown.add(e.id);
            final Table tile = new Table();
            tile.add(new EmoteActor(e)).size(size).row();
            final EmeraldExclusives.Reward ex = EmeraldExclusives.of(EmeraldExclusives.Kind.EMOTE, e.id);
            tile.add(wrapped(star(ex) + e.name, tileW - 4)).width(tileW - 4).height(portrait ? 38 : 30).padTop(1).row();
            final boolean owned = EmeraldEmotes.ownsEmote(e.id);
            final TextraButton buy = owned || ex == null ? Controls.newTextButton(owned ? "Owned" : e.price() + " gems",
                    () -> confirmBuy(e.name, e.price(), () -> EmeraldEmotes.buyEmote(e.id))) : earnButton(e.name, ex);
            buy.setDisabled(owned);
            tile.add(buy).width(tileW - 8).height(portrait ? 24 : 18);
            content.add(tile).width(tileW).pad(2).padBottom(6);
            if (++i % cols == 0) {
                content.row();
            }
        }
        EmeraldEmotes.unloadExcept(shown);
    }

    private void buildAvatars() {
        final List<EmeraldAvatars.Avatar> all = EmeraldAvatars.all();
        if (customize) {
            all.removeIf(a -> !EmeraldAvatars.owns(a.id));
            if (all.isEmpty()) {
                content.add(wrapped("[#A9C9BE]You don't have any avatars yet. Get them in the Shop.", panelW - 30)).width(panelW - 30).padTop(20);
                return;
            }
        }
        all.sort((a, b) -> Boolean.compare(!isEx(EmeraldExclusives.Kind.AVATAR, a.id), !isEx(EmeraldExclusives.Kind.AVATAR, b.id))); //exclusives first
        if (all.isEmpty()) {
            content.add(wrapped("The avatars aren't downloaded yet. Restart the app to update the card pack.", panelW - 30))
                    .width(panelW - 30).padTop(20);
            return;
        }
        final int pages = (all.size() + AVATARS_PER_PAGE - 1) / AVATARS_PER_PAGE;
        avatarPage = Math.max(0, Math.min(avatarPage, pages - 1));
        final int cols = portrait ? 3 : 6;
        final float tileW = (panelW - 10 - 14 - cols * 4f) / cols;
        final float size = Math.min(tileW * 0.72f, portrait ? 96 : 64);

        final Table head = new Table();
        head.add(wrapped("[#A9C9BE]An avatar replaces your picture on the map and in matches, and your friend sees it in duels. "
                + (customize ? "Wear one, or take it off to use your character's picture." : EmeraldAvatars.PRICE + " gems each."),
                panelW - 200)).width(panelW - 200).left();
        final TextraButton prev = Controls.newTextButton("<", () -> {
            avatarPage--;
            refresh();
            scroll.setScrollY(0);
        });
        prev.setDisabled(avatarPage == 0);
        final TextraButton next = Controls.newTextButton(">", () -> {
            avatarPage++;
            refresh();
            scroll.setScrollY(0);
        });
        next.setDisabled(avatarPage >= pages - 1);
        head.add(prev).width(34).height(portrait ? 26 : 20);
        head.add(label("[#E9FFF5]" + (avatarPage + 1) + "/" + pages)).width(52).center();
        head.add(next).width(34).height(portrait ? 26 : 20);
        content.add(head).colspan(cols).padBottom(6).row();

        final java.util.Set<String> shown = new java.util.HashSet<>();
        int i = 0;
        for (int k = avatarPage * AVATARS_PER_PAGE; k < Math.min(all.size(), (avatarPage + 1) * AVATARS_PER_PAGE); k++) {
            final EmeraldAvatars.Avatar a = all.get(k);
            shown.add(a.id);
            final Table tile = new Table();
            tile.add(new AvatarActor(a)).size(size).row();
            final EmeraldExclusives.Reward ex = EmeraldExclusives.of(EmeraldExclusives.Kind.AVATAR, a.id);
            tile.add(wrapped(star(ex) + a.name, tileW - 4)).width(tileW - 4).height(portrait ? 38 : 30).padTop(1).row();
            final TextraButton action;
            if (!EmeraldAvatars.owns(a.id) && ex != null) {
                action = earnButton(a.name, ex);
            } else if (EmeraldAvatars.owns(a.id)) {
                final boolean worn = EmeraldAvatars.equipped() == a;
                action = Controls.newTextButton(worn ? "[#7CFFCB]Take off" : "Wear", () -> {
                    EmeraldAvatars.toggleEquip(a);
                    refresh();
                });
            } else {
                action = Controls.newTextButton(EmeraldAvatars.PRICE + " gems",
                        () -> confirmBuy(a.name, EmeraldAvatars.PRICE, () -> EmeraldAvatars.buy(a)));
            }
            tile.add(action).width(tileW - 8).height(portrait ? 24 : 18);
            content.add(tile).width(tileW).pad(2).padBottom(6);
            if (++i % cols == 0) {
                content.row();
            }
        }
        EmeraldAvatars.unloadExcept(shown); //free the pictures of other pages
    }

    private void buildSounds() {
        final float nameW = panelW - (portrait ? 150 : 170);
        final List<EmeraldEmotes.EmoteSound> sounds = EmeraldEmotes.allSounds();
        sounds.sort((a, b) -> Boolean.compare(!isEx(EmeraldExclusives.Kind.SOUND, a.id), !isEx(EmeraldExclusives.Kind.SOUND, b.id))); //exclusives first
        for (final EmeraldEmotes.EmoteSound s : sounds) {
            final EmeraldExclusives.Reward ex = EmeraldExclusives.of(EmeraldExclusives.Kind.SOUND, s.id);
            content.add(wrapped(star(ex) + s.name, nameW)).width(nameW).left().padLeft(4);
            content.add(Controls.newTextButton("Play", () -> EmeraldEmotes.playSound("preview", s.id)))
                    .width(50).height(portrait ? 24 : 18).padRight(4);
            final boolean owned = EmeraldEmotes.ownsSound(s.id);
            final TextraButton buy = owned || ex == null ? Controls.newTextButton(owned ? "Owned" : EmeraldEmotes.SOUND_PRICE + " gems",
                    () -> confirmBuy(s.name, EmeraldEmotes.SOUND_PRICE, () -> EmeraldEmotes.buySound(s.id))) : earnButton(s.name, ex);
            buy.setDisabled(owned);
            content.add(buy).width(portrait ? 76 : 80).height(portrait ? 24 : 18).padTop(2).padBottom(2).row();
        }
    }

    private void buildMine() {
        final EmeraldCosmetics.Item ft = EmeraldCosmetics.equippedTitle(), ff = EmeraldCosmetics.equippedFrame();
        final Table look = new Table();
        look.add(new FramePreview(ff == null ? null : ff.color)).size(portrait ? 56 : 44).padRight(8);
        final EmeraldAvatars.Avatar av = EmeraldAvatars.equipped();
        final EmeraldBackgrounds.Background bg = EmeraldBackgrounds.equipped();
        look.add(wrapped("[#A9C9BE]Avatar: " + (av == null ? "your character" : "[#E9FFF5]" + av.name)
                + "\n[#A9C9BE]Title: " + (ft == null ? "none" : EmeraldCosmetics.titleColor(ft) + ft.name)
                + "\n[#A9C9BE]Frame: " + (ff == null ? "none" : "[#E9FFF5]" + ff.name)
                + "\n[#A9C9BE]Background: " + (bg == null ? "none" : "[#E9FFF5]" + bg.name)
                + "\n[#A9C9BE]Sleeve: " + (EmeraldSleeves.equipped() == null ? "none" : "[#E9FFF5]" + EmeraldSleeves.equipped().name)
                + "\n[#5F8F80]Change them on the Avatars, Titles, Frames, Backgrounds and Sleeves tabs.", panelW - 120)).width(panelW - 120).left();
        content.add(look).colspan(customize ? 5 : 4).left().padBottom(8).row();
        final List<EmeraldEmotes.Emote> mine = EmeraldEmotes.ownedEmotes();
        if (mine.isEmpty()) {
            content.add(wrapped("You don't own any emotes yet. Buy some on the Emotes tab, then come back here to give each one a sound.",
                    panelW - 30)).width(panelW - 30).padTop(20);
            return;
        }
        content.add(wrapped("[#A9C9BE]In a match, tap your own picture to send an emote. Pin up to "
                + EmeraldEmotes.MAX_FAVORITES + " for the one-tap bar above your picture."
                + (customize ? " Showcase one to show it on your profile card." : ""), panelW - 30))
                .colspan(customize ? 5 : 4).width(panelW - 30).padBottom(4).row();
        final float size = portrait ? 44 : 34;
        final float textW = panelW - size - (portrait ? 170 : 180) - (customize ? (portrait ? 96 : 88) : 0);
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
                    say("You can pin " + EmeraldEmotes.MAX_FAVORITES + " emotes. Unpin one first.");
                    return;
                }
                refresh();
            })).width(portrait ? 58 : 60).height(portrait ? 26 : 20).padLeft(4);
            if (customize) {
                final EmeraldEmotes.Emote sc = EmeraldEmotes.showcase();
                final boolean shown = sc != null && sc.id.equals(e.id);
                content.add(Controls.newTextButton(shown ? "[#7CFFCB]Showcased" : "Showcase", () -> {
                    EmeraldEmotes.toggleShowcase(e.id);
                    refresh();
                })).width(portrait ? 92 : 84).height(portrait ? 26 : 20).padLeft(4);
            }
            content.row();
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

    /** Titles or frames: shop ones to buy, earned ones with their goal and progress, owned ones to equip. */
    private void buildCosmetics(final boolean frames) {
        final List<EmeraldCosmetics.Item> items = new java.util.ArrayList<>(frames ? EmeraldCosmetics.frames() : EmeraldCosmetics.titles());
        if (customize) {
            items.removeIf(i -> !EmeraldCosmetics.owns(i.id));
        }
        content.add(wrapped(frames
                ? "[#A9C9BE]Frames go around your picture in matches. Gold ones can only be earned, never bought."
                : "[#A9C9BE]Your title shows on your picture in matches. Gold ones can only be earned, never bought.",
                panelW - 30)).colspan(3).width(panelW - 30).padBottom(6).row();
        final float preview = portrait ? 46 : 38;
        final float textW = panelW - (portrait ? 110 : 120) - (frames ? preview + 8 : 0);
        boolean earnedHeader = false;
        if (!customize) {
            content.add(typing("[%110][#7CFFCB]In the shop")).colspan(3).left().padBottom(4).row();
        } else if (items.isEmpty() && !frames) {
            content.add(wrapped("[#A9C9BE]You don't have any titles yet. Get them in the Shop or earn them by playing.", panelW - 30))
                    .colspan(3).width(panelW - 30).padTop(10).row();
        }
        for (final EmeraldCosmetics.Item i : items) {
            if (!customize && i.earned() && !earnedHeader) {
                earnedHeader = true;
                content.add(typing("[%110][#FFD966]Earned by playing")).colspan(3).left().padTop(8).padBottom(4).row();
            }
            final boolean owned = EmeraldCosmetics.owns(i.id);
            final boolean worn = owned && (frames ? EmeraldCosmetics.equippedFrame() == i : EmeraldCosmetics.equippedTitle() == i);
            if (frames) {
                content.add(new FramePreview(i.color)).size(preview).padLeft(4).padBottom(6);
            }
            String detail;
            if (owned) {
                detail = worn ? "[#7CFFCB]Wearing it" : "[#A9C9BE]Owned";
            } else if (i.earned()) {
                detail = "[#FFD966]Earn: " + i.goalText() + "  [#A9C9BE](" + Math.min(EmeraldCosmetics.progress(i.goal), i.target) + "/" + i.target + ")";
            } else {
                detail = "[#A9C9BE]" + i.price + " gems";
            }
            final String name = frames ? "[#E9FFF5]" + i.name : EmeraldCosmetics.titleColor(i) + i.name;
            content.add(wrapped(name + "\n" + detail, textW)).width(textW).left().padLeft(6).padBottom(6);
            final TextraButton action;
            if (owned) {
                action = Controls.newTextButton(worn ? "Take off" : "Equip", () -> {
                    EmeraldCosmetics.toggleEquip(i);
                    refresh();
                });
            } else if (i.earned()) {
                action = Controls.newTextButton("Locked");
                action.setDisabled(true);
            } else {
                action = Controls.newTextButton(i.price + " gems", () -> confirmBuy(i.name, i.price, () -> EmeraldCosmetics.buy(i)));
            }
            content.add(action).width(portrait ? 84 : 88).height(portrait ? 28 : 22).padBottom(6).row();
        }
        if (frames) {
            final Table anim = new Table();
            buildAnimFrames(anim);
            content.add(anim).colspan(3).padTop(10).row();
        }
    }

    private int animFramePage;

    /** The animated frames, in pages like the avatars (their sheets are freed when the page changes). */
    private void buildAnimFrames(final Table box) {
        final List<EmeraldCosmetics.Item> all = new java.util.ArrayList<>(EmeraldCosmetics.animFrames());
        if (customize) {
            all.removeIf(i -> !EmeraldCosmetics.owns(i.id));
        }
        if (all.isEmpty()) {
            return;
        }
        all.sort((a, b) -> Boolean.compare(!a.earned(), !b.earned())); //exclusives first
        final int pages = (all.size() + AVATARS_PER_PAGE - 1) / AVATARS_PER_PAGE;
        animFramePage = Math.max(0, Math.min(animFramePage, pages - 1));
        final int cols = portrait ? 3 : 6;
        final float tileW = (panelW - 10 - 14 - cols * 4f) / cols;
        final float size = Math.min(tileW * 0.8f, portrait ? 100 : 70);

        final Table head = new Table();
        head.add(typing("[%110][#7CFFCB]Animated frames" + (customize ? "" : "  [%100][#A9C9BE]" + EmeraldCosmetics.ANIM_FRAME_PRICE + " gems each")))
                .width(panelW - 200).left();
        final TextraButton prev = Controls.newTextButton("<", () -> {
            animFramePage--;
            refresh();
        });
        prev.setDisabled(animFramePage == 0);
        final TextraButton next = Controls.newTextButton(">", () -> {
            animFramePage++;
            refresh();
        });
        next.setDisabled(animFramePage >= pages - 1);
        head.add(prev).width(34).height(portrait ? 26 : 20);
        head.add(label("[#E9FFF5]" + (animFramePage + 1) + "/" + pages)).width(52).center();
        head.add(next).width(34).height(portrait ? 26 : 20);
        box.add(head).colspan(cols).padBottom(6).row();

        final java.util.Set<String> shown = new java.util.HashSet<>();
        int n = 0;
        for (int k = animFramePage * AVATARS_PER_PAGE; k < Math.min(all.size(), (animFramePage + 1) * AVATARS_PER_PAGE); k++) {
            final EmeraldCosmetics.Item i = all.get(k);
            shown.add(i.id);
            final Table tile = new Table();
            tile.add(new FramePreview(i.color)).size(size).row();
            final EmeraldExclusives.Reward ex = EmeraldExclusives.of(EmeraldExclusives.Kind.FRAME, i.id);
            tile.add(wrapped(star(ex) + i.name, tileW - 4)).width(tileW - 4).height(portrait ? 38 : 30).padTop(1).row();
            final TextraButton action;
            if (!EmeraldCosmetics.owns(i.id) && ex != null) {
                action = earnButton(i.name, ex);
            } else if (EmeraldCosmetics.owns(i.id)) {
                final boolean worn = EmeraldCosmetics.equippedFrame() == i;
                action = Controls.newTextButton(worn ? "[#7CFFCB]Take off" : "Equip", () -> {
                    EmeraldCosmetics.toggleEquip(i);
                    refresh();
                });
            } else {
                action = Controls.newTextButton(i.price + " gems", () -> confirmBuy(i.name, i.price, () -> EmeraldCosmetics.buy(i)));
            }
            tile.add(action).width(tileW - 8).height(portrait ? 24 : 18);
            box.add(tile).width(tileW).pad(2).padBottom(6);
            if (++n % cols == 0) {
                box.row();
            }
        }
        shown.add(EmeraldAvatars.equippedId()); //keep the avatar shown in the previews
        EmeraldAvatars.unloadExcept(shown);
    }

    private Table menuPreview; //a menu background playing full screen, with the shop hidden

    /** Menus: the moving backgrounds of the Adventure menu and pause menu. Free ones and bought ones; switch any on. */
    private void buildMenus() {
        final List<EmeraldMenuBackgrounds.MenuBackground> all = new java.util.ArrayList<>(EmeraldMenuBackgrounds.all());
        if (customize) {
            all.removeIf(b -> !EmeraldMenuBackgrounds.owns(b));
        }
        if (all.isEmpty()) {
            content.add(wrapped("The menu backgrounds aren't downloaded yet. Restart the app to update the card pack.", panelW - 30))
                    .width(panelW - 30).padTop(20);
            return;
        }
        final int pages = (all.size() + MENUS_PER_PAGE - 1) / MENUS_PER_PAGE;
        menuPage = Math.max(0, Math.min(menuPage, pages - 1));
        final int cols = portrait ? 2 : 4;
        final float tileW = (panelW - 10 - 14 - cols * 4f) / cols;
        final float picH = (tileW - 4) / (16f / 9f);
        final int on = EmeraldMenuBackgrounds.activeCount();
        content.add(wrapped("[#A9C9BE]These play behind the Adventure menu and the pause menu. Switch on the ones you want: with more than one on, "
                + "they shuffle every 5 seconds. [#E9FFF5]" + on + " on." + (on == 0 ? " [#FFD966]Switch one on, or the menu shows its plain picture." : "")
                + (customize ? "" : " [#A9C9BE]Free ones are yours; the rest are " + EmeraldMenuBackgrounds.PRICE + " gems.")
                + " [#5F8F80]Tap a picture to preview it.",
                panelW - 30)).colspan(cols).width(panelW - 30).padBottom(6).row();
        final Table head = new Table();
        head.add(label("[#A9C9BE]" + all.size() + " backgrounds, " + EmeraldMenuBackgrounds.ownedCount() + " yours")).width(panelW - 200).left();
        final TextraButton prev = Controls.newTextButton("<", () -> {
            menuPage--;
            refresh();
            scroll.setScrollY(0);
        });
        prev.setDisabled(menuPage == 0);
        final TextraButton nextPage = Controls.newTextButton(">", () -> {
            menuPage++;
            refresh();
            scroll.setScrollY(0);
        });
        nextPage.setDisabled(menuPage >= pages - 1);
        head.add(prev).width(34).height(portrait ? 26 : 20);
        head.add(label("[#E9FFF5]" + (menuPage + 1) + "/" + pages)).width(52).center();
        head.add(nextPage).width(34).height(portrait ? 26 : 20);
        content.add(head).colspan(cols).padBottom(6).row();

        final java.util.Set<String> shown = new java.util.HashSet<>();
        int i = 0;
        for (int k = menuPage * MENUS_PER_PAGE; k < Math.min(all.size(), (menuPage + 1) * MENUS_PER_PAGE); k++) {
            final EmeraldMenuBackgrounds.MenuBackground b = all.get(k);
            shown.add(b.id);
            final Table tile = new Table();
            final MenuThumb pic = new MenuThumb(b);
            pic.addListener(new ClickListener() {
                @Override
                public void clicked(final InputEvent event, final float x, final float y) {
                    previewMenu(b);
                }
            });
            tile.add(pic).size(tileW - 4, picH).row();
            final boolean yours = EmeraldMenuBackgrounds.owns(b);
            final boolean active = EmeraldMenuBackgrounds.isActive(b);
            final String status = active && yours ? "[#7CFFCB]On" : yours ? (b.free ? "[#A9C9BE]Free" : "[#A9C9BE]Owned") : "";
            // One line each, so every card's button sits at the same height.
            final String shortName = b.name.length() > 20 ? b.name.substring(0, 19).trim() + "..." : b.name;
            tile.add(label("[#E9FFF5]" + shortName.replace("[", "[["))).width(tileW - 4).height(portrait ? 18 : 14).left().padTop(2).row();
            tile.add(label(status.isEmpty() ? " " : status)).width(tileW - 4).height(portrait ? 18 : 14).left().row();
            final TextraButton action = yours
                    ? Controls.newTextButton(active ? "[#7CFFCB]Turn off" : "Turn on", () -> {
                        EmeraldMenuBackgrounds.toggleActive(b);
                        refresh();
                    })
                    : Controls.newTextButton(EmeraldMenuBackgrounds.PRICE + " gems",
                        () -> confirmBuy(b.name, EmeraldMenuBackgrounds.PRICE, () -> EmeraldMenuBackgrounds.buy(b)));
            tile.add(action).width(tileW - 8).height(portrait ? 24 : 18);
            content.add(tile).width(tileW).pad(2).padBottom(8);
            if (++i % cols == 0) {
                content.row();
            }
        }
        EmeraldMenuBackgrounds.unloadExcept(shown);
    }

    /** Plays a menu background full screen: the shop hides, a small bar names it, and tapping anywhere comes back. */
    private void previewMenu(final EmeraldMenuBackgrounds.MenuBackground b) {
        if (menuPreview != null) {
            menuPreview.remove();
        }
        root.setVisible(false);
        forge.screens.EmeraldAdventureBackground.setOverride(b.video().getAbsolutePath());
        final Table layer = new Table();
        layer.setFillParent(true);
        layer.setTouchable(Touchable.enabled);
        layer.addListener(new ClickListener() {
            @Override
            public void clicked(final InputEvent event, final float x, final float y) {
                endMenuPreview();
            }
        });
        final Table bar = new Table();
        bar.setBackground(Controls.getSkin().newDrawable("white-pixel", new Color(0.01f, 0.05f, 0.06f, 0.8f)));
        bar.pad(4, 10, 4, 10);
        bar.add(label("[#E9FFF5]" + b.name.replace("[", "[[") + "  [#A9C9BE]Tap anywhere to go back"));
        layer.add(bar).expand().bottom().padBottom(10);
        menuPreview = layer;
        stage.addActor(layer);
        layer.toFront();
    }

    private void endMenuPreview() {
        if (menuPreview != null) {
            menuPreview.remove();
            menuPreview = null;
        }
        root.setVisible(true);
        forge.screens.EmeraldAdventureBackground.setOverride(forge.localinstance.properties.ForgeConstants.ADVENTURE_COMMON_DIR
                + "emerald_shop_background.mp4"); //back to the arcade
    }

    /** A menu background's still, cut to fill its box, with a glowing edge when it's on. */
    static final class MenuThumb extends Widget {
        private final EmeraldMenuBackgrounds.MenuBackground background;
        private final TextureRegion crop = new TextureRegion();

        MenuThumb(final EmeraldMenuBackgrounds.MenuBackground background) {
            this.background = background;
        }

        @Override
        public void draw(final Batch batch, final float parentAlpha) {
            final float a = getColor().a * parentAlpha;
            final TextureRegion r = background.thumb();
            if (r != null) {
                batch.setColor(1f, 1f, 1f, a);
                batch.draw(EmeraldBackgrounds.cover(r, getWidth(), getHeight(), crop), getX(), getY(), getWidth(), getHeight());
            }
            final boolean on = EmeraldMenuBackgrounds.owns(background) && EmeraldMenuBackgrounds.isActive(background);
            EmeraldBackgrounds.drawEdge(batch, getX(), getY(), getWidth(), getHeight(), a * (on ? 1f : 0.35f));
            batch.setColor(Color.WHITE);
        }

        @Override
        public float getPrefWidth() {
            return 160;
        }

        @Override
        public float getPrefHeight() {
            return 90;
        }
    }

    /** Sleeves: card backs in pages, 25 gems each; the one in use shows on your cards in matches. */
    /** Card music: the song your profile card plays. Listen to any, showcase one. */
    private void buildMusic() {
        final List<EmeraldCardMusic.Song> all = EmeraldCardMusic.all();
        all.removeIf(x -> !EmeraldCardMusic.owns(x));
        final EmeraldCardMusic.Song chosen = EmeraldCardMusic.chosen();
        content.add(wrapped("[#A9C9BE]Your card music plays while someone looks at your profile card (you, or your friend in a duel), "
                + "and the card says [#E9FFF5]Now playing[#A9C9BE] with its name. [#E9FFF5]Showcased: "
                + (chosen == null ? "[#5F8F80]none" : "[#7CFFCB]" + chosen.name.replace("[", "[[")) + "[#A9C9BE]. More songs are coming to the Shop.",
                panelW - 30)).colspan(3).width(panelW - 30).padBottom(6).row();
        if (all.isEmpty()) {
            content.add(wrapped("[#A9C9BE]No songs found. Restart the app to update the card pack.", panelW - 30)).colspan(3).width(panelW - 30).row();
            return;
        }
        final float bw = portrait ? 92 : 84, bh = portrait ? 26 : 20;
        final float textW = panelW - 40 - bw * 2 - 16;
        String group = null;
        for (final EmeraldCardMusic.Song song : all) {
            if (!song.group.equals(group)) {
                group = song.group;
                content.add(typing("[%110][#7CFFCB]" + group)).colspan(3).left().padTop(6).padBottom(2).row();
            }
            final boolean shown = chosen != null && chosen.id.equals(song.id);
            final boolean listening = EmeraldCardMusic.isPlaying(song.id);
            content.add(label((shown ? "[#7CFFCB]" : "[#E9FFF5]") + song.name.replace("[", "[["))).width(textW).left().padLeft(6);
            content.add(Controls.newTextButton(listening ? "[#7CFFCB]Stop" : "Listen", () -> {
                if (EmeraldCardMusic.isPlaying(song.id)) {
                    EmeraldCardMusic.stop();
                } else {
                    EmeraldCardMusic.play(song.id);
                }
                refresh();
            })).width(bw).height(bh).padLeft(4);
            content.add(Controls.newTextButton(shown ? "[#7CFFCB]Showcased" : "Showcase", () -> {
                EmeraldCardMusic.toggleChosen(song);
                refresh();
            })).width(bw).height(bh).padLeft(4).padBottom(2).row();
        }
    }

    private void buildSleeves() {
        final List<EmeraldSleeves.Sleeve> all = new java.util.ArrayList<>(EmeraldSleeves.all());
        if (customize) {
            all.removeIf(sl -> !EmeraldSleeves.owns(sl.id));
        }
        if (customize && all.isEmpty()) {
            content.add(wrapped("[#A9C9BE]You don't have any sleeves yet. Get them in the Shop.", panelW - 30)).width(panelW - 30).padTop(20);
            return;
        }
        if (all.isEmpty()) {
            content.add(wrapped("The sleeves aren't downloaded yet. Restart the app to update the card pack.", panelW - 30))
                    .width(panelW - 30).padTop(20);
            return;
        }
        final int pages = (all.size() + SLEEVES_PER_PAGE - 1) / SLEEVES_PER_PAGE;
        sleevePage = Math.max(0, Math.min(sleevePage, pages - 1));
        final int cols = portrait ? 3 : 6;
        final float tileW = (panelW - 10 - 14 - cols * 4f) / cols;
        final float picW = Math.min(tileW - 10, portrait ? 110 : 96), picH = picW * 500f / 360f;

        content.add(wrapped("[#A9C9BE]A sleeve is the back of your cards in matches: your library, face-down cards and cards flipping in. "
                + "Your friend sees it in duels." + (customize ? "" : " " + EmeraldSleeves.PRICE + " gems each."), panelW - 30))
                .colspan(cols).width(panelW - 30).padBottom(6).row();
        final Table head = new Table();
        head.add(label("[#A9C9BE]" + all.size() + " sleeves, " + EmeraldSleeves.ownedCount() + " owned")).width(panelW - 200).left();
        final TextraButton prev = Controls.newTextButton("<", () -> {
            sleevePage--;
            refresh();
            scroll.setScrollY(0);
        });
        prev.setDisabled(sleevePage == 0);
        final TextraButton nextPage = Controls.newTextButton(">", () -> {
            sleevePage++;
            refresh();
            scroll.setScrollY(0);
        });
        nextPage.setDisabled(sleevePage >= pages - 1);
        head.add(prev).width(34).height(portrait ? 26 : 20);
        head.add(label("[#E9FFF5]" + (sleevePage + 1) + "/" + pages)).width(52).center();
        head.add(nextPage).width(34).height(portrait ? 26 : 20);
        content.add(head).colspan(cols).padBottom(6).row();

        final java.util.Set<String> shown = new java.util.HashSet<>();
        int i = 0;
        for (int k = sleevePage * SLEEVES_PER_PAGE; k < Math.min(all.size(), (sleevePage + 1) * SLEEVES_PER_PAGE); k++) {
            final EmeraldSleeves.Sleeve sl = all.get(k);
            shown.add(sl.id);
            final Table tile = new Table();
            tile.add(new SleeveActor(sl)).size(picW, picH).row();
            final boolean owned = EmeraldSleeves.owns(sl.id);
            final boolean inUse = EmeraldSleeves.equipped() == sl;
            tile.add(wrapped("[#E9FFF5]" + sl.name + (inUse ? "\n[#7CFFCB]In use" : owned ? "\n[#A9C9BE]Owned" : ""), //the button shows the price
                    tileW - 4)).width(tileW - 4).height(portrait ? 38 : 30).padTop(2).row();
            final TextraButton action = owned
                    ? Controls.newTextButton(inUse ? "[#7CFFCB]Take off" : "Use", () -> {
                        EmeraldSleeves.toggleEquip(sl);
                        refresh();
                    })
                    : Controls.newTextButton(EmeraldSleeves.PRICE + " gems", () -> confirmBuy(sl.name, EmeraldSleeves.PRICE, () -> EmeraldSleeves.buy(sl)));
            tile.add(action).width(tileW - 8).height(portrait ? 24 : 18);
            content.add(tile).width(tileW).pad(2).padBottom(8);
            if (++i % cols == 0) {
                content.row();
            }
        }
        EmeraldSleeves.unloadExcept(shown, null); //free the pictures of other pages
    }

    /** A sleeve picture, with a glowing edge when it's the one in use. */
    static final class SleeveActor extends Widget {
        private final EmeraldSleeves.Sleeve sleeve;

        SleeveActor(final EmeraldSleeves.Sleeve sleeve) {
            this.sleeve = sleeve;
        }

        @Override
        public void draw(final Batch batch, final float parentAlpha) {
            final TextureRegion r = sleeve.picture();
            final float a = getColor().a * parentAlpha;
            if (r != null) {
                batch.setColor(1f, 1f, 1f, a);
                batch.draw(r, getX(), getY(), getWidth(), getHeight());
            }
            if (EmeraldSleeves.equipped() == sleeve) {
                EmeraldBackgrounds.drawEdge(batch, getX() - 2, getY() - 2, getWidth() + 4, getHeight() + 4, a);
            }
            batch.setColor(Color.WHITE);
        }

        @Override
        public float getPrefWidth() {
            return 72;
        }

        @Override
        public float getPrefHeight() {
            return 100;
        }
    }

    /** Backgrounds: stills in pages; tap one to see it move. 500 gems, or free every 10 wins in catalog order. */
    private void buildBackgrounds() {
        final List<EmeraldBackgrounds.Background> all = new java.util.ArrayList<>(EmeraldBackgrounds.all());
        if (customize) {
            all.removeIf(b -> !EmeraldBackgrounds.owns(b.id));
        }
        if (customize && all.isEmpty()) {
            content.add(wrapped("[#A9C9BE]You don't have any backgrounds yet. Get them in the Shop.", panelW - 30)).width(panelW - 30).padTop(20);
            return;
        }
        if (all.isEmpty()) {
            content.add(wrapped("The backgrounds aren't downloaded yet. Restart the app to update the card pack.", panelW - 30))
                    .width(panelW - 30).padTop(20);
            return;
        }
        final int wins = EmeraldBackgrounds.wins();
        final int pages = (all.size() + BACKGROUNDS_PER_PAGE - 1) / BACKGROUNDS_PER_PAGE;
        backgroundPage = Math.max(0, Math.min(backgroundPage, pages - 1));
        final int cols = portrait ? 2 : 4;
        final float tileW = (panelW - 10 - 14 - cols * 4f) / cols;
        final float picH = tileW / (16f / 9f);

        final java.util.Map<String, Integer> freeAt = EmeraldBackgrounds.freeAt();
        final EmeraldBackgrounds.Background next = EmeraldBackgrounds.nextFree(0);
        content.add(wrapped(customize ? "[#A9C9BE]Your background moves behind your profile card, and your friend sees it in duels."
                + " [#5F8F80]Tap a picture to see it move." : "[#A9C9BE]Your background moves behind your profile card, and your friend sees it in duels. "
                + EmeraldBackgrounds.PRICE + " gems each, or win them: every " + EmeraldBackgrounds.WINS_PER_UNLOCK
                + " Adventure fights you win gives you the next one you don't own, in this order. [#E9FFF5]You've won " + wins + "."
                + (next == null ? "" : " [#FFD966]Next free: " + next.name + " at " + freeAt.get(next.id) + " wins.")
                + " [#5F8F80]Tap a picture to see it move.", panelW - 30)).colspan(cols).width(panelW - 30).padBottom(6).row();

        final Table head = new Table();
        head.add(label("[#A9C9BE]" + all.size() + " backgrounds, " + EmeraldBackgrounds.ownedCount() + " owned")).width(panelW - 200).left();
        final TextraButton prev = Controls.newTextButton("<", () -> {
            backgroundPage--;
            refresh();
            scroll.setScrollY(0);
        });
        prev.setDisabled(backgroundPage == 0);
        final TextraButton nextPage = Controls.newTextButton(">", () -> {
            backgroundPage++;
            refresh();
            scroll.setScrollY(0);
        });
        nextPage.setDisabled(backgroundPage >= pages - 1);
        head.add(prev).width(34).height(portrait ? 26 : 20);
        head.add(label("[#E9FFF5]" + (backgroundPage + 1) + "/" + pages)).width(52).center();
        head.add(nextPage).width(34).height(portrait ? 26 : 20);
        content.add(head).colspan(cols).padBottom(6).row();

        final java.util.Set<String> shown = new java.util.HashSet<>();
        int i = 0;
        for (int k = backgroundPage * BACKGROUNDS_PER_PAGE; k < Math.min(all.size(), (backgroundPage + 1) * BACKGROUNDS_PER_PAGE); k++) {
            final EmeraldBackgrounds.Background b = all.get(k);
            shown.add(b.id);
            final Table tile = new Table();
            final BackgroundActor pic = new BackgroundActor(b, false);
            pic.addListener(new ClickListener() {
                @Override
                public void clicked(final InputEvent event, final float x, final float y) {
                    openPreview(b);
                }
            });
            tile.add(pic).size(tileW - 4, picH).row();
            final boolean owned = EmeraldBackgrounds.owns(b.id);
            final boolean inUse = EmeraldBackgrounds.equipped() == b;
            final int at = freeAt.getOrDefault(b.id, 0);
            final String status = inUse ? "[#7CFFCB]In use" : owned ? "[#A9C9BE]Owned"
                    : "[#FFD966]Free at " + at + " wins [#A9C9BE](" + Math.min(wins, at) + "/" + at + ")";
            tile.add(wrapped("[#E9FFF5]" + b.name + "\n" + status, tileW - 4)).width(tileW - 4).height(portrait ? 38 : 30).padTop(2).row();
            tile.add(backgroundAction(b, false)).width(tileW - 8).height(portrait ? 24 : 18);
            content.add(tile).width(tileW).pad(2).padBottom(8);
            if (++i % cols == 0) {
                content.row();
            }
        }
        EmeraldBackgrounds.unloadExcept(shown); //free the pictures of other pages
    }

    /** Buy, Use or Take off for a background. */
    private TextraButton backgroundAction(final EmeraldBackgrounds.Background b, final boolean inPreview) {
        if (EmeraldBackgrounds.owns(b.id)) {
            final boolean inUse = EmeraldBackgrounds.equipped() == b;
            return Controls.newTextButton(inUse ? "[#7CFFCB]Take off" : "Use", () -> {
                EmeraldBackgrounds.toggleEquip(b);
                if (inPreview) {
                    closePreview();
                }
                refresh();
            });
        }
        return Controls.newTextButton(EmeraldBackgrounds.PRICE + " gems", () -> {
            if (inPreview) {
                closePreview();
            }
            confirmBuy(b.name, EmeraldBackgrounds.PRICE, () -> EmeraldBackgrounds.buy(b));
        });
    }

    /** Shows a background big and moving over the shop, with its button. */
    private void openPreview(final EmeraldBackgrounds.Background b) {
        closePreview();
        final Table layer = new Table();
        layer.setFillParent(true);
        layer.setTouchable(Touchable.enabled);
        layer.setBackground(Controls.getSkin().newDrawable("white-pixel", new Color(0f, 0.01f, 0.02f, 0.92f)));
        layer.addListener(new ClickListener() {
            @Override
            public void clicked(final InputEvent event, final float x, final float y) {
                if (event.getTarget() == layer) {
                    closePreview(); //tap outside
                }
            }
        });
        final float w = Math.min(stage.getWidth() - (portrait ? 16 : 60), 560);
        final float h = Math.min(w / b.aspect(), stage.getHeight() - (portrait ? 160 : 110));
        final Table box = new Table();
        box.add(new BackgroundActor(b, true)).size(w, h).colspan(2).row();
        final int wins = EmeraldBackgrounds.wins();
        final String status = EmeraldBackgrounds.owns(b.id) ? "[#A9C9BE]You own it."
                : "[#FFD966]Free at " + EmeraldBackgrounds.freeAt().getOrDefault(b.id, 0) + " wins [#A9C9BE](you have " + wins + "), or "
                + EmeraldBackgrounds.PRICE + " gems.";
        box.add(wrapped("[%115][#E9FFF5]" + b.name + "\n[%100]" + status, w - 200)).width(w - 200).left().padTop(6);
        final Table buttons = new Table();
        buttons.add(backgroundAction(b, true)).width(96).height(portrait ? 28 : 22).padRight(6);
        buttons.add(Controls.newTextButton("Close", this::closePreview)).width(64).height(portrait ? 28 : 22);
        box.add(buttons).right().padTop(6);
        layer.add(box);
        EmeraldGlass.apply(layer);
        preview = layer;
        stage.addActor(layer);
        layer.toFront();
    }

    private void closePreview() {
        if (preview == null) {
            return;
        }
        preview.remove();
        preview = null;
        refresh(); //also frees the moving picture unless it is in use
    }

    /** A background in its box, cut to fill it: the still (Shop grid, edge brighter when in use) or the moving picture. */
    static final class BackgroundActor extends Widget {
        private final EmeraldBackgrounds.Background background;
        private final boolean moving;
        private final TextureRegion crop = new TextureRegion();

        BackgroundActor(final EmeraldBackgrounds.Background background, final boolean moving) {
            this.background = background;
            this.moving = moving;
        }

        @Override
        public void draw(final Batch batch, final float parentAlpha) {
            final float a = getColor().a * parentAlpha;
            if (moving) {
                EmeraldBackgrounds.draw(batch, background, getX(), getY(), getWidth(), getHeight(), a, false);
                return;
            }
            final TextureRegion r = background.thumb();
            if (r != null) {
                batch.setColor(1f, 1f, 1f, a);
                batch.draw(EmeraldBackgrounds.cover(r, getWidth(), getHeight(), crop), getX(), getY(), getWidth(), getHeight());
            }
            EmeraldBackgrounds.drawEdge(batch, getX(), getY(), getWidth(), getHeight(), a * (EmeraldBackgrounds.equipped() == background ? 1f : 0.35f));
            batch.setColor(Color.WHITE);
        }

        @Override
        public float getPrefWidth() {
            return 160;
        }

        @Override
        public float getPrefHeight() {
            return 90;
        }
    }

    private static boolean isEx(final EmeraldExclusives.Kind kind, final String id) {
        return EmeraldExclusives.isExclusive(kind, id);
    }

    /** Exclusives get gold names (the font has no star glyph). */
    private static String star(final EmeraldExclusives.Reward r) {
        return r == null ? "" : "[#FFD966]";
    }

    /** The button on an exclusive the player hasn't earned: it explains the goal. */
    private TextraButton earnButton(final String name, final EmeraldExclusives.Reward r) {
        return Controls.newTextButton("[#FFD966]Earn it", () -> host.showDialog(host.createGenericDialog("",
                name + " is an exclusive: it can't be bought, only earned.\n" + EmeraldExclusives.goalLine(r),
                Forge.getLocalizer().getMessage("lblOK"), null, host::removeDialog, null)));
    }

    private static TypingLabel typing(final String text) {
        return label(text);
    }

    /** The player's picture with a frame style around it (no frame when style is null). */
    static final class FramePreview extends Widget {
        private final String style;

        FramePreview(final String style) {
            this.style = style;
        }

        @Override
        public void draw(final Batch batch, final float parentAlpha) {
            final boolean anim = EmeraldCosmetics.isAnim(style);
            final float fp = anim ? EmeraldCosmetics.ANIM_PAD : EmeraldCosmetics.FRAME_PAD;
            final float pad = getWidth() * fp / (1f + 2f * fp);
            final float x = getX() + pad, y = getY() + pad, w = getWidth() - pad * 2f, h = getHeight() - pad * 2f;
            batch.setColor(1f, 1f, 1f, parentAlpha);
            try {
                TextureRegion avatar = EmeraldAvatars.currentFrame(); //a bought avatar, or the character's picture
                if (avatar == null && Current.player() != null) {
                    avatar = Current.player().avatar();
                }
                if (avatar != null) {
                    batch.draw(avatar, x, y, w, h);
                }
            } catch (final Exception ignored) {
                //no picture
            }
            if (anim) {
                final TextureRegion f = EmeraldCosmetics.animFrame(style, EmeraldEmotes.time());
                if (f != null) {
                    batch.draw(f, getX(), getY(), getWidth(), getHeight());
                }
            } else if (style != null && !style.isEmpty()) {
                batch.draw(EmeraldCosmetics.frameTexture(style, EmeraldEmotes.time()), getX(), getY(), getWidth(), getHeight());
            }
            batch.setColor(Color.WHITE);
        }
    }

    private void pick(final String emoteId, final String soundId) {
        EmeraldEmotes.setSound(emoteId, soundId);
        pickingFor = null;
        show(Tab.MINE);
    }

    private Table trade;

    /** Trade gold for gems: {@link EmeraldAccount#GOLD_PER_GEM} gold each, as many as you like. */
    private void showTrade() {
        if (trade != null) {
            trade.remove();
        }
        final Stage stage = root.getStage();
        if (stage == null) {
            return;
        }
        final boolean portrait = stage.getHeight() > stage.getWidth();
        final Table box = new Table();
        box.setFillParent(true);
        box.setTouchable(Touchable.enabled);
        box.setBackground(Controls.getSkin().newDrawable("white-pixel", new Color(0f, 0.02f, 0.03f, 0.55f)));
        final Table panel = new Table();
        panel.setBackground(Controls.getSkin().newDrawable("white-pixel", new Color(0.02f, 0.08f, 0.09f, 0.92f)));
        panel.pad(portrait ? 12 : 8);
        panel.add(label(EmeraldPrices.cash() ? "[%120][#7CFFCB]Trade cash for gems" : "[%120][#7CFFCB]Trade gold for gems")).colspan(4).padBottom(4).row();
        final TypingLabel info = label("");
        panel.add(info).colspan(4).padBottom(8).row();
        final Runnable update = () -> {
            final int gold = Current.player() == null ? 0 : Current.player().getGold();
            info.setText(EmeraldPrices.cash()
                    ? "[#A9C9BE]" + EmeraldPrices.money(EmeraldAccount.goldPerGem()) + " = 1 gem.  You have [#FFD966]" + EmeraldPrices.money(gold) + "[#A9C9BE] and [#7CFFCB]" + EmeraldAccount.gems() + " gems"
                    : "[#A9C9BE]" + EmeraldAccount.goldPerGem() + " gold = 1 gem.  You have [#FFD966]" + gold + " gold[#A9C9BE] and [#7CFFCB]" + EmeraldAccount.gems() + " gems");
            info.skipToTheEnd();
            refresh();
        };
        update.run();
        final float bw = portrait ? 90 : 74, bh = portrait ? 28 : 22;
        for (final int n : new int[] {1, 10, 100}) {
            panel.add(Controls.newTextButton(n + (n == 1 ? " gem" : " gems"), () -> {
                EmeraldAccount.tradeGold(n);
                update.run();
            })).width(bw).height(bh).pad(2);
        }
        panel.add(Controls.newTextButton("All", () -> {
            EmeraldAccount.tradeGold(Integer.MAX_VALUE);
            update.run();
        })).width(bw).height(bh).pad(2).row();
        panel.add(Controls.newTextButton("Done", () -> {
            box.remove();
            trade = null;
        })).colspan(4).width(bw).height(bh).padTop(6).row();
        box.add(panel);
        EmeraldGlass.apply(box);
        trade = box;
        stage.addActor(box);
        box.toFront();
    }

    private void confirmBuy(final String name, final int price, final java.util.function.BooleanSupplier buy) {
        if (EmeraldEmotes.gold() < price) {
            host.showDialog(host.createGenericDialog("", "You need " + price + " gems to buy " + name + ". Earn gems by playing, levelling up and daily rewards, or trade gold for them (Trade gold, at the top).",
                    Forge.getLocalizer().getMessage("lblOK"), null, host::removeDialog, null));
            return;
        }
        final com.badlogic.gdx.scenes.scene2d.ui.Dialog dialog = host.createGenericDialog("", "Buy " + name + " for " + price + " gems?", "Buy",
                Forge.getLocalizer().getMessage("lblCancel"), () -> {
                    host.removeDialog();
                    if (buy.getAsBoolean()) {
                        EmeraldSfx.play("buy"); //the Buy button's sound, instead of the press
                        refresh();
                    }
                }, host::removeDialog);
        for (final com.badlogic.gdx.scenes.scene2d.Actor a : dialog.getButtonTable().getChildren()) {
            if (a instanceof TextraButton && "Buy".equals(((TextraButton) a).getText())) {
                EmeraldGlass.silence(a);
            }
        }
        host.showDialog(dialog);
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

    /** Draws an avatar's animation, kept to its shape and centred in its box. */
    static final class AvatarActor extends Widget {
        private final EmeraldAvatars.Avatar avatar;

        AvatarActor(final EmeraldAvatars.Avatar avatar) {
            this.avatar = avatar;
        }

        @Override
        public void draw(final Batch batch, final float parentAlpha) {
            final TextureRegion r = avatar.frame(EmeraldEmotes.time());
            if (r == null) {
                return;
            }
            final float ratio = r.getRegionHeight() <= 0 ? 1f : (float) r.getRegionWidth() / r.getRegionHeight();
            float w = getWidth(), h = getHeight();
            if (ratio > 1f) {
                h = w / ratio;
            } else {
                w = h * ratio;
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
