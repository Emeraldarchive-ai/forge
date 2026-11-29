package forge.assets;

import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;

import com.badlogic.gdx.files.FileHandle;
import com.google.common.collect.ImmutableList;

import forge.Forge;
import forge.gui.download.GuiDownloadZipService;
import forge.gui.util.SOptionPane;
import forge.util.FileUtil;

/**
 * Emerald's Forge updates.
 *
 * Emerald's Forge (internally "Forge Duel") is a personal build of Forge with Adventure Duel mode. Its app updates and its
 * card/resource pack come from the "duel-latest" release on the fork instead of
 * the official Forge downloads, so official Forge updates never replace it. Emerald's Forge moves
 * to a newer Forge only when its owner chooses to. See forge-duel/README.md.
 */
public final class DuelUpdate {
    public static final String RELEASE_URL = "https://github.com/Emeraldarchive-ai/forge/releases/download/duel-latest/";
    public static final String APK_FILE = "emeralds-forge.apk";
    public static final String ASSETS_URL = RELEASE_URL + "assets.zip";

    private static final String VERSION_FILE = "emerald/version.txt";
    private static String emeraldVersion;

    private DuelUpdate() { }

    /**
     * Emerald's Forge update number shown to players ("V.1", "V.2", ...), or null for builds
     * without one. The build workflow writes it into the APK (assets/emerald/version.txt),
     * counting up by one for every published update.
     */
    public static String emeraldVersion() {
        if (emeraldVersion == null) {
            try {
                final FileHandle f = com.badlogic.gdx.Gdx.files.internal(VERSION_FILE);
                emeraldVersion = f.exists() ? formatVersion(f.readString()) : "";
            } catch (final Exception e) {
                emeraldVersion = "";
            }
        }
        return emeraldVersion.isEmpty() ? null : emeraldVersion;
    }

    private static String formatVersion(final String number) {
        final String n = number == null ? "" : number.trim();
        return n.isEmpty() ? "" : "V." + n;
    }

    private static Boolean duelBuild;

    /**
     * True in Emerald's Forge. It is recognised by the Emerald files it carries inside the APK
     * (assets/emerald/...), because its Android version name is the plain Forge one
     * (e.g. "2.0.17-SNAPSHOT"): the "-duel" suffix in the pom is not applied by the build.
     */
    public static boolean isDuelBuild(final String versionString) {
        if (versionString != null && versionString.endsWith("-duel")) {
            return true;
        }
        if (duelBuild == null) {
            try {
                duelBuild = com.badlogic.gdx.Gdx.files.internal(VERSION_FILE).exists()
                        || com.badlogic.gdx.Gdx.files.internal("emerald/logo.png").exists();
            } catch (final Exception e) {
                duelBuild = false;
            }
        }
        return duelBuild;
    }

    /**
     * Key saved in version.txt once the resource pack is downloaded. It includes the build
     * date so that every new Emerald's Forge build fetches its own matching card pack, even when
     * two builds share a version name.
     */
    public static String assetsKey(final String versionString, final FileHandle buildTxt) {
        if (buildTxt == null || !buildTxt.exists()) {
            return versionString;
        }
        return versionString + " " + buildTxt.readString().trim();
    }

    /**
     * Offers the newest Emerald's Forge build if it is newer than this one.
     * @return true if the app is closing to install the update.
     */
    public static boolean checkForAppUpdate(final FileHandle buildTxt) {
        try {
            if (buildTxt == null || !buildTxt.exists()) {
                return false;
            }
            final SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
            final Date installed = format.parse(buildTxt.readString().trim());
            final String latestText = FileUtil.readFileToString(new URL(RELEASE_URL + "build.txt"));
            if (latestText == null || latestText.trim().isEmpty()) {
                return false;
            }
            final Date latest = format.parse(latestText.trim());
            if (!latest.after(installed)) {
                return false;
            }

            Forge.getSplashScreen().prepareForDialogs();
            final String latestVersion = formatVersion(FileUtil.readFileToString(new URL(RELEASE_URL + "emerald-version.txt")));
            final String installedVersion = emeraldVersion();
            String message;
            if (!latestVersion.isEmpty() && installedVersion != null) {
                message = "Emerald's Forge " + latestVersion + " is available.\n"
                        + "You have " + installedVersion + ".\n";
            } else {
                message = "A new version of Emerald's Forge is available.\n(built " + latestText.trim() + ")\n"
                        + "You have the build from " + buildTxt.readString().trim() + ".\n";
            }
            message += "Your saves are kept.\n"
                    + "Would you like to update now?";
            if (!Forge.getDeviceAdapter().isConnectedToWifi()) {
                message += " If so, you may want to connect to wifi first.";
            }
            if (!SOptionPane.showConfirmDialog(message, "Emerald's Forge Update", "Update Now", "Update Later", true, true)) {
                return false;
            }
            final String installer = new GuiDownloadZipService("", "update", RELEASE_URL + APK_FILE,
                    Forge.getDeviceAdapter().getDownloadsDir(), null, Forge.getSplashScreen().getProgressBar()).download(APK_FILE);
            if (installer != null && Forge.getDeviceAdapter().openFile(installer)) {
                Forge.isMobileAdventureMode = Forge.advStartup;
                Forge.exitAnimation(false);
                return true;
            }
            if (installer != null) {
                SOptionPane.showOptionDialog("The update was downloaded but couldn't be opened.\n"
                        + "You can install it from your Downloads folder (" + APK_FILE + ").\n"
                        + "Press OK to continue without it.", "Update Not Opened", null, ImmutableList.of("Ok"));
                return false;
            }
            SOptionPane.showOptionDialog("Could not download the Emerald's Forge update. Press OK to continue without it.",
                    "Update Failed", null, ImmutableList.of("Ok"));
        } catch (final Exception e) {
            e.printStackTrace();
        }
        return false;
    }
}
