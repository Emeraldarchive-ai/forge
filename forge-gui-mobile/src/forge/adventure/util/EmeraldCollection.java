package forge.adventure.util;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.github.tommyettinger.textra.TypingLabel;
import forge.adventure.scene.RewardScene;
import forge.card.CardEdition;
import forge.card.CardRarity;
import forge.item.PaperCard;
import forge.model.FModel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Emerald's Forge collection book: every set you own cards from, with how much of it you've collected and how many
 * rares and mythics you've pulled; tap a set to see its card list, owned cards bright (rares gold, mythics orange,
 * shining) and missing ones greyed out. Reads the Adventure collection; opened from the Adventure menu.
 */
public final class EmeraldCollection {
    private static Table page;

    /** One set's progress. */
    private static final class SetInfo {
        CardEdition edition;
        final Map<String, Integer> owned = new HashMap<>(); //card name -> copies
        int total;
        int rares, mythics;

        float percent() {
            return total <= 0 ? 0f : Math.min(100f, owned.size() * 100f / total);
        }
    }

    private EmeraldCollection() { }

    public static void show(final forge.adventure.scene.UIScene host, final Stage stage) {
        if (page != null) {
            return;
        }
        if (!EmeraldEmotes.hasPlayer()) {
            host.showDialog(host.createGenericDialog("", "Load an Adventure game to open your collection book.",
                    forge.Forge.getLocalizer().getMessage("lblOK"), null, host::removeDialog, null));
            return;
        }
        page = new Table();
        page.setFillParent(true);
        page.setTouchable(Touchable.enabled);
        page.setBackground(Controls.getSkin().newDrawable("white-pixel", new Color(0f, 0.02f, 0.03f, 0.55f)));
        page.addListener(new ClickListener());
        try {
            showSets(stage);
            stage.addActor(page);
        } catch (final Exception e) {
            e.printStackTrace();
            page = null; //never leave a half-built page on screen
        }
    }

    public static boolean isOpen() {
        return page != null;
    }

    public static boolean close() {
        if (page == null) {
            return false;
        }
        page.remove();
        page = null;
        return true;
    }

    /** Back from a set's card list to the set list; closes the book from the set list. */
    public static boolean back(final Stage stage) {
        if (page == null) {
            return false;
        }
        if (inSet) {
            showSets(stage);
            return true;
        }
        return close();
    }

    private static boolean inSet;

    private static List<SetInfo> gather() {
        final Map<String, SetInfo> sets = new LinkedHashMap<>();
        for (final Map.Entry<PaperCard, Integer> e : Current.player().getCollectionCards(true)) {
            final PaperCard c = e.getKey();
            if (c == null || c.getEdition() == null) {
                continue;
            }
            SetInfo s = sets.get(c.getEdition());
            if (s == null) {
                final CardEdition ed = FModel.getMagicDb().getEditions().get(c.getEdition());
                if (ed == null) {
                    continue;
                }
                s = new SetInfo();
                s.edition = ed;
                final java.util.Set<String> names = new java.util.HashSet<>();
                if (ed.getCards() != null) {
                    for (final CardEdition.EditionEntry entry : ed.getCards()) {
                        names.add(entry.name());
                    }
                }
                s.total = names.size();
                sets.put(c.getEdition(), s);
            }
            final boolean firstCopy = !s.owned.containsKey(c.getName());
            s.owned.merge(c.getName(), e.getValue(), Integer::sum);
            if (firstCopy) {
                if (c.getRarity() == CardRarity.MythicRare) {
                    s.mythics++;
                } else if (c.getRarity() == CardRarity.Rare) {
                    s.rares++;
                }
            }
        }
        final List<SetInfo> list = new ArrayList<>(sets.values());
        list.sort((a, b) -> Float.compare(b.percent(), a.percent()));
        return list;
    }

    private static Table frame(final Stage stage, final String title, final Runnable backAction) {
        page.clearChildren();
        final boolean portrait = stage.getHeight() > stage.getWidth();
        final float panelW = stage.getWidth() - (portrait ? 10 : 60);
        final Table panel = new Table();
        panel.setBackground(Controls.getSkin().newDrawable("white-pixel", new Color(0.02f, 0.08f, 0.09f, 0.78f)));
        panel.pad(portrait ? 6 : 5);
        final Table top = new Table();
        top.add(label(title)).left().expandX();
        if (backAction != null) {
            top.add(Controls.newTextButton("Back", backAction::run)).width(portrait ? 56 : 52).height(portrait ? 26 : 20).padRight(4);
        }
        top.add(Controls.newTextButton("Close", EmeraldCollection::close)).width(portrait ? 56 : 52).height(portrait ? 26 : 20);
        panel.add(top).width(panelW - 12).row();
        return panel;
    }

