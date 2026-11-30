package forge.adventure.util;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.github.tommyettinger.textra.TypingLabel;

/**
 * Emerald's Forge profile card: your picture (avatar and frame), name, title and stats in one card.
 * Open it by tapping your picture on the Adventure map or from Extras on the Adventure menu. In online duels
 * your card travels with your look ({@code EmeraldLook}), so your friend can open it by long-pressing your picture.
 */
public final class EmeraldProfile {

    /** Everything on a card. Your own is read from the save; your friend's arrives in their look. */
    public static final class Card {
        /** favEmote: the showcased emote (V.12; before, the most used one). */
        public String name = "", title = "", titleColor = "", frame = "", avatar = "", favEmote = "", background = "", sleeve = "", song = "";
        public int level;
        public int duelWins, duelLosses, bestDuelStreak, fights, bosses, packs, cards, bestLogin, emotes, avatars, frames, titles;
    }

    private static Table page;

    private EmeraldProfile() { }

    /** Your card, from the Adventure game in memory. */
    public static Card mine() {
        final Card c = new Card();
        try {
            c.name = EmeraldAccount.username();
            c.level = EmeraldAccount.level();
            final EmeraldCosmetics.Item t = EmeraldCosmetics.equippedTitle(), f = EmeraldCosmetics.equippedFrame();
            c.title = t == null ? "" : t.name;
            c.titleColor = t == null ? "" : t.color;
            c.frame = f == null ? "" : f.color;
            c.avatar = EmeraldAvatars.equippedId();
            c.background = EmeraldBackgrounds.equippedId();
            final EmeraldEmotes.Emote fav = EmeraldEmotes.showcase();
            c.favEmote = fav == null ? "" : fav.id;
            c.sleeve = EmeraldSleeves.equippedId();
            c.song = EmeraldCardMusic.chosenId();
            final int[] duels = EmeraldDuelStats.totals();
            c.duelWins = duels[0];
            c.duelLosses = duels[1];
            c.bestDuelStreak = duels[3];
            c.fights = EmeraldCosmetics.progress(EmeraldCosmetics.Goal.FIGHTS);
            c.bosses = EmeraldCosmetics.progress(EmeraldCosmetics.Goal.BOSSES);
            c.packs = EmeraldCosmetics.progress(EmeraldCosmetics.Goal.PACKS);
            c.cards = EmeraldCosmetics.progress(EmeraldCosmetics.Goal.CARDS);
            c.bestLogin = EmeraldCosmetics.progress(EmeraldCosmetics.Goal.STREAK);
            c.emotes = EmeraldEmotes.ownedEmotes().size();
            c.avatars = EmeraldAvatars.ownedList().size();
            c.frames = EmeraldCosmetics.ownedCount(true);
            c.titles = EmeraldCosmetics.ownedCount(false);
        } catch (final Exception e) {
            e.printStackTrace();
        }
        return c;
    }

    // ---- sent to the other phone inside the look message (fields joined by ~) ----

    private static String clean(final String s) {
        return s == null ? "" : s.replace("~", " ").replace("|", " ");
    }

    public static String encode(final Card c) {
        return String.join("~", clean(c.name), clean(c.title), clean(c.titleColor), clean(c.frame), clean(c.avatar), clean(c.favEmote),
                String.valueOf(c.duelWins), String.valueOf(c.duelLosses), String.valueOf(c.bestDuelStreak), String.valueOf(c.fights),
                String.valueOf(c.bosses), String.valueOf(c.packs), String.valueOf(c.cards), String.valueOf(c.bestLogin),
                String.valueOf(c.emotes), String.valueOf(c.avatars), String.valueOf(c.frames), String.valueOf(c.titles),
                clean(c.background), //added in V.10; older versions read only the first 18 fields
                String.valueOf(c.level), //added in V.12
                clean(c.sleeve),
                clean(c.song)); //added in V.13
    }

    /** @return the card, or null when the text isn't one (an older version sends none) */
    public static Card decode(final String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        final String[] p = text.split("~", -1);
        if (p.length < 18) {
            return null;
        }
        final Card c = new Card();
        c.name = p[0];
        c.title = p[1];
        c.titleColor = p[2];
        c.frame = p[3];
        c.avatar = p[4];
        c.favEmote = p[5];
        final int[] n = new int[12];
        for (int i = 0; i < n.length; i++) {
            try {
                n[i] = Integer.parseInt(p[6 + i]);
            } catch (final NumberFormatException ignored) {
                //leave 0
            }
        }
        c.duelWins = n[0];
        c.duelLosses = n[1];
        c.bestDuelStreak = n[2];
        c.fights = n[3];
        c.bosses = n[4];
        c.packs = n[5];
        c.cards = n[6];
        c.bestLogin = n[7];
        c.emotes = n[8];
        c.avatars = n[9];
        c.frames = n[10];
        c.titles = n[11];
        c.background = p.length > 18 ? p[18] : "";
        try {
            c.level = p.length > 19 ? Integer.parseInt(p[19]) : 0;
        } catch (final NumberFormatException ignored) {
            c.level = 0;
        }
        c.sleeve = p.length > 20 ? p[20] : "";
        c.song = p.length > 21 ? p[21] : "";
        return c;
    }

