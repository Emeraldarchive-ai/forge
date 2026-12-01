package forge.adventure.util;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;

import forge.localinstance.properties.ForgeConstants;

/**
 * Emerald's Forge store: product photos (booster packs, boxes, bundles) from TCGplayer's image server,
 * downloaded once in the background and kept in Forge's cache folder. {@link #get} returns null until the
 * picture is ready; the screen just draws again next frame.
 */
public final class EmeraldWebImages {
    private EmeraldWebImages() { }

    private static final Map<String, Texture> textures = new HashMap<>();
    private static final Set<String> pending = new HashSet<>();
    private static final Set<String> failed = new HashSet<>();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3, r -> {
        final Thread t = new Thread(r, "emerald-store-images");
        t.setDaemon(true);
        return t;
    });

    private static File dir() {
        final File d = new File(ForgeConstants.CACHE_DIR, "emerald_sealed");
        if (!d.isDirectory()) {
            d.mkdirs();
        }
        return d;
    }

    /** A bigger picture than TCGplayer's 200-pixel thumbnail when the server offers one. */
    private static String bigger(final String url) {
        return url.replace("_200w.jpg", "_in_1000x1000.jpg");
    }

    /** The picture for this URL, or null while it downloads (or when there is none). UI thread only. */
    public static Texture get(final String url) {
        if (url == null || url.isEmpty() || failed.contains(url)) {
            return null;
        }
        final Texture t = textures.get(url);
        if (t != null) {
            return t;
        }
        final File f = new File(dir(), Integer.toHexString(url.hashCode()) + ".jpg");
        if (f.isFile() && f.length() > 0) {
            try {
                final Texture tex = new Texture(Gdx.files.absolute(f.getPath()));
                tex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                textures.put(url, tex);
                return tex;
            } catch (final Exception e) {
                f.delete();
            }
        }
        if (pending.add(url)) {
            POOL.execute(() -> {
                boolean ok = download(bigger(url), f) || download(url, f);
                Gdx.app.postRunnable(() -> {
                    pending.remove(url);
                    if (!ok) {
                        failed.add(url);
                    }
                    Gdx.graphics.requestRendering();
                });
            });
        }
        return null;
    }

    private static boolean download(final String url, final File to) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", "EmeraldsForge/1.0");
            if (c.getResponseCode() != 200) {
                return false;
            }
            final File tmp = new File(to.getPath() + ".part");
            try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                final byte[] buf = new byte[1 << 14];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
            }
            return tmp.length() > 1000 && tmp.renameTo(to);
        } catch (final Exception e) {
            return false;
        } finally {
            if (c != null) {
                c.disconnect();
            }
        }
    }

    /** Frees the pictures (leaving the store). */
    public static void release() {
        for (final Texture t : textures.values()) {
            t.dispose();
        }
        textures.clear();
    }
}