    private static void finish(final Stage stage, final Table panel, final Table content) {
        final boolean portrait = stage.getHeight() > stage.getWidth();
        final float panelW = stage.getWidth() - (portrait ? 10 : 60);
        final float panelH = stage.getHeight() - (portrait ? 16 : 20);
        final ScrollPane scroll = new ScrollPane(content, RewardScene.thinScrollBarStyle());
        scroll.setScrollingDisabled(true, false);
        scroll.setFadeScrollBars(false);
        panel.add(scroll).width(panelW - 10).height(panelH - (portrait ? 46 : 36)).padTop(4).row();
        page.add(panel).width(panelW).height(panelH);
        EmeraldGlass.apply(page);
        stage.setScrollFocus(scroll);
    }

    private static void showSets(final Stage stage) {
        inSet = false;
        final List<SetInfo> sets = gather();
        int unique = 0, copies = 0;
        for (final SetInfo s : sets) {
            unique += s.owned.size();
            for (final int n : s.owned.values()) {
                copies += n;
            }
        }
        final Table panel = frame(stage, "[%120][#7CFFCB]Collection Book  [%80][#A9C9BE]" + unique + " different cards, "
                + copies + " in all, from " + sets.size() + " sets", null);
        final boolean portrait = stage.getHeight() > stage.getWidth();
        final float panelW = stage.getWidth() - (portrait ? 10 : 60);
        final Table content = new Table();
        content.top().left();
        if (sets.isEmpty()) {
            content.add(wrapped("Your collection is empty. Win fights and open packs to fill the book!", panelW - 30)).width(panelW - 30).padTop(20);
        }
        final float nameW = panelW - (portrait ? 150 : 210);
        for (final SetInfo s : sets) {
            final float pct = s.percent();
            final String bar = bar(pct, portrait ? 10 : 16);
            final String shine = (s.mythics > 0 ? "  [%?SHINY][#FF8C3A]" + s.mythics + " mythic" : "")
                    + (s.rares > 0 ? "  [%?SHINY][#FFD966]" + s.rares + " rare" : "");
            final String complete = pct >= 100f ? "  [%?SHINY][#7CFFCB]COMPLETE!" : "";
            content.add(wrapped("[#E9FFF5]" + s.edition.getName().replace("[", "[[") + " [#A9C9BE](" + s.edition.getCode() + ")"
                    + "\n" + bar + " [#E9FFF5]" + s.owned.size() + "/" + s.total + " (" + Math.round(pct) + "%)" + shine + complete, nameW))
                    .width(nameW).left().padLeft(4).padBottom(6);
            content.add(Controls.newTextButton("Open", () -> showSet(stage, s))).width(portrait ? 70 : 80).height(portrait ? 28 : 22).padBottom(6).row();
        }
        finish(stage, panel, content);
    }

    /** A progress bar in plain characters: bright for collected, dim for the rest. */
    private static String bar(final float pct, final int cells) {
        final int full = Math.round(pct / 100f * cells);
        final StringBuilder sb = new StringBuilder("[#7CFFCB]");
        for (int i = 0; i < cells; i++) {
            if (i == full) {
                sb.append("[#2E4A42]");
            }
            sb.append('=');
        }
        return sb.toString();
    }

    private static void showSet(final Stage stage, final SetInfo s) {
        inSet = true;
        final Table panel = frame(stage, "[%110][#7CFFCB]" + s.edition.getName().replace("[", "[[") + "  [%80][#A9C9BE]"
                + s.owned.size() + "/" + s.total + " (" + Math.round(s.percent()) + "%)", () -> showSets(stage));
        final boolean portrait = stage.getHeight() > stage.getWidth();
        final float panelW = stage.getWidth() - (portrait ? 10 : 60);
        final Table content = new Table();
        content.top().left();
        final int cols = portrait ? 1 : 2;
        final float colW = (panelW - 30) / cols;
        final List<String> seen = new ArrayList<>();
        int i = 0;
        if (s.edition.getCards() != null) {
            for (final CardEdition.EditionEntry entry : s.edition.getCards()) {
                if (seen.contains(entry.name())) {
                    continue;
                }
                seen.add(entry.name());
                final Integer copies = s.owned.get(entry.name());
                final String name = entry.name().replace("[", "[[");
                final String text;
                if (copies == null) {
                    text = "[#5F6F6A]" + name;
                } else {
                    final CardRarity r = entry.rarity();
                    final String style = r == CardRarity.MythicRare ? "[%?SHINY][#FF8C3A]"
                            : r == CardRarity.Rare ? "[%?SHINY][#FFD966]"
                            : r == CardRarity.Uncommon ? "[#C9D6E3]" : "[#E9FFF5]";
                    text = style + name + " [#A9C9BE]x" + copies;
                }
                content.add(wrapped(text, colW - 8)).width(colW - 8).left().padLeft(4).padBottom(2);
                if (++i % cols == 0) {
                    content.row();
                }
            }
        }
        finish(stage, panel, content);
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
}