    /** The stat lines shown on a card, as "label|value" pairs (shared by the Adventure and match versions). */
    public static String[][] statLines(final Card c) {
        return new String[][] {
                {"Duels", c.duelWins + " W - " + c.duelLosses + " L"},
                {"Best duel streak", String.valueOf(c.bestDuelStreak)},
                {"Fights won", String.valueOf(c.fights)},
                {"Bosses beaten", String.valueOf(c.bosses)},
                {"Packs opened", String.valueOf(c.packs)},
                {"Cards collected", String.valueOf(c.cards)},
                {"Best login streak", c.bestLogin + (c.bestLogin == 1 ? " day" : " days")},
                {"Collection", n(c.emotes, "emote") + ", " + n(c.avatars, "avatar") + ", " + n(c.frames, "frame") + ", " + n(c.titles, "title")},
        };
    }

    private static String n(final int count, final String word) {
        return count + " " + word + (count == 1 ? "" : "s");
    }

    // ---- the card in Adventure ----

    public static boolean isOpen() {
        return page != null;
    }

    public static boolean close() {
        EmeraldCardMusic.stop();
        if (page == null) {
            return false;
        }
        page.remove();
        page = null;
        return true;
    }

    /** Opens your card over the given stage (the Adventure map's HUD or the Adventure menu). */
    public static void show(final Stage stage) {
        if (page != null || !EmeraldAccount.exists()) {
            return;
        }
        final Card c = mine();
        final boolean portrait = stage.getHeight() > stage.getWidth();
        final float panelW = Math.min(stage.getWidth() - (portrait ? 10 : 40), portrait ? 9999 : 460);
        final Table root = new Table();
        root.setFillParent(true);
        root.setTouchable(Touchable.enabled);
        root.setBackground(Controls.getSkin().newDrawable("white-pixel", new Color(0f, 0.02f, 0.03f, 0.6f)));
        root.addListener(new ClickListener() {
            @Override
            public void clicked(final InputEvent event, final float x, final float y) {
                if (event.getTarget() == root) {
                    close(); //tap outside the card
                }
            }
        });
        try {
            final Table panel = new Table();
            final EmeraldBackgrounds.Background bg = EmeraldBackgrounds.get(c.background);
            panel.setBackground(bg == null ? Controls.getSkin().newDrawable("white-pixel", new Color(0.02f, 0.08f, 0.09f, 0.88f))
                    : new BackgroundDrawable(bg));
            panel.pad(portrait ? 10 : 8);

            final Table head = new Table();
            final float pic = portrait ? 96 : 52;
            head.add(new EmeraldEmoteShop.FramePreview(c.frame)).size(pic * (1f + 2f * padFor(c.frame))).padRight(10);
            final Table who = new Table();
            who.defaults().left();
            final Table nameRow = new Table();
            nameRow.add(label("[%130][#E9FFF5]" + (c.name.isEmpty() ? "Adventurer" : c.name.replace("[", "[[")))).padRight(6);
            nameRow.add(label("[" + EmeraldAccount.levelColor(c.level) + "]Lv " + c.level));
            who.add(nameRow).left().row();
            who.add(label(c.title.isEmpty() ? "[#5F8F80]No title" : "[" + c.titleColor + "]" + c.title)).padTop(2).row();
            final EmeraldEmotes.Emote fav = EmeraldEmotes.emote(c.favEmote);
            if (fav != null) {
                final Table favRow = new Table();
                favRow.add(label("[#A9C9BE]Showcase")).padRight(6);
                favRow.add(new EmeraldEmoteShop.EmoteActor(fav)).size(portrait ? 40 : 32);
                who.add(favRow).padTop(4).row();
            }
            final String song = EmeraldCardMusic.play(c.song); //the card's song plays while it's open
            if (song != null) {
                who.add(label("[#A9C9BE]Now playing - [#7CFFCB]" + song.replace("[", "[["))).padTop(4).row();
            }
            head.add(who).expandX().left();
            final EmeraldSleeves.Sleeve sleeve = EmeraldSleeves.get(c.sleeve);
            if (sleeve != null) {
                final Table sleeveBox = new Table();
                sleeveBox.add(new EmeraldEmoteShop.SleeveActor(sleeve)).size(pic * 0.62f, pic * 0.62f * 500f / 360f).row();
                sleeveBox.add(label("[#5F8F80]Sleeve")).padTop(1);
                head.add(sleeveBox).padRight(10);
            }
            head.add(Controls.newTextButton("Close", EmeraldProfile::close)).width(portrait ? 60 : 54).height(portrait ? 28 : 22).top();
            panel.add(head).width(panelW - 20).padBottom(6).row();

            //level, XP to the next one, and gems
            final Table levelRow = new Table();
            final int into = EmeraldAccount.xpIntoLevel(), need = EmeraldAccount.xpToNext(c.level);
            levelRow.add(label("[#A9C9BE]Level " + c.level)).padRight(6);
            levelRow.add(new EmeraldAccountUi.XpBar(into / (float) need)).width((panelW - 20) * 0.4f).height(portrait ? 10 : 7).padRight(6);
            levelRow.add(label("[#5F8F80]" + into + " / " + need + " XP")).expandX().left();
            levelRow.add(new EmeraldAccountUi.GemIcon()).size(portrait ? 26 : 20).padRight(3);
            levelRow.add(label("[#7CFFCB]" + EmeraldAccount.gems() + " gems"));
            panel.add(levelRow).width(panelW - 20).padBottom(8).row();

            //one column on tall screens, two on wide ones (which are short)
            final Table stats = new Table();
            final String[][] lines = statLines(c);
            final int cols = portrait ? 1 : 2;
            final float colW = (panelW - 20) / cols - (cols > 1 ? 8 : 0);
            for (int i = 0; i < lines.length; i++) {
                final String[] line = lines[i];
                final boolean wide = cols > 1 && i == lines.length - 1; //the collection line takes the whole row
                final Table cell = new Table();
                cell.add(label("[#A9C9BE]" + line[0])).left().expandX();
                final float valueW = (wide ? panelW - 20 : colW) * 0.55f;
                final TypingLabel v = label("[#E9FFF5]" + line[1]);
                v.setWrap(true);
                v.setWidth(valueW);
                v.layout();
                cell.add(v).width(valueW).right();
                if (wide && i % cols != 0) {
                    stats.row();
                }
                stats.add(cell).width(wide ? panelW - 20 : colW).colspan(wide ? cols : 1).padBottom(portrait ? 4 : 2).padRight(cols > 1 && !wide ? 8 : 0);
                if (wide || (i + 1) % cols == 0) {
                    stats.row();
                }
            }
            panel.add(stats).width(panelW - 20).row();
            //bottom row: the hint, and Customize in the bottom-right corner
            final float btnW = portrait ? 110 : 90;
            final Table bottom = new Table();
            final TypingLabel hint = label("[#5F8F80]In online duels, your friend can long-press your picture to see this card.");
            hint.setWrap(true);
            hint.setWidth(panelW - 30 - btnW);
            hint.layout();
            bottom.add(hint).width(panelW - 30 - btnW).left().expandX();
            bottom.add(Controls.newTextButton("Customize", () -> {
                close();
                final forge.adventure.scene.UIScene host = forge.Forge.getCurrentScene() instanceof forge.adventure.scene.UIScene
                        ? (forge.adventure.scene.UIScene) forge.Forge.getCurrentScene() : null;
                EmeraldEmoteShop.showCustomize(host, stage, () -> show(stage)); //back to the card when Customize closes
            })).width(btnW).height(portrait ? 30 : 24).right().bottom();
            panel.add(bottom).width(panelW - 20).padTop(8).row();
            root.add(panel).width(panelW);
            EmeraldGlass.apply(root);
            page = root;
            stage.addActor(root);
            root.toFront();
        } catch (final Exception e) {
            e.printStackTrace();
            page = null; //never leave a half-built card on screen
        }
    }

    /** A moving background behind the card, cut to fill it, under a soft vignette so the text stays readable. */
    static final class BackgroundDrawable extends BaseDrawable {
        private final EmeraldBackgrounds.Background background;

        BackgroundDrawable(final EmeraldBackgrounds.Background background) {
            this.background = background;
        }

        @Override
        public void draw(final Batch batch, final float x, final float y, final float width, final float height) {
            EmeraldBackgrounds.draw(batch, background, x, y, width, height, batch.getColor().a, true);
        }
    }

    private static float padFor(final String frame) {
        return EmeraldCosmetics.isAnim(frame) ? EmeraldCosmetics.ANIM_PAD : EmeraldCosmetics.FRAME_PAD;
    }

    private static TypingLabel label(final String text) {
        final TypingLabel l = Controls.newTypingLabel(text);
        l.skipToTheEnd();
        return l;
    }
}
