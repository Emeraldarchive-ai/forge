# Forge Duel

A personal Android build of Forge with **Adventure Duel**: online duels with your Adventure decks
that pay Adventure coins (winner 500, loser 100). Installs next to official Forge as
"Forge Duel" (package `forge.app.duel`).

## How updates work

- The `adventure-duel` branch holds **only the Duel changes** on top of the official Forge
  commit in `forge-duel/UPSTREAM_BASE`.
- `.github/workflows/build-duel-apk.yml` runs daily, on every push to `adventure-duel`, and by hand
  from the Actions tab. It takes the **latest official Forge** (`Card-Forge/forge` master), applies
  the Duel changes on top (3-way), builds the APK and a matching card pack, and publishes them to
  the `duel-latest` release (`forge-duel.apk`, `assets.zip`, `build.txt`, `source.txt`).
  It skips publishing when neither Forge nor the Duel changes moved.
- Official Forge is never pushed into `adventure-duel`, so official updates can't overwrite
  Duel changes. If an official change touches the same lines as a Duel change, the build fails
  and the previous release stays up.
- The app (`forge-gui-mobile/src/forge/assets/DuelUpdate.java`, hooked into `AssetsDownloader`)
  checks `duel-latest/build.txt` at startup instead of official Forge, offers the new APK, and
  downloads the matching `assets.zip` card pack. Every build is signed with the same key
  (uber-apk-signer's built-in debug key), so updates install over the old app and keep its data.

## Rules for changing the mod

- Keep edits to official Forge files small; put new logic in new files
  (`AdventureDuel.java`, `DuelUpdate.java`). Small edits rarely conflict with Forge updates.
- When a build fails on a conflict: rebase the Duel commits onto the latest official master,
  resolve, set `forge-duel/UPSTREAM_BASE` to that master commit, push.
- Custom cards or Adventure content added under `forge-gui/res/` ship in the Duel card pack.
