package forge.adventure.util;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Interpolation;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.actions.Actions;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Array;
import com.github.tommyettinger.textra.TextraButton;
import com.github.tommyettinger.textra.TextraLabel;
import forge.ImageKeys;
import forge.card.CardRarity;
import forge.deck.Deck;
import forge.item.PaperCard;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Emerald's Forge booster pack opening, played over the reward screen when a pack is opened from the inventory.
 * <ol>
 * <li>The pack drops in and floats, glowing; tap it (or wait) to open.</li>
 * <li>It shakes, bursts open in a flash of light rays and sparks, and its top tears away.</li>
 * <li>The cards are dealt face down from the pack into their places, spinning as they land.</li>
 * <li>Commons and uncommons turn over one after another. Rares and mythics stay face down with a glowing
 * border (gold for rare, orange for mythic) until tapped, and burst with light when they turn over.
 * "Reveal All" turns over the rest.</li>
 * </ol>
 * Tapping during the burst or the deal skips ahead. The reward screen itself is unchanged underneath:
 * {@code InventoryScene.openBooster} calls {@link #request}, {@code RewardScene.loadRewards} calls
 * {@link #startIfRequested}. Cards get their spin and size through {@code RewardActor.computeTransform}.
 */
public final class EmeraldPackOpening extends Group {
    private enum Phase { DROP, IDLE, SHAKE, BURST, STACK, DEAL, REVEAL, WAIT_RARES }

    private static final float DROP = 0.35f, AUTO_OPEN = 1.0f, SHAKE = 0.55f, BURST = 0.75f, STACK = 0.4f;
    private static final float DEAL_GAP = 0.09f, DEAL_TIME = 0.42f, FLIP_GAP = 0.14f;
    private static final Color RARE = new Color(1f, 0.78f, 0.25f, 1f);
    private static final Color MYTHIC = new Color(1f, 0.42f, 0.12f, 1f);
    private static final Color FIRE = new Color(1f, 0.55f, 0.15f, 1f);
    private static final Color BURST_COLOR = new Color(1f, 0.85f, 0.45f, 1f);

    private static Deck pending;
    private static EmeraldPackOpening current;
    private static Texture soft, flare, rays, packArt;

    private final List<RewardActor> cards = new ArrayList<>();
    private final List<Vector2> targets = new ArrayList<>();
    private final List<Boolean> wasClicked = new ArrayList<>();
    private final List<Spark> sparks = new ArrayList<>();
    private final List<Burst> bursts = new ArrayList<>();
    private TextureRegion pack;
    private boolean ownPackArt;
    private String packKey;
    private volatile boolean packFetched;
    private final TextraLabel packLabel, hint;
    private final TextraButton revealAll;
    private Phase phase = Phase.DROP;
    private float t, clock, dealt, flipTimer;
    private int nextFlip;

    private static final class Spark {
        float x, y, vx, vy, life, max, size;
        Color c;
    }

    private static final class Burst {
        float x, y, age, size;
        Color c;
    }

    // ---- hooks ----

    /** The next reward screen is this booster pack being opened. */
    public static void request(final Deck booster) {
        pending = booster;
    }

    /** Removes an opening still on screen (a new reward screen is loading). */
    public static void clearOpening() {
        if (current != null) {
            current.finishNow();
            current.remove();
            current = null;
        }
    }

    /** Starts the opening over the reward screen's cards, if a pack was just opened. */
    public static void startIfRequested(final Stage stage, final Array<Actor> generated) {
        final Deck deck = pending;
        pending = null;
        if (deck == null) {
            return;
        }
        final List<RewardActor> list = new ArrayList<>();
        for (final Actor a : new Array.ArrayIterator<>(generated)) {
            if (a instanceof RewardActor && a.getParent() != null && ((RewardActor) a).getReward().getCard() != null) {
                list.add((RewardActor) a);
            }
        }
        if (list.isEmpty()) {
            return;
        }
        try {
            current = new EmeraldPackOpening(stage, deck, list);
            stage.addActor(current);
            current.toFront();
        } catch (final Exception e) {
            e.printStackTrace();
            current = null;
            for (final RewardActor a : list) {
                a.setVisible(true);
            }
        }
    }

    // ---- setup ----

    private EmeraldPackOpening(final Stage stage, final Deck deck, final List<RewardActor> list) {
        setBounds(0, 0, stage.getWidth(), stage.getHeight());
        setTouchable(Touchable.enabled);
        addListener(new ClickListener() {
            @Override
            public void clicked(final InputEvent event, final float x, final float y) {
                onTap();
            }
        });

        //where the pack sits, in the coordinates of each card's parent
        final Vector2 centre = new Vector2(getWidth() / 2f, getHeight() / 2f);
        for (final RewardActor a : list) {
            cards.add(a);
            targets.add(new Vector2(a.getX(), a.getY()));
            wasClicked.add(a.clicked);
            final Vector2 local = a.getParent().stageToLocalCoordinates(new Vector2(centre));
            a.setPosition(local.x - a.getWidth() / 2f, local.y - a.getHeight() / 2f);
            a.setScale(0.3f);
            a.setRotation(MathUtils.random(-30f, 30f));
            a.setVisible(false);
            a.setTouchable(Touchable.disabled);
        }

        //the pack: the set's real booster picture when it's on the phone, otherwise an emerald foil pack
        final String code = deck.getComment() == null ? "" : deck.getComment();
        packKey = boosterKey(code);
        final Texture art = loadPackArt(packKey);
        ownPackArt = art != null;
        pack = new TextureRegion(art != null ? art : generatedPack());
        if (art == null && packKey != null) {
            try { //download it like the shop does; it swaps in when it arrives
                forge.gui.GuiBase.getInterface().getImageFetcher().fetchImage(packKey, () -> packFetched = true);
            } catch (final Exception e) {
                e.printStackTrace();
            }
        }
        String name = deck.getName() == null ? "" : deck.getName().replace("Booster Pack", "").trim();
        if (name.isEmpty()) {
            name = code;
        }
        packLabel = Controls.newTextraLabel("[%140][#E9FFF5]" + name);
        packLabel.setAlignment(Align.center);
        packLabel.setVisible(!ownPackArt);
        addActor(packLabel);
        hint = Controls.newTextraLabel("[#A9FFD9]Tap to open");
        hint.setAlignment(Align.center);
        addActor(hint);

        revealAll = Controls.newTextButton("Reveal All", this::revealAll);
        revealAll.setSize(Math.max(90, revealAll.getPrefWidth() + 16), 24);
        revealAll.setPosition(getWidth() - revealAll.getWidth() - 8, getHeight() - revealAll.getHeight() - 8); //top right, clear of the gold and shard counters
        revealAll.setVisible(false);
        stage.addActor(revealAll);
        EmeraldSfx.play(EmeraldSfx.PACK_RUSTLE);
    }

    /** The image key of the set's booster picture, picked the way the reward screen picks it. */
    private static String boosterKey(final String code) {
        if (code == null || code.isEmpty() || "?".equals(code)) {
            return null;
        }
        final List<String> found = new ArrayList<>();
        for (final String line : RewardActor.getBoosterImageList()) {
            final String file = line.substring(line.lastIndexOf('/') + 1);
            if (file.startsWith(code + "_") || file.startsWith(code + ".")) {
                found.add(file);
            }
        }
        if (found.isEmpty()) {
            return ImageKeys.BOOSTER_PREFIX + code;
        }
        final String file = found.get(MathUtils.random(found.size() - 1));
        return ImageKeys.BOOSTER_PREFIX + file;
    }

    /** The set's booster picture on disk, if Forge has downloaded one (for the store's Packs screen). */
    public static File packArtFile(final String code) {
        final String key = boosterKey(code);
        if (key == null) {
            return null;
        }
        try {
            final File f = ImageKeys.getImageFile(key);
            return f != null && f.exists() ? f : null;
        } catch (final Exception e) {
            return null;
        }
    }

    private static Texture loadPackArt(final String key) {
        if (packArt != null) {
            packArt.dispose();
            packArt = null;
        }
        if (key == null) {
            return null;
        }
        try {
            final File f = ImageKeys.getImageFile(key);
            if (f != null && f.exists()) {
                packArt = new Texture(Gdx.files.absolute(f.getPath()));
                packArt.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                return packArt;
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    // ---- input ----

    private void onTap() {
        switch (phase) {
            case DROP:
            case IDLE:
                startShake();
                break;
            case SHAKE:
            case BURST:
            case STACK:
            case DEAL:
                skipDeal();
                break;
            default:
                break;
        }
    }

    private void startShake() {
        phase = Phase.SHAKE;
        t = 0;
        hint.setVisible(false);
        EmeraldSfx.play(EmeraldSfx.PACK_CHARGE);
    }

    /** Puts every card in its place at once. */
    private void skipDeal() {
        for (int i = 0; i < cards.size(); i++) {
            land(i, true);
        }
        dealt = cards.size();
        startReveal();
    }

    private void land(final int i, final boolean instant) {
        final RewardActor a = cards.get(i);
        final Vector2 to = targets.get(i);
        a.setVisible(true);
        a.clearActions();
        if (instant) {
            a.setPosition(to.x, to.y);
            a.setScale(1f);
            a.setRotation(0f);
            a.setTouchable(Touchable.enabled);
        } else {
            a.addAction(Actions.sequence(
                    Actions.parallel(
                            Actions.moveTo(to.x, to.y, DEAL_TIME, Interpolation.pow3Out),
                            Actions.scaleTo(1f, 1f, DEAL_TIME, Interpolation.pow2Out),
                            Actions.rotateTo(0f, DEAL_TIME, Interpolation.pow2Out)),
                    Actions.touchable(Touchable.enabled)));
        }
    }

    private void startReveal() {
        phase = Phase.REVEAL;
        t = 0;
        flipTimer = 0.3f;
        nextFlip = 0;
        setTouchable(Touchable.disabled); //taps go to the cards now
        hint.setVisible(false);
        packLabel.setVisible(false);
        revealAll.setVisible(true);
        revealAll.toFront();
    }

    private static boolean isRare(final RewardActor a) {
        final PaperCard c = a.getReward().getCard();
        final CardRarity r = c == null ? null : c.getRarity();
        return r == CardRarity.Rare || r == CardRarity.MythicRare || r == CardRarity.Special;
    }

    private static Color glowColor(final RewardActor a) {
        final PaperCard c = a.getReward().getCard();
        return c != null && c.getRarity() == CardRarity.MythicRare ? MYTHIC : RARE;
    }

    private void revealAll() {
        for (final RewardActor a : cards) {
            if (a.getParent() != null) {
                a.setPosition(targets.get(cards.indexOf(a)).x, targets.get(cards.indexOf(a)).y);
                a.setVisible(true);
                a.flip();
            }
        }
        revealAll.setVisible(false);
    }

    /** Leaves every card where the reward screen put it. */
    private void finishNow() {
        for (int i = 0; i < cards.size(); i++) {
            final RewardActor a = cards.get(i);
            a.clearActions();
            a.setPosition(targets.get(i).x, targets.get(i).y);
            a.setScale(1f);
            a.setRotation(0f);
            a.setVisible(true);
            a.setTouchable(Touchable.enabled);
        }
        revealAll.remove();
    }

    // ---- timing ----

    @Override
    public void act(final float delta) {
        super.act(delta);
        final float dt = Math.min(delta, 0.05f);
        t += dt;
        clock += dt;

        boolean anyLeft = false;
        for (final RewardActor a : cards) {
            anyLeft |= a.getParent() != null;
        }
        if (!anyLeft) { //the reward screen closed
            revealAll.remove();
            remove();
            if (current == this) {
                current = null;
            }
            return;
        }

        if (packFetched && !ownPackArt) {
            packFetched = false;
            final Texture art = loadPackArt(packKey);
            if (art != null) {
                ownPackArt = true;
                pack = new TextureRegion(art);
            }
        }
        final float packH = getHeight() * 0.62f;
        final float packTop = getHeight() / 2f + packH / 2f;
        final float packW = packH * pack.getRegionWidth() / (float) pack.getRegionHeight();

        switch (phase) {
            case DROP:
                if (t >= DROP) {
                    phase = Phase.IDLE;
                    t = 0;
                }
                break;
            case IDLE:
                //sparks gather along the top of the pack, where it will tear
                if (MathUtils.randomBoolean(0.35f)) {
                    edgeSpark(getWidth() / 2f + MathUtils.random(-packW / 2f, packW / 2f), packTop, 40f, BURST_COLOR);
                }
                if (t >= AUTO_OPEN) {
                    startShake();
                }
                break;
            case SHAKE:
                //the top edge sizzles and throws sparks upward
                for (int i = 0; i < 3; i++) {
                    edgeSpark(getWidth() / 2f + MathUtils.random(-packW / 2f, packW / 2f), packTop, 140f * (0.5f + t / SHAKE), BURST_COLOR);
                }
                if (t >= SHAKE) {
                    phase = Phase.BURST;
                    t = 0;
                    EmeraldSfx.play(EmeraldSfx.PACK_BURST);
                    burst(getWidth() / 2f, getHeight() / 2f, Math.min(getWidth(), getHeight()) * 1.5f, BURST_COLOR);
                    for (int i = 0; i < 60; i++) {
                        spark(getWidth() / 2f, getHeight() / 2f, 320f, BURST_COLOR);
                    }
                }
                break;
            case BURST:
                if (t >= BURST) {
                    phase = Phase.STACK;
                    t = 0;
                }
                break;
            case STACK:
                if (t >= STACK) {
                    phase = Phase.DEAL;
                    t = 0;
                    dealt = 0;
                }
                break;
            case DEAL:
                while (dealt < cards.size() && t >= dealt * DEAL_GAP) {
                    land((int) dealt, false);
                    EmeraldSfx.play(EmeraldSfx.CARD_DEAL, 0.7f, MathUtils.random(0.9f, 1.15f));
                    dealt++;
                }
                if (dealt >= cards.size() && t >= (cards.size() - 1) * DEAL_GAP + DEAL_TIME) {
                    startReveal();
                }
                break;
            case REVEAL:
                flipTimer -= dt;
                while (flipTimer <= 0 && nextFlip < cards.size()) {
                    final RewardActor a = cards.get(nextFlip++);
                    if (!isRare(a) && !a.clicked) {
                        a.flip();
                        flipTimer += FLIP_GAP;
                    }
                }
                if (nextFlip >= cards.size()) {
                    phase = Phase.WAIT_RARES;
                }
                break;
            default:
                break;
        }

        //a rare turned over: burst of light
        boolean faceDown = false;
        for (int i = 0; i < cards.size(); i++) {
            final RewardActor a = cards.get(i);
            if (a.clicked && !wasClicked.get(i)) {
                wasClicked.set(i, true);
                if (isRare(a) && phase.ordinal() >= Phase.REVEAL.ordinal()) {
                    final PaperCard pc = a.getReward().getCard();
                    EmeraldSfx.play(pc != null && pc.getRarity() == CardRarity.MythicRare ? EmeraldSfx.MYTHIC_REVEAL : EmeraldSfx.RARE_REVEAL);
                    final Vector2 c = centreOf(a);
                    burst(c.x, c.y, a.getHeight() * 2.4f, glowColor(a));
                    for (int k = 0; k < 24; k++) {
                        spark(c.x, c.y, 180f, glowColor(a));
                    }
                }
            }
            faceDown |= !a.clicked && a.getParent() != null;
        }
        if (phase.ordinal() >= Phase.REVEAL.ordinal()) {
            revealAll.setVisible(faceDown);
            for (final RewardActor a : cards) {
                if (!a.clicked && a.getParent() != null && isRare(a) && MathUtils.randomBoolean(0.5f)) {
                    final Vector2 p = a.localToStageCoordinates(new Vector2(0, 0));
                    edgeSpark(p.x + MathUtils.random(a.getWidth()), p.y + a.getHeight(), 50f, FIRE);
                }
            }
        }

        for (int i = sparks.size() - 1; i >= 0; i--) {
            final Spark s = sparks.get(i);
            s.life -= dt;
            if (s.life <= 0) {
                sparks.remove(i);
                continue;
            }
            s.x += s.vx * dt;
            s.y += s.vy * dt;
            s.vx *= 1f - 1.8f * dt;
            s.vy = s.vy * (1f - 1.8f * dt) - 60f * dt;
        }
        for (int i = bursts.size() - 1; i >= 0; i--) {
            final Burst b = bursts.get(i);
            b.age += dt;
            if (b.age > 0.9f) {
                bursts.remove(i);
            }
        }
        Gdx.graphics.requestRendering();
    }

    private Vector2 centreOf(final RewardActor a) {
        return a.localToStageCoordinates(new Vector2(a.getWidth() / 2f, a.getHeight() / 2f));
    }

    private void spark(final float x, final float y, final float speed, final Color c) {
        final Spark s = new Spark();
        final float ang = MathUtils.random(MathUtils.PI2);
        final float v = MathUtils.random(0.3f, 1f) * speed;
        s.x = x;
        s.y = y;
        s.vx = MathUtils.cos(ang) * v;
        s.vy = MathUtils.sin(ang) * v;
        s.max = s.life = MathUtils.random(0.5f, 1.1f);
        s.size = MathUtils.random(4f, 10f);
        s.c = c;
        sparks.add(s);
    }

    /** A spark thrown upward from an edge, like the top of a pack tearing or a rare card burning. */
    private void edgeSpark(final float x, final float y, final float speed, final Color c) {
        final Spark s = new Spark();
        s.x = x;
        s.y = y;
        s.vx = MathUtils.random(-0.35f, 0.35f) * speed;
        s.vy = MathUtils.random(0.5f, 1f) * speed;
        s.max = s.life = MathUtils.random(0.35f, 0.8f);
        s.size = MathUtils.random(3f, 7f);
        s.c = c;
        sparks.add(s);
    }

    private void burst(final float x, final float y, final float size, final Color c) {
        final Burst b = new Burst();
        b.x = x;
        b.y = y;
        b.size = size;
        b.c = c;
        bursts.add(b);
    }

    // ---- drawing ----

    @Override
    public void draw(final Batch batch, final float parentAlpha) {
        final float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f;

        //darken the screen while the pack is out, clearing as the cards land
        float dim = 0f;
        switch (phase) {
            case DROP: dim = Math.min(1f, t / DROP); break;
            case IDLE:
            case SHAKE:
            case BURST:
            case STACK: dim = 1f; break;
            case DEAL: dim = 1f - Math.min(1f, t / ((cards.size() - 1) * DEAL_GAP + DEAL_TIME)); break;
            default: break;
        }
        if (dim > 0f) {
            batch.setColor(0f, 0f, 0f, 0.42f * dim);
            batch.draw(solid(), 0, 0, w, h);
        }

        final int src = batch.getBlendSrcFunc(), dst = batch.getBlendDstFunc();

        //the pack
        final float packH = h * 0.62f;
        final float packW = packH * pack.getRegionWidth() / (float) pack.getRegionHeight();
        if (phase.ordinal() <= Phase.STACK.ordinal() && phase != Phase.STACK) {
            float scale = 1f, dx = 0f, dy = 0f, rot = 0f, alpha = 1f;
            if (phase == Phase.DROP) {
                final float k = Math.min(1f, t / DROP);
                scale = Interpolation.swingOut.apply(0.4f, 1f, k);
                alpha = k;
                dy = (1f - k) * h * 0.25f;
            } else if (phase == Phase.IDLE) {
                dy = MathUtils.sin(clock * 2.4f) * 4f;
                rot = MathUtils.sin(clock * 1.7f) * 1.5f;
            } else if (phase == Phase.SHAKE) {
                final float k = t / SHAKE;
                dx = MathUtils.sin(t * 70f) * 6f * k;
                rot = MathUtils.sin(t * 55f) * 4f * k;
                scale = 1f + 0.05f * k;
            } else {
                alpha = 1f - Math.min(1f, t / BURST);
                scale = 1.05f;
            }

            //glow behind the pack
            final float glow = phase == Phase.SHAKE ? 0.5f + t / SHAKE : 0.45f + 0.15f * MathUtils.sin(clock * 3f);
            batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE);
            batch.setColor(0.35f, 1f, 0.7f, Math.min(1f, glow) * alpha * 0.8f);
            final float gs = packH * 1.5f * scale;
            batch.draw(soft(), cx - gs / 2f + dx, cy - gs / 2f + dy, gs, gs);
            if (phase == Phase.SHAKE) {
                batch.setColor(BURST_COLOR.r, BURST_COLOR.g, BURST_COLOR.b, t / SHAKE * 0.6f);
                drawRotated(batch, rays(), cx, cy, packH * 1.6f * (0.6f + t / SHAKE), clock * 25f);
            }
            batch.setBlendFunction(src, dst);

            final float pw = packW * scale, ph = packH * scale;
            final float px = cx - pw / 2f + dx, py = cy - ph / 2f + dy;
            if (phase == Phase.BURST) {
                //torn open down the middle: the two halves peel apart and fall away
                final float k = Math.min(1f, t / BURST);
                final float e = Interpolation.pow2In.apply(k);
                final int half = pack.getRegionWidth() / 2;
                final TextureRegion left = new TextureRegion(pack, 0, 0, half, pack.getRegionHeight());
                final TextureRegion right = new TextureRegion(pack, half, 0, pack.getRegionWidth() - half, pack.getRegionHeight());
                final float a = Math.max(0f, 1f - k * 1.3f);
                batch.setColor(1f, 1f, 1f, a);
                batch.draw(left, px - e * pw * 0.9f, py - e * h * 0.55f, 0, 0, pw / 2f, ph, 1f, 1f, e * 35f);
                batch.draw(right, px + pw / 2f + e * pw * 0.9f, py - e * h * 0.55f, pw / 2f, 0, pw / 2f, ph, 1f, 1f, -e * 35f);
            } else {
                batch.setColor(1f, 1f, 1f, alpha);
                batch.draw(pack, px, py, pw / 2f, ph / 2f, pw, ph, 1f, 1f, rot);
                //a band of light sweeping across the foil
                batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE);
                final float sweep = (clock * 0.45f) % 1.6f - 0.3f;
                batch.setColor(1f, 1f, 1f, 0.35f * alpha);
                batch.draw(soft(), px + sweep * pw - pw * 0.25f, py, pw * 0.5f, ph);
                batch.setBlendFunction(src, dst);
            }
            packLabel.setVisible(!ownPackArt && phase != Phase.BURST && phase != Phase.STACK);
            packLabel.setPosition(px + pw / 2f - packLabel.getWidth() / 2f, py + ph * 0.5f);
            hint.setPosition(cx - hint.getWidth() / 2f, py - 22f);
            hint.getColor().a = phase == Phase.IDLE ? 0.6f + 0.4f * MathUtils.sin(clock * 4f) : 0f;
        }

        //the stack of cards rising out of the torn pack
        if ((phase == Phase.BURST && t > BURST * 0.2f) || phase == Phase.STACK) {
            final TextureRegion back = cards.get(0).backTexture;
            if (back != null) {
                final RewardActor first = cards.get(0);
                final float ch = Math.min(packH * 0.8f, first.getHeight() * 1.6f);
                final float cw = ch * first.getWidth() / Math.max(1f, first.getHeight());
                final float rise = phase == Phase.BURST ? Interpolation.pow2Out.apply(Math.min(1f, (t - BURST * 0.2f) / (BURST * 0.8f))) : 1f;
                final float sy = cy - ch / 2f - (1f - rise) * ch * 0.4f;
                final float pulse = phase == Phase.STACK ? 0.7f + 0.3f * MathUtils.sin(t * 18f) : rise;
                batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE);
                batch.setColor(BURST_COLOR.r, BURST_COLOR.g, BURST_COLOR.b, 0.75f * pulse);
                batch.draw(soft(), cx - cw * 1.2f, sy - ch * 0.35f, cw * 2.4f, ch * 1.7f);
                batch.setBlendFunction(src, dst);
                final int layers = Math.min(6, cards.size());
                for (int i = layers - 1; i >= 0; i--) {
                    batch.setColor(1f, 1f, 1f, rise);
                    batch.draw(back, cx - cw / 2f + i * 1.5f, sy + i * 1.5f, cw, ch);
                }
            }
        }

        //rares waiting to be turned over glow around their edges
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE);
        if (phase.ordinal() >= Phase.REVEAL.ordinal()) {
            for (final RewardActor a : cards) {
                if (a.clicked || a.getParent() == null || !isRare(a) || !a.isVisible()) {
                    continue;
                }
                final Vector2 p = a.localToStageCoordinates(new Vector2(0, 0));
                final Color c = glowColor(a);
                final float pulse = 0.55f + 0.35f * MathUtils.sin(clock * 4f + p.x * 0.05f);
                final float pad = a.getWidth() * 0.35f;
                batch.setColor(c.r, c.g, c.b, pulse);
                batch.draw(soft(), p.x - pad, p.y - pad, a.getWidth() + pad * 2f, a.getHeight() + pad * 2f);
                batch.setColor(1f, 1f, 1f, 0.5f * pulse);
                drawRotated(batch, flare(), p.x + a.getWidth() * (0.5f + 0.4f * MathUtils.sin(clock * 1.3f)),
                        p.y + a.getHeight() * (0.5f + 0.42f * MathUtils.cos(clock * 1.1f)), a.getWidth() * 0.4f, clock * 90f);
            }
        }

        //bursts of light
        for (final Burst b : bursts) {
            final float k = b.age / 0.9f;
            final float a = (1f - k) * (1f - k);
            batch.setColor(b.c.r, b.c.g, b.c.b, a);
            drawRotated(batch, rays(), b.x, b.y, b.size * (0.5f + k), b.age * 40f);
            batch.setColor(1f, 1f, 1f, a * 0.9f);
            final float fs = b.size * 0.45f * (1f + k);
            batch.draw(soft(), b.x - fs / 2f, b.y - fs / 2f, fs, fs);
            batch.setColor(1f, 0.95f, 0.8f, a);
            drawRotated(batch, flare(), b.x, b.y, b.size * 0.5f, 0f);
        }
        //a white flash as the pack bursts
        if (phase == Phase.BURST || (phase == Phase.DEAL && t < 0.2f)) {
            final float k = phase == Phase.BURST ? t / (BURST * 0.55f) : 1f + t / 0.2f;
            final float a = k < 0.25f ? k / 0.25f : Math.max(0f, 1f - (k - 0.25f) / 1.2f);
            batch.setColor(1f, 0.97f, 0.85f, a * 0.85f);
            batch.draw(solid(), 0, 0, w, h);
        }
        for (final Spark s : sparks) {
            final float a = s.life / s.max;
            batch.setColor(s.c.r, s.c.g, s.c.b, a);
            batch.draw(soft(), s.x - s.size, s.y - s.size, s.size * 2f, s.size * 2f);
        }
        batch.setBlendFunction(src, dst);
        batch.setColor(Color.WHITE);

        super.draw(batch, parentAlpha); //the labels
    }

    private static void drawRotated(final Batch batch, final Texture tex, final float cx, final float cy, final float size, final float rot) {
        batch.draw(tex, cx - size / 2f, cy - size / 2f, size / 2f, size / 2f, size, size, 1f, 1f, rot,
                0, 0, tex.getWidth(), tex.getHeight(), false, false);
    }

    // ---- textures ----

    private interface AlphaFn { float alpha(float u, float v); }

    private static Texture make(final int w, final int h, final AlphaFn fn) {
        final Pixmap p = new Pixmap(w, h, Pixmap.Format.RGBA8888);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                final float u = (x + 0.5f) / w * 2f - 1f;
                final float v = (y + 0.5f) / h * 2f - 1f;
                p.drawPixel(x, y, Color.rgba8888(1f, 1f, 1f, MathUtils.clamp(fn.alpha(u, v), 0f, 1f)));
            }
        }
        final Texture t = new Texture(p);
        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        p.dispose();
        return t;
    }

    private static Texture solidTex;

    private static Texture solid() {
        if (solidTex == null) {
            solidTex = make(2, 2, (u, v) -> 1f);
        }
        return solidTex;
    }

    private static Texture soft() {
        if (soft == null) {
            soft = make(64, 64, (u, v) -> {
                final float a = MathUtils.clamp(1f - (float) Math.sqrt(u * u + v * v), 0f, 1f);
                return a * a;
            });
        }
        return soft;
    }

    private static Texture flare() {
        if (flare == null) {
            flare = make(64, 64, (u, v) -> {
                final float d = (float) Math.sqrt(u * u + v * v);
                final float core = MathUtils.clamp(1f - d * 3.2f, 0f, 1f);
                final float arms = MathUtils.clamp(1f - Math.abs(u) * 14f, 0f, 1f) * MathUtils.clamp(1f - Math.abs(v), 0f, 1f)
                        + MathUtils.clamp(1f - Math.abs(v) * 14f, 0f, 1f) * MathUtils.clamp(1f - Math.abs(u), 0f, 1f);
                return core * core + arms * 0.9f;
            });
        }
        return flare;
    }

    private static Texture rays() {
        if (rays == null) {
            rays = make(256, 256, (u, v) -> {
                final float r = (float) Math.sqrt(u * u + v * v);
                if (r >= 1f) {
                    return 0f;
                }
                final double ang = Math.atan2(v, u);
                final float beam = (float) Math.pow(0.5 + 0.5 * Math.cos(ang * 14), 5.0);
                final float thin = (float) Math.pow(0.5 + 0.5 * Math.cos(ang * 9 + 0.7), 9.0) * 0.6f;
                final float falloff = (1f - r) * (1f - r);
                final float core = MathUtils.clamp(1f - r * 4f, 0f, 1f);
                return (beam + thin) * falloff * MathUtils.clamp(r * 6f, 0f, 1f) + core * 0.4f;
            });
        }
        return rays;
    }

    private static Texture generatedPackTex;

    /** An emerald foil booster: crimped ends, a dark-to-bright body and a diagonal shine. */
    private static Texture generatedPack() {
        if (generatedPackTex != null) {
            return generatedPackTex;
        }
        final int w = 180, h = 300;
        final Pixmap p = new Pixmap(w, h, Pixmap.Format.RGBA8888);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                final float u = x / (float) w, v = y / (float) h;
                final boolean crimp = v < 0.07f || v > 0.93f;
                float r, g, b;
                if (crimp) {
                    final float ridge = (x % 6) < 3 ? 0.85f : 0.6f;
                    r = 0.55f * ridge;
                    g = 0.75f * ridge;
                    b = 0.68f * ridge;
                } else {
                    final float grad = 0.25f + 0.55f * (1f - Math.abs(u - 0.5f) * 1.6f);
                    final float shine = Math.max(0f, 1f - Math.abs((u + v * 0.6f) - 0.75f) * 7f) * 0.35f;
                    final float frame = (u < 0.06f || u > 0.94f || (v > 0.07f && v < 0.1f) || (v > 0.9f && v < 0.93f)) ? 0.25f : 0f;
                    r = 0.03f + 0.10f * grad + shine + frame;
                    g = 0.20f + 0.55f * grad + shine + frame;
                    b = 0.15f + 0.40f * grad + shine + frame;
                }
                //a gem in the middle
                final float du = (u - 0.5f) * 1.6f, dv = (v - 0.42f) * 1.0f;
                final float gem = Math.abs(du) + Math.abs(dv);
                if (gem < 0.16f) {
                    final float k = 1f - gem / 0.16f;
                    r = 0.3f + 0.5f * k;
                    g = 0.9f + 0.1f * k;
                    b = 0.6f + 0.35f * k;
                }
                p.drawPixel(x, y, Color.rgba8888(Math.min(1f, r), Math.min(1f, g), Math.min(1f, b), 1f));
            }
        }
        generatedPackTex = new Texture(p);
        generatedPackTex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        p.dispose();
        return generatedPackTex;
    }
}
