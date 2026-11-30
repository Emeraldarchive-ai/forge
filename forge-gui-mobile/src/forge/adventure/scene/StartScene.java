package forge.adventure.scene;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Timer;
import com.github.tommyettinger.textra.TextraButton;
import com.github.tommyettinger.textra.TextraLabel;
import com.github.tommyettinger.textra.TypingLabel;
import forge.Forge;
import forge.adventure.stage.GameHUD;
import forge.adventure.stage.GameStage;
import forge.adventure.stage.MapStage;
import forge.adventure.util.AdventureBackgroundDownloader;
import forge.adventure.util.AdventureDuel;
import forge.adventure.util.Config;
import forge.adventure.util.Controls;
import forge.adventure.world.WorldSave;
import forge.assets.FSkinTexture;
import forge.gui.GuiBase;
import forge.localinstance.properties.ForgeConstants;
import forge.localinstance.properties.ForgeProfileProperties;
import forge.screens.TransitionScreen;
import forge.sound.SoundSystem;
import forge.util.ZipUtil;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * First scene after the splash screen
 */
public class StartScene extends UIScene {
    private static StartScene object;
    Dialog exitDialog, backupDialog, zipDialog, unzipDialog;
    TextraButton saveButton, resumeButton, continueButton, duelButton, loadButton, emotesButton;
    private float loadFullWidth;
    TypingLabel version = Controls.newTypingLabel("{GRADIENT}[%80]v." + Forge.getDeviceAdapter().getVersionString() + "{ENDGRADIENT}");


    public StartScene() {
        super(Forge.isLandscapeMode() ? "ui/start_menu.json" : "ui/start_menu_portrait.json");
        ui.onButtonPress("Start", StartScene.this::NewGame);
        ui.onButtonPress("Start+", this::NewGamePlus);
        ui.onButtonPress("Load", StartScene.this::Load);
        ui.onButtonPress("Save", StartScene.this::Save);
        ui.onButtonPress("Resume", StartScene.this::Resume);
        ui.onButtonPress("Continue", StartScene.this::Continue);
        ui.onButtonPress("Settings", StartScene.this::settings);
        ui.onButtonPress("Backup", StartScene.this::backup);
        ui.onButtonPress("Exit", StartScene.this::Exit);
        ui.onButtonPress("Switch", StartScene.this::switchToClassic);


        saveButton = ui.findActor("Save");
        resumeButton = ui.findActor("Resume");
        continueButton = ui.findActor("Continue");

        saveButton.setVisible(false);
        resumeButton.setVisible(false);

        // Adventure Duel: shares the Save button's row (left half Save, right half Duel)
        duelButton = Controls.newTextButton("Duel", this::duelFriend);
        float halfWidth = (saveButton.getWidth() - 4) / 2f;
        duelButton.setBounds(saveButton.getX() + halfWidth + 4, saveButton.getY(), halfWidth, saveButton.getHeight());
        saveButton.setWidth(halfWidth);
        duelButton.setVisible(false);
        ui.addActor(duelButton);

        //Emerald's Forge: the Shop (emotes, sounds, titles, frames) shares the Load button's row while a game is loaded
        loadButton = ui.findActor("Load");
        loadFullWidth = loadButton.getWidth();
        emotesButton = Controls.newTextButton("Shop", this::emoteShop);
        float loadHalf = (loadFullWidth - 4) / 2f;
        emotesButton.setBounds(loadButton.getX() + loadHalf + 4, loadButton.getY(), loadHalf, loadButton.getHeight());
        emotesButton.setVisible(false);
        ui.addActor(emotesButton);

        //Emerald's Forge: one Extras button opens What's New, Daily and Collection. Landscape has room in the
        //top-right corner; in portrait the buttons span the whole width, so it shares the Classic button's row.
        TextraButton extras = Controls.newTextButton("Extras", this::showExtras);
        if (ui.getHeight() > ui.getWidth()) {
            com.badlogic.gdx.scenes.scene2d.Actor classic = ui.findActor("Switch");
            float half = (classic.getWidth() - 4) / 2f;
            classic.setWidth(half);
            extras.setBounds(classic.getX() + half + 4, classic.getY(), half, classic.getHeight());
        } else {
            extras.setBounds(ui.getWidth() - 90, ui.getHeight() - 28, 84, 22);
        }
        ui.addActor(extras);
        version.setHeight(5);
        version.skipToTheEnd();
        ui.addActor(version);
    }

    public static StartScene instance() {
        if (object == null)
            object = new StartScene();
        return object;
    }

    public boolean NewGame() {
        Forge.switchScene(NewGameScene.instance());
        return true;
    }

