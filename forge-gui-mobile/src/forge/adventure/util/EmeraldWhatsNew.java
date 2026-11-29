package forge.adventure.util;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.github.tommyettinger.textra.TypingLabel;
import forge.adventure.scene.RewardScene;
import forge.assets.DuelUpdate;
import forge.localinstance.properties.ForgeConstants;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Emerald's Forge "What's New" page on the Adventure menu: every version's changes, newest first, read from
 * assets/emerald/whats_new.txt inside the app (so it always matches the installed version). It opens by
 * itself once after an update; the last version seen is kept in emerald_whats_new_seen.txt in Forge's user folder.
 */
public final class EmeraldWhatsNew {
    private static final String FILE = "emerald/whats_new.txt";
    private static final String SEEN = "emerald_whats_new_seen.txt";
    private static Table open;
    private static boolean checkedThisRun;

    private EmeraldWhatsNew() { }

    /** Opens the page by itself the first time the menu shows after an update. */
    public static void showIfNew(final Stage stage) {
        if (checkedThisRun) {
            return;
        }
        checkedThisRun = true;
        final String version = DuelUpdate.emeraldVersion();
        if (version == null || version.isEmpty()) {
            return;
        }
        final File seen = new File(ForgeConstants.USER_DIR, SEEN);
        try {
            final String last = seen.exists() ? new String(Files.readAllBytes(seen.toPath()), StandardCharsets.UTF_8).trim() : "";
            if (version.equals(last)) {
                return;
            }
            Files.write(seen.toPath(), version.getBytes(StandardCharsets.UTF_8));
        } catch (final Exception e) {
            e.printStackTrace();
            return;
        }
        show(stage);
    }

    /** Opens the page over the menu. */
    public static void show(final Stage stage) {
        if (open != null) {
            return;
        }
        final boolean portrait = stage.getHeight() > stage.getWidth();
        final float panelW = stage.getWidth() - (portrait ? 10 : 60);
        final float panelH = stage.getHeight() - (portrait ? 16 : 20);

        final Table root = new Table();
        root.setFillParent(true);
        root.setTouchable(Touchable.enabled);
        root.setBackground(Controls.getSkin().newDrawable("white-pixel", new Color(0f, 0.02f, 0.03f, 0.55f)));
        root.addListener(new ClickListener()); //nothing behind gets taps

        final Table panel = new Table();
        panel.setBackground(Controls.getSkin().newDrawable("white-pixel", new Color(0.02f, 0.08f, 0.09f, 0.78f)));
        panel.pad(portrait ? 6 : 5);

        final Table top = new Table();
        final String version = DuelUpdate.emeraldVersion();
        top.add(label("[%120][#7CFFCB]What's New" + (version == null || version.isEmpty() ? "" : "  [%80][#A9C9BE]You have " + version)))
                .left().expandX();
        top.add(Controls.newTextButton("Close", EmeraldWhatsNew::close)).width(portrait ? 56 : 52).height(portrait ? 26 : 20);
        panel.add(top).width(panelW - 12).row();

        final Table content = new Table();
        content.top().left();
        final float textW = panelW - 34;
        boolean first = true;
        for (final String raw : readNotes().split("\n")) {
            final String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#") && !line.startsWith("##")) {
                continue;
            }
            if (line.startsWith("##")) {
                final String v = line.substring(2).trim();
                content.add(label((first ? "[%115][#FFD966]" : "[%110][#7CFFCB]") + v + (first ? "  [%80][#FFD966]newest" : "")))
                        .left().padTop(first ? 2 : 10).padBottom(2).row();
                first = false;
            } else {
                final String item = line.startsWith("- ") ? line.substring(2) : line;
                content.add(wrapped("[#E9FFF5]• " + item.replace("[", "[["), textW)).width(textW).left().padLeft(6).padBottom(3).row();
            }
        }

        final ScrollPane scroll = new ScrollPane(content, RewardScene.thinScrollBarStyle());
        scroll.setScrollingDisabled(true, false);
        scroll.setFadeScrollBars(false);
        panel.add(scroll).width(panelW - 10).height(panelH - (portrait ? 46 : 36)).padTop(4).row();
        root.add(panel).width(panelW).height(panelH);
        EmeraldGlass.apply(root);
        stage.addActor(root);
        stage.setScrollFocus(scroll);
        open = root;
    }

    public static boolean isOpen() {
        return open != null;
    }

    /** Closes the page. @return whether it was open */
    public static boolean close() {
        if (open == null) {
            return false;
        }
        open.remove();
        open = null;
        return true;
    }

    private static String readNotes() {
        try {
            final FileHandle f = Gdx.files.internal(FILE);
            if (f.exists()) {
                return f.readString("UTF-8");
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
        return "## " + DuelUpdate.emeraldVersion() + "\n- The update notes aren't in this build.";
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
