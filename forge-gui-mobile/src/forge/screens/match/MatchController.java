package forge.screens.match;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Collectors;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.utils.Timer;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import forge.animation.FlipOntoBattlefieldAnimation;
import forge.game.ability.effects.FlipOntoBattlefieldEffect;
import forge.screens.LoadingOverlay;
import forge.toolbox.FOverlay;
import org.apache.commons.lang3.StringUtils;

import forge.adventure.scene.DuelScene;
import forge.adventure.util.Config;
import forge.game.GameState;
import forge.deck.Deck;
import forge.game.player.Player;
import forge.game.player.PlayerController.FullControlFlag;
import forge.util.collect.FCollection;
import forge.Forge;
import forge.adventure.util.AdventureDuel;
import forge.Graphics;
import forge.GuiMobile;
import forge.LobbyPlayer;
import forge.gamemodes.net.client.FGameClient;
import forge.screens.online.OnlineLobbyScreen;
import forge.assets.FImage;
import forge.assets.FSkin;
import forge.assets.FSkinImage;
import forge.assets.FTextureRegionImage;
import forge.assets.ImageCache;
import forge.card.CardAvatarImage;
import forge.card.CardSleeveImage;
import forge.card.CardZoom;
import forge.card.GameEntityPicker;
import forge.deck.CardPool;
import forge.deck.FSideboardDialog;
import forge.game.GameEntityView;
import forge.game.card.CardView;
import forge.game.phase.PhaseType;
import forge.game.player.DelayedReveal;
import forge.game.player.IHasIcon;
import forge.game.player.PlayerView;
import forge.game.spellability.SpellAbilityView;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.DrawOfferMessage;
import forge.gamemodes.match.Selection;
import forge.gamemodes.match.YieldMarker;
import forge.gamemodes.net.NetworkGuiGame;
import forge.gamemodes.match.HostedMatch;
import forge.interfaces.IGameController;
import forge.gui.FThreads;
import forge.gui.GuiBase;
import forge.gui.util.SGuiChoose;
import forge.gui.util.SOptionPane;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgePreferences;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.localinstance.skin.FSkinProp;
import forge.menu.FCheckBoxMenuItem;
import forge.menu.FMenuItem;
import forge.menu.FPopupMenu;
import forge.model.FModel;
import forge.player.PlayerZoneUpdate;
import forge.player.PlayerZoneUpdates;
import forge.screens.match.views.VAssignCombatDamage;
import forge.screens.match.views.VCardDisplayArea;
import forge.screens.match.views.VAssignGenericAmount;
import forge.screens.match.views.VDrawOfferDialog;
import forge.screens.match.views.VPhaseIndicator;
import forge.screens.match.views.VPlayerPanel;
import forge.screens.match.views.VPlayerPanel.InfoTab;
import forge.screens.match.views.VPrompt;
import forge.screens.match.winlose.ViewWinLose;
import forge.toolbox.FButton;
import forge.toolbox.FDisplayObject;
import forge.toolbox.FOptionPane;
import forge.trackable.TrackableCollection;
import forge.util.FSerializableFunction;
import forge.util.ITriggerEvent;
import forge.util.WaitCallback;
import forge.util.collect.FCollectionView;

public class MatchController extends NetworkGuiGame {
    private MatchController() { }
    static {
        // the mobile board knows where the cards are, so it can handle 3-4 card corner hits
        FlipOntoBattlefieldEffect.boardDecidesHits = true;
    }
    public static final MatchController instance = new MatchController();

    private static HostedMatch hostedMatch;
    private static MatchScreen view;
    private static GameState phaseGameState;
    private static boolean introShowing;      // EDT only

    private final Map<PlayerView, InfoTab> zonesToRestore = Maps.newHashMap();
    private Map<PlayerView, Object> selectionZonesBackup;
    private final List<CardView> revealedCards = new ArrayList<>(); // GL thread only, newest first
    // a panel with no tab selected backs up as this, so a restore can tell it from an entry openZones never touched
    private static final Object NO_TAB = new Object();

    public static MatchScreen getView() {
        return view;
    }

    public List<CardView> getRevealedCards() {
        return revealedCards;
    }

    @Override
    public void showRevealedCards(final Iterable<CardView> cards) {
        final List<CardView> revealed = Lists.newArrayList(cards);
        FThreads.invokeInEdtNowOrLater(() -> revealedCards.addAll(0, revealed));
    }

    @Override
    protected void updateCurrentPlayer(final PlayerView player) {
        for (final PlayerView other : getLocalPlayers()) {
            if (!other.equals(player)) {
                updatePromptForAwait(other);
            }
        }
    }

    private VDrawOfferDialog drawOfferDialog;

    @Override
    public void updateDrawOffer(final DrawOfferMessage.Status update) {
        FThreads.invokeInEdtNowOrLater(() -> {
            if (update.result() != null) {
                if (drawOfferDialog == null) { drawOfferDialog = new VDrawOfferDialog(); }
                drawOfferDialog.showResult(update);
                drawOfferDialog = null;
                return;
            }
            PlayerView localTarget = null;
            for (final PlayerView lp : getLocalPlayers()) {
                if (update.isPending(lp)) {
                    localTarget = lp;
                    break;
                }
            }
            if (localTarget != null) {
                // a local player still owes a vote — always (re)present it, even if previously hidden
                if (drawOfferDialog == null) {
                    drawOfferDialog = new VDrawOfferDialog();
                }
                drawOfferDialog.refresh(update, localTarget);
            } else {
                // only watchers locally — show the read-only tally but respect dismissal
                if (drawOfferDialog == null) {
                    drawOfferDialog = new VDrawOfferDialog();
                } else if (!drawOfferDialog.isVisible()) {
                    return;
                }
                drawOfferDialog.refresh(update, null);
            }
        });
    }

