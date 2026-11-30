package forge.adventure.util;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Stack;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import com.github.tommyettinger.textra.TextraButton;
import com.github.tommyettinger.textra.TypingLabel;
import forge.adventure.scene.RewardScene;
import forge.assets.ImageCache;
import forge.card.CardEdition;
import forge.card.CardRarity;
import forge.card.ColorSet;
import forge.gui.GuiBase;
import forge.item.PaperCard;
import forge.model.FModel;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Emerald's Forge set collection. The first page is a grid of set badges, each ringed by how much of the set you own;
 * tapping one shows its stats beside the grid (release date, owned/total by rarity and by colour). "Collection" then
 * opens that set's cards as a grid: cards you own in full colour with a diamond for each copy (up to 4), cards you
 * don't own greyed out. Filters: colour, owned/missing. Tap a card to see it big. Reads the Adventure collection.
 */
public final class EmeraldCollection {
    private static Table page;
    private static Stage stageRef;

    private static final String[] SORTS = {"Newest to Oldest", "Oldest to Newest", "Most Collected", "A to Z"};
    private static final String[] SET_FILTERS = {"My Sets", "All Sets"};
    private static final EnumSet<CardEdition.Type> MAIN_SETS = EnumSet.of(CardEdition.Type.CORE, CardEdition.Type.EXPANSION,
            CardEdition.Type.DRAFT);
    private static int sort, setFilter;

    private static SetInfo selected;
    private static boolean inCards;
    //card grid filters
    private static final String[] COLOR_KEYS = {"W", "U", "B", "R", "G", "M", "C"};
    private static final boolean[] colorOn = new boolean[COLOR_KEYS.length];
    private static int ownedFilter; //0 all, 1 owned, 2 missing
    private static final String[] OWNED_FILTERS = {"All Cards", "Owned", "Missing"};
    private static int cardPage;
    private static final Set<String> fetchRequested = new HashSet<>();

    private static final Color EMERALD = new Color(0.49f, 1f, 0.8f, 1f);
    private static final Color RING_DARK = new Color(0.08f, 0.16f, 0.17f, 1f);
    private static final Color[] RARITY_COLORS = {new Color(1f, 0.55f, 0.23f, 1f), new Color(1f, 0.85f, 0.4f, 1f),
            new Color(0.75f, 0.84f, 0.92f, 1f), new Color(0.62f, 0.66f, 0.66f, 1f)};
    private static final String[] RARITY_NAMES = {"Mythic", "Rare", "Uncommon", "Common"};
    private static final String[] COLOR_TAGS = {"[+w]", "[+u]", "[+b]", "[+r]", "[+g]", "[#FFD966]Multi", "[+c]"};

    /** One set: its cards and what you own of it. */
    static final class SetInfo {
        final CardEdition edition;
        /** unique card names in the set, in collector order, with rarity */
        final LinkedHashMap<String, CardRarity> cards = new LinkedHashMap<>();
        final Map<String, Integer> owned = new HashMap<>(); //card name -> copies
        //filled on demand (needs the card database): colour group per card, 0..6 as COLOR_KEYS
        Map<String, Integer> colorOf;

        SetInfo(final CardEdition edition) {
            this.edition = edition;
            if (edition.getCards() != null) {
                for (final CardEdition.EditionEntry e : edition.getCards()) {
                    if (e.rarity() != CardRarity.Token) {
                        cards.putIfAbsent(e.name(), e.rarity());
                    }
                }
            }
        }

        int total() {
            return cards.size();
        }

        int ownedUnique() {
            int n = 0;
            for (final String name : cards.keySet()) {
                if (owned.containsKey(name)) {
                    n++;
                }
            }
            return n;
        }

        private float frac = -1f;

        float fraction() {
            if (frac < 0f) {
                frac = total() <= 0 ? 0f : Math.min(1f, ownedUnique() / (float) total());
            }
            return frac;
        }

        static int rarityGroup(final CardRarity r) {
            switch (r) {
                case MythicRare: return 0;
                case Rare: return 1;
                case Uncommon: return 2;
                default: return 3;
            }
        }