    public boolean Save() {
        if (TileMapScene.instance().currentMap().isInMap()) {
            Dialog noSave = createGenericDialog("", Forge.getLocalizer().getMessage("lblGameNotSaved"), Forge.getLocalizer().getMessage("lblOK"),null, null, null);
            showDialog(noSave);
        } else {
            SaveLoadScene.instance().setMode(SaveLoadScene.Modes.Save);
            Forge.switchScene(SaveLoadScene.instance());
        }
        return true;
    }

    public boolean duelFriend() {
        if (TileMapScene.instance().currentMap().isInMap()) {
            showDialog(createGenericDialog("", "Leave the town or dungeon before starting a duel.",
                    Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null));
            return true;
        }
        String error = AdventureDuel.start();
        if (error != null) {
            showDialog(createGenericDialog("", error, Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null));
        } else {
            SoundSystem.instance.stopBackgroundMusic();
        }
        return true;
    }

    private com.badlogic.gdx.scenes.scene2d.ui.Table extrasMenu;
    private boolean menuShown = true;

    /** Emerald's Forge: the Extras list (What's New, Daily, Collection), over the menu. */
    private boolean showExtras() {
        closeEmeraldPages();
        com.badlogic.gdx.scenes.scene2d.ui.Table root = new com.badlogic.gdx.scenes.scene2d.ui.Table();
        root.setFillParent(true);
        root.setTouchable(com.badlogic.gdx.scenes.scene2d.Touchable.enabled);
        root.setBackground(Controls.getSkin().newDrawable("white-pixel", new com.badlogic.gdx.graphics.Color(0f, 0.02f, 0.03f, 0.55f)));
        root.addListener(new com.badlogic.gdx.scenes.scene2d.utils.ClickListener() {
            @Override
            public void clicked(com.badlogic.gdx.scenes.scene2d.InputEvent event, float x, float y) {
                if (event.getTarget() == root) {
                    closeEmeraldPages(); //tap outside the list
                }
            }
        });
        com.badlogic.gdx.scenes.scene2d.ui.Table list = new com.badlogic.gdx.scenes.scene2d.ui.Table();
        list.setBackground(Controls.getSkin().newDrawable("white-pixel", new com.badlogic.gdx.graphics.Color(0.02f, 0.08f, 0.09f, 0.85f)));
        list.pad(8);
        boolean portrait = stage.getHeight() > stage.getWidth();
        float w = portrait ? 200 : 160, h = portrait ? 40 : 26;
        list.add(Controls.newTextraLabel("[%120][#7CFFCB]Extras")).padBottom(6).row();
        list.add(Controls.newTextButton("What's New?", () -> {
            closeEmeraldPages();
            forge.adventure.util.EmeraldWhatsNew.show(stage);
        })).width(w).height(h).pad(3).row();
        list.add(Controls.newTextButton("Daily", () -> {
            closeEmeraldPages();
            forge.adventure.util.EmeraldDaily.showPage(this, stage);
        })).width(w).height(h).pad(3).row();
        list.add(Controls.newTextButton("Collection", () -> {
            closeEmeraldPages();
            forge.adventure.util.EmeraldCollection.show(this, stage);
        })).width(w).height(h).pad(3).row();
        list.add(Controls.newTextButton("Profile", () -> {
            closeEmeraldPages();
            if (!forge.adventure.util.EmeraldEmotes.hasPlayer()) {
                showDialog(createGenericDialog("", "Load an Adventure game to see your profile card.",
                        Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null));
                return;
            }
            forge.adventure.util.EmeraldProfile.show(stage);
        })).width(w).height(h).pad(3).row();
        list.add(Controls.newTextButton("Close", this::closeEmeraldPages)).width(w).height(h).pad(3).padTop(8).row();
        root.add(list);
        forge.adventure.util.EmeraldGlass.apply(root);
        stage.addActor(root);
        extrasMenu = root;
        return true;
    }

    /** Emerald's Forge: closes any of the mod's pages that are open over the menu. */
    private boolean closeEmeraldPages() {
        boolean any = false;
        if (extrasMenu != null) {
            extrasMenu.remove();
            extrasMenu = null;
            any = true;
        }
        any |= forge.adventure.util.EmeraldEmoteShop.close();
        any |= forge.adventure.util.EmeraldWhatsNew.close();
        any |= forge.adventure.util.EmeraldDaily.closePage();
        any |= forge.adventure.util.EmeraldCollection.close();
        any |= forge.adventure.util.EmeraldProfile.close();
        return any;
    }

    /** Emerald's Forge: opens the What's New page. */
    public boolean whatsNew() {
        closeEmeraldPages();
        forge.adventure.util.EmeraldWhatsNew.show(stage);
        return true;
    }

