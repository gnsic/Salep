package com.salep.editor;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.Log;
import android.util.SparseArray;
import android.util.SparseIntArray;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;

/** Decode only active media rows. Still images and text are drawn above the native video surfaces. */
final class LayerPreview extends FrameLayout {
    private final Editor editor;
    private final SparseIntArray[] active = {
            new SparseIntArray(), new SparseIntArray(), new SparseIntArray(), new SparseIntArray()
    };
    private final SparseArray<Slot> videos = new SparseArray<>(), sounds = new SparseArray<>();
    private final SparseArray<Graphic> photos = new SparseArray<>(), texts = new SparseArray<>();
    private final Runnable ready = this::invalidate;
    private final Runnable warmSounds = this::prepareAudio;
    private long validFrom, validTo;
    private Project playingProject;
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect target = new Rect();
    private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int slop;
    private int touching = -1;
    private float downX, downY, pinch;
    private int initialX, initialY, initialSize;
    private boolean dragging;

    LayerPreview(Editor editor) {
        super(editor.context);
        this.editor = editor;
        slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(editor.dp(2));
        border.setColor(Ui.ACCENT);
    }

    // Prepare the sounds under the playhead after a short idle period or immediately on Play.
    void prepareAudio() {
        removeCallbacks(warmSounds);
        if (active[Project.SOUND].size() == 0) return;
        Project p = editor.display();
        long duration = p.duration();
        syncPlayers(sounds, true);
        updatePlayers(sounds, p, Math.min(p.cursor, duration - 1), duration, false);
    }

    void sync(boolean playing) {
        Project p = editor.display();
        long duration = p.duration();
        long at = Math.min(p.cursor, duration - 1);
        if (playing && p == playingProject && at >= validFrom && at < validTo) {
            // Between edit boundaries only moving media and fades need clock updates.
            updatePlayers(videos, p, at, duration, true);
            updatePlayers(sounds, p, at, duration, true);
            return;
        }
        playingProject = playing ? p : null;
        validFrom = at;
        validTo = duration;
        for (SparseIntArray rows : active) rows.clear();
        for (int i = 0; i < p.layers.size(); i++) {
            Project.Layer l = p.layers.get(i);
            if (l.hidden || l.start >= duration || at >= l.end()
                    || (l.kind == Project.SOUND && l.clip.volume == 0)) continue;
            if (at < l.start) {
                if (!playing) continue;
                long warm = l.start - (l.kind == Project.TEXT ? 0 : 300);
                validTo = Math.min(validTo, at < warm ? warm : l.start);
                if (at < warm) continue;
                if (l.kind == Project.PHOTO) {
                    editor.host.thumbnails.get(l.clip.uri, -1, imageSize(l), ready);
                    continue;
                }
            } else validTo = Math.min(validTo, l.end());
            SparseIntArray rows = active[l.kind];
            int previous = rows.get(l.lane, -1);
            if (previous < 0 || l.start < p.layers.get(previous).start) rows.put(l.lane, i);
        }
        syncGraphics(photos, active[Project.PHOTO], p);
        syncGraphics(texts, active[Project.TEXT], p);
        syncPlayers(videos, true);
        syncPlayers(sounds, playing);
        updatePlayers(videos, p, at, duration, playing);
        removeCallbacks(warmSounds);
        if (playing) updatePlayers(sounds, p, at, duration, true);
        else if (active[Project.SOUND].size() > 0) postDelayed(warmSounds, 250);
        invalidate();
    }

    private void syncGraphics(SparseArray<Graphic> graphics, SparseIntArray rows, Project p) {
        for (int i = graphics.size() - 1; i >= 0; i--) {
            if (rows.indexOfKey(graphics.keyAt(i)) < 0) graphics.removeAt(i);
        }
        for (int i = 0; i < rows.size(); i++) {
            int lane = rows.keyAt(i), index = rows.valueAt(i);
            Graphic graphic = graphics.get(lane);
            if (graphic == null) {
                graphic = new Graphic();
                graphics.put(lane, graphic);
            }
            graphic.set(index, p.layers.get(index));
        }
    }

    private void syncPlayers(SparseArray<Slot> slots, boolean prepare) {
        boolean sound = slots == sounds;
        SparseIntArray rows = active[sound ? Project.SOUND : Project.VIDEO];
        for (int i = slots.size() - 1; i >= 0; i--) {
            if (rows.indexOfKey(slots.keyAt(i)) >= 0) continue;
            slots.valueAt(i).release();
            slots.removeAt(i);
        }
        if (!prepare) return;
        for (int i = 0; i < rows.size(); i++) {
            int lane = rows.keyAt(i);
            if (slots.get(lane) != null) continue;
            Slot slot = new Slot(sound);
            slots.put(lane, slot);
            if (slot.video != null) addView(slot.video, i, new LayoutParams(1, 1));
        }
    }

    private void updatePlayers(SparseArray<Slot> slots, Project p, long at, long duration, boolean playing) {
        SparseIntArray rows = active[slots == videos ? Project.VIDEO : Project.SOUND];
        for (int i = 0; i < slots.size(); i++) {
            int index = rows.valueAt(i);
            slots.valueAt(i).set(index, p.layers.get(index), at, duration, playing);
        }
    }

