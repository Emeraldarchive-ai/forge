# Emerald's Forge

Emerald's Forge (internally "Forge Duel") is a personal Android build of Forge with **Adventure Duel**: online duels with your Adventure decks
that pay Adventure coins (winner 500, loser 100). Installs next to official Forge as
"Emerald's Forge". Internal names stay `forge.app.duel` (package id: changing it would make
Android treat it as a different app and break updates), the `-duel` version suffix, the
`adventure-duel` branch and the `duel-latest` release.

## How updates work

- The `adventure-duel` branch is the whole app: official Forge at the commit in
  `forge-duel/UPSTREAM_BASE`, plus our Duel changes on top.
- **Official Forge never updates Emerald's Forge by itself.** Only our own changes go out. We move to a
  newer Forge only when the owner asks for it.
- `.github/workflows/build-emeralds-forge.yml` runs on every push to `adventure-duel` (and by hand from
  the Actions tab). It builds the branch as-is and publishes to the `duel-latest` release:
  `emeralds-forge.apk` (also as `forge-duel.apk` for pre-rename installs), a matching card pack `assets.zip`, `build.txt` and `source.txt`.
- The app recognises itself as Emerald's Forge by its `assets/emerald/` files (`DuelUpdate.isDuelBuild`):
  its Android version name is the plain Forge one (`2.0.17-SNAPSHOT`), the pom's `-duel` suffix isn't
  applied. `Main.openFile` falls back to `<app id>.publicfileprovider` (the dev profile renames the
  provider), so the downloaded update can be opened. Both bugs kept V.1/V.2 from updating themselves.
- The app (`forge-gui-mobile/src/forge/assets/DuelUpdate.java`, hooked into `AssetsDownloader`)
  checks `duel-latest/build.txt` at startup instead of official Forge, offers the new APK, and
  downloads the matching card pack. Every build is signed with the same key (uber-apk-signer's
  built-in debug key), so updates install over the old app and keep its data.

## Moving to a newer Forge (only when the owner asks)

1. Prefer an official Forge release tag (tested) over master.
2. Rebase the Duel commits onto it: `git rebase --onto <new forge commit> <UPSTREAM_BASE>`,
   resolve conflicts keeping both Forge's change and ours.
3. Write the new Forge commit into `forge-duel/UPSTREAM_BASE`, push (force) `adventure-duel`.

## Adventure music

- Town music is Emerald's Forge's own: `forge-gui/res/adventure/common/music/emerald_town/`
  (Carnival Piano, Carnival Fun, The Beginning, Pier Pleasure, Autumn; 192 kbps). `MusicPlaylist.TOWN`
  points there instead of `town/`, so old town tracks left on a phone by an earlier card pack never play.
  Forge's original town tracks were removed.

- Adventure's menu music (its start screen, after tapping Adventure) is Emerald's Forge's own:
  `adventure/common/music/emerald_adventure_menu/` (Euphoria, Future Bass, Galaxy, Neon, Shells, True Colors, Legacy, Bottom 3, Let's Grooooove,
  Love for U, Might Jump, What).
  `MusicPlaylist.getSubDir()` returns that folder for `MENUS` while Adventure is open; Classic keeps
  `res/music/menus`. Forge's adventure menu tracks were removed.

## Adventure menu moving backgrounds

- 81 muted looping videos in `forge-gui/res/adventure/common/emerald_backgrounds/` (304x540 H.264, audio
  stripped). `EmeraldAdventureBackground` plays a random one behind the Adventure start menu, filling the
  screen, and dips through black to another every 5 s; the menu's own picture (its first UI element)
  is hidden while a video shows and comes back if videos can't play.
- Decoding is Android's MediaPlayer into a SurfaceTexture / GL_TEXTURE_EXTERNAL_OES texture
  (`forge-gui-android/src/forge/app/AndroidVideoPlayer.java`, via `IDeviceAdapter.createVideoPlayer()`,
  default null elsewhere), drawn by a samplerExternalOES shader. Hooks: `StartScene.enter/leave/render`,
  `Forge.pause` (frees the player; GL context may be lost).