    /** Emerald's Forge: opens the emote shop. */
    public boolean emoteShop() {
        closeEmeraldPages();
        forge.adventure.util.EmeraldEmoteShop.show(this, stage);
        return true;
    }

    @Override
    public boolean back() {
        if (forge.adventure.util.EmeraldCollection.back(stage) || closeEmeraldPages()) {
            return true;
        }
        return super.back();
    }

    public boolean Load() {
        SaveLoadScene.instance().setMode(SaveLoadScene.Modes.Load);
        Forge.switchScene(SaveLoadScene.instance());
        return true;
    }

    public boolean Resume() {
        if (MapStage.getInstance().isInMap())
            Forge.switchScene(TileMapScene.instance());
        else
            Forge.switchScene(GameScene.instance());
        GameHUD.getInstance().getTouchpad().setVisible(false);
        return true;
    }

    boolean loaded = false;

    public boolean Continue() {
        final String lastActiveSave = Config.instance().getSettingData().lastActiveSave;

        if (WorldSave.isSafeFile(lastActiveSave)) {
            if (loaded)
                return true;
            loaded = true;
            try {
                Forge.setTransitionScreen(new TransitionScreen(() -> {
                    loaded = false;
                    if (WorldSave.load(WorldSave.filenameToSlot(lastActiveSave))) {
                        SoundSystem.instance.changeBackgroundTrack();
                        Forge.switchScene(GameScene.instance());
                    } else {
                        Forge.clearTransitionScreen();
                    }
                }, null, false, true, Forge.getLocalizer().getMessage("lblLoadingWorld")));
            } catch (Exception e) {
                loaded = false;
                Forge.clearTransitionScreen();
            }
        }

        return true;
    }

    public boolean settings() {
        Forge.switchScene(SettingsScene.instance());
        return true;
    }

