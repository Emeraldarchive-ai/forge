package forge.adventure.util;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Interpolation;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import com.github.tommyettinger.textra.TextraLabel;
import com.github.tommyettinger.textra.TypingLabel;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.scene.GameScene;
import forge.adventure.scene.RewardScene;
import forge.adventure.stage.MapStage;
import forge.deck.Deck;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Emerald's Forge daily quests and daily login reward, kept per character in the Adventure save.
 * <ul>
 * <li>Daily quests: three a day from a rotating pool (win fights, win in a zone, beat a boss, win in caves,
 * open packs, send emotes, buy from the emote shop). Finished quests are claimed on the Daily page for gold or a
 * free emote or sound. They change at local midnight.</li>
 * <li>Login reward: the first time you enter the world each day, a treasure chest drops in; tap it to open.
 * A 7-day streak climbs from 50 gold to a free booster pack on day 7; missing a day starts it over.</li>
 * </ul>
 * Hooks: AdventurePlayer save/load/clear, DuelScene.GameEnd, InventoryScene.openBooster, EmeraldEmoteMatch.send,
 * EmeraldEmotes buy, GameHUD.enter (chest), StartScene "Daily" button (page).
 */
public final class EmeraldDaily {
    public enum Kind { WIN_FIGHTS, WIN_ZONE, WIN_BOSS, WIN_CAVE, OPEN_PACKS, SEND_EMOTES, BUY_EMOTE }

    private static final String[] ZONES = {"red", "white", "black", "green", "blue", "waste"};
    private static final String[] ZONE_NAMES = {"the red zone", "the white zone", "the black zone", "the green zone",
            "the blue zone", "the wastes"};
    /** Login rewards for days 1-7 of a streak: gold, with day 4 a free emote and day 7 a booster pack. */
    private static final int[] LOGIN_GOLD = {5, 8, 10, 0, 15, 20, 25}; //gems since V.13

    /** One daily quest. reward: gold amount, or 0 for a free emote, -1 for a free emote sound. */
    public static final class Quest {
        public Kind kind;
        public String zone = "";
        public int target, progress, reward;
        public boolean claimed;

        public boolean done() {
            return progress >= target;
        }

        public String text() {
            switch (kind) {
                case WIN_FIGHTS: return "Win " + target + " Adventure fights";
                case WIN_ZONE: return "Win " + target + " fights in " + zoneName(zone);
                case WIN_BOSS: return "Defeat a boss";
                case WIN_CAVE: return "Win " + target + " fights in caves or dungeons";
                case OPEN_PACKS: return "Open " + target + (target == 1 ? " booster pack" : " booster packs");
                case SEND_EMOTES: return "Send " + target + " emotes in matches";
                default: return "Buy something in the emote shop";
            }
        }

        public String rewardText() {
            return reward > 0 ? gemsFor(reward) + " gems" : reward == 0 ? "a free emote" : "a free emote sound";
        }

        String save() {
            return kind.name() + "|" + zone + "|" + target + "|" + progress + "|" + reward + "|" + claimed;
        }

        static Quest load(final String s) {
            final String[] p = s.split("\\|", -1);
            final Quest q = new Quest();
            q.kind = Kind.valueOf(p[0]);
            q.zone = p[1];
            q.target = Integer.parseInt(p[2]);
            q.progress = Integer.parseInt(p[3]);
            q.reward = Integer.parseInt(p[4]);
            q.claimed = Boolean.parseBoolean(p[5]);
            return q;
        }
    }

    private static String questDate = "";
    private static final List<Quest> quests = new ArrayList<>();
    private static String loginDate = "";
    private static int loginStreak;

    private EmeraldDaily() { }

    private static String today() {
        return LocalDate.now().toString();
    }

    private static String zoneName(final String zone) {
        for (int i = 0; i < ZONES.length; i++) {
            if (ZONES[i].equals(zone)) {
                return ZONE_NAMES[i];
            }
        }
        return zone;
    }