    public static Deck getPlayerDeck(final PlayerView playerView) {
        try {
            for (Player p : instance.getGameView().getGame().getPlayers()) {
                if (p.getView() == playerView) {
                    return p.getRegisteredPlayer().getDeck();
                }
            }
        } catch (Exception e) {
            return null;
        }
        return null;
    }

    public static FImage getPlayerAvatar(final PlayerView p) {
        final String lp = p.getLobbyPlayerName();
        FImage avatar = Forge.getAssets().avatarImages().get(lp);
        if (avatar == null) {
            if (StringUtils.isEmpty(p.getAvatarCardImageKey())) {
                avatar = new FTextureRegionImage(FSkin.getAvatars().get(p.getAvatarIndex()));
            } else { //handle lobby players with art from cards
                avatar = new CardAvatarImage(p.getAvatarCardImageKey());
            }
        }
        return avatar;
    }

    public static FImage getPlayerSleeve(final PlayerView p) {
        if (p == null)
            return FSkinImage.UNKNOWN;
        final FImage emerald = EmeraldLook.sleeveFor(p); //Emerald's Forge: a sleeve from the Shop
        if (emerald != null)
            return emerald;
        final String artKey = p.getSleeveArtKey();
        if (!StringUtils.isEmpty(artKey)) {
            return new CardSleeveImage(artKey, p.getSleeveArtOffset()); // card-art sleeve: cover-cropped to the sleeve aspect
        }
        return new FTextureRegionImage(FSkin.getSleeves().get(p.getSleeveIndex()));
    }

    @Override
    public void refreshCardDetails(final Iterable<CardView> cards) {
        for (final VPlayerPanel pnl : view.getPlayerPanels().values()) {
            //ensure cards appear in the correct row of the field
            pnl.getField().update(true);
            //ensure flashback zone has updated info ie Snapcaster Mage, etc..
            pnl.updateZone(ZoneType.Flashback);
        }
    }

    @Override
    public void refreshField() {
        if(!GuiBase.isNetPlay(this))
            return;
        refreshCardDetails(null);
    }

    public boolean hotSeatMode() {
        return FModel.getPreferences().getPrefBoolean(FPref.MATCH_HOT_SEAT_MODE);
    }

    @Override
    public void openView(final TrackableCollection<PlayerView> myPlayers) {
        final boolean noHumans = !hasLocalPlayers();

        FCollectionView<PlayerView> players = getGameView().getPlayers();
        if (players.size() == 2 && myPlayers != null && myPlayers.size() == 1 && myPlayers.get(0).equals(players.get(1))) {
            players = new FCollection<>(new PlayerView[]{players.get(1), players.get(0)});
        }
        final List<VPlayerPanel> playerPanels = new ArrayList<>();
        boolean init = false;
        for (final PlayerView p : players) {
            final boolean isLocal = isLocalPlayer(p);
            final VPlayerPanel playerPanel = new VPlayerPanel(p, isLocal || noHumans, players.size());
            if (isLocal && !init) {
                playerPanels.add(0, playerPanel); //ensure local player always first among player panels
                playerPanel.setBottomPlayer(true);
                init = true;
            }
            else {
                playerPanels.add(playerPanel);
                if (playerPanel.equals(playerPanels.get(0)))
                    playerPanel.setBottomPlayer(true);
            }
        }
        view = new MatchScreen(playerPanels);
        DiceOverlay.getInstance().attach(getGameView().getGame()); // mobile-only dice animations
        if(GuiBase.isNetPlay(this))
            view.resetFields();
        selectionZonesBackup = null;
        revealedCards.clear();
        setSelection(Selection.NONE);  //fix uncleared selection

        if (noHumans) {
            //add special object that pauses game if screen touched
            view.add(new FDisplayObject() {
                @Override
                public void draw(final Graphics g) {
                    //don't draw anything
                }

                @Override
                public void buildTouchListeners(final float screenX, final float screenY, final List<FDisplayObject> listeners) {
                    if (screenY < view.getHeight() - VPrompt.HEIGHT) {
                        hostedMatch.pause();
                    }
                }
            });
        }

        actuateMatchPreferences();
        //reset daytime every match
        updateDayTime(null);
        Forge.openScreen(view);
    }

    public void showPromptMessageNoCancel(final PlayerView player, final String message) {
        view.getPrompt(player).setMessage(message);
    }

    @Override
    public void showPromptMessage(final PlayerView player, final String message, final CardView card) {
        cancelAwaitNextInput();
        view.getPrompt(player).setMessage(message, card);
    }

    @Override
    public void updateButtons(final PlayerView owner, final String label1, final String label2, final boolean enable1, final boolean enable2, final boolean focus1) {
        updateButtons(owner, label1, label2, enable1, enable2, focus1, false);
    }

    @Override
    public void updateButtons(final PlayerView owner, final String label1, final String label2, final boolean enable1, final boolean enable2, final boolean focus1, final boolean undoAvailable) {
        final VPrompt prompt = view.getPrompt(owner);
        final FButton btn1 = prompt.getBtnOk(), btn2 = prompt.getBtnCancel();
        prompt.setUndoAvailable(undoAvailable);
        btn1.setText(label1);
        btn2.setText(label2);
        btn1.setEnabled(enable1);
        btn2.setEnabled(enable2);
    }

    public static void setIntroShowing(final boolean showing) {
        introShowing = showing;
    }

    private static boolean coinBlocked() {
        return introShowing
                || Forge.getTransitionScreen() != null                 // match-entry transition still running
                || FOverlay.getTopOverlay() instanceof LoadingOverlay; // loading overlay still up
    }

    /** EDT only. Re-checks every 0.2s, then gives up after. */
    private static void runCoinWhenClear(final Runnable show, final int tries) {
        if (!coinBlocked() || tries <= 0) {
            show.run();
            return;
        }
        Timer.schedule(new Timer.Task() {
            @Override public void run() {
                FThreads.invokeInEdtLater(() -> runCoinWhenClear(show, tries - 1));
            }
        }, 0.2f);
    }