    public boolean backup() {
        if (Forge.getDeviceAdapter().needFileAccess()) {
            Forge.getDeviceAdapter().requestFileAcces();
            return true;
        }
        if (backupDialog == null) {
            backupDialog = createGenericDialog(Forge.getLocalizer().getMessage("lblData"),
                null, Forge.getLocalizer().getMessage("lblBackup"),
                Forge.getLocalizer().getMessage("lblRestore"),
                    () -> {
                        removeDialog();
                        Timer.schedule(new Timer.Task() {
                            @Override
                            public void run() {
                                generateBackup();
                            }
                        }, 0.2f);
                    },
                    () -> {
                        removeDialog();
                        Timer.schedule(new Timer.Task() {
                            @Override
                            public void run() {
                                restoreBackup();
                            }
                        }, 0.2f);
                    }, true, Forge.getLocalizer().getMessage("lblCancel"), false);
        }
        showDialog(backupDialog);
        return true;
    }
    private final SelectBox<String> backupSelectBox = Controls.newComboBox();
    private final Array<String> fileNames = new Array<>();
    private final String prefixPattern = ZipUtil.backupAdvFile.replace(".adv", "");
    private final Pattern strictBackupRegex = Pattern.compile("^" + Pattern.quote(prefixPattern) + "_\\d{6}_\\d{6}\\.adv$");
    public boolean generateBackup() {
        try {
            File source = new FileHandle(ForgeProfileProperties.getUserDir() + "/adventure").file();
            File targetDir = new FileHandle(Forge.getDeviceAdapter().getDownloadsDir()).file();

            String timestampedFileName = ZipUtil.newAdvBackupName();
            File targetFile = new File(targetDir, timestampedFileName);

            ZipUtil.zip(source, targetDir, timestampedFileName);

            if (targetFile.exists() && ZipUtil.isValidZip(targetFile)) {
                zipDialog = createGenericDialog("",
                    Forge.getLocalizer().getMessage("lblSaveLocation") + "\n" + targetFile.getAbsolutePath(),
                    Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null);
            } else {
                throw new IOException("Backup verification failed. The generated file is corrupted.");
            }
        } catch (IOException e) {
            zipDialog = createGenericDialog("",
                Forge.getLocalizer().getMessage("lblErrorSavingFile") + "\n\n" + e.getMessage(),
                Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null);
        } finally {
            showDialog(zipDialog);
        }
        return true;
    }
    public void showVersionBackupResult(boolean backedUp) {
        TextraLabel message = Controls.newTextraLabel(Forge.getLocalizer().getMessage(backedUp ? "lblVersionBackupDone" : "lblVersionBackupFailed"));
        message.setWrap(true);
        Dialog dialog = createGenericDialog("", null, Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null);
        dialog.getContentTable().add(message).width(Forge.isLandscapeMode() ? 250f : 150f);
        showDialog(dialog);
    }
    public boolean restoreBackup() {
        File downloadDir = new FileHandle(Forge.getDeviceAdapter().getDownloadsDir()).file();

        List<File> files = new ArrayList<>();
        for (File dir : new File[] {downloadDir, new File(ForgeConstants.USER_ADVENTURE_BACKUP_DIR)}) {
            File[] found = dir.listFiles((d, name) -> strictBackupRegex.matcher(name).matches());
            if (found != null)
                files.addAll(Arrays.asList(found));
        }

        if (files.isEmpty()) {
            zipDialog = createGenericDialog("",
                Forge.getLocalizer().getMessageorUseDefault("lblNoBackupsFound", "No backups found!"),
                Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null);
            showDialog(zipDialog);
            return false;
        }

        files.sort((f1, f2) -> Long.compare(f2.lastModified(), f1.lastModified()));

        fileNames.clear();
        for (File file : files) {
            fileNames.add(file.getName());
        }
        backupSelectBox.clearItems();
        backupSelectBox.setItems(fileNames);

        unzipDialog = createGenericDialog("",
            Forge.getLocalizer().getMessage("lblDoYouWantToRestoreBackup"),
            Forge.getLocalizer().getMessage("lblYes"), Forge.getLocalizer().getMessage("lblNo"),
            () -> {
                File source = files.get(backupSelectBox.getSelectedIndex());
                File target = new FileHandle(ForgeProfileProperties.getUserDir() + "/adventure").file().getParentFile();
                removeDialog();

                if (!ZipUtil.isValidZip(source)) {
                    zipDialog = createGenericDialog("",
                        Forge.getLocalizer().getMessageorUseDefault("lblCorruptedBackupError", "Corrupted Backup!"),
                        Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null);
                    showDialog(zipDialog);
                    return;
                }

                Timer.schedule(new Timer.Task() {
                    @Override
                    public void run() {
                        try {
                            extract(source, target);
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    }
                }, 0.1f);
            },
            this::removeDialog, false, "", true
        );

        unzipDialog.getContentTable().row();
        unzipDialog.getContentTable().add(backupSelectBox).width(150).pad(5).center();
        unzipDialog.pack();

        showDialog(unzipDialog);
        return true;
    }
    public boolean extract(File source, File target) {
        String title = "", val = "";
        //boolean isError = false;

        try {
            val = Forge.getLocalizer().getMessage("lblFiles") + ":\n" + ZipUtil.unzip(source, target);
        } catch (IOException e) {
            title = Forge.getLocalizer().getMessage("lblError");
            val = e.getMessage();
            //isError = true;
        } finally {
            Config.instance().getSettingData().lastActiveSave = null;
            Config.instance().saveSettings();

            TextraLabel messageLabel = Controls.newTextraLabel(val);
            messageLabel.setWrap(true);

            ScrollPane scrollPane = new ScrollPane(messageLabel);
            scrollPane.setFadeScrollBars(false);

            var resultsDialog = createGenericDialog(title, "",
                Forge.getLocalizer().getMessage("lblOK"), null, () -> {
                    messageLabel.remove();
                    scrollPane.remove();
                    removeDialog();
                }, null);

            //resultsDialog.getContentTable().row().pad(10);

            float dialogWidth = Forge.isLandscapeMode() ? 150f : 100f;
            float dialogHeight = Forge.isLandscapeMode() ? 100f : 150f;

            resultsDialog.getContentTable().add(scrollPane).width(dialogWidth).height(dialogHeight).expand().fill();
            resultsDialog.pack();

            showDialog(resultsDialog);
        }
        return true;
    }

    public boolean Exit() {
        if (exitDialog == null) {
            exitDialog = createGenericDialog(Forge.getLocalizer().getMessage("lblExitForge"),
                    Forge.getLocalizer().getMessage("lblAreYouSureYouWishExitForge"), Forge.getLocalizer().getMessage("lblOK"),
                    Forge.getLocalizer().getMessage("lblAbort"), () -> {
                        Forge.exit(true);
                        removeDialog();
                    }, this::removeDialog);
        }
        showDialog(exitDialog);
        return true;
    }

    public void switchToClassic() {
        SoundSystem.instance.stopBackgroundMusic();
        Forge.switchToClassic();
    }

    public void updateResumeContinue() {
        boolean hasResumeButton = WorldSave.getCurrentSave().getWorld().getData() != null;
        resumeButton.setVisible(hasResumeButton);

        // Continue button mutually exclusive with resume button
        if (Config.instance().getSettingData().lastActiveSave != null && !hasResumeButton) {
            continueButton.setVisible(true);
            if (!Forge.isLandscapeMode()) {
                continueButton.setX(resumeButton.getX());
                continueButton.setY(resumeButton.getY());
            }
        } else {
            continueButton.setVisible(false);
        }
    }

    private boolean glassApplied;

    @Override
    public boolean leave() {
        forge.screens.EmeraldAdventureBackground.stop();
        closeEmeraldPages();
        return super.leave();
    }

    @Override
    public void render() {
        //Emerald's Forge: the menu's buttons hide while one of the mod's pages is open over it, so they don't
        //show through (the first element, the menu's picture, stays)
        boolean pageOpen = extrasMenu != null || forge.adventure.util.EmeraldEmoteShop.isOpen()
                || forge.adventure.util.EmeraldWhatsNew.isOpen() || forge.adventure.util.EmeraldDaily.isPageOpen()
                || forge.adventure.util.EmeraldCollection.isOpen() || forge.adventure.util.EmeraldProfile.isOpen();
        if (pageOpen == menuShown) {
            menuShown = !pageOpen;
            for (int i = 1; i < ui.getChildren().size; i++) {
                ui.getChildren().get(i).getColor().a = pageOpen ? 0f : 1f;
                ui.getChildren().get(i).setTouchable(pageOpen ? com.badlogic.gdx.scenes.scene2d.Touchable.disabled
                        : com.badlogic.gdx.scenes.scene2d.Touchable.enabled);
            }
        }
        //Emerald's Forge: draw the moving background behind the menu, then the menu itself
        Gdx.gl.glClearColor(0, 0, 0, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        if (forge.screens.EmeraldAdventureBackground.render()) {
            stage.draw();
            return;
        }
        super.render();
    }

    @Override
    public void enter() {
        // a new game or load starts from the overworld, so a dungeon's lift ends here
        Config.instance().setPlaceIgnoresExcludedSets(false);
        if (AdventureDuel.isActive()) {
            AdventureDuel.end(); // back in Adventure: any duel session is over
        }
        boolean hasSaveButton = WorldSave.getCurrentSave().getWorld().getData() != null;
        if (hasSaveButton) {
            TileMapScene scene = TileMapScene.instance();
            hasSaveButton = !scene.currentMap().isInMap() || scene.isAutoHealLocation();
        }
        saveButton.setVisible(hasSaveButton);
        saveButton.setDisabled(TileMapScene.instance().currentMap().isInMap());
        duelButton.setVisible(hasSaveButton);
        duelButton.setDisabled(TileMapScene.instance().currentMap().isInMap());
        boolean showEmotes = WorldSave.getCurrentSave().getWorld().getData() != null && forge.adventure.util.Current.player() != null;
        emotesButton.setVisible(showEmotes);
        loadButton.setWidth(showEmotes ? (loadFullWidth - 4) / 2f : loadFullWidth);
        updateResumeContinue();

        FSkinTexture.invalidateAdventureTextures();
        GuiBase.setAdventureDirectory(Config.instance().getPrefix());
        GuiBase.setAdventureCacheDirectory(Config.instance().getCachePrefix());
        AdventureBackgroundDownloader.start();

        if (Forge.createNewAdventureMap) {
            this.NewGame();
            GameStage.maximumScrollDistance = 4f;
        }

        super.enter();
        //Emerald's Forge: a moving background replaces the menu's picture (its first element) while a video plays
        com.badlogic.gdx.scenes.scene2d.Actor background = ui.getChildren().size > 0 ? ui.getChildren().first() : null;
        forge.screens.EmeraldAdventureBackground.start(background instanceof com.badlogic.gdx.scenes.scene2d.ui.Image ? background : null);
        if (!glassApplied) { //Emerald's Forge: see-through glass buttons over the moving backgrounds
            glassApplied = true;
            forge.adventure.util.EmeraldGlass.apply(ui);
        }
        forge.adventure.util.EmeraldWhatsNew.showIfNew(stage); //Emerald's Forge: opens by itself once after each update
        if (Config.instance().takeExcludedSetsNotice())
            showDialog(createGenericDialog(Forge.getLocalizer().getMessage("lblExcludedSets"),
                    Forge.getLocalizer().getMessage("lblPlaneIgnoresExcludedSets"), Forge.getLocalizer().getMessage("lblOK"),
                    null, this::removeDialog, null, false, "", true));
    }

    private void NewGamePlus() {
        SaveLoadScene.instance().setMode(SaveLoadScene.Modes.NewGamePlus);
        Forge.switchScene(SaveLoadScene.instance());
    }
}
