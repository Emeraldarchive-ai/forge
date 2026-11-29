package forge.interfaces;

/**
 * A muted, looping video decoded by the platform into an OpenGL texture (Emerald's Forge moving
 * backgrounds). On Android the texture is a GL_TEXTURE_EXTERNAL_OES texture fed by a SurfaceTexture;
 * draw it with a samplerExternalOES shader and the texture matrix. Every method except the listener
 * set-up must be called on the GL thread.
 */
public interface IVideoPlayer {
    /** Starts playing the video file (muted, looping). onNewFrame may be called from any thread. */
    boolean start(String path, Runnable onNewFrame);

    /** Latches the newest frame into the texture. Returns true once a frame is ready to draw. */
    boolean update();

    /** The GL texture name (GL_TEXTURE_EXTERNAL_OES). */
    int getTextureId();

    /** The 4x4 column-major texture-coordinate transform for the current frame. */
    float[] getTextureMatrix();

    int getVideoWidth();

    int getVideoHeight();

    /** True if the video could not be played (missing codec, bad file...). */
    boolean hasFailed();

    /** Stops playback and frees the player, surface and texture. */
    void dispose();
}
