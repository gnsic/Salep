package com.salep.editor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.util.LruCache;
import android.widget.ImageView;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** One decoder, bounded queue and an 8 MiB cache shared by the strip and the project list. */
final class Thumbnails {
    private final Context context;
    private final HandlerThread thread = new HandlerThread("Thumbnail", Process.THREAD_PRIORITY_BACKGROUND);
    private final Handler main = new Handler(Looper.getMainLooper());
    private Handler worker;
    private final LruCache<String, Bitmap> frames = new LruCache<>(8 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getAllocationByteCount(); }
    };
    private final Map<String, Set<Runnable>> pending = new HashMap<>();
    private final Set<String> failed = new HashSet<>();
    private final Runnable release = this::closeReader;
    private MediaMetadataRetriever reader;
    private String source;
    private int generation;

    Thumbnails(Context ctx) {
        context = ctx.getApplicationContext();
    }

    Bitmap get(String uri, long ms, int px, Runnable redraw) {
        String key = uri + "|" + ms + "|" + px;
        Bitmap result = frames.get(key);
        if (result != null || failed.contains(uri)) return result;
        Set<Runnable> callbacks = pending.get(key);
        if (callbacks != null) {
            callbacks.add(redraw);
            return null;
        }
        if (pending.size() >= 24) return null;
        Set<Runnable> listeners = new HashSet<>();
        listeners.add(redraw);
        pending.put(key, listeners);
        if (worker == null) {
            thread.start();
            worker = new Handler(thread.getLooper());
        }
        int token = generation;
        worker.post(() -> {
            worker.removeCallbacks(release);
            Bitmap frame = decode(uri, ms, px);
            worker.postDelayed(release, 700);
            main.post(() -> {
                if (token != generation) return;
                pending.remove(key);
                if (frame != null) frames.put(key, frame);
                else failed.add(uri);
                for (Runnable callback : listeners) callback.run();
            });
        });
        return null;
    }

    // ScrollView only draws visible rows. Defer decoding until a cover reaches the screen.
    ImageView cover(Context owner, Project.Clip clip, int px) {
        return new ImageView(owner) {
            final Runnable redraw = this::invalidate;

            @Override protected void onDraw(Canvas canvas) {
                if (getDrawable() == null) {
                    Bitmap bitmap = get(clip.uri, clip.in, px, redraw);
                    if (bitmap != null) setImageBitmap(bitmap);
                }
                super.onDraw(canvas);
            }
        };
    }

    private Bitmap decode(String uri, long ms, int px) {
        try {
            if (ms < 0) return Photos.load(context, uri, px);
            if (!uri.equals(source)) {
                closeReader();
                reader = new MediaMetadataRetriever();
                reader.setDataSource(context, Uri.parse(uri));
                source = uri;
            }
            if (Build.VERSION.SDK_INT >= 27) {
                return reader.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, px, px);
            }
            Bitmap frame = reader.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (frame == null) return null;
            float scale = (float) px / Math.max(frame.getWidth(), frame.getHeight());
            return Bitmap.createScaledBitmap(frame, Math.max(1, Math.round(frame.getWidth() * scale)),
                    Math.max(1, Math.round(frame.getHeight() * scale)), true);
        } catch (java.io.IOException | RuntimeException ex) {
            closeReader();
            return null;
        }
    }

    private void closeReader() {
        if (reader != null) {
            try { reader.release(); } catch (Exception ignored) {}
            reader = null;
            source = null;
        }
    }

    void stop() {
        if (worker == null) return;
        generation++;
        pending.clear();
        failed.clear();
        worker.removeCallbacksAndMessages(null);
        worker.post(release);
    }

    void destroy() {
        stop();
        if (worker != null) thread.quitSafely();
        frames.evictAll();
    }
}