    @Override
    public void showCoinFlip(final boolean heads, final String caption, final boolean waitForTap) {
        if (FThreads.isGuiThread()) {
            return;
        }
        final CountDownLatch latch = new CountDownLatch(1);
        FThreads.invokeInEdtLater(() -> runCoinWhenClear(() -> {
            try {
                new CoinFlipOverlay(heads, caption, waitForTap, latch::countDown).show();
            } catch (RuntimeException e) {
                latch.countDown();
            }
        }, 300));
        try {
            latch.await();   // block the game thread until the overlay is dismissed
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void showFlipOntoBattlefield(CardView flipped, CardView target, List<CardView> hit, List<CardView> battlefield, int timesFlipped) {
        if (!FModel.getPreferences().getPrefBoolean(FPref.UI_ANIMATED_CARD_TAPUNTAP)) {
            return;
        }
        final CountDownLatch done = new CountDownLatch(1);
        Gdx.app.postRunnable(() -> new FlipOntoBattlefieldAnimation(flipped, target, hit, battlefield, timesFlipped, done::countDown).start());
        try {
            done.await(6, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void endFlipOntoBattlefield(CardView flipped) {
        FlipOntoBattlefieldAnimation.markResolved(flipped);
    }

    @Override
    public void flashIncorrectAction() {
        //SDisplayUtil.remind(VPrompt.SINGLETON_INSTANCE); //TODO
    }
    @Override
    public void alertUser() {
        //TODO
    }

    private List<PlayerView> lastPlayers = new ArrayList<>();
    @Override
    public void updatePhase(boolean saveState) {
        final PhaseType ph = getGameView().getPhase();
        if (ph != null) {
            // a team that shares its turns shows the phase on each of its players
            final List<PlayerView> takingTurn = getGameView().getPlayers().stream().filter(p -> p.sharesTeamWith(getGameView().getPlayerTurn())).collect(Collectors.toList());
            if (ph.isBefore(PhaseType.END_OF_TURN))
                lastPlayers = takingTurn;
            //reset phase labels
            view.resetAllPhaseButtons();
            for (final PlayerView p : PhaseType.CLEANUP.equals(ph) && !lastPlayers.isEmpty() ? lastPlayers : takingTurn) {
                //set phaselabel
                final VPhaseIndicator.PhaseLabel phaseLabel = view.getPlayerPanel(p).getPhaseIndicator().getLabel(ph);
                if (phaseLabel != null)
                    phaseLabel.setActive(true);
            }
        }

        if (ph != null && saveState && ph.isMain()) {
            phaseGameState = new GameState();
            try {
                phaseGameState.initFromGame(getGameView().getGame());
            } catch (Exception e) {
            }
        }
    }

    public void showWinlose() {
        if (view.getViewWinLose() != null && !EmeraldVictory.holding())
            view.getViewWinLose().setVisible(true);
    }

    @Override
    public void updateTurn(final PlayerView player) {
    }

    @Override
    public void updatePlayerControl() {
        //show/hide hand for top player based on whether the opponent is controlled
        if (getLocalPlayerCount() == 1) {
            final PlayerView player = view.getTopPlayerPanel().getPlayer();
            if (player.getMindSlaveMaster() != null) {
                view.getTopPlayerPanel().setSelectedZone(ZoneType.Hand);
            } else {
                view.getTopPlayerPanel().setSelectedTab(null);
            }
        }
    }

    @Override
    public void finishGame() {
        if (AdventureDuel.isActive() && !isReplay()) {
            AdventureDuel.onGameFinished(getGameView(), getLocalPlayers());
        }
        if (!isReplay()) {
            EmeraldVictory.show(getGameView(), getLocalPlayers()); //Emerald's Forge: VICTORY / DEFEAT banner
        }
        if (Forge.isMobileAdventureMode) {
            if (Config.instance().getSettingData().disableWinLose) {
                MatchController.writeMatchPreferences();
                if (getGameView().isMatchOver()){
                    Forge.setCursor(null, "0");
                    DuelScene.instance().GameEnd();
                    if (!DuelScene.instance().hasCallbackExit())
                        DuelScene.instance().exitDuelScene();

                    return;
                }
                else{
                    try { MatchController.getHostedMatch().continueMatch();
                    } catch (NullPointerException e) {}
                    return;
                }
            }
        }
        if (hasLocalPlayers() || getGameView().isMatchOver()) {
            //Emerald's Forge: the results box waits for the VICTORY / DEFEAT banner to play
            final forge.game.GameView endedGame = getGameView();
            com.badlogic.gdx.utils.Timer.schedule(new com.badlogic.gdx.utils.Timer.Task() {
                @Override
                public void run() {
                    if (getGameView() != endedGame || view == null) {
                        return; //a new game already started
                    }
                    view.setViewWinLose(new ViewWinLose(endedGame));
                    if (!EmeraldVictory.attach(view.getViewWinLose())) { //Arena battles: the banner's Continue takes over
                        view.getViewWinLose().setVisible(true);
                    }
                }
            }, isReplay() || EmeraldVictory.holding() ? 0f : EmeraldVictory.delay());
        }
    }

    @Override
    public boolean canPickStackTargets() {
        return true; // stack entries are tapped in the stack view (VStack)
    }

    @Override
    public void onSnapshotRestored() {
        VCardDisplayArea.CardAreaPanel.resetForUndo();
    }

    @Override
    public void updateStack() {
        view.getStack().update();
    }

    @Override
    public void setPanelSelection(final CardView c) {
        //GuiUtils.setPanelSelection(c); //TODO
    }

    @Override
    public SpellAbilityView getAbilityToPlay(final CardView hostCard, final List<SpellAbilityView> abilities, final ITriggerEvent triggerEvent) {
        if (abilities.isEmpty()) {
            return null;
        }
        if (abilities.size() == 1) {
            return abilities.get(0);
        }
        if (EmeraldArenaAsk.canAsk()) { //Arena battles: abilities as buttons (planeswalkers: loyalty buttons beside the card)
            final List<String> labels = new java.util.ArrayList<>();
            final List<CardView> cards = new java.util.ArrayList<>();
            for (final SpellAbilityView sa : abilities) {
                labels.add(EmeraldArenaAsk.labelFor(sa));
                cards.add(hostCard);
            }
            final boolean pw = EmeraldArenaAsk.isPlaneswalker(hostCard);
            final List<Integer> pick = EmeraldArenaAsk.askOptions(pw ? hostCard.getName() + ": choose a loyalty ability"
                    : Forge.getLocalizer().getMessage("lblChooseAbilityToPlay"), hostCard, labels, cards, 0, 1, pw);
            return pick.isEmpty() ? null : abilities.get(pick.get(0));
        }
        return SGuiChoose.oneOrNone(Forge.getLocalizer().getMessage("lblChooseAbilityToPlay"), abilities);
    }

    @Override
    public void showCombat() {
    }

    @Override
    public void showManaPool(final PlayerView player) {
        final VPlayerPanel playerPanel = view.getPlayerPanel(player);
        final InfoTab selectedTab = playerPanel.getSelectedTab(), manaPoolTab = playerPanel.getManaPoolTab();
        if (!manaPoolTab.equals(selectedTab)) {
            //if mana pool was selected previously, we don't need to switch back to anything
            zonesToRestore.put(player, selectedTab);
        }
        playerPanel.setSelectedTab(manaPoolTab);
    }

    @Override
    public void hideManaPool(final PlayerView player) {
        final VPlayerPanel playerPanel = view.getPlayerPanel(player);
        // value may be null so explicit containsKey call is necessary
        final boolean doRestore = zonesToRestore.containsKey(player);
        final InfoTab zoneToRestore = zonesToRestore.remove(player);
        if (!playerPanel.getManaPoolTab().equals(playerPanel.getSelectedTab()) || !doRestore) {
            return; //if player switched away from mana pool already, don't change anything
        }

        playerPanel.setSelectedTab(zoneToRestore);
    }

    @Override
    public void openZones(PlayerView controller, final Collection<ZoneType> zones, final Map<PlayerView, Object> playersWithTargetables) {
        if (zones.size() == 1) {
            final ZoneType zoneType = zones.iterator().next();
            switch (zoneType) {
                case Battlefield:
                case Command:
                    playersWithTargetables.clear(); //clear since no zones need to be restored
                default:
                    //open zone tab for given zone if needed
                    for (final PlayerView player : playersWithTargetables.keySet()) {
                        final VPlayerPanel playerPanel = view.getPlayerPanel(player);
                        final InfoTab previous = playerPanel.getSelectedTab();
                        playersWithTargetables.put(player, previous == null ? NO_TAB : previous); //backup selected tab before changing it
                        playerPanel.setSelectedZone(zoneType);
                    }
            }
        }
    }

    /** Restores the tabs openZones backed up into the caller's own map, leaving entries it never touched alone. */
    public void restoreOldZones(final Map<PlayerView, Object> backup) {
        for (final Map.Entry<PlayerView, Object> e : backup.entrySet()) {
            if (e.getKey() == null || e.getKey().getHasLost()) {
                continue;
            }
            final Object previous = e.getValue();
            if (previous == NO_TAB) {
                view.getPlayerPanel(e.getKey()).setSelectedTab(null);
            } else if (previous instanceof InfoTab tab) {
                view.getPlayerPanel(e.getKey()).setSelectedTab(tab);
            }
        }
    }

    @Override
    public Map<CardView, Integer> assignCombatDamage(final CardView attacker, final List<CardView> blockers, final int damage, final GameEntityView defender, final boolean overrideOrder, final boolean maySkip) {
        if (EmeraldArenaAsk.canAsk() && blockers != null && !blockers.isEmpty() && blockers.size() <= 6) {
            return EmeraldArenaAsk.askCombatDamage(attacker, blockers, damage, defender, overrideOrder, maySkip);
        }
        return new WaitCallback<Map<CardView, Integer>>() {
            @Override
            public void run() {
                final VAssignCombatDamage v = new VAssignCombatDamage(attacker, blockers, damage, defender, overrideOrder, maySkip, this);
                v.show();
            }
        }.invokeAndWait();
    }

    @Override
    public Map<Object, Integer> assignGenericAmount(final CardView effectSource, final Map<Object, Integer> targets,
            final int amount, final boolean atLeastOne, final String amountLabel) {
        if (EmeraldArenaAsk.canAsk() && targets != null && !targets.isEmpty() && targets.size() <= 6) {
            return EmeraldArenaAsk.askAmounts(effectSource, targets, amount, atLeastOne, amountLabel);
        }
        return new WaitCallback<Map<Object, Integer>>() {
            @Override
            public void run() {
                final VAssignGenericAmount v = new VAssignGenericAmount(effectSource, targets, amount, atLeastOne, amountLabel, this);
                v.show();
            }
        }.invokeAndWait();
    }

    @Override
    public void updateManaPool(final Iterable<PlayerView> manaPoolUpdate) {
        for (final PlayerView p : manaPoolUpdate) {
            view.getPlayerPanel(p).updateManaPool();
        }
    }

    @Override
    public void updateLives(final Iterable<PlayerView> livesUpdate) {
        for (final PlayerView p : livesUpdate) {
            view.getPlayerPanel(p).updateLife();
        }
    }

    @Override
    public void updateShards(final Iterable<PlayerView> livesUpdate) {
        for (final PlayerView p : livesUpdate) {
            view.getPlayerPanel(p).updateShards();
        }
    }

    @Override
    public void updateZones(final Iterable<PlayerZoneUpdate> zonesToUpdate) {
        view.updateZones(zonesToUpdate);
    }

    @Override
    public void updateCards(final Iterable<CardView> cards) {
        for (final CardView card : cards) {
            view.updateSingleCard(card);
        }
    }

    @Override
    public void setSelection(final Selection selection) {
        final Selection prev = getSelection();
        super.setSelection(selection);
        final boolean stackOffered = selection.offersStackItems() && !prev.offersStackItems();
        FThreads.invokeInEdtLater(() -> {
            if (stackOffered && !view.getStack().isVisible()) { // stack items are picked in the stack view, so bring it up
                view.getStack().show();
            }
            if (selection.offersStackItems()) {
                view.getStack().update();
            }
            Gdx.graphics.requestRendering();
        });
        if (prev.cards().equals(selection.cards())) {
            if (!prev.actionable().equals(selection.actionable())) {
                FThreads.invokeInEdtNowOrLater(() -> {
                    for (final PlayerView p : getGameView().getPlayers()) {
                        updateCardsNetSafe(p.getCards(ZoneType.Battlefield));
                        updateCardsNetSafe(p.getCards(ZoneType.Hand));
                    }
                });
            }
            return;
        }
        if (selection.cards().isEmpty()) {
            clearSelectableCards();
            return;
        }
        final PlayerZoneUpdates zones = selection.max() > 0 ? getZonesHolding(selection.cards()) : new PlayerZoneUpdates();
        // update zones on tabletop and floating zones - non-selectable cards may be rendered differently
        FThreads.invokeInEdtNowOrLater(() -> {
            for (final PlayerView p : getGameView().getPlayers()) {
                updateCardsNetSafe(p.getCards(ZoneType.Battlefield));
                updateCardsNetSafe(p.getCards(ZoneType.Hand));
            }
            final Set<ZoneType> zoneTypes = EnumSet.noneOf(ZoneType.class);
            final Map<PlayerView, Object> players = Maps.newHashMap();
            for (final PlayerZoneUpdate update : zones) {
                for (final ZoneType zone : update.getZones()) {
                    // Command has no tab to switch to, and letting it reach openZones would empty this backup
                    if (zone == ZoneType.Command) {
                        continue;
                    }
                    zoneTypes.add(zone);
                    players.put(update.getPlayer(), null);
                }
            }
            if (zoneTypes.isEmpty()) {
                return;
            }
            updateZones(zones);
            openZones(getCurrentPlayer(), zoneTypes, players);
            // the selectable cards can change while one prompt is open; the first backup is the one to keep
            if (selectionZonesBackup == null) {
                selectionZonesBackup = players;
            }
        });
    }

    private void clearSelectableCards() {
        // update zones on tabletop and floating zones - non-selectable cards may be rendered differently
        FThreads.invokeInEdtNowOrLater(() -> {
            for (final PlayerView p : getGameView().getPlayers()) {
                updateCardsNetSafe(p.getCards(ZoneType.Battlefield));
                updateCardsNetSafe(p.getCards(ZoneType.Hand));
            }
            if (selectionZonesBackup != null) {
                restoreOldZones(selectionZonesBackup);
                selectionZonesBackup = null;
            }
        });
    }

    @Override
    public void afterGameEnd() {
        super.afterGameEnd();
        FThreads.invokeInEdtNowOrLater(() -> {
            CardZoom.resetForMatchEnd();
            Forge.back(true);
            if (Forge.disposeTextures)
                ImageCache.getInstance().disposeTextures();
        });
        //view = null;
    }

    public void resetPlayerPanels() {
        if (view != null)
            view.forceRevalidate();
    }

    private static void actuateMatchPreferences() {
        final ForgePreferences prefs = FModel.getPreferences();
        final List<VPlayerPanel> panels = view.getPlayerPanelsList();
        final PhaseType[] phases = PhaseType.values();

        for (final VPlayerPanel panel : panels) {
            final PlayerView player = panel.getPlayer();
            final FPref[] keys = instance.isLocalPlayer(player)
                    ? FPref.PHASES_HUMAN : FPref.PHASES_AI;
            final VPhaseIndicator pi = panel.getPhaseIndicator();
            for (int p = 1; p < phases.length; p++) {
                final PhaseType phase = phases[p];
                final VPhaseIndicator.PhaseLabel label = pi.getLabel(phase);
                label.setStopAtPhase(prefs.getPrefBoolean(keys[p - 1]));
                label.setOnToggled(() -> instance.pushSkipPhaseToControllers(player, phase));
                label.setOnLongPress(() -> instance.handleYieldMarkerToggle(player, phase, () -> {
                    label.setStopAtPhase(true);
                    instance.pushSkipPhaseToControllers(player, phase);
                }));
            }
        }

        instance.seedYieldStateOnHost();
    }

    public static void writeMatchPreferences() {
        if (Forge.lifecycleClosing)
            return;
        final ForgePreferences prefs = FModel.getPreferences();
        final List<VPlayerPanel> panels = view.getPlayerPanelsList();
        final PhaseType[] phases = PhaseType.values();

        for (final VPlayerPanel panel : panels) {
            final FPref[] keys = instance.isLocalPlayer(panel.getPlayer())
                    ? FPref.PHASES_HUMAN : FPref.PHASES_AI;
            final VPhaseIndicator pi = panel.getPhaseIndicator();
            for (int p = 1; p < phases.length; p++) {
                prefs.setPref(keys[p - 1], String.valueOf(pi.getLabel(phases[p]).getStopAtPhase()));
            }
        }
        prefs.save();
    }

    @Override
    public void message(final String message, final String title) {
        if (EmeraldArenaBoard.toast(message)) {
            return; //Arena battles: a short notice on the board instead of a box to tap away
        }
        SOptionPane.showMessageDialog(message, title);
    }

    @Override
    public void showErrorDialog(final String message, final String title) {
        SOptionPane.showErrorDialog(message, title);
    }

    @Override
    public boolean showConfirmDialog(final String message, final String title, final String yesButtonText, final String noButtonText, final boolean defaultYes) {
        return SOptionPane.showConfirmDialog(message, title, yesButtonText, noButtonText, defaultYes);
    }

    @Override
    public int showOptionDialog(final String message, final String title, final FSkinProp icon, final List<String> options, final int defaultOption) {
        if (EmeraldArenaAsk.canAsk() && options != null && options.size() >= 2 && options.size() <= 24) {
            final String q = message == null || message.isEmpty() ? title : message;
            final List<Integer> pick = EmeraldArenaAsk.askOptions(q, null, options, null, 1, 1, false);
            return pick.isEmpty() ? defaultOption : pick.get(0);
        }
        return SOptionPane.showOptionDialog(message, title, icon, options, defaultOption);
    }

    @Override
    public String showInputDialog(final String message, final String title, final FSkinProp icon, final String initialInput, final List<String> inputOptions, boolean isNumeric) {
        if (EmeraldArenaAsk.canAsk() && inputOptions != null && inputOptions.size() >= 2 && inputOptions.size() <= 40) {
            final String q = message == null || message.isEmpty() ? title : message;
            final List<Integer> pick = EmeraldArenaAsk.askOptions(q, null, inputOptions, null, 0, 1, false);
            return pick.isEmpty() ? null : inputOptions.get(pick.get(0));
        }
        return SOptionPane.showInputDialog(message, title, icon, initialInput, inputOptions, isNumeric);
    }

    @Override
    public boolean confirm(final CardView c, final String question, final boolean defaultIsYes, final List<String> options) {
        final Integer arena = EmeraldArenaChooser.tryConfirm(c, question, options == null || options.isEmpty()
                ? java.util.Arrays.asList(Forge.getLocalizer().getMessage("lblYes"), Forge.getLocalizer().getMessage("lblNo")) : options);
        if (arena != null) {
            return arena == 0;
        }
        if (EmeraldArenaAsk.canAsk() && options != null && options.size() > 3 && options.size() <= 24) {
            final List<Integer> pick = EmeraldArenaAsk.askOptions(question, c, options, null, 1, 1, false);
            return !pick.isEmpty() && pick.get(0) == 0;
        }
        return FOptionPane.showCardOptionDialog(c, question, "", SOptionPane.INFORMATION_ICON, options, defaultIsYes ? 0 : 1) == 0;
    }

    /**
     * Arena battles: anything else Forge lists (modes, colours, card types, numbers, players) as Arena screens.
     * @return the choice, or null to let Forge's own box run
     */
    private static <T> List<T> askArena(final String message, final int min, final int max, final List<T> choices, final FSerializableFunction<T, String> display) {
        if (!EmeraldArenaAsk.canAsk() || choices == null || choices.size() < 2 || choices.size() > 40 || max == 0 || (min == -1 && max == -1)) {
            return null;
        }
        try {
            //numbers (X, "choose a number"): the big number with - / + and a slider
            final List<Integer> nums = new java.util.ArrayList<>();
            boolean other = false;
            for (int i = 0; i < choices.size(); i++) {
                final T t = choices.get(i);
                if (t instanceof Integer) {
                    nums.add((Integer) t);
                } else if (i == choices.size() - 1 && t instanceof String && !nums.isEmpty()) {
                    other = true; //Forge's "Other..." for bigger numbers
                } else {
                    nums.clear();
                    break;
                }
            }
            if (nums.size() >= 3 && max <= 1 && !other) {
                int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                for (final Integer n : nums) {
                    lo = Math.min(lo, n);
                    hi = Math.max(hi, n);
                }
                if (hi - lo + 1 == nums.size()) { //a plain run of numbers
                    final boolean isX = message != null && message.startsWith("Choose X"); //Arena fills X in at the most you can pay
                    final Integer v = EmeraldArenaAsk.askNumber(message, null, lo, hi, isX ? hi : nums.get(0), min == 0);
                    final List<T> res = new java.util.ArrayList<>();
                    if (v != null) {
                        for (final T t : choices) {
                            if (v.equals(t)) {
                                res.add(t);
                            }
                        }
                    }
                    return res;
                }
            }
            final List<String> labels = new java.util.ArrayList<>();
            final List<CardView> cards = new java.util.ArrayList<>();
            for (final T t : choices) {
                labels.add(display != null ? display.apply(t) : EmeraldArenaAsk.labelFor(t));
                cards.add(EmeraldArenaAsk.cardFor(t));
            }
            final List<Integer> pick = EmeraldArenaAsk.askOptions(message, null, labels, cards, Math.max(0, min), max < 0 ? choices.size() : max, false);
            final List<T> res = new java.util.ArrayList<>();
            for (final Integer i : pick) {
                res.add(choices.get(i));
            }
            return res;
        } catch (final RuntimeException e) {
            e.printStackTrace();
            return null;
        }
    }

    @Override
    public <T> List<T> getChoices(final String message, final int min, final int max, final List<T> choices, final List<T> selected, final FSerializableFunction<T, String> display) {
        final List<T> arena = EmeraldArenaChooser.tryChoices(message, min, max, choices); //Arena battles: the big card fan
        if (arena != null) {
            return arena;
        }
        final List<T> asked = askArena(message, min, max, choices, display);
        if (asked != null) {
            return asked;
        }
        return GuiBase.getInterface().getChoices(message, min, max, choices, selected, display);
    }

    @Override
    public Integer getInteger(final String message, final int min, final int max, final int cutoff) {
        //Arena battles: one number screen instead of Forge's 0-9 list with "Other..."
        if (EmeraldArenaAsk.canAsk() && max > min && cutoff >= min && cutoff < max) {
            final int hi = max == Integer.MAX_VALUE ? Math.max(cutoff, min + 99) : max;
            final boolean isX = message != null && message.startsWith("Choose X");
            return EmeraldArenaAsk.askNumber(message, null, min, hi, isX ? hi : min, true);
        }
        return super.getInteger(message, min, max, cutoff);
    }

    @Override
    public <T> OrderResult<T> order(final String title, final String top, final int remainingObjectsMin, final int remainingObjectsMax, final List<T> sourceChoices, final List<T> destChoices, final CardView referenceCard, final boolean sideboardingMode, final boolean showRememberCheckbox) {
        if (!sideboardingMode) { //Arena battles: surveil/scry and card picks done the Arena way
            final OrderResult<T> arena = EmeraldArenaChooser.tryOrder(title, remainingObjectsMin, remainingObjectsMax, sourceChoices, destChoices);
            if (arena != null) {
                return arena;
            }
            final OrderResult<T> ordered = arenaOrder(title, top, remainingObjectsMin, remainingObjectsMax, sourceChoices, destChoices);
            if (ordered != null) {
                return ordered;
            }
        }
        return ((GuiMobile) GuiBase.getInterface()).order(title, top, remainingObjectsMin, remainingObjectsMax, sourceChoices, destChoices, showRememberCheckbox);
    }

    /** Arena's "tap them in order" screen for simultaneous triggers and cards going back in a set order. */
    private <T> OrderResult<T> arenaOrder(final String title, final String top, final int remMin, final int remMax,
                                          final List<T> source, final List<T> dest) {
        if (remMin != 0 || remMax != 0 || !EmeraldArenaAsk.canAsk()) {
            return null;
        }
        final List<T> items = new ArrayList<>();
        if (source != null) {
            items.addAll(source);
        }
        if (dest != null) {
            items.addAll(dest);
        }
        if (items.size() < 2 || items.size() > 12) {
            return null;
        }
        final List<String> labels = new ArrayList<>();
        final List<CardView> cards = new ArrayList<>();
        for (final T t : items) {
            String l = EmeraldArenaAsk.labelFor(t);
            final int cut = l.indexOf(" [");
            if (t instanceof SpellAbilityView && cut > 0) {
                l = l.substring(0, cut);
            }
            labels.add(l);
            cards.add(EmeraldArenaAsk.cardFor(t));
        }
        final List<Integer> order = EmeraldArenaAsk.askOrder(title, top, labels, cards);
        if (order == null) {
            return null;
        }
        final List<T> res = new ArrayList<>();
        for (final Integer i : order) {
            res.add(items.get(i));
        }
        return new OrderResult<>(res, false);
    }

    @Override
    public List<PaperCard> sideboard(final CardPool sideboard, final CardPool main, final String message) {
        return new WaitCallback<List<PaperCard>>() {
            @Override
            public void run() {
                final FSideboardDialog sideboardDialog = new FSideboardDialog(sideboard, main, this, message);
                sideboardDialog.show();
            }
        }.invokeAndWait();
    }

    @Override
    public GameEntityView chooseSingleEntityForEffect(final String title, final List<? extends GameEntityView> optionList, final DelayedReveal delayedReveal, final boolean isOptional) {
        final List<CardView> arena = EmeraldArenaChooser.tryEntities(title, optionList, isOptional ? 0 : 1, 1); //Arena battles: search fan
        if (arena != null) {
            return arena.isEmpty() ? null : arena.get(0);
        }
        if ((delayedReveal == null || delayedReveal.getCards().isEmpty()) && optionList != null && optionList.size() >= 2) {
            final List<GameEntityView> asked = askArena(title, isOptional ? 0 : 1, 1, new java.util.ArrayList<GameEntityView>(optionList), null);
            if (asked != null) {
                return asked.isEmpty() ? null : asked.get(0);
            }
        }
        if (delayedReveal == null || delayedReveal.getCards().isEmpty()) {
            if (isOptional) {
                return SGuiChoose.oneOrNone(title, optionList);
            }
            return SGuiChoose.one(title, optionList);
        }

        //use special dialog for choosing card and offering ability to see all revealed cards at the same time
        return new WaitCallback<GameEntityView>() {
            @Override
            public void run() {
                final GameEntityPicker picker = new GameEntityPicker(title, optionList, delayedReveal, isOptional, this);
                picker.show();
            }
        }.invokeAndWait();
    }

    @Override
    public List<GameEntityView> chooseEntitiesForEffect(String title, List<? extends GameEntityView> optionList, int min, int max, DelayedReveal delayedReveal) {
        final List<CardView> arena = EmeraldArenaChooser.tryEntities(title, optionList, Math.max(0, min), max < 0 ? optionList.size() : max);
        if (arena != null) {
            return new java.util.ArrayList<>(arena);
        }
        if (delayedReveal == null && optionList != null && optionList.size() >= 2) {
            final List<GameEntityView> asked = askArena(title, Math.max(0, min), max < 0 ? optionList.size() : max, new java.util.ArrayList<GameEntityView>(optionList), null);
            if (asked != null) {
                return asked;
            }
        }
        if (delayedReveal != null) {
            reveal(delayedReveal.getMessagePrefix(), delayedReveal.getCards());
        }
        final int m1 = max >= 0 ? optionList.size() - max : -1;
        final int m2 = min >= 0 ? optionList.size() - min : -1;
        return SGuiChoose.order(title, Forge.getLocalizer().getMessage("lblSelected"), m1, m2, (List<GameEntityView>) optionList, null);
    }

    @Override
    public List<CardView> manipulateCardList(final String title, final Iterable<CardView> cards, final Iterable<CardView> manipulable, final ZoneType secondPile) {
        System.err.println("Not implemented yet - should never be called");
        return null;
    }

    @Override
    public void setCard(final CardView card) {
        // doesn't need to do anything
    }

    @Override
    public void setPlayerAvatar(final LobbyPlayer player, final IHasIcon ihi) {
        Forge.getAssets().avatarImages().put(player.getName(), ImageCache.getInstance().getIcon(ihi));
    }

    @Override
    public boolean isUiSetToSkipPhase(final PlayerView playerTurn, final PhaseType phase) {
        final PlayerView master = playerTurn.getMindSlaveMaster();
        if (master != null && view.stopAtPhase(master, phase)) {
            return false;
        }
        return !view.stopAtPhase(playerTurn, phase);
    }

    @Override
    public void refreshYieldUi(final PlayerView player) {
        FThreads.invokeInEdtNowOrLater(() -> {
            if (view == null) {
                return;
            }
            // Marker only rendered for the local player's view.
            PlayerView local = getCurrentPlayer();
            if (!player.equals(local)) {
                return;
            }
            for (final VPlayerPanel panel : view.getPlayerPanelsList()) {
                for (VPhaseIndicator.PhaseLabel l : panel.getPhaseIndicator().allLabels()) {
                    l.setYieldMarked(false);
                }
            }
            IGameController controller = getGameController(local);
            YieldMarker marker = controller != null ? controller.getYieldController().getAutoPassUntilMarker() : null;
            if (marker == null) {
                return;
            }
            VPlayerPanel markedPanel = view.getPlayerPanel(marker.getPhaseOwner());
            if (markedPanel == null) {
                return;
            }
            VPhaseIndicator markedPi = markedPanel.getPhaseIndicator();
            if (markedPi == null) {
                return;
            }
            VPhaseIndicator.PhaseLabel target = markedPi.getLabel(marker.getPhase());
            if (target != null) {
                target.setYieldMarked(true);
            }
        });
    }

    public static HostedMatch hostMatch() {
        hostedMatch = new HostedMatch();
        return hostedMatch;
    }

    public static HostedMatch getHostedMatch() {
        return hostedMatch;
    }

    public void showFullControl(PlayerView selected, float x, float y) {
        if (selected.isAI()) {
            return;
        }
        Set<FullControlFlag> controlFlags = getGameView().getGame().getPlayer(selected).getController().getFullControl();
        FPopupMenu menu = new FPopupMenu() {
            @Override
            protected void buildMenu() {
                addItem(new FMenuItem("- " + Forge.getLocalizer().getMessage("lblFullControl") + " -", null, false));
                addItem(getFullControlMenuEntry("lblChooseCostOrder", FullControlFlag.ChooseCostOrder, controlFlags));
                addItem(getFullControlMenuEntry("lblChooseCostReductionOrder", FullControlFlag.ChooseCostReductionOrderAndVariableAmount, controlFlags));
                addItem(getFullControlMenuEntry("lblNoPaymentFromManaAbility", FullControlFlag.NoPaymentFromManaAbility, controlFlags));
                addItem(getFullControlMenuEntry("lblNoFreeCombatCostHandling", FullControlFlag.NoFreeCombatCostHandling, controlFlags));
                addItem(getFullControlMenuEntry("lblAllowPaymentStartWithMissingResources", FullControlFlag.AllowPaymentStartWithMissingResources, controlFlags));
                addItem(getFullControlMenuEntry("lblLayerTimestampOrder", FullControlFlag.LayerTimestampOrder, controlFlags));
            }
        };

       menu.show(getView(), getView().getPlayerPanel(selected).localToScreenX(x), getView().getPlayerPanel(selected).localToScreenY(y));        
    }

    private FCheckBoxMenuItem getFullControlMenuEntry(String label, FullControlFlag flag, Set<FullControlFlag> controlFlags) {
        return new FCheckBoxMenuItem(Forge.getLocalizer().getMessage(label), controlFlags.contains(flag),
                e -> {
                    if (controlFlags.contains(flag)) {
                        controlFlags.remove(flag);
                    } else {
                        controlFlags.add(flag);
                    }
                });
    }

    private ReconnectModals.ReconnectingHandle reconnectingHandle;
    private boolean userDismissedReconnectDialog;

    @Override
    public void onReconnectStateChanged(final FGameClient.ReconnectState state, final int attemptIndex, final int nextDelaySeconds) {
        FThreads.invokeInEdtLater(() -> {
            final FGameClient client = OnlineLobbyScreen.getfGameClient();
            switch (state) {
                case RECONNECTING:
                    if (userDismissedReconnectDialog) break;
                    if (reconnectingHandle == null && client != null) {
                        reconnectingHandle = ReconnectModals.showReconnecting(client,
                                () -> {
                                    userDismissedReconnectDialog = true;
                                    reconnectingHandle = null;
                                },
                                MatchController::returnToMainMenu);
                    }
                    if (reconnectingHandle != null) {
                        reconnectingHandle.update(attemptIndex, FGameClient.getTotalReconnectAttempts(), nextDelaySeconds);
                    }
                    break;
                case CONNECTED:
                    if (reconnectingHandle != null) {
                        reconnectingHandle.dismiss();
                        reconnectingHandle = null;
                    }
                    if (userDismissedReconnectDialog) {
                        FOptionPane.showMessageDialog(Forge.getLocalizer().getMessage("lblReconnectedToast"));
                    }
                    userDismissedReconnectDialog = false;
                    break;
                case FAILED:
                    if (reconnectingHandle != null) { reconnectingHandle.dismiss(); reconnectingHandle = null; }
                    userDismissedReconnectDialog = false;
                    if (client != null) ReconnectModals.showFailed(client, MatchController::returnToMainMenu);
                    break;
                case SEAT_LOST:
                    if (reconnectingHandle != null) { reconnectingHandle.dismiss(); reconnectingHandle = null; }
                    userDismissedReconnectDialog = false;
                    if (client != null) ReconnectModals.showSeatLost(client, MatchController::returnToMainMenu);
                    break;
            }
        });
    }

    private static void returnToMainMenu() {
        OnlineLobbyScreen.clearGameLobby();
        if (OnlineLobbyScreen.getfGameClient() != null) {
            OnlineLobbyScreen.closeClient();
        }
        Forge.openHomeScreen(Forge.lastButtonIndex, Forge.getCurrentScreen());
    }
}