    private int imageSize(Project.Layer layer) {
        int edge = Math.max(getWidth(), getHeight()) * layer.size / 100;
        return edge <= 192 ? 192 : edge <= 384 ? 384 : edge <= 640 ? 640 : 960;
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        for (int i = 0; i < videos.size(); i++) videos.valueAt(i).place();
    }

    void pause() {
        playingProject = null;
        for (int i = 0; i < videos.size(); i++) videos.valueAt(i).pause();
        for (int i = 0; i < sounds.size(); i++) sounds.valueAt(i).pause();
        invalidate();
    }

    void release() {
        removeCallbacks(warmSounds);
        for (int i = 0; i < videos.size(); i++) videos.valueAt(i).release();
        for (int i = 0; i < sounds.size(); i++) sounds.valueAt(i).release();
        videos.clear();
        sounds.clear();
    }

    private final class Graphic {
        final int[] rect = new int[4];
        int index;
        Project.Layer layer;
        Bitmap image;
        String key;
        int size, color, width, height;
        boolean box;

        void set(int id, Project.Layer next) {
            index = id;
            layer = next;
            String source = next.kind == Project.TEXT ? next.clip.name : next.clip.uri;
            if (!source.equals(key)) {
                key = source;
                image = null;
            }
        }

        void draw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w < 1 || h < 1) return;
            if (layer.kind == Project.TEXT) {
                if (image == null || width != w || height != h || size != layer.size
                        || color != layer.color || box != layer.box) {
                    size = layer.size;
                    color = layer.color;
                    box = layer.box;
                    width = w;
                    height = h;
                    image = Titles.render(layer, w, h);
                }
                layer.place(w, h, image.getWidth(), image.getHeight(), rect);
            } else {
                layer.bounds(w, h, rect);
                int pixels = imageSize(layer);
                if (image == null || pixels != size) {
                    Bitmap scaled = editor.host.thumbnails.get(key, -1, pixels, ready);
                    if (scaled != null) {
                        size = pixels;
                        image = scaled;
                    }
                }
                if (image == null) return;
            }
            brush.setAlpha(Math.round(255 * layer.opacity / 100f));
            target.set(rect[0], rect[1], rect[0] + rect[2], rect[1] + rect[3]);
            canvas.drawBitmap(image, null, target, brush);
        }
    }

    private int[] rectangle(int index) {
        if (index < 0 || index >= editor.display().layers.size()) return null;
        Project.Layer l = editor.display().layers.get(index);
        if (l.still()) {
            Graphic g = (l.kind == Project.TEXT ? texts : photos).get(l.lane);
            return g != null && g.index == index ? g.rect : null;
        }
        if (l.kind != Project.VIDEO) return null;
        Slot slot = videos.get(l.lane);
        return slot != null && slot.video != null && slot.shown && slot.index == index ? slot.rect : null;
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        for (int i = 0; i < photos.size(); i++) photos.valueAt(i).draw(canvas);
        for (int i = 0; i < texts.size(); i++) texts.valueAt(i).draw(canvas);
        if (!editor.canPlaceLayer() || editor.preview.playing()) return;
        int[] r = rectangle(editor.selectedLayer);
        if (r == null) return;
        float stroke = border.getStrokeWidth() / 2;
        canvas.drawRect(r[0] + stroke, r[1] + stroke, r[0] + r[2] - stroke,
                r[1] + r[3] - stroke, border);
    }

    private int hit(float x, float y) {
        for (int kind = Project.TEXT; kind >= Project.VIDEO; kind--) {
            SparseIntArray rows = active[kind];
            for (int i = rows.size() - 1; i >= 0; i--) {
                int index = rows.valueAt(i);
                if (!editor.canTouchLayer(index)) continue;
                int[] r = rectangle(index);
                if (r != null && x >= r[0] && x <= r[0] + r[2] && y >= r[1] && y <= r[1] + r[3]) return index;
            }
        }
        return -1;
    }

    private float distance(MotionEvent e) {
        return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            touching = hit(e.getX(), e.getY());
            if (touching < 0) return false;
            editor.pause();
            editor.selectLayer(touching);
            getParent().requestDisallowInterceptTouchEvent(true);
            Project.Layer l = editor.display().layers.get(touching);
            downX = e.getX();
            downY = e.getY();
            initialX = l.x;
            initialY = l.y;
            dragging = false;
            pinch = 0;
        } else if (touching >= 0 && touching < editor.display().layers.size()) {
            Project.Layer l = editor.display().layers.get(touching);
            if (action == MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() == 2) {
                pinch = Math.max(1, distance(e));
                initialSize = l.size;
            } else if (action == MotionEvent.ACTION_MOVE) {
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (!dragging && pinch == 0 && Math.hypot(dx, dy) < slop) return true;
                if (!dragging) {
                    editor.beginLayerGesture();
                    dragging = true;
                }
                if (pinch > 0 && e.getPointerCount() >= 2) {
                    boolean text = l.kind == Project.TEXT;
                    l.size = (int) Project.clamp(Math.round(initialSize * distance(e) / pinch),
                            text ? 3 : 5, text ? 16 : 100);
                } else if (pinch == 0) {
                    int[] rect = rectangle(touching);
                    if (rect == null) return true;
                    int w = getWidth() - rect[2], h = getHeight() - rect[3];
                    if (w > 0) l.x = (int) Project.clamp(initialX + Math.round(100 * dx / w), 0, 100);
                    if (h > 0) l.y = (int) Project.clamp(initialY + Math.round(100 * dy / h), 0, 100);
                }
                editor.layerMoved();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (dragging) editor.endLayerGesture(action == MotionEvent.ACTION_CANCEL);
                touching = -1;
            }
        }
        return true;
    }

    private final class Slot implements Player.Listener {
        final int[] rect = new int[4];
        final TextureView video;
        final ExoPlayer player;
        int index = -1;
        Project.Layer layer;
        private String uri;
        private long lastTarget = -1, lastResync;
        private boolean audible, rendered, shown;

        Slot(boolean soundOnly) {
            video = soundOnly ? null : new TextureView(getContext());
            DefaultLoadControl buffer = new DefaultLoadControl.Builder()
                    .setBufferDurationsMs(1000, 3000, 150, 400)
                    .setTargetBufferBytes((soundOnly ? 1 : 8) * 1024 * 1024).build();
            player = new ExoPlayer.Builder(getContext(),
                    new DefaultRenderersFactory(getContext()).setEnableDecoderFallback(true))
                    .setLoadControl(buffer).build();
            if (soundOnly) {
                player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build());
            } else {
                video.setOpaque(false);
                video.setAlpha(0);
                player.setVideoTextureView(video);
            }
            player.addListener(this);
        }

        void place() {
            if (video == null || getWidth() == 0 || getHeight() == 0) return;
            layer.bounds(getWidth(), getHeight(), rect);
            LayoutParams lp = (LayoutParams) video.getLayoutParams();
            if (lp.width != rect[2] || lp.height != rect[3]) {
                lp.width = rect[2];
                lp.height = rect[3];
                video.setLayoutParams(lp);
            }
            video.setTranslationX(rect[0]);
            video.setTranslationY(rect[1]);
            video.setAlpha(rendered && shown ? layer.opacity / 100f : 0f);
        }

        void set(int index, Project.Layer layer, long time, long duration, boolean playing) {
            boolean switched = this.index != index || this.layer != layer;
            boolean wasShown = shown;
            this.index = index;
            this.layer = layer;
            shown = layer.contains(time);
            Project.Clip c = layer.clip;
            long target = c.in + Math.max(0, time - layer.start);
            boolean newMedia = !c.uri.equals(uri);
            boolean sound = c.hasAudio && c.volume > 0;
            if (newMedia || sound != audible) {
                audible = sound;
                player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, !audible).build());
            }
            if (newMedia) {
                rendered = false;
                uri = c.uri;
                player.setMediaItem(MediaItem.fromUri(uri), target);
                player.prepare();
                lastResync = 0;
            } else {
                long error = Math.abs(player.getCurrentPosition() - target);
                long now = SystemClock.elapsedRealtime();
                boolean drift = playing && error > 120 && now - lastResync > 450
                        && player.getPlaybackState() == Player.STATE_READY;
                boolean start = playing && shown && !player.getPlayWhenReady();
                if (((switched || start) && error > 25) || (!playing && target != lastTarget)
                        || drift || Math.abs(target - lastTarget) > 450) {
                    player.seekTo(target);
                    lastResync = now;
                }
            }
            lastTarget = target;
            float volume = shown && sound ? c.volume / 100f : 0;
            if (volume > 0 && video == null && (c.fadeIn > 0 || c.fadeOut > 0)) {
                long length = Math.min(layer.end(), duration) - layer.start;
                long local = time - layer.start;
                long in = Math.min(c.fadeIn, length / 2), out = Math.min(c.fadeOut, length / 2);
                if (local < in) volume *= (float) local / in;
                else if (length - local < out) volume *= (float) (length - local) / out;
            }
            if (player.getVolume() != volume) player.setVolume(volume);
            if (player.getPlayWhenReady() != (playing && shown)) player.setPlayWhenReady(playing && shown);
            if (video != null && (!playing || switched || wasShown != shown)) place();
        }

        void pause() {
            if (!player.getPlayWhenReady()) return;
            player.pause();
            if (shown && video != null && Math.abs(player.getCurrentPosition() - lastTarget) > 25) {
                player.seekTo(lastTarget);
            }
        }

        void release() {
            player.removeListener(this);
            player.release();
            if (video != null) removeView(video);
        }

        @Override public void onRenderedFirstFrame() {
            rendered = true;
            if (layer != null) place();
        }

        @Override public void onPlayerError(PlaybackException error) {
            rendered = false;
            if (video != null) video.setAlpha(0);
            Log.w("Salep", "Katman önizlemesi açılamadı", error);
            editor.host.toast("Katman oynatılamadı. Videoyu veya cihazın oynatma sınırını kontrol et.");
        }
    }
}
