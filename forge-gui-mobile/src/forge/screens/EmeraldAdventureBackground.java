package forge.screens;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.scenes.scene2d.Actor;

import forge.Forge;
import forge.interfaces.IVideoPlayer;
import forge.localinstance.properties.ForgeConstants;

/**
 * Emerald's Forge moving backgrounds for the Adventure start menu. A random video from
 * res/adventure/common/emerald_backgrounds/ plays muted and looping behind the buttons, filling the
 * screen; every 5 seconds it dips through black to another one. Videos are decoded by the platform
 * (IDeviceAdapter.createVideoPlayer, Android only) into an external OES texture drawn with a small shader.
 * Wherever that isn't available, or a video fails, the menu's normal background image stays.
 */
public final class EmeraldAdventureBackground {
    private static final String DIR = ForgeConstants.ADVENTURE_COMMON_DIR + "emerald_backgrounds" + File.separator;
    private static final float SWITCH_SECONDS = 5f;
    private static final float FADE_SECONDS = 0.6f;
    private static final int GL_TEXTURE_EXTERNAL_OES = 0x8D65;

    private static final String VERT = "attribute vec2 a_position;\n"
            + "attribute vec2 a_texCoord0;\n"
            + "uniform mat4 u_texMatrix;\n"
            + "varying vec2 v_tex;\n"
            + "void main() {\n"
            + "    v_tex = (u_texMatrix * vec4(a_texCoord0, 0.0, 1.0)).xy;\n"
            + "    gl_Position = vec4(a_position, 0.0, 1.0);\n"
            + "}";
    private static final String FRAG = "#extension GL_OES_EGL_image_external : require\n"
            + "#ifdef GL_ES\n"
            + "precision mediump float;\n"
            + "#endif\n"
            + "varying vec2 v_tex;\n"
            + "uniform samplerExternalOES u_texture;\n"
            + "uniform float u_alpha;\n"
            + "void main() {\n"
            + "    gl_FragColor = vec4(texture2D(u_texture, v_tex).rgb * u_alpha, 1.0);\n"
            + "}";

    private static final Random random = new Random();
    private static List<File> videos;
    private static File current;
    private static IVideoPlayer player;
    private static ShaderProgram shader;
    private static Mesh mesh;
    private static final float[] vertices = new float[16];
    private static Actor sceneBackground;
    private static boolean active, unsupported, everShown;
    private static float playing, sinceReady;
    private static boolean wasReady;
    private static int failures;
    private static File override; //one video shown on its own, looping (the emote shop's)

    private EmeraldAdventureBackground() { }

    /** The Adventure menu opened: start a video; sceneBackground is the menu's own image, hidden while a video shows. */
    public static void start(final Actor background) {
        sceneBackground = background;
        active = true;
        failures = 0;
        unsupported = false; //a video that failed once (a hiccup) must not switch videos off for good
        disposePlayer();
    }

    /** The Adventure menu closed. */
    public static void stop() {
        active = false;
        disposePlayer();
        showSceneBackground(true);
    }

    /**
     * Shows one video, looping, instead of the random ones (null goes back to them). The emote shop uses this.
     */
    public static void setOverride(final String path) {
        final File f = path == null ? null : new File(path);
        override = f != null && f.isFile() ? f : null;
        failures = 0;
        unsupported = false; //try again: the shop's arcade, or the menu's videos after it
        disposePlayer(); //the chosen video starts on the next frame
    }

    /** The app was paused: the GL context may be lost, so free the player; render() starts a new one on return. */
    public static void onPause() {
        disposePlayer();
    }

    /**
     * Draws the video full screen (call after clearing, before the stage draws).
     * @return true if the video took over the background
     */
    public static boolean render() {
        if (!active || unsupported) {
            return false;
        }
        if (player == null && !startNext()) {
            showSceneBackground(true);
            return false;
        }
        final float dt = Math.min(Gdx.graphics.getDeltaTime(), 0.1f);
        playing += dt;
        final boolean ready = player.update();
        if (player.hasFailed()) {
            disposePlayer();
            if (++failures >= 3) {
                unsupported = true;
                showSceneBackground(true);
                return false;
            }
            return everShown;
        }
        Gdx.graphics.requestRendering(); //keep the video moving
        if (!ready) {
            //still loading: black between videos once one has played, otherwise the normal background
            showSceneBackground(!everShown);
            return everShown;
        }
        if (!wasReady) {
            wasReady = true;
            sinceReady = 0f;
            playing = 0f;
        }
        sinceReady += dt;
        everShown = true;
        showSceneBackground(false);

        float alpha = Math.min(1f, sinceReady / FADE_SECONDS);
        if (override == null && videoCount() > 1) {
            if (playing >= SWITCH_SECONDS) {
                disposePlayer(); //the next one starts on the next frame
                return true;
            }
            if (playing > SWITCH_SECONDS - FADE_SECONDS) {
                alpha = Math.min(alpha, (SWITCH_SECONDS - playing) / FADE_SECONDS);
            }
        }
        if (!draw(alpha)) {
            unsupported = true;
            disposePlayer();
            showSceneBackground(true);
            return false;
        }
        return true;
    }