        int colorGroup(final String name) {
            if (colorOf == null) {
                colorOf = new HashMap<>();
            }
            Integer g = colorOf.get(name);
            if (g == null) {
                g = 6;
                try {
                    final PaperCard pc = card(name);
                    if (pc != null) {
                        final ColorSet c = pc.getRules().getColor();
                        if (c.isMulticolor()) {
                            g = 5;
                        } else if (c.hasWhite()) {
                            g = 0;
                        } else if (c.hasBlue()) {
                            g = 1;
                        } else if (c.hasBlack()) {
                            g = 2;
                        } else if (c.hasRed()) {
                            g = 3;
                        } else if (c.hasGreen()) {
                            g = 4;
                        }
                    }
                } catch (final Exception ignored) {
                    //unknown card: colourless
                }
                colorOf.put(name, g);
            }
            return g;
        }

        PaperCard card(final String name) {
            try {
                return FModel.getMagicDb().getCommonCards().getCard(name, edition.getCode());
            } catch (final Exception e) {
                return null;
            }
        }
    }

    private EmeraldCollection() { }

    // ---- open / close ----

    public static void show(final forge.adventure.scene.UIScene host, final Stage stage) {
        if (page != null) {
            return;
        }
        if (!EmeraldEmotes.hasPlayer()) {
            host.showDialog(host.createGenericDialog("", "Load an Adventure game to open your collection.",
                    forge.Forge.getLocalizer().getMessage("lblOK"), null, host::removeDialog, null));
            return;
        }
        stageRef = stage;
        page = new Table();
        page.setFillParent(true);
        page.setTouchable(Touchable.enabled);
        page.setBackground(Controls.getSkin().newDrawable("white-pixel", new Color(0f, 0.02f, 0.03f, 0.6f)));
        page.addListener(new ClickListener());
        try {
            selected = null;
            inCards = false;
            showSets();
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
        sets = null;
        return true;
    }

    /** Back: a card's big view, then the card grid, then the set grid, then closes. */
    public static boolean back(final Stage stage) {
        if (page == null) {
            return false;
        }
        if (zoom != null) {
            zoom.remove();
            zoom = null;
            return true;
        }
        if (inCards) {
            inCards = false;
            showSets();
            return true;
        }
        return close();
    }

    // ---- data ----

    private static List<SetInfo> sets; //every set the filter shows, built once per opening

    private static List<SetInfo> gather() {
        final Map<String, SetInfo> map = new LinkedHashMap<>();
        for (final Map.Entry<PaperCard, Integer> e : Current.player().getCollectionCards(true)) {
            final PaperCard c = e.getKey();
            if (c == null || c.getEdition() == null) {
                continue;
            }
            SetInfo s = map.get(c.getEdition());
            if (s == null) {
                final CardEdition ed = FModel.getMagicDb().getEditions().get(c.getEdition());
                if (ed == null) {
                    continue;
                }
                s = new SetInfo(ed);
                map.put(c.getEdition(), s);
            }
            s.owned.merge(c.getName(), e.getValue(), Integer::sum);
        }
        if (setFilter == 1) { //every main set, owned or not
            for (final CardEdition ed : FModel.getMagicDb().getEditions()) {
                if (MAIN_SETS.contains(ed.getType()) && !map.containsKey(ed.getCode()) && ed.getCards() != null
                        && !ed.getCards().isEmpty()) {
                    map.put(ed.getCode(), new SetInfo(ed));
                }
            }
        }
        final List<SetInfo> list = new ArrayList<>();
        for (final SetInfo s : map.values()) {
            if (s.total() > 0) {
                list.add(s);
            }
        }
        list.sort((a, b) -> {
            switch (sort) {
                case 1: return compareDates(a, b);
                case 2: return Float.compare(b.fraction(), a.fraction());
                case 3: return a.edition.getName().compareToIgnoreCase(b.edition.getName());
                default: return compareDates(b, a);
            }
        });
        return list;
    }

    private static int compareDates(final SetInfo a, final SetInfo b) {
        final Date da = a.edition.getDate(), db = b.edition.getDate();
        if (da == null || db == null) {
            return da == null ? (db == null ? 0 : -1) : 1;
        }
        return da.compareTo(db);
    }

    // ---- set grid + stats ----

    private static void showSets() {
        inCards = false;
        final Stage stage = stageRef;
        page.clearChildren();
        if (sets == null) {
            sets = gather();
        }
        if (selected == null || !sets.contains(selected)) {
            selected = sets.isEmpty() ? null : sets.get(0);
        }
        final boolean portrait = stage.getHeight() > stage.getWidth();
        final float W = stage.getWidth() - (portrait ? 8 : 30), H = stage.getHeight() - (portrait ? 10 : 14);

        final Table root = new Table();
        root.top();
        //top bar
        final Table top = new Table();
        top.add(label("[%125][#E9FFF5]Set Collection")).left().padRight(10);
        top.add(Controls.newTextButton(SORTS[sort] + " v", () -> {
            sort = (sort + 1) % SORTS.length;
            sets = null;
            showSets();
        })).width(portrait ? 130 : 150).height(portrait ? 26 : 22).padRight(6);
        top.add(Controls.newTextButton(SET_FILTERS[setFilter] + " v", () -> {
            setFilter = (setFilter + 1) % SET_FILTERS.length;
            sets = null;
            showSets();
        })).width(portrait ? 90 : 100).height(portrait ? 26 : 22);
        top.add().expandX();
        top.add(Controls.newTextButton("Close", EmeraldCollection::close)).width(portrait ? 56 : 60).height(portrait ? 26 : 22);
        root.add(top).width(W).padBottom(6).colspan(2).row();

        final float statsW = portrait ? W : Math.min(250, W * 0.36f);
        final float gridW = portrait ? W : W - statsW - 8;
        final float gridH = portrait ? (H - 40) * 0.5f : H - 40;
        final float statsH = portrait ? H - 40 - gridH - 6 : H - 40;

        //badge grid
        final Table grid = new Table();
        grid.top().left();
        final float badge = portrait ? 74 : 72;
        final int cols = Math.max(2, (int) ((gridW - 14) / (badge + 14)));
        if (sets.isEmpty()) {
            grid.add(wrapped("[#A9C9BE]Your collection is empty. Win fights and open packs to fill it!", gridW - 30)).width(gridW - 30).padTop(20);
        }
        int i = 0;
        for (final SetInfo s : sets) {
            grid.add(badge(s, badge)).width(badge + 14).padBottom(8);
            if (++i % cols == 0) {
                grid.row();
            }
        }
        final ScrollPane scroll = new ScrollPane(grid, RewardScene.thinScrollBarStyle());
        scroll.setScrollingDisabled(true, false);
        scroll.setFadeScrollBars(false);

        final Table stats = stats(selected, statsW, statsH, portrait);
        if (portrait) {
            root.add(scroll).width(gridW).height(gridH).row();
            root.add(stats).width(statsW).height(statsH).padTop(6);
        } else {
            root.add(scroll).width(gridW).height(gridH).top();
            root.add(stats).width(statsW).height(statsH).padLeft(8).top();
        }
        page.add(root).width(W).height(H);
        EmeraldGlass.apply(page);
        stage.setScrollFocus(scroll);
    }

    /** A set badge: a dark disc ringed by how much you own, the set code in the middle, the year underneath. */
    private static Table badge(final SetInfo s, final float size) {
        final Stack stack = new Stack();
        stack.add(new Ring(s, s == selected));
        final Table mid = new Table();
        final String code = s.edition.getCode();
        mid.add(label((code.length() > 4 ? "[%80]" : "[%105]") + (s == selected ? "[#FFFFFF]" : "[#D8EFE7]") + code)).center();
        stack.add(mid);
        final Table t = new Table();
        t.add(stack).size(size, size).row();
        final Date d = s.edition.getDate();
        final String year = d == null ? "" : new SimpleDateFormat("yyyy", Locale.US).format(d);
        t.add(label("[%75][#A9C9BE]" + year + "  [#E9FFF5]" + Math.round(s.fraction() * 100) + "%")).padTop(1);
        t.setTouchable(Touchable.enabled);
        t.addListener(new ClickListener() {
            @Override
            public void clicked(final InputEvent event, final float x, final float y) {
                selected = s;
                showSets();
            }
        });
        return t;
    }

    /** The stats beside the grid for one set. */
    private static Table stats(final SetInfo s, final float w, final float h, final boolean portrait) {
        final Table t = new Table();
        t.setBackground(Controls.getSkin().newDrawable("white-pixel", new Color(0.01f, 0.05f, 0.06f, 0.86f)));
        t.top().pad(8);
        if (s == null) {
            return t;
        }
        t.add(wrapped("[%120][#E9FFF5]" + s.edition.getName().replace("[", "[["), w - 20)).width(w - 20).left().row();
        final Date d = s.edition.getDate();
        t.add(label("[%85][#A9C9BE]Release Date: [#E9FFF5]" + (d == null ? "unknown"
                : new SimpleDateFormat("MMMM d, yyyy", Locale.US).format(d)))).left().padBottom(6).row();

        final int[] rTot = new int[4], rOwn = new int[4];
        final int[] cTot = new int[7], cOwn = new int[7];
        for (final Map.Entry<String, CardRarity> e : s.cards.entrySet()) {
            final int r = SetInfo.rarityGroup(e.getValue());
            final int c = s.colorGroup(e.getKey());
            final boolean own = s.owned.containsKey(e.getKey());
            rTot[r]++;
            cTot[c]++;
            if (own) {
                rOwn[r]++;
                cOwn[c]++;
            }
        }
        final Table rows = new Table();
        rows.add(statRow(new Gem(RARITY_COLORS[0]), null, "Total", s.ownedUnique(), s.total(), w, true)).row();
        for (int r = 0; r < 4; r++) {
            if (rTot[r] > 0) {
                rows.add(statRow(new Gem(RARITY_COLORS[r]), null, RARITY_NAMES[r], rOwn[r], rTot[r], w, false)).row();
            }
        }
        for (int c = 0; c < 7; c++) {
            if (cTot[c] > 0) {
                rows.add(statRow(null, COLOR_TAGS[c], null, cOwn[c], cTot[c], w, false)).row();
            }
        }
        final ScrollPane sp = new ScrollPane(rows, RewardScene.thinScrollBarStyle());
        sp.setScrollingDisabled(true, false);
        sp.setFadeScrollBars(false);
        t.add(sp).width(w - 16).expandY().fillY().top().row();
        final TextraButton open = Controls.newTextButton("[%120]Collection", EmeraldCollection::showCards);
        t.add(open).width(w - 30).height(portrait ? 36 : 30).padTop(6);
        return t;
    }

    private static Table statRow(final Widget icon, final String iconTag, final String name, final int own, final int total,
                                 final float w, final boolean big) {
        final Table row = new Table();
        if (icon != null) {
            row.add(icon).size(12, 16).padRight(6);
        } else {
            row.add(label(iconTag)).width(18).padRight(4);
        }
        final Table right = new Table();
        right.add(label((big ? "[%100]" : "[%90]") + "[#E9FFF5]" + own + "/" + total
                + (name == null ? "" : "  [#A9C9BE]" + name))).left().row();
        right.add(new Bar(total <= 0 ? 0f : own / (float) total)).width(w - 60).height(big ? 6 : 4).left().padTop(1);
        row.add(right).left().expandX();
        final Table wrap = new Table();
        wrap.add(row).width(w - 26).left().padBottom(5);
        return wrap;
    }

    // ---- card grid ----

    private static Table zoom;

    private static void showCards() {
        if (selected == null) {
            return;
        }
        inCards = true;
        final Stage stage = stageRef;
        final SetInfo s = selected;
        page.clearChildren();
        final boolean portrait = stage.getHeight() > stage.getWidth();
        final float W = stage.getWidth() - (portrait ? 8 : 30), H = stage.getHeight() - (portrait ? 10 : 14);

        //which cards pass the filters
        boolean anyColor = false;
        for (final boolean b : colorOn) {
            anyColor |= b;
        }
        final List<String> shown = new ArrayList<>();
        for (final String name : s.cards.keySet()) {
            final boolean own = s.owned.containsKey(name);
            if (ownedFilter == 1 && !own || ownedFilter == 2 && own) {
                continue;
            }
            if (anyColor && !colorOn[s.colorGroup(name)]) {
                continue;
            }
            shown.add(name);
        }
        final int cols = portrait ? 3 : 6, rowsPer = portrait ? 3 : 2;
        final int per = cols * rowsPer;
        final int pages = Math.max(1, (shown.size() + per - 1) / per);
        cardPage = Math.max(0, Math.min(cardPage, pages - 1));

        final Table root = new Table();
        root.top();
        final Table top = new Table();
        top.add(Controls.newTextButton("< Sets", () -> {
            inCards = false;
            showSets();
        })).width(portrait ? 64 : 70).height(portrait ? 26 : 22).padRight(8);
        top.add(label("[%110][#E9FFF5]" + s.edition.getName().replace("[", "[[") + "  [%85][#A9C9BE]" + s.ownedUnique() + "/" + s.total()))
                .left().expandX();
        top.add(Controls.newTextButton("Close", EmeraldCollection::close)).width(portrait ? 56 : 60).height(portrait ? 26 : 22);
        root.add(top).width(W).padBottom(4).row();

        //filters: colours, owned/missing, pages
        final Table filters = new Table();
        for (int c = 0; c < COLOR_KEYS.length; c++) {
            final int cc = c;
            final String tag = c == 5 ? "[#FFD966]M" : COLOR_TAGS[c];
            final TextraButton b = Controls.newTextButton((colorOn[c] ? "" : "[%60]") + tag, () -> {
                colorOn[cc] = !colorOn[cc];
                cardPage = 0;
                showCards();
            });
            if (colorOn[c]) {
                b.setColor(EMERALD);
            }
            filters.add(b).width(portrait ? 30 : 32).height(portrait ? 26 : 22).padRight(2);
        }
        filters.add(Controls.newTextButton(OWNED_FILTERS[ownedFilter] + " v", () -> {
            ownedFilter = (ownedFilter + 1) % OWNED_FILTERS.length;
            cardPage = 0;
            showCards();
        })).width(portrait ? 84 : 90).height(portrait ? 26 : 22).padLeft(6);
        filters.add().expandX();
        final TextraButton prev = Controls.newTextButton("<", () -> {
            cardPage--;
            showCards();
        });
        prev.setDisabled(cardPage == 0);
        final TextraButton next = Controls.newTextButton(">", () -> {
            cardPage++;
            showCards();
        });
        next.setDisabled(cardPage >= pages - 1);
        filters.add(prev).width(32).height(portrait ? 26 : 22);
        filters.add(label("[#E9FFF5]" + (cardPage + 1) + "/" + pages)).width(52).center();
        filters.add(next).width(32).height(portrait ? 26 : 22);
        root.add(filters).width(W).padBottom(6).row();

        //cards
        final float gridH = H - (portrait ? 74 : 62);
        final float cellW = (W - 10) / cols;
        final float cardH = Math.min(gridH / rowsPer - 16, (cellW - 10) / 0.716f);
        final float cardW = cardH * 0.716f;
        final Table grid = new Table();
        grid.top();
        if (shown.isEmpty()) {
            grid.add(label("[#A9C9BE]No cards match these filters.")).padTop(30);
        }
        for (int k = cardPage * per, n = 0; k < Math.min(shown.size(), (cardPage + 1) * per); k++, n++) {
            final String name = shown.get(k);
            final int copies = s.owned.getOrDefault(name, 0);
            final Table cell = new Table();
            cell.add(new Diamonds(copies)).width(cardW).height(10).padBottom(2).row();
            final CardTile tile = new CardTile(s, name, copies);
            tile.addListener(new ClickListener() {
                @Override
                public void clicked(final InputEvent event, final float x, final float y) {
                    zoomCard(s, name, copies);
                }
            });
            cell.add(tile).size(cardW, cardH);
            grid.add(cell).width(cellW).padBottom(4);
            if ((n + 1) % cols == 0) {
                grid.row();
            }
        }
        root.add(grid).width(W).height(gridH).top();
        page.add(root).width(W).height(H);
        EmeraldGlass.apply(page);
    }

    private static void zoomCard(final SetInfo s, final String name, final int copies) {
        if (zoom != null) {
            zoom.remove();
        }
        final Stage stage = stageRef;
        zoom = new Table();
        zoom.setFillParent(true);
        zoom.setTouchable(Touchable.enabled);
        zoom.setBackground(Controls.getSkin().newDrawable("white-pixel", new Color(0f, 0.01f, 0.02f, 0.9f)));
        zoom.addListener(new ClickListener() {
            @Override
            public void clicked(final InputEvent event, final float x, final float y) {
                if (zoom != null) {
                    zoom.remove();
                    zoom = null;
                }
            }
        });
        final float h = stage.getHeight() * 0.78f, w = h * 0.716f;
        zoom.add(new CardTile(s, name, copies)).size(w, h).row();
        final CardRarity r = s.cards.get(name);
        zoom.add(label("[%110][#E9FFF5]" + name.replace("[", "[[") + "  [#A9C9BE]" + (r == null ? "" : r.getLongName())
                + "  " + (copies > 0 ? "[#7CFFCB]Owned: " + copies : "[#8A9A95]Not owned"))).padTop(6);
        stage.addActor(zoom);
        zoom.toFront();
    }

    // ---- drawing pieces ----

    private static Texture white, disc, glow;

    private static Texture white() {
        if (white == null) {
            final Pixmap p = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
            p.setColor(Color.WHITE);
            p.fill();
            white = new Texture(p);
            p.dispose();
        }
        return white;
    }

    /** A soft-edged white disc (drawn tinted). */
    private static Texture disc() {
        if (disc == null) {
            disc = radial(128, 0.94f, 1f);
        }
        return disc;
    }

    /** A soft glow that fades out from the middle. */
    private static Texture glow() {
        if (glow == null) {
            glow = radial(128, 0f, 1f);
        }
        return glow;
    }

    private static Texture radial(final int n, final float solid, final float edge) {
        final Pixmap p = new Pixmap(n, n, Pixmap.Format.RGBA8888);
        p.setBlending(Pixmap.Blending.None);
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                final float dx = (x + 0.5f) / n * 2f - 1f, dy = (y + 0.5f) / n * 2f - 1f;
                final float r = (float) Math.sqrt(dx * dx + dy * dy);
                float a;
                if (solid > 0f) {
                    a = r <= solid ? 1f : r >= edge ? 0f : 1f - (r - solid) / (edge - solid);
                } else {
                    a = Math.max(0f, 1f - r);
                    a = a * a;
                }
                p.drawPixel(x, y, Color.rgba8888(1f, 1f, 1f, a));
            }
        }
        final Texture t = new Texture(p);
        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        p.dispose();
        return t;
    }

    /** The badge's disc and progress ring. */
    private static final class Ring extends Widget {
        private final SetInfo set;
        private final boolean chosen;

        Ring(final SetInfo set, final boolean chosen) {
            this.set = set;
            this.chosen = chosen;
        }

        @Override
        public void draw(final Batch batch, final float parentAlpha) {
            final float a = getColor().a * parentAlpha;
            final float size = Math.min(getWidth(), getHeight());
            final float cx = getX() + getWidth() / 2f, cy = getY() + getHeight() / 2f;
            if (chosen) { //a halo behind the chosen set
                final float t = EmeraldEmotes.time();
                final float pulse = 0.55f + 0.2f * (float) Math.sin(t * 3f);
                batch.setColor(EMERALD.r, EMERALD.g, EMERALD.b, a * pulse);
                batch.draw(glow(), cx - size * 0.85f, cy - size * 0.85f, size * 1.7f, size * 1.7f);
                Gdx.graphics.requestRendering();
            }
            //outer rim, ring track, then the inner disc
            batch.setColor(0.02f, 0.06f, 0.07f, a);
            batch.draw(disc(), cx - size / 2f, cy - size / 2f, size, size);
            final float ringR = size * 0.42f, thick = size * 0.075f;
            final int segs = 72;
            final float frac = set.fraction();
            final Texture px = white();
            for (int i = 0; i < segs; i++) {
                final float f = (i + 0.5f) / segs;
                final float ang = 90f - f * 360f; //clockwise from the top
                final double rad = Math.toRadians(ang);
                final float sx = cx + (float) Math.cos(rad) * ringR, sy = cy + (float) Math.sin(rad) * ringR;
                final float segLen = (float) (2 * Math.PI * ringR / segs) + 0.8f;
                if (f <= frac) {
                    final float shade = 0.75f + 0.25f * (1f - f);
                    batch.setColor(EMERALD.r * shade, EMERALD.g * shade, EMERALD.b * shade, a);
                } else {
                    batch.setColor(RING_DARK.r, RING_DARK.g, RING_DARK.b, a);
                }
                batch.draw(px, sx - segLen / 2f, sy - thick / 2f, segLen / 2f, thick / 2f, segLen, thick, 1f, 1f, ang - 90f,
                        0, 0, 1, 1, false, false);
            }
            final float inner = size * 0.68f;
            batch.setColor(chosen ? 0.06f : 0.04f, chosen ? 0.16f : 0.11f, chosen ? 0.17f : 0.12f, a);
            batch.draw(disc(), cx - inner / 2f, cy - inner / 2f, inner, inner);
            if (frac >= 1f) { //complete: a gold inner line
                batch.setColor(1f, 0.85f, 0.4f, a * 0.8f);
                final float gold = size * 0.72f;
                batch.draw(disc(), cx - gold / 2f, cy - gold / 2f, gold, gold);
                batch.setColor(0.06f, 0.16f, 0.17f, a);
                batch.draw(disc(), cx - inner / 2f, cy - inner / 2f, inner, inner);
            }
            batch.setColor(Color.WHITE);
        }
    }

    /** A thin progress bar. */
    private static final class Bar extends Widget {
        private final float frac;

        Bar(final float frac) {
            this.frac = Math.max(0f, Math.min(1f, frac));
        }

        @Override
        public void draw(final Batch batch, final float parentAlpha) {
            final float a = getColor().a * parentAlpha;
            batch.setColor(RING_DARK.r, RING_DARK.g, RING_DARK.b, a);
            batch.draw(white(), getX(), getY(), getWidth(), getHeight());
            batch.setColor(EMERALD.r, EMERALD.g, EMERALD.b, a);
            batch.draw(white(), getX(), getY(), getWidth() * frac, getHeight());
            batch.setColor(Color.WHITE);
        }
    }

    /** A small rarity gem (a diamond). */
    private static final class Gem extends Widget {
        private final Color color;

        Gem(final Color color) {
            this.color = color;
        }

        @Override
        public void draw(final Batch batch, final float parentAlpha) {
            final float s = Math.min(getWidth(), getHeight()) * 0.7f;
            final float cx = getX() + getWidth() / 2f, cy = getY() + getHeight() / 2f;
            batch.setColor(color.r, color.g, color.b, getColor().a * parentAlpha);
            batch.draw(white(), cx - s / 2f, cy - s / 2f, s / 2f, s / 2f, s, s, 1f, 1.35f, 45f, 0, 0, 1, 1, false, false);
            batch.setColor(Color.WHITE);
        }
    }

    /** Up to four diamonds above a card: filled for each copy owned, "+N" past four. */
    private static final class Diamonds extends Widget {
        private final int copies;

        Diamonds(final int copies) {
            this.copies = copies;
        }

        @Override
        public void draw(final Batch batch, final float parentAlpha) {
            final float a = getColor().a * parentAlpha;
            final float s = Math.min(getHeight(), 9f);
            final float gap = s * 1.25f;
            final float x0 = getX() + getWidth() / 2f - gap * 1.5f;
            final float cy = getY() + getHeight() / 2f;
            for (int i = 0; i < 4; i++) {
                final float cx = x0 + i * gap;
                final boolean full = i < copies;
                if (full) {
                    batch.setColor(EMERALD.r, EMERALD.g, EMERALD.b, a);
                } else {
                    batch.setColor(0.25f, 0.33f, 0.33f, a);
                }
                batch.draw(white(), cx - s / 2f, cy - s / 2f, s / 2f, s / 2f, s * 0.7f, s * 0.7f, 1f, 1f, 45f, 0, 0, 1, 1, false, false);
                if (!full) { //hollow: punch the middle
                    batch.setColor(0.02f, 0.05f, 0.06f, a);
                    final float h = s * 0.4f;
                    batch.draw(white(), cx - h / 2f + s * 0.0f, cy - h / 2f, h / 2f, h / 2f, h * 0.7f, h * 0.7f, 1f, 1f, 45f, 0, 0, 1, 1, false, false);
                }
            }
            batch.setColor(Color.WHITE);
        }
    }

    /** A card's picture; greyed out when not owned. Missing pictures are downloaded once. */
    private static final class CardTile extends Widget {
        private final SetInfo set;
        private final String name;
        private final boolean owned;
        private PaperCard card;
        private TypingLabel fallback;

        CardTile(final SetInfo set, final String name, final int copies) {
            this.set = set;
            this.name = name;
            this.owned = copies > 0;
            this.card = set.card(name);
            setTouchable(Touchable.enabled);
        }

        @Override
        public void draw(final Batch batch, final float parentAlpha) {
            final float a = getColor().a * parentAlpha;
            Texture tex = null;
            if (card != null) {
                try {
                    final String key = card.getImageKey(false);
                    tex = ImageCache.getInstance().getImage(card);
                    if (tex == null && key != null && !ImageCache.getInstance().imageKeyFileExists(key) && fetchRequested.add(key)) {
                        GuiBase.getInterface().getImageFetcher().fetchImage(key, () -> Gdx.graphics.requestRendering());
                    }
                    if (tex == null) {
                        Gdx.graphics.requestRendering(); //it loads one picture per frame
                    }
                } catch (final Exception ignored) {
                    tex = null;
                }
            }
            if (tex != null) {
                if (owned) {
                    batch.setColor(1f, 1f, 1f, a);
                } else {
                    batch.setColor(0.32f, 0.34f, 0.34f, a); //greyed out
                }
                batch.draw(tex, getX(), getY(), getWidth(), getHeight());
                if (!owned) { //wash the colour out a little more
                    batch.setColor(0.45f, 0.47f, 0.47f, a * 0.35f);
                    batch.draw(white(), getX(), getY(), getWidth(), getHeight());
                }
            } else { //no picture yet: a card-shaped plate with the name
                batch.setColor(owned ? 0.08f : 0.05f, owned ? 0.2f : 0.08f, owned ? 0.2f : 0.09f, a);
                batch.draw(white(), getX(), getY(), getWidth(), getHeight());
                if (fallback == null) {
                    fallback = label("[%80]" + (owned ? "[#E9FFF5]" : "[#7A8A85]") + name.replace("[", "[["));
                    fallback.setWrap(true);
                    fallback.setAlignment(Align.center);
                }
                fallback.setWidth(getWidth() - 8);
                fallback.layout();
                fallback.setPosition(getX() + 4, getY() + getHeight() / 2f - fallback.getPrefHeight() / 2f);
                batch.setColor(Color.WHITE);
                fallback.draw(batch, a);
            }
            batch.setColor(Color.WHITE);
        }
    }

    // ---- text ----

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