    // ---- save file ----

    public static void clear() {
        questDate = "";
        quests.clear();
        loginDate = "";
        loginStreak = 0;
    }

    public static void save(final SaveFileData data) {
        data.store("emeraldQuestDate", questDate);
        final String[] list = new String[quests.size()];
        for (int i = 0; i < list.length; i++) {
            list[i] = quests.get(i).save();
        }
        data.storeObject("emeraldQuests", list);
        data.store("emeraldLoginDate", loginDate);
        data.store("emeraldLoginStreak", loginStreak);
    }

    public static void load(final SaveFileData data) {
        clear();
        try {
            if (data.containsKey("emeraldQuestDate")) {
                questDate = data.readString("emeraldQuestDate");
            }
            if (data.containsKey("emeraldQuests")) {
                for (final String s : (String[]) data.readObject("emeraldQuests")) {
                    try {
                        quests.add(Quest.load(s));
                    } catch (final Exception ignored) {
                        //a quest kind from a newer version: skip it
                    }
                }
            }
            if (data.containsKey("emeraldLoginDate")) {
                loginDate = data.readString("emeraldLoginDate");
            }
            if (data.containsKey("emeraldLoginStreak")) {
                loginStreak = data.readInt("emeraldLoginStreak");
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    // ---- quests ----

    /** Today's quests, rolling new ones after midnight. */
    public static List<Quest> quests() {
        if (!EmeraldAccount.exists()) {
            return Collections.emptyList();
        }
        if (!today().equals(questDate) || quests.isEmpty()) {
            rollQuests();
        }
        return quests;
    }

    private static void rollQuests() {
        questDate = today();
        quests.clear();
        final String who = EmeraldAccount.username();
        final Random r = new Random(today().hashCode() * 31L + who.hashCode());
        final List<Kind> kinds = new ArrayList<>(java.util.Arrays.asList(Kind.values()));
        Collections.shuffle(kinds, r);
        for (int i = 0; i < 3; i++) {
            final Quest q = new Quest();
            q.kind = kinds.get(i);
            switch (q.kind) {
                case WIN_FIGHTS: q.target = 3 + r.nextInt(3); break;
                case WIN_ZONE: q.target = 2; q.zone = ZONES[r.nextInt(ZONES.length)]; break;
                case WIN_BOSS: q.target = 1; break;
                case WIN_CAVE: q.target = 2; break;
                case OPEN_PACKS: q.target = 1 + r.nextInt(2); break;
                case SEND_EMOTES: q.target = 5; break;
                default: q.target = 1; break;
            }
            final int roll = r.nextInt(10);
            q.reward = roll == 0 ? 0 : roll == 1 ? -1 : (q.kind == Kind.WIN_BOSS ? 20 : 6 + r.nextInt(10));
            quests.add(q);
        }
    }

    private static void progress(final Kind kind, final String zone) {
        try {
            for (final Quest q : quests()) {
                if (q.kind != kind || q.done() || (kind == Kind.WIN_ZONE && !q.zone.equals(zone))) {
                    continue;
                }
                q.progress++;
                if (q.done()) {
                    notifyDone(q);
                }
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    private static void notifyDone(final Quest q) {
        try {
            forge.adventure.stage.GameHUD.getInstance().addNotification("Daily quest done: " + q.text() + "! Claim it on the Daily page.");
        } catch (final Exception ignored) {
            //not in the world right now
        }
    }

    /** An Adventure fight ended (DuelScene.GameEnd). */
    public static void onBattleEnd(final boolean won, final boolean boss, final boolean event) {
        if (!won || event) {
            return;
        }
        progress(Kind.WIN_FIGHTS, null);
        EmeraldCosmetics.count(EmeraldCosmetics.Goal.FIGHTS);
        if (boss) {
            progress(Kind.WIN_BOSS, null);
            EmeraldCosmetics.count(EmeraldCosmetics.Goal.BOSSES);
        }
        try {
            if (MapStage.getInstance().isInMap()) {
                final String place = GameScene.instance().getAdventurePlayerLocation(false, false);
                if ("cave".equals(place) || "dungeon".equals(place) || place != null && place.startsWith("sideboss")) {
                    progress(Kind.WIN_CAVE, null);
                    EmeraldCosmetics.count(EmeraldCosmetics.Goal.CAVES);
                }
            } else {
                final String zone = GameScene.instance().getAdventurePlayerLocation(false, true);
                progress(Kind.WIN_ZONE, zone);
                try {
                    EmeraldCosmetics.count(EmeraldCosmetics.Goal.valueOf("ZONE_" + zone.toUpperCase()));
                } catch (final Exception ignored) {
                    //a zone without a title
                }
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    public static void onPackOpened() {
        progress(Kind.OPEN_PACKS, null);
        EmeraldCosmetics.count(EmeraldCosmetics.Goal.PACKS);
    }

    public static void onEmoteSent() {
        progress(Kind.SEND_EMOTES, null);
    }

    public static void onEmoteShopPurchase() {
        progress(Kind.BUY_EMOTE, null);
    }

    /** Claims a finished quest's reward. @return what was given, or null */
    public static String claim(final Quest q) {
        if (q == null || !q.done() || q.claimed) {
            return null;
        }
        q.claimed = true;
        final String got = giveReward(q.reward);
        EmeraldCosmetics.count(EmeraldCosmetics.Goal.QUESTS);
        final List<String> news = EmeraldAccount.addXp(EmeraldAccount.QUEST_XP);
        EmeraldAccount.notify(news);
        return got + ", " + EmeraldAccount.QUEST_XP + " XP" + (news.isEmpty() ? "" : "\n" + String.join("\n", news));
    }

    /** Quests saved before V.13 hold their reward in gold: 10 gold = 1 gem. */
    static int gemsFor(final int reward) {
        return reward > 30 ? Math.max(1, reward / 10) : reward;
    }

    /** reward: gems, 0 = free emote, -1 = free emote sound. Falls back to gems when everything's owned. */
    private static String giveReward(final int reward) {
        if (reward == 0 || reward == -1) {
            final String got = reward == 0 ? EmeraldEmotes.giveRandomEmote() : EmeraldEmotes.giveRandomSound();
            if (got != null) {
                return got;
            }
        }
        final int gems = reward > 0 ? gemsFor(reward) : 15;
        EmeraldAccount.addGems(gems);
        return gems + " gems";
    }

    // ---- login reward ----

    public static int loginStreak() {
        return loginStreak;
    }

    /** Whether today's chest is still waiting. */
    public static boolean chestWaiting() {
        return EmeraldEmotes.hasPlayer() && !today().equals(loginDate);
    }

    /** What the chest gives on a given streak day (1-7). */
    public static String loginRewardText(final int day) {
        final int d = (day - 1) % 7;
        if (d == 3) {
            return "a free emote";
        }
        if (d == 6) {
            return "a booster pack + " + LOGIN_GOLD[6] + " gems";
        }
        return LOGIN_GOLD[d] + " gems";
    }

    /** The streak day today's chest counts as. */
    public static int nextStreakDay() {
        final boolean yesterday = LocalDate.now().minusDays(1).toString().equals(loginDate);
        return (yesterday ? loginStreak : 0) % 7 + 1;
    }

    /** Opens today's chest. @return what it gave */
    private static String openChest() {
        final AdventurePlayer p = Current.player();
        if (p == null) {
            return "";
        }
        final int day = nextStreakDay();
        loginStreak = day;
        loginDate = today();
        EmeraldCosmetics.noteStreak(day);
        final int d = day - 1;
        if (d == 3) {
            return giveReward(0);
        }
        if (d == 6) {
            String extra = "";
            try {
                final Deck pack = CardUtil.generateRandomBoosterPackAsDeck(e -> true);
                if (pack != null) {
                    p.getBoostersOwned().add(pack);
                    extra = "a " + pack.getName() + " + ";
                }
            } catch (final Exception e) {
                e.printStackTrace();
            }
            EmeraldAccount.addGems(LOGIN_GOLD[d]);
            return extra + LOGIN_GOLD[d] + " gems";
        }
        EmeraldAccount.addGems(LOGIN_GOLD[d]);
        return LOGIN_GOLD[d] + " gems";
    }

    /** Shows today's treasure chest over the world, if it's still waiting (GameHUD.enter). */
    public static void showChestIfWaiting(final Stage stage) {
        if (!chestWaiting() || Chest.showing) {
            return;
        }
        try {
            stage.addActor(new Chest(stage));
        } catch (final Exception e) {
            e.printStackTrace();
        }
    }

    /** The daily chest: drops in, wobbles, bursts open in light when tapped and shows the reward. */
    private static final class Chest extends Group {
        static boolean showing;
        private static Texture box, lid, soft, rays;
        private float t;
        private float openedAt = -1f;
        private final TextraLabel title, prize, hint;

        Chest(final Stage stage) {
            showing = true;
            setBounds(0, 0, stage.getWidth(), stage.getHeight());
            setTouchable(Touchable.enabled);
            final int day = nextStreakDay();
            title = label("[%140][#FFD966]Daily Reward  [%100][#E9FFF5]Day " + day + " of 7");
            EmeraldSfx.play(EmeraldSfx.PACK_RUSTLE);
            prize = label("");
            hint = label("[#A9FFD9]Tap the chest to open it");
            addActor(title);
            addActor(prize);
            addActor(hint);
            addListener(new ClickListener() {
                @Override
                public void clicked(final InputEvent event, final float x, final float y) {
                    if (openedAt < 0f) {
                        openedAt = t;
                        EmeraldSfx.play(EmeraldSfx.PACK_BURST, 0.8f, 1.1f);
                        EmeraldSfx.play(EmeraldSfx.RARE_REVEAL);
                        final String got = openChest();
                        prize.setText("[%130][#FFFFFF]You got " + got.replace("[", "[[") + "!");
                        prize.setVisible(true);
                        hint.setText("[#A9FFD9]Tap to continue  |  Tomorrow: " + loginRewardText(loginStreak % 7 + 1));
                    } else if (t - openedAt > 0.8f) {
                        showing = false;
                        remove();
                    }
                }
            });
            prize.setVisible(false);
        }

        private static TextraLabel label(final String text) {
            final TextraLabel l = Controls.newTextraLabel(text);
            l.setAlignment(Align.center);
            return l;
        }

        @Override
        public void act(final float delta) {
            //wait behind story dialogs (a new game opens with one); show once they close
            boolean dialog = false;
            try {
                dialog = forge.adventure.stage.MapStage.getInstance().isDialogOnlyInput()
                        || forge.adventure.stage.WorldStage.getInstance().isDialogOnlyInput();
            } catch (final Exception ignored) {
            }
            setVisible(!dialog);
            if (dialog) {
                return;
            }
            super.act(delta);
            t += Math.min(delta, 0.05f);
            Gdx.graphics.requestRendering();
        }

        @Override
        public void draw(final Batch batch, final float parentAlpha) {
            final float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f;
            final int src = batch.getBlendSrcFunc(), dst = batch.getBlendDstFunc();
            batch.setColor(0f, 0f, 0f, Math.min(0.6f, t * 1.5f));
            batch.draw(soft(), -w, -h, w * 3f, h * 3f);
            batch.setColor(0f, 0f, 0f, Math.min(0.35f, t));
            batch.draw(soft(), cx - w, cy - h, w * 2f, h * 2f);

            final float size = Math.min(w, h) * 0.38f;
            final float drop = t < 0.5f ? Interpolation.bounceOut.apply(1f, 0f, t / 0.5f) * h * 0.5f : 0f;
            final boolean open = openedAt >= 0f;
            final float since = open ? t - openedAt : 0f;
            final float wobble = !open && t > 0.6f ? MathUtils.sin(t * 9f) * 3f * (0.5f + 0.5f * MathUtils.sin(t * 1.3f)) : 0f;
            final float bx = cx - size / 2f, by = cy - size * 0.6f + drop;

            batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE);
            if (open) { //light bursting out of the open chest
                final float k = Math.min(1f, since / 0.4f);
                batch.setColor(1f, 0.85f, 0.4f, 0.9f * k);
                final float rs = size * (2.2f + since * 0.3f);
                batch.draw(rays(), cx - rs / 2f, by + size * 0.55f - rs / 2f, rs / 2f, rs / 2f, rs, rs, 1f, 1f, since * 25f,
                        0, 0, rays().getWidth(), rays().getHeight(), false, false);
                batch.setColor(1f, 0.95f, 0.75f, 0.8f * k);
                batch.draw(soft(), cx - size, by, size * 2f, size * 1.4f);
            } else {
                batch.setColor(1f, 0.8f, 0.35f, 0.35f + 0.15f * MathUtils.sin(t * 3f));
                batch.draw(soft(), cx - size * 0.9f, by - size * 0.2f, size * 1.8f, size * 1.4f);
            }
            batch.setBlendFunction(src, dst);

            batch.setColor(Color.WHITE);
            batch.draw(box(), bx, by, size / 2f, 0, size, size * 0.62f, 1f, 1f, wobble, 0, 0, box().getWidth(), box().getHeight(), false, false);
            final float lidH = size * 0.36f;
            final float lidLift = open ? Math.min(1f, since / 0.3f) : 0f;
            //the lid swings back on its hinge (the back edge) instead of flying up into the title
            batch.draw(lid(), bx, by + size * 0.58f + lidLift * size * 0.08f, size / 2f, 0, size, lidH, 1f, 1f - 0.45f * lidLift,
                    wobble, 0, 0, lid().getWidth(), lid().getHeight(), false, false);

            for (final TextraLabel l : new TextraLabel[] {title, prize, hint}) {
                l.setSize(l.getPrefWidth(), l.getPrefHeight()); //text may have changed: size the label to it
            }
            title.setPosition(cx - title.getWidth() / 2f, by + size * 1.05f);
            prize.setPosition(cx - prize.getWidth() / 2f, by - prize.getHeight() - 8f);
            hint.setPosition(cx - hint.getWidth() / 2f, Math.max(4f, prize.getY() - hint.getHeight() - 6f));
            super.draw(batch, parentAlpha);
        }

        // ---- the chest, drawn in code ----

        private static Texture box() {
            if (box == null) {
                box = paintChest(160, 100, false);
            }
            return box;
        }

        private static Texture lid() {
            if (lid == null) {
                lid = paintChest(160, 58, true);
            }
            return lid;
        }

        /** Wooden planks, gold bands and a lock (on the body). */
        private static Texture paintChest(final int w, final int h, final boolean isLid) {
            final Pixmap p = new Pixmap(w, h, Pixmap.Format.RGBA8888);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    final float u = x / (float) w, v = y / (float) h;
                    if (isLid) { //rounded top
                        final float dx = (u - 0.5f) * 2f, dy = 1f - v;
                        if (dy > 0.55f && dx * dx + (dy - 0.55f) * (dy - 0.55f) / 0.2f > 1f) {
                            continue;
                        }
                    }
                    final float plank = (y / 9) % 2 == 0 ? 1f : 0.85f;
                    float r = 0.45f * plank, g = 0.26f * plank, b = 0.12f * plank;
                    final boolean edge = u < 0.04f || u > 0.96f || (!isLid && (v < 0.06f || v > 0.94f)) || (isLid && v > 0.88f);
                    final boolean band = Math.abs(u - 0.22f) < 0.035f || Math.abs(u - 0.78f) < 0.035f;
                    if (edge || band) {
                        final float shine = 0.75f + 0.25f * (1f - v);
                        r = 0.95f * shine;
                        g = 0.75f * shine;
                        b = 0.25f * shine;
                    }
                    if (!isLid && Math.abs(u - 0.5f) < 0.07f && v > 0.05f && v < 0.38f) { //the lock
                        r = 0.98f;
                        g = 0.85f;
                        b = 0.35f;
                        if (Math.abs(u - 0.5f) < 0.015f && v > 0.15f && v < 0.28f) {
                            r = 0.2f;
                            g = 0.12f;
                            b = 0.05f;
                        }
                    }
                    p.drawPixel(x, y, Color.rgba8888(r, g, b, 1f));
                }
            }
            final Texture t = new Texture(p);
            t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            p.dispose();
            return t;
        }

        private static Texture soft() {
            if (soft == null) {
                final Pixmap p = new Pixmap(64, 64, Pixmap.Format.RGBA8888);
                for (int y = 0; y < 64; y++) {
                    for (int x = 0; x < 64; x++) {
                        final float u = (x + 0.5f) / 32f - 1f, v = (y + 0.5f) / 32f - 1f;
                        final float a = MathUtils.clamp(1f - (float) Math.sqrt(u * u + v * v), 0f, 1f);
                        p.drawPixel(x, y, Color.rgba8888(1f, 1f, 1f, a * a));
                    }
                }
                soft = new Texture(p);
                soft.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                p.dispose();
            }
            return soft;
        }

        private static Texture rays() {
            if (rays == null) {
                final int n = 256;
                final Pixmap p = new Pixmap(n, n, Pixmap.Format.RGBA8888);
                for (int y = 0; y < n; y++) {
                    for (int x = 0; x < n; x++) {
                        final float u = (x + 0.5f) / n * 2f - 1f, v = (y + 0.5f) / n * 2f - 1f;
                        final float rr = (float) Math.sqrt(u * u + v * v);
                        float a = 0f;
                        if (rr < 1f) {
                            final double ang = Math.atan2(v, u);
                            a = (float) Math.pow(0.5 + 0.5 * Math.cos(ang * 12), 6.0) * (1f - rr) * (1f - rr) * MathUtils.clamp(rr * 5f, 0f, 1f);
                        }
                        p.drawPixel(x, y, Color.rgba8888(1f, 1f, 1f, a));
                    }
                }
                rays = new Texture(p);
                rays.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                p.dispose();
            }
            return rays;
        }
    }

    // ---- the Daily page (Adventure menu) ----

    private static Table page;

    /** Opens the Daily page: login streak and today's quests with Claim buttons. */
    public static void showPage(final forge.adventure.scene.UIScene host, final Stage stage) {
        if (page != null) {
            return;
        }
        if (!EmeraldAccount.exists()) {
            host.showDialog(host.createGenericDialog("", "Make your profile first to see your daily quests and rewards.",
                    forge.Forge.getLocalizer().getMessage("lblOK"), null, host::removeDialog, null));
            return;
        }
        final boolean portrait = stage.getHeight() > stage.getWidth();
        final float panelW = stage.getWidth() - (portrait ? 10 : 60);
        final float panelH = stage.getHeight() - (portrait ? 16 : 20);
        page = new Table();
        page.setFillParent(true);
        page.setTouchable(Touchable.enabled);
        page.setBackground(Controls.getSkin().newDrawable("white-pixel", new Color(0f, 0.02f, 0.03f, 0.55f)));
        page.addListener(new ClickListener());
        try {
            fillPage(host, stage, panelW, panelH, portrait);
            stage.addActor(page);
        } catch (final Exception e) {
            e.printStackTrace();
            page = null; //never leave a half-built page on screen: it would swallow every tap
        }
    }

    private static void fillPage(final forge.adventure.scene.UIScene host, final Stage stage, final float panelW, final float panelH, final boolean portrait) {
        page.clearChildren();
        final Table panel = new Table();
        panel.setBackground(Controls.getSkin().newDrawable("white-pixel", new Color(0.02f, 0.08f, 0.09f, 0.78f)));
        panel.pad(portrait ? 6 : 5);
        final Table top = new Table();
        top.add(typing("[%120][#7CFFCB]Daily")).left().expandX();
        top.add(new EmeraldAccountUi.GemIcon()).size(portrait ? 22 : 16).padRight(3);
        top.add(typing("[#7CFFCB]" + EmeraldAccount.gems())).padRight(8);
        top.add(Controls.newTextButton("Close", EmeraldDaily::closePage)).width(portrait ? 56 : 52).height(portrait ? 26 : 20);
        panel.add(top).width(panelW - 12).row();

        final Table content = new Table();
        content.top().left();
        final float textW = panelW - (portrait ? 120 : 130);
        final String streak = chestWaiting()
                ? "Today's chest is waiting: enter the world to open it (day " + nextStreakDay() + ": " + loginRewardText(nextStreakDay()) + ")."
                : "Login streak: day " + loginStreak + " of 7. Tomorrow: " + loginRewardText(loginStreak % 7 + 1) + ".";
        content.add(wrapped("[#FFD966]" + streak, panelW - 30)).colspan(2).width(panelW - 30).left().padBottom(8).row();
        content.add(typing("[%110][#7CFFCB]Today's quests")).colspan(2).left().padBottom(4).row();
        for (final Quest q : quests()) {
            final String state = q.claimed ? "[#7CFFCB]Claimed" : q.done() ? "[#FFD966]Done!" : "[#A9C9BE]" + q.progress + " / " + q.target;
            content.add(wrapped("[#E9FFF5]" + q.text() + "\n[#A9C9BE]Reward: " + q.rewardText() + "   " + state, textW)).width(textW).left().padLeft(4).padBottom(6);
            final com.github.tommyettinger.textra.TextraButton claim = Controls.newTextButton(q.claimed ? "Claimed" : "Claim", () -> {
                final String got = claim(q);
                if (got != null) {
                    host.showDialog(host.createGenericDialog("", "Quest reward: " + got.replace("[", "[[") + "!",
                            forge.Forge.getLocalizer().getMessage("lblOK"), null, host::removeDialog, null));
                    fillPage(host, stage, panelW, panelH, portrait);
                }
            });
            claim.setDisabled(!q.done() || q.claimed);
            content.add(claim).width(portrait ? 80 : 84).height(portrait ? 28 : 22).padBottom(6).row();
        }
        content.add(wrapped("[#A9C9BE]New quests every day at midnight.", panelW - 30)).colspan(2).width(panelW - 30).left().padTop(6).row();

        final ScrollPane scroll = new ScrollPane(content, RewardScene.thinScrollBarStyle());
        scroll.setScrollingDisabled(true, false);
        scroll.setFadeScrollBars(false);
        panel.add(scroll).width(panelW - 10).height(panelH - (portrait ? 46 : 36)).padTop(4).row();
        page.add(panel).width(panelW).height(panelH);
        EmeraldGlass.apply(page);
        stage.setScrollFocus(scroll);
    }

    public static boolean isPageOpen() {
        return page != null;
    }

    public static boolean closePage() {
        if (page == null) {
            return false;
        }
        page.remove();
        page = null;
        return true;
    }

    private static TypingLabel typing(final String text) {
        final TypingLabel l = Controls.newTypingLabel(text);
        l.skipToTheEnd();
        return l;
    }

    private static TypingLabel wrapped(final String text, final float width) {
        final TypingLabel l = typing(text);
        l.setWrap(true);
        l.setWidth(width);
        l.layout();
        return l;
    }
}