    private static int videoCount() {
        return videos == null ? 0 : videos.size();
    }

    private static boolean startNext() {
        if (videos == null) {
            videos = new ArrayList<>();
            final File[] files = new File(DIR).listFiles((dir, name) -> name.toLowerCase().endsWith(".mp4"));
            if (files != null) {
                for (final File f : files) {
                    videos.add(f);
                }
            }
        }
        File next = override;
        if (next == null && videos.isEmpty()) {
            unsupported = true;
            return false;
        }
        if (next == null) {
            next = videos.get(random.nextInt(videos.size()));
        }
        if (override == null && videos.size() > 1) {
            while (next.equals(current)) {
                next = videos.get(random.nextInt(videos.size()));
            }
        }
        final IVideoPlayer p = Forge.getDeviceAdapter().createVideoPlayer();
        if (p == null) {
            unsupported = true;
            return false;
        }
        current = next;
        player = p;
        playing = 0f;
        wasReady = false;
        if (!p.start(next.getAbsolutePath(), () -> {
            if (Gdx.graphics != null) {
                Gdx.graphics.requestRendering();
            }
        })) {
            failures++;
        }
        return true;
    }

    private static boolean draw(final float alpha) {
        if (shader == null) {
            final ShaderProgram s = new ShaderProgram(VERT, FRAG);
            if (!s.isCompiled()) {
                System.err.println("Emerald's Forge video shader: " + s.getLog());
                s.dispose();
                return false;
            }
            shader = s;
            mesh = new Mesh(false, 4, 0,
                    new VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"),
                    new VertexAttribute(VertexAttributes.Usage.TextureCoordinates, 2, "a_texCoord0"));
        }
        final int sw = Gdx.graphics.getBackBufferWidth(), sh = Gdx.graphics.getBackBufferHeight();
        final float vw = Math.max(1, player.getVideoWidth()), vh = Math.max(1, player.getVideoHeight());
        //fill the screen, cropping the video's sides or top and bottom to keep its shape
        float u0 = 0f, u1 = 1f, v0 = 0f, v1 = 1f;
        final float videoRatio = vw / vh, screenRatio = (float) sw / sh;
        if (videoRatio > screenRatio) {
            final float keep = screenRatio / videoRatio;
            u0 = (1f - keep) / 2f;
            u1 = 1f - u0;
        } else {
            final float keep = videoRatio / screenRatio;
            v0 = (1f - keep) / 2f;
            v1 = 1f - v0;
        }
        final float[] v = vertices;
        v[0] = -1f; v[1] = -1f; v[2] = u0; v[3] = v0;
        v[4] = 1f; v[5] = -1f; v[6] = u1; v[7] = v0;
        v[8] = 1f; v[9] = 1f; v[10] = u1; v[11] = v1;
        v[12] = -1f; v[13] = 1f; v[14] = u0; v[15] = v1;
        mesh.setVertices(v);

        Gdx.gl.glViewport(0, 0, sw, sh);
        Gdx.gl.glDisable(GL20.GL_BLEND);
        shader.bind();
        shader.setUniformMatrix4fv("u_texMatrix", player.getTextureMatrix(), 0, 16);
        shader.setUniformf("u_alpha", Math.max(0f, Math.min(1f, alpha)));
        Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
        Gdx.gl.glBindTexture(GL_TEXTURE_EXTERNAL_OES, player.getTextureId());
        shader.setUniformi("u_texture", 0);
        mesh.render(shader, GL20.GL_TRIANGLE_FAN);
        Gdx.gl.glBindTexture(GL_TEXTURE_EXTERNAL_OES, 0);
        return true;
    }

    private static void showSceneBackground(final boolean visible) {
        if (sceneBackground != null && sceneBackground.isVisible() != visible) {
            sceneBackground.setVisible(visible);
        }
    }

    private static void disposePlayer() {
        if (player != null) {
            try {
                player.dispose();
            } catch (final Exception e) {
                e.printStackTrace();
            }
            player = null;
        }
        wasReady = false;
    }
}