- Left out on purpose: ukinami-yuzuha-bikini.
- The Adventure menu's buttons are see-through glass (`forge.adventure.util.EmeraldGlass`, applied once in
  `StartScene.enter`): dark emerald glass, thin mint edge, top sheen; pressed = emerald, selected = brighter edge.
  Pressing them plays `assets/emerald/menu_click.mp3` (Forge's sound-effects volume) instead of the default
  click, via `Controls.TextButtonFix.clickSound`.

- Deck-building music: `forge-gui/res/music/emerald_deckbuilding/` (11 tracks), playlist
  `MusicPlaylist.DECKBUILDING`. `EmeraldDeckMusic` starts it when a deck editor (`FDeckEditor`, Classic or
  Adventure) becomes the screen (hook in `Forge.setCurrentScreen`, plus `DeckEditScene.enter/leave`) and
  shelves the previous music, which resumes where it left off when the editor closes.

- Adventure pause-menu music: `adventure/common/music/emerald_pause/` (Chillax, Garden, Pause Menu 1-3, Pause Special;
  Pause Menu 2 is Future Bass cut to 3:00), playlist `MusicPlaylist.PAUSE`. `EmeraldPauseMusic.pause()` in
  `GameStage.openMenu` shelves the world music; `resume()` in `GameHUD.enter` brings it back when the game
  shows again. The Adventure menu at app start keeps the emerald_adventure_menu tracks.

- Zone battle music: a fight on the overworld plays the zone's own tracks. Red zone (mountains):
  `adventure/common/music/emerald_battle_red/` (red_1-7), `MusicPlaylist.RED_BATTLE`. White zone (plains):
  `adventure/common/music/emerald_battle_white/` (white_1-7), `MusicPlaylist.WHITE_BATTLE`. Black zone (swamps):
  `adventure/common/music/emerald_battle_black/` (black_1-7), `MusicPlaylist.BLACK_BATTLE`. Green zone (forests):
  `adventure/common/music/emerald_battle_green/` (green_1-5), `MusicPlaylist.GREEN_BATTLE`. Colorless wastes
  (biome "waste"): `adventure/common/music/emerald_battle_colorless/` (colorless_1-7), `MusicPlaylist.COLORLESS_BATTLE`.
  Blue zone (islands): `adventure/common/music/emerald_battle_blue/` (blue_1-7), `MusicPlaylist.BLUE_BATTLE`.
  Inside caves, dungeons and side-boss lairs (`getAdventurePlayerLocation(false, false)`): `emerald_battle_cave/`
  (cave_1-3), `MusicPlaylist.CAVE_BATTLE`. Towns and castles keep `MATCH`.
- Exploring caves, dungeons and side-boss lairs: `adventure/common/music/emerald_cave/` (cave_explore_1-2);
  `MusicPlaylist.CAVE` points there (only Adventure uses it).
- cave_shared_1-5 are in both emerald_cave and emerald_battle_cave (they play while exploring and in fights).
- Overworld exploring, black zone (swamps): `adventure/common/music/emerald_black/` (black_explore_1-6);
  `MusicPlaylist.BLACK` points there (only Adventure uses it).
- Overworld exploring, colorless wastes: `adventure/common/music/emerald_colorless/` (colorless_explore_1-4);
  `MusicPlaylist.COLORLESS` points there.
- Overworld exploring, blue zone (islands): `adventure/common/music/emerald_blue/` (blue_explore_1-3, Destiny Islands
  versions, plus Bluey); `MusicPlaylist.BLUE` points there.
- Overworld exploring, green zone (forests): `adventure/common/music/emerald_green/` (green_explore_1-3);
  `MusicPlaylist.GREEN` points there.
- Boss fights: `adventure/common/music/emerald_boss/` (boss_01-11); `MusicPlaylist.BOSS` points there (only Adventure
  uses it), so Forge's old boss tracks left on phones never play.
  `EmeraldBattleMusic.forCurrentZone` picks it in `DuelScene` (`hostedMatch.startMatch`) from
  `GameScene.getAdventurePlayerLocation` (biome name). Boss fights keep `BOSS`; fights inside towns/dungeons
  and in other zones keep `MATCH`. Another zone: add a playlist and a case in `EmeraldBattleMusic`.

## Duel rivalry, ante, victory screens, pinned emotes, What's New (V.7)

- Rivalry board: `EmeraldDuelStats` keeps each phone's record per opponent (wins, losses, draws, streak) in
  `emerald_duel_stats.properties` (user folder); `AdventureDuel.onGameFinished` records each match; the duel lobby
  shows "Rivalry vs X: 5 W - 3 L | ★ you lead | 2 win streak" under the mode/deck/ante row.
- Ante: the host picks 0/100/250/500/1000 gold (`btnAnte`); it reaches the other phone as a tagged lobby chat
  message (`\u00a7emerald-ante|N`, kept out of the chat, re-sent when someone joins). Winner gets win coins + ante,
  loser pays the ante from the lose coins (gold never below 0); draws move no ante.
- Your own lobby seat is LOCAL on the host but REMOTE on the joining phone, so duel code goes by `lobby.mayEdit`.
- Victory/defeat: `EmeraldVictory` (drawn in `MatchScreen.drawOverlay`) plays VICTORY / DEFEAT / DRAW for 3.4 s at
  every game end; `MatchController.finishGame` holds Forge's results box back 2.6 s so the banner shows. A win sends
  your first pinned emote.
- Pinned emotes: up to 4 (`EmeraldEmotes.favorites`, saved as `emeraldEmoteFavorites`), pinned on the shop's My
  Emotes tab, appear as a one-tap bar above your picture in matches (`EmeraldEmoteMatch.QuickBar`, top child of
  MatchScreen). Your emotes have a 4 s cooldown (`EmeraldEmoteMatch.COOLDOWN`); the bar shades while it runs.
- What's New: "What's New?" button in the Adventure menu's top-right corner (`EmeraldWhatsNew`), reading
  `forge-gui-android/assets/emerald/whats_new.txt` (add a "## V.n" block each release). Opens by itself once per
  new version (`emerald_whats_new_seen.txt`).

## Titles and frames, Shop (V.7)

- `EmeraldCosmetics`: catalog of titles (9 bought 150-2000 gold, 16 earned) and frames (6 bought 300-1500 gold, 5
  earned). Earned ones have a Goal + target and are never sold; `checkUnlocks` grants them (on Shop open and whenever
  a counter moves) with a HUD notification. Counters (`emeraldCounters` in the save): FIGHTS, BOSSES, PACKS, QUESTS,
  bestStreak, DUELS (also bumped in the duel's save file by `AdventureDuel.creditSaveFile`), the six ZONE_*, CAVES;
  EMOTES and CARDS are counted live. Owned in `emeraldCosmetics`, equipped in `emeraldTitle` / `emeraldFrame`.
- Frames are painted in code (square ring, per-style colours; rainbow/prism cycle 8 hue steps; some glow).
- `EmeraldLook` draws your frame and a title ribbon on your picture in matches; in duels each phone sends its look
  as a tagged lobby chat message (`\u00a7emerald-look|style|title|#color`), drawn on the opponent's picture.
- The menu button and page are now just "Shop", with tabs Emotes / Sounds / Titles / Frames / Mine.

## Battlefield effects, pack sounds, emote prices (V.7)

- `EmeraldCardFX` (update + draw from `MatchScreen.drawOverlay`) compares battlefields and life totals each frame:
  new rare -> gold ray burst + `rare_reveal`; new mythic -> orange burst with embers + `mythic_reveal`; creature with
  power 5+ -> shock ring, low boom, screen shake; 5+ damage at once -> shake + red pulse on the avatar; 5+ life
  gained -> green glow. `MatchScreen.draw` tilts the whole screen by `shakeAngle()` (decaying, max ~1.4 degrees).
- `EmeraldSfx` plays `assets/emerald/*.mp3` at the sound-effects volume. Pack sounds were synthesized in code
  (`forge-duel/tools/synth.py`): pack_rustle, pack_charge, pack_burst, card_deal, rare_reveal, mythic_reveal. Used by
  the pack opening (drop, shake, burst, each card, rare/mythic reveal) and the daily chest.
- Emote prices: still emotes 50, moving emotes (more than one frame) 150, sounds 100 (`EmeraldEmotes.Emote.price`,
  `SOUND_PRICE`).

## Daily quests, login chest, collection book (V.7)

- `EmeraldDaily` (saved per character: `emeraldQuestDate`, `emeraldQuests`, `emeraldLoginDate`, `emeraldLoginStreak`):
  three quests a day, picked from WIN_FIGHTS / WIN_ZONE / WIN_BOSS / WIN_CAVE / OPEN_PACKS / SEND_EMOTES / BUY_EMOTE
  with a seed from the date and character name; rewards 60-150 gold (boss 200), or a free unowned emote / sound
  (1 in 10 each). Progress hooks: `DuelScene.GameEnd`, `InventoryScene.openBooster`, `EmeraldEmoteMatch.send`,
  `EmeraldEmotes.buyEmote/buySound`. A HUD notification says when one is done; claim on the Daily page.
- Login chest: `GameHUD.enter` shows a code-drawn treasure chest once per local day; tap opens it. Streak days 1-7:
  50, 75, 100 gold, free emote, 150, 200, booster pack (`CardUtil.generateRandomBoosterPackAsDeck`) + 100 gold.
  Missing a day restarts at day 1.
- `EmeraldCollection`: set list sorted by completion (unique names owned / unique names in the set's main card
  list), rare and mythic counts, then a set's card list (owned bright by rarity with copies, missing greyed).
- Adventure menu top-right column: What's New?, Daily, Collection. Android back steps back / closes these pages.
- Duel payouts are now 150 coins for a win and 25 for a loss (`AdventureDuel.WIN_COINS` / `LOSE_COINS`).

## Adventure Duel deck picker

- The online lobby shows a "Deck: <name> ▼" button beside the mode box while an Adventure Duel is on (host and
  client). It lists this character's Adventure decks (`AdventureDuel.getDeckChoices`) and sends the pick to the
  lobby (`LobbyScreen.updateMyDeck`, now protected). The player panel's own deck button stays as before.

## Music shuffle

- `MusicPlaylist.getRandomFilename` shuffles each playlist like a music player: every track plays once in random
  order before any repeat, a new round never opens with the track that just ended, and it uses its own
  `SecureRandom` (Forge's shared random can be reseeded around matches, which kept battles on the same tracks).

## Booster pack opening

- Opening a booster from the Adventure inventory plays `EmeraldPackOpening` over the reward screen (hooks:
  `InventoryScene.openBooster` -> `request`, `RewardScene.loadRewards` -> `clear` / `startIfRequested`).
- Timed to follow the MTG Arena pack opening. The pack is the set's booster picture (picked like the reward
  screen does, downloaded if missing and swapped in when it arrives; a generated emerald foil pack meanwhile).
  It drops in and floats with sparks along its top edge; tap or wait 1 s -> the top sizzles and throws sparks ->
  golden burst, the pack splits down the middle and both halves fall away while the card stack rises, glowing ->
  cards are dealt face down from the stack, spinning into place (`RewardActor.computeTransform` honours actor
  rotation/scale) -> commons/uncommons turn over one by one; rares (gold glow) and mythics (orange glow), with
  flames licking up their top edge, wait for a tap and burst when turned. "Reveal All" turns the rest. Tapping
  skips the deal.

## Emote shop

- Adventure menu (start and pause): the "Emotes" button shares the Load row while a game is loaded and opens
  `EmeraldEmoteShop` (scene2d layer on StartScene's stage; Android back closes it). Tabs: Emotes, Sounds
  (still emotes 50, moving 150, sounds 100 gold; asks first), My Emotes (pick a sound for each owned
  emote, change or remove it any time).
- Ownership and pairs are saved in the Adventure save (`emeraldEmotes`, `emeraldEmoteSounds`,
  `emeraldEmotePairs`; hooks in `AdventurePlayer.save/load/clear`), so each character has its own.
- In a match, tapping your own picture opens your emotes (`EmeraldEmoteMatch`, hook in `VAvatar.tap`);
  while the game asks for a choice (targets etc.) the tap selects you as before. A joined online player
  can't see the host's prompt, so their list has a "Target myself" button. The emote pops up beside your
  picture (`MatchScreen.drawOverlay`) with its paired sound. The AI never emotes.
- Online duels: an emote travels as a tagged chat message (`\u00a7emerald-emote|nonce|emote|sound`);
  `OnlineChatScreen.addMessage` shows it over the opponent's picture and keeps it out of the chat.
- While any emote sound plays (yours, the opponent's or a shop preview) the music drops to 15%
  (`SoundSystem.setMusicDuck`) and comes back when the sounds finish.
- Art and sounds: card pack `res/emerald_emotes/` (`emotes/<id>.png` sprite sheets, `sounds/<id>.mp3`,
  `catalog.txt`). Rebuild with `forge-duel/tools/emotes.py` (GIFs/animated PNGs become sprite sheets of up
  to 40 frames at 160 px; sounds 128 kbps). Removing an emote from the catalog hides it even if owned.
- Shop music: `adventure/common/music/emerald_shop/` (Chillax, Duib, Pause 1-3), playlist `MusicPlaylist.SHOP`.
  Opening the shop shelves the menu's music, closing it resumes that track. SoundSystem keeps one shelf,
  so from the pause menu the world track restarts fresh when the game resumes.
- Shop background: `adventure/common/emerald_shop_background.mp4` (the arcade, 960x540, no audio) loops behind
  the shop via `EmeraldAdventureBackground.setOverride`; closing the shop goes back to the random menu videos.

## Rules for changing the mod

- Keep edits to official Forge files small; put new logic in new files
  (`AdventureDuel.java`, `DuelUpdate.java`), so moving to a newer Forge rarely conflicts.
- Custom cards or Adventure content added under `forge-gui/res/` ship in the Duel card pack.
- Both players should be on the same Emerald's Forge build for online duels.
- Update numbers (V.1, V.2, ...) are automatic: each published build is the previous release's
  `emerald-version.txt` + 1, written into the APK as `assets/emerald/version.txt` and shown at the
  bottom of the loading screen and in the update pop-up. Failed builds don't use up a number.

## App icon

- The emerald gem on white: adaptive icon (`res/mipmap-*/ic_launcher_foreground.png`, white
  `ic_launcher_background`, themed `ic_launcher_monochrome.png`) plus legacy `ic_launcher*.png`.

## Startup screen

- Android launch screen: `forge-gui-android/res/layout/main.xml` (emerald background
  `res/drawable-nodpi/emerald_splash_bg.jpg`, logo `res/drawable-nodpi/logo.png`).
- In-game startup (loading bar, Classic/Adventure picker, Adventure intro):
  `forge-gui-mobile/src/forge/screens/EmeraldSplash.java`, hooked into `SplashScreen`; images in
  `forge-gui-android/assets/emerald/` (`logo.png`, `splash_bg.jpg`). Builds without these
  images fall back to the normal Forge splash.
- Opening sound `forge-gui-android/assets/emerald/opening.mp3` plays once when the startup screen
  appears (Forge's music on/off and volume apply) and fades out over 2 s when it closes
  (`Forge.clearSplashScreen` -> `EmeraldSplash.onSplashClosed`).
- Classic/Adventure picker (`EmeraldMenu.java`): mana-symbol background `assets/emerald/menu_bg.jpg` and the
  looping menu song `menu.mp3`, which takes over from the opening sound; both fade out when a mode is picked.
  The logo there is animated by `EmeraldLogoFX` (entrance with flash, turning emerald/gold rays, breathing
  glow, gentle float, rising embers, gem pulse and glint, rim sparkles, and a shine sweep drawn by a small
  shader). The confetti video was removed in V.2.
- The menu background is animated (`EmeraldMenu.drawBackground`): slow camera drift and zoom, a mana wave
  that lights each symbol in its colour every 7 s (symbol positions in `SYMBOLS`, detected from
  menu_bg.jpg; regenerate them if the image changes), breathing glows, twinkling stars in the gaps
  (`STARS`), drifting violet/teal nebula light and a top/bottom vignette.
- Loading bar: `EmeraldLoadingBar` (dark glass track, emerald gradient fill with gloss and shimmer, glowing
  head throwing sparks, message left, percentage right). `SplashScreen.drawEmeraldBar` keeps easing
  `shownFraction` like Forge's own bar, because startup waits on `isBarSettled()`.
- Shared textures and additive blending: `EmeraldFX`.
- Classic Mode / Adventure Mode buttons are `EmeraldGlowButton` (forge.screens), a port of the Stars of
  Ruin scenario panels (`Source/ScenarioGlow.cs` in the RimWorld mod): Adventure = cyan Campaign
  (star field, flare bursts, shooting stars, halo, sweep, corner flares), Classic = violet Custom Star
  nebula (clouds, sparkles, turning star system). `FButton.isPressed()` was added for it.
- Pressing Classic Mode / Adventure Mode plays `assets/emerald/select.mp3` once (Forge's
  sound-effects on/off and volume apply).

## Player backgrounds (V.10)

- `EmeraldBackgrounds`: 254 moving backgrounds from `forge-gui/res/emerald_backgrounds/` (`sheets/<id>.jpg` JPEG
  sprite sheets, up to 48 frames at 12 fps, 256 px wide; `thumbs/<id>.jpg` stills for the Shop grid; `catalog.txt`).
  Rebuild with `forge-duel/tools/backgrounds.py <videos> forge-gui/res/emerald_backgrounds` (webm/mp4; empty files and
  "(1)" duplicates handled). Catalog order is unlock order.
- Each costs 5000 gold (`PRICE`), or comes free with Adventure fights won (`Goal.FIGHTS`): every 10 wins gives the next
  background not owned, in catalog order (`winGrants` counts how many wins have paid out, so buying one never wastes a
  free one). `EmeraldCosmetics.checkUnlocks` grants them with a HUD notification. Saved as `emeraldBackgrounds` /
  `emeraldBackground` / `emeraldBgWinGrants` (hooks in `AdventurePlayer.save/load/clear`).
- Shown behind the profile card (`EmeraldProfile.BackgroundDrawable`, cut to fill, under a dark veil) and behind the
  friend's card in duels (`EmeraldProfileOverlay`; the id is the 19th field of the card in the look message).
- Shop tab "Backgrounds" (tabs are two rows of 4 on tall screens): pages of 12 stills; tapping one opens a moving
  preview with Buy / Use. Android back closes the preview first.

## Card sleeves (V.10)

- `EmeraldSleeves`: 401 sleeves in `forge-gui/res/emerald_sleeves/` (`sleeves/<id>.png`, 360x500 with rounded corners,
  dark rim, inner line and sheen baked in; `catalog.txt`). Rebuild with
  `forge-duel/tools/sleeves.py forge-duel/sleeves_list.txt forge-gui/res/emerald_sleeves` (the list names each picture;
  sheets with several sleeves are split, `@x0,y0,x1,y1` crops). 250 gold each (`PRICE`); saved as `emeraldSleeves` /
  `emeraldSleeve`.
- Drawn as card backs through `MatchController.getPlayerSleeve` -> `EmeraldLook.sleeveFor`: my sleeve on my cards when an
  Adventure game is loaded (Classic keeps Forge's sleeves), the friend's in online duels (6th part of the look message).

## Menu backgrounds (V.12)

- The old 81 videos (`res/adventure/common/emerald_backgrounds/`) are gone. `EmeraldMenuBackgrounds` reads
  `res/adventure/common/emerald_menu_backgrounds/` (`videos/<id>.mp4` 960x540, 5 s, 24 fps, x264 crf 34, no sound;
  `thumbs/<id>.jpg`; `catalog.txt` "menubg|id|name|default|shop"). 12 free defaults, 105 Shop ones at 1000 gold (per save,
  `emeraldMenuBackgrounds`). Which are switched on is app-wide in `USER_DIR/emerald_menu_backgrounds.txt` (the start menu
  shows before a save loads); first run = all defaults on.
- `EmeraldAdventureBackground` shuffles the switched-on ones every 5 s (none on = the plain menu picture). Shop tab "Menus":
  on/off toggles and a full-screen preview (the shop hides; tap to return).

## Profile, gems and levels (V.13)

- `EmeraldAccount` keeps one profile per phone in `USER_DIR/emerald_account.dat`: username, gems, XP, wins,
  paid milestones and every Emerald item (the same keys the saves use). The first time it is made, the items in
  every `.sav` of the plane are merged in; after that each loaded save is merged (owned lists joined, counters
  at their highest, the profile's picks first, the newer daily quests).
- The Shop charges gems (`EmeraldAccount.spend`); prices are a tenth of the old gold ones. Trade gold in the
  Shop: 100 gold = 1 gem, no limit.
- Fights and online duels: win 10 gems / 100 XP, boss 25 / 300, loss 2 / 25. Daily quest 50 XP. Milestones at
  1, 10, 50, 100 wins and every 100 after. XP to the next level: 500 + 72 x (level - 1). Each level 20 gems;
  every 10th a player background, other 5ths a sleeve (5, 25, 45...) or a title (15, 35...).
- Username (`EmeraldAccountUi.askName`) is required on the Adventure menu before anything else, and becomes the
  match name (GUI player and `PLAYER_NAME`). The profile card sends the level as field 20 of the look.
- Sounds: Adventure/pause menu buttons play `assets/emerald/menu_ok.mp3` (`EmeraldGlass.menuSounds`), other
  buttons Forge's press, and the Shop's Buy button `assets/emerald/buy.mp3`.
