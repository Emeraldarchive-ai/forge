package forge.adventure.util;

import forge.Forge;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.world.WorldSave;
import forge.adventure.world.WorldSaveHeader;
import forge.deck.Deck;
import forge.game.GameView;
import forge.game.player.PlayerView;
import forge.gui.FThreads;
import forge.screens.online.OnlineMenu;
import forge.toolbox.FOptionPane;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Adventure Duel: online multiplayer that is started from inside Adventure mode.
 * <p>
 * Flow: Adventure start menu "Duel" button -> the game is auto-saved -> the player's Adventure
 * decks are copied -> the app switches to the classic online lobby, where only those decks can be
 * picked. When a match ends, the winner earns {@link #WIN_COINS} and the loser {@link #LOSE_COINS}.
 * Coins are written straight into the auto-save the duel started from and into the Adventure
 * game still held in memory, so both "Resume" and "Continue" see them. Leaving the lobby returns
 * to Adventure.
 * <p>
 * Each player's own phone credits its own save, so both players must start the lobby from
 * Adventure -> Duel. The host refuses to start a match otherwise.
 */
public final class AdventureDuel {
    /** Coins for winning a duel match. */
    public static final int WIN_COINS = 150; //gold; dollars in the Modern world (EmeraldPrices.scaled)
    /** Coins for losing (or drawing) a duel match. */
    public static final int LOSE_COINS = 25;
    /** Every deck sent to the lobby is labelled with this, so the host can check both players use Adventure decks. */
    public static final String DECK_PREFIX = "Adventure: ";

    /** Emerald's Forge: the gold each player puts up; the winner gets it on top of the win coins, the loser pays it. */
    public static final int[] ANTE_CHOICES = {0, 100, 250, 500, 1000};
    private static final String ANTE_TAG = "\u00a7emerald-ante|";
    private static volatile int ante;

    //Emerald's Forge: anti-cheat. A duel where someone quits (concedes, or leaves and the AI takes over)
    //pays no coins to anyone, moves no ante and isn't counted for the rivalry board or titles.
    private static final String QUIT_TAG = "\u00a7emerald-quit|";
    /** How long to wait after a match ends for the other phone's "someone quit" message. */
    private static final long QUIT_GRACE_MS = 1500;
    private static volatile boolean quit;
    private static volatile long lastPayoutAt;

    private static boolean active;
    private static String saveFilePath;
    private static String characterName = "";
    private static final List<Deck> decks = new ArrayList<>();
    private static int chosenIndex;

    // per-match bookkeeping, reset after every finished match
    private static final Map<String, Integer> gameWins = new HashMap<>();
    private static final Set<Integer> countedGames = new HashSet<>();

    private AdventureDuel() {
    }

    public static boolean isActive() {
        return active;
    }

    public static String getCharacterName() {
        return characterName;
    }

    /**
     * Called from the Adventure start menu. Saves the game, copies the decks and opens the online lobby.
     * @return an error message to show, or null if the duel lobby is opening
     */
    public static String start() {
        AdventurePlayer player = Current.player();
        if (player == null || WorldSave.getCurrentSave().getWorld().getData() == null) {
            return "Load an Adventure game first.";
        }
        List<Deck> copies = new ArrayList<>();
        int selected = 0;
        for (int i = 0; i < player.getDeckCount(); i++) {
            Deck deck = player.getDeck(i);
            if (deck == null || deck.getMain().isEmpty() || player.isEmptyDeck(i)) {
                continue;
            }
            if (i == player.getSelectedDeckIndex()) {
                selected = copies.size();
            }
            copies.add(new Deck(deck, deck.getName()));
        }
        if (copies.isEmpty()) {
            return "You need at least one Adventure deck with cards in it.";
        }
        if (!WorldSave.getCurrentSave().autoSave()) {
            return "Could not save your Adventure game, so the duel was not started.";
        }

        saveFilePath = new File(WorldSave.getSaveFile(WorldSave.AUTO_SAVE_SLOT)).getAbsolutePath();
        characterName = player.getName();
        decks.clear();
        decks.addAll(copies);
        chosenIndex = selected;
        resetMatch();
        ante = 0;
        quit = false;
        forge.gamemodes.net.EmeraldDuelHooks.onLocalConcede = AdventureDuel::onLocalConcede;
        active = true;

        Forge.switchToClassic(() -> OnlineMenu.OnlineScreen.Lobby.open());
        return null;
    }

    /** Ends the duel session and goes back to Adventure. */
    public static void returnToAdventure() {
        end();
        Forge.isMobileAdventureMode = true; //set early for the transition logo, like the classic Adventure button
        Forge.switchToAdventure();
    }

    /** Ends the duel session without switching screens. */
    public static void end() {
        active = false;
        quit = false;
        decks.clear();
        resetMatch();
    }

    public static List<String> getDeckChoices() {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < decks.size(); i++) {
            names.add((i + 1) + ". " + decks.get(i).getName() + " (" + decks.get(i).getMain().countAll() + " cards)");
        }
        return names;
    }

    public static void chooseDeck(String choice) {
        int i = getDeckChoices().indexOf(choice);
        if (i >= 0) {
            chosenIndex = i;
        }
    }

    public static Deck getChosenDeck() {
        if (!active || decks.isEmpty()) {
            return null;
        }
        return decks.get(Math.min(chosenIndex, decks.size() - 1));
    }

    // ---- Emerald's Forge: ante ----

    public static int getAnte() {
        return ante;
    }

    /** The host picks the ante; it's sent to the other phone through the lobby chat. */
    public static void setAnte(int value) {
        ante = Math.max(0, value);
        broadcastAnte();
    }

    /** Sends the current ante to the other player (the host calls this when it changes or someone joins). */
    public static void broadcastAnte() {
        try {
            forge.gamemodes.net.IRemote client = ((forge.screens.online.OnlineChatScreen)
                    forge.screens.online.OnlineMenu.OnlineScreen.Chat.getScreen()).getGameClient();
            if (client != null) {
                String name = forge.model.FModel.getPreferences().getPref(forge.localinstance.properties.ForgePreferences.FPref.PLAYER_NAME);
                client.send(new forge.gamemodes.net.event.MessageEvent(name, ANTE_TAG + ante));
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /** Lobby chat hook. @return whether the message was the host's ante (keep it out of the chat) */
    public static boolean handleIncoming(forge.gamemodes.net.ChatMessage message) {
        String text = message == null ? null : message.getMessage();
        if (text != null && text.startsWith(QUIT_TAG)) {
            markQuit();
            return true;
        }
        if (text == null || !text.startsWith(ANTE_TAG)) {
            return false;
        }
        try {
            ante = Math.max(0, Integer.parseInt(text.substring(ANTE_TAG.length()).trim()));
        } catch (NumberFormatException e) {
            return true;
        }
        FThreads.invokeInEdtLater(() -> {
            forge.screens.FScreen lobby = forge.screens.online.OnlineMenu.OnlineScreen.Lobby.getScreen();
            if (lobby != null) {
                lobby.revalidate();
            }
        });
        return true;
    }

    // ---- Emerald's Forge: quitting pays nothing ----

    /** A player on this phone conceded: void the match here and tell the other phone. */
    private static void onLocalConcede() {
        if (!active) {
            return;
        }
        markQuit();
        try {
            forge.gamemodes.net.IRemote client = ((forge.screens.online.OnlineChatScreen)
                    forge.screens.online.OnlineMenu.OnlineScreen.Chat.getScreen()).getGameClient();
            if (client != null) {
                String name = forge.model.FModel.getPreferences().getPref(forge.localinstance.properties.ForgePreferences.FPref.PLAYER_NAME);
                client.send(new forge.gamemodes.net.event.MessageEvent(name, QUIT_TAG));
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void markQuit() {
        //a late copy of the message for the match that was just settled must not void the next one
        if (active && System.currentTimeMillis() - lastPayoutAt > 3000) {
            quit = true;
        }
    }

    /** Did someone quit this game? Checks what this phone can see of how it ended. */
    private static boolean quitInGame(GameView game) {
        try {
            final forge.game.Game g = game.getGame(); //the host has the real game
            if (g != null) {
                for (forge.game.player.Player p : g.getRegisteredPlayers()) {
                    //conceded, or left and was replaced by the AI
                    if (p.conceded() || (p.getController() != null && p.getController().isAI())) {
                        return true;
                    }
                }
            }
            final forge.game.GameLog log = game.getGameLog(); //the joining phone reads how it ended from the log
            if (log != null) {
                final String conceded = forge.util.Localizer.getInstance().getMessage("lblConceded");
                for (forge.game.GameLogEntry e : log.getLogEntriesExact(forge.game.GameLogEntryType.GAME_OUTCOME)) {
                    final String m = e.message();
                    if (m != null && (m.contains(conceded) || m.contains("has conceded"))) {
                        return true;
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return false;
    }

    /** Text for the lobby's deck button. */
    public static String getDeckLabel() {
        Deck deck = getChosenDeck();
        return deck == null ? "Adventure deck" : DECK_PREFIX + deck.getName();
    }

    private static void resetMatch() {
        gameWins.clear();
        countedGames.clear();
    }

    /**
     * Called by the match screen whenever a game ends. Counts game wins and, once the match is
     * over, pays out coins to this player's Adventure save.
     */
    public static void onGameFinished(GameView game, Collection<PlayerView> localPlayers) {
        if (!active || game == null || !game.isGameOver()) {
            return;
        }
        if (!countedGames.add(game.getId())) {
            return; // already counted this game
        }
        String winner = game.getWinningPlayerName();
        if (winner != null) {
            gameWins.merge(winner, 1, Integer::sum);
        }
        if (quitInGame(game)) {
            quit = true; //one quit game voids the whole match
        }
        if (!game.isMatchOver()) {
            return;
        }

        String matchWinner = null;
        int best = 0;
        boolean tie = false;
        for (Map.Entry<String, Integer> e : gameWins.entrySet()) {
            if (e.getValue() > best) {
                best = e.getValue();
                matchWinner = e.getKey();
                tie = false;
            } else if (e.getValue() == best) {
                tie = true;
            }
        }
        if (tie) {
            matchWinner = null;
        }
        resetMatch();

        String me = null;
        for (PlayerView pv : localPlayers == null ? Collections.<PlayerView>emptyList() : localPlayers) {
            me = pv.getName();
            break;
        }
        final boolean won = me != null && me.equals(matchWinner);
        final boolean draw = matchWinner == null;
        //Emerald's Forge: the ante changes hands (not on a draw), and the match goes in the rivalry record
        final int stake = draw ? 0 : ante;
        final int coins = won ? EmeraldPrices.scaled(WIN_COINS) + stake : EmeraldPrices.scaled(LOSE_COINS) - stake;
        String opponent = null;
        for (PlayerView pv : game.getPlayers()) {
            if (me == null || !me.equals(pv.getName())) {
                opponent = pv.getName();
                break;
            }
        }
        final String rival = opponent;

        FThreads.invokeInBackgroundThread(() -> {
            //give the other phone's "someone quit" message a moment to arrive
            try {
                Thread.sleep(QUIT_GRACE_MS);
            } catch (InterruptedException ignored) {
            }
            final boolean voided = quit;
            quit = false;
            lastPayoutAt = System.currentTimeMillis();
            if (voided) {
                FThreads.invokeInEdtLater(() -> FOptionPane.showMessageDialog(
                        "Someone quit this duel, so no coins were given to anyone"
                                + (stake > 0 ? " and the ante stays with its owner." : ".")
                                + "\nIt doesn't count on the rivalry board either.", "Adventure Duel"));
                return;
            }
            final boolean saved = creditSaveFile(coins, won);
            FThreads.invokeInEdtLater(() -> {
                EmeraldDuelStats.record(rival, draw ? null : won);
                if (won) {
                    EmeraldCosmetics.count(EmeraldCosmetics.Goal.DUELS); //earns the Duelist title / Champion frame
                }
                creditGameInMemory(coins);
                final java.util.List<String> news = EmeraldAccount.onMatchEnd(won, false); //gems and XP
                String msg = (won ? "You won the duel!" : "Good game!")
                        + "\n" + characterName + (coins >= 0 ? " earned " + coins : " lost " + (-coins)) + " coins"
                        + (stake > 0 ? " (ante " + stake + ")." : ".")
                        + "\n" + String.join("\n", news);
                if (!saved) {
                    msg += "\n\nThe coins could not be written to your Adventure save file. "
                            + "Use Resume (not Continue) when you go back to Adventure, then save.";
                }
                FOptionPane.showMessageDialog(msg, "Adventure Duel");
            });
        });
    }

    /** Adds coins to the Adventure game still in memory, so Resume sees them too. */
    private static void creditGameInMemory(int coins) {
        try {
            AdventurePlayer player = Current.player();
            if (player != null && characterName.equals(player.getName())) {
                if (coins >= 0) {
                    player.giveGold(coins);
                } else {
                    player.takeGold(Math.min(-coins, player.getGold()));
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /** Adds coins to the auto-save file the duel started from. */
    private static synchronized boolean creditSaveFile(int coins, boolean won) {
        if (saveFilePath == null) {
            return false;
        }
        File file = new File(saveFilePath);
        if (!file.exists()) {
            return false;
        }
        try {
            WorldSaveHeader header;
            SaveFileData mainData;
            try (FileInputStream fis = new FileInputStream(file);
                 InflaterInputStream inf = new InflaterInputStream(fis);
                 ObjectInputStream ois = new ObjectInputStream(inf)) {
                header = (WorldSaveHeader) ois.readObject();
                mainData = (SaveFileData) ois.readObject();
            }
            SaveFileData playerData = mainData.readSubData("player");
            if (playerData == null || !characterName.equals(playerData.readString("name"))) {
                return false; // a different character was saved over this slot
            }
            playerData.store("gold", Math.max(0, playerData.readInt("gold") + coins));
            if (won) { //Emerald's Forge: count the duel win toward titles and frames
                java.util.List<String> counters = new java.util.ArrayList<>();
                boolean found = false;
                if (playerData.containsKey("emeraldCounters")) {
                    for (String s : (String[]) playerData.readObject("emeraldCounters")) {
                        if (s.startsWith("DUELS=")) {
                            s = "DUELS=" + (Integer.parseInt(s.substring(6)) + 1);
                            found = true;
                        }
                        counters.add(s);
                    }
                }
                if (!found) {
                    counters.add("DUELS=1");
                }
                playerData.storeObject("emeraldCounters", counters.toArray(new String[0]));
            }
            mainData.store("player", playerData);

            File tmp = new File(saveFilePath + ".duel.tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp);
                 DeflaterOutputStream def = new DeflaterOutputStream(fos);
                 ObjectOutputStream oos = new ObjectOutputStream(def)) {
                oos.writeObject(header);
                oos.writeObject(mainData);
            }
            header.dispose(); // frees the preview image
            Files.copy(file.toPath(), new File(saveFilePath + ".duelbak").toPath(), StandardCopyOption.REPLACE_EXISTING);
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }
}
