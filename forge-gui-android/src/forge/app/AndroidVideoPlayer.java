package forge.app;

import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.view.Surface;

import forge.interfaces.IVideoPlayer;

/**
 * Emerald's Forge moving backgrounds on Android: MediaPlayer decodes the video (muted, looping) into a
 * SurfaceTexture backed by a GL_TEXTURE_EXTERNAL_OES texture, which the game draws with its own shader.
 */
public class AndroidVideoPlayer implements IVideoPlayer {
    private int textureId;
    private SurfaceTexture surfaceTexture;
    private Surface surface;
    private MediaPlayer player;
    private final float[] matrix = new float[16];
    private volatile boolean frameAvailable, failed;
    private volatile int width, height;
    private boolean ready;

    @Override
    public boolean start(final String path, final Runnable onNewFrame) {
        try {
            final int[] tex = new int[1];
            GLES20.glGenTextures(1, tex, 0);
            textureId = tex[0];
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0);

            surfaceTexture = new SurfaceTexture(textureId);
            surfaceTexture.setOnFrameAvailableListener(st -> {
                frameAvailable = true;
                if (onNewFrame != null) {
                    onNewFrame.run();
                }
            });
            surface = new Surface(surfaceTexture);

            player = new MediaPlayer();
            player.setDataSource(path);
            player.setSurface(surface);
            player.setLooping(true);
            player.setVolume(0f, 0f);
            player.setOnPreparedListener(mp -> {
                width = mp.getVideoWidth();
                height = mp.getVideoHeight();
                mp.start();
            });
            player.setOnErrorListener((mp, what, extra) -> {
                failed = true;
                return true;
            });
            player.prepareAsync();
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            failed = true;
            return false;
        }
    }

    @Override
    public boolean update() {
        if (surfaceTexture == null || failed) {
            return false;
        }
        if (frameAvailable) {
            frameAvailable = false;
            try {
                surfaceTexture.updateTexImage();
                surfaceTexture.getTransformMatrix(matrix);
                ready = true;
            } catch (Exception e) {
                e.printStackTrace();
                failed = true;
                return false;
            }
        }
        return ready;
    }

    @Override
    public int getTextureId() {
        return textureId;
    }

    @Override
    public float[] getTextureMatrix() {
        return matrix;
    }

    @Override
    public int getVideoWidth() {
        return width;
    }

    @Override
    public int getVideoHeight() {
        return height;
    }

    @Override
    public boolean hasFailed() {
        return failed;
    }

    @Override
    public void dispose() {
        try {
            if (player != null) {
                player.setOnErrorListener(null);
                player.release();
            }
        } catch (Exception ignored) {
            //already released
        }
        player = null;
        if (surface != null) {
            surface.release();
            surface = null;
        }
        if (surfaceTexture != null) {
            surfaceTexture.setOnFrameAvailableListener(null);
            surfaceTexture.release();
            surfaceTexture = null;
        }
        if (textureId != 0) {
            GLES20.glDeleteTextures(1, new int[] { textureId }, 0);
            textureId = 0;
        }
        ready = false;
    }
}
