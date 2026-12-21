package com.salep.editor;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;

import java.util.Arrays;

/** Decode only active media rows. Still images and text are drawn above the native video surfaces. */
final class LayerPreview extends FrameLayout {
    private final Editor editor;
    private final int[] active = new int[Project.LANES];
    private final Runnable ready = this::invalidate;
    private boolean wasPlaying;
    private final Slot[] slots = new Slot[Project.LANES];
    private final Graphic[] graphics = new Graphic[Project.LANES];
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

    void sync(boolean playing) {
        Project p = editor.display();
        long duration = p.duration();
        long at = Math.min(p.cursor, duration - 1);
        // Scan once, including a short pre-roll for the next decoder or photo in a gap.
        Arrays.fill(active, -1);
        for (int i = 0; i < p.layers.size(); i++) {
            Project.Layer l = p.layers.get(i);
            if (l.hidden || l.start >= duration || at >= l.end()
                    || (l.kind() == Project.SOUND && l.clip.volume == 0)) continue;
            if (at < l.start && (!playing || l.start - at > 300)) continue;
            int previous = active[l.lane];
            if (previous < 0 || l.start < p.layers.get(previous).start) active[l.lane] = i;
        }
        boolean redraw = !playing || !wasPlaying;
        wasPlaying = playing;
        for (int lane = 0; lane < slots.length; lane++) {
            int index = active[lane];
            Project.Layer l = index < 0 ? null : p.layers.get(index);
            if (lane >= Project.PHOTO * 2 && lane < Project.SOUND * 2) {
                if (l != null && at < l.start && l.kind() == Project.PHOTO) {
                    editor.host.thumbnails.get(l.clip.uri, -1, imageSize(), ready);
                }
                if (l == null || at < l.start) {
                    redraw |= graphics[lane] != null;
                    graphics[lane] = null;
                } else if (!playing || graphics[lane] == null || graphics[lane].index != index) {
                    if (graphics[lane] == null) graphics[lane] = new Graphic();
                    graphics[lane].set(index, l);
                    redraw = true;
                }
                continue;
            }
            boolean soundOnly = lane >= Project.SOUND * 2;
            if (l == null) {
                if (slots[lane] != null) slots[lane].idle();
                continue;
            }
            if (slots[lane] == null) {
                slots[lane] = new Slot(soundOnly);
                if (!soundOnly) addView(slots[lane].video, lane == 0 ? 0 : getChildCount(), new LayoutParams(1, 1));
            }
            slots[lane].set(index, l, at, duration, playing);
        }
        if (redraw) invalidate();
    }

    private int imageSize() { return Math.max(getWidth(), getHeight()) <= 512 ? 512 : 960; }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        for (Slot slot : slots) if (slot != null && slot.layer != null) slot.place();
        if (Math.max(oldWidth, oldHeight) <= 512 && imageSize() == 960) {
            for (Graphic g : graphics) if (g != null && g.layer.kind() == Project.PHOTO) g.image = null;
        }
    }

    void pause() {
        wasPlaying = false;
        for (Slot slot : slots) {
            if (slot == null || !slot.player.getPlayWhenReady()) continue;
            slot.player.pause();
            if (slot.video != null && slot.shown && Math.abs(slot.player.getCurrentPosition() - slot.lastTarget) > 25) {
                slot.player.seekTo(slot.lastTarget);
            }
        }
        invalidate();
    }

    void release() {
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] == null) continue;
            slots[i].player.removeListener(slots[i]);
            slots[i].player.release();
            slots[i] = null;
        }
        removeAllViews();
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
            String source = next.kind() == Project.TEXT ? next.clip.name : next.clip.uri;
            if (!source.equals(key)) {
                key = source;
                image = null;
            }
        }

        void draw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w < 1 || h < 1) return;
            if (layer.kind() == Project.TEXT) {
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
                if (image == null) image = editor.host.thumbnails.get(key, -1, imageSize(), ready);
                if (image == null) return;
            }
            brush.setAlpha(Math.round(255 * layer.opacity / 100f));
            target.set(rect[0], rect[1], rect[0] + rect[2], rect[1] + rect[3]);
            canvas.drawBitmap(image, null, target, brush);
        }
    }

    private int[] rectangle(int index) {
        if (index < 0 || index >= editor.display().layers.size()) return null;
        int lane = editor.display().layers.get(index).lane;
        Graphic graphic = graphics[lane];
        if (graphic != null && graphic.index == index) return graphic.rect;
        Slot slot = slots[lane];
        return slot != null && slot.video != null && slot.shown && slot.index == index ? slot.rect : null;
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        for (Graphic graphic : graphics) if (graphic != null) graphic.draw(canvas);
        if (!editor.canPlaceLayer() || editor.preview.playing()) return;
        int[] r = rectangle(editor.selectedLayer);
        if (r == null) return;
        float stroke = border.getStrokeWidth() / 2;
        canvas.drawRect(r[0] + stroke, r[1] + stroke, r[0] + r[2] - stroke,
                r[1] + r[3] - stroke, border);
    }

    private int hit(float x, float y) {
        for (int lane = Project.SOUND * 2 - 1; lane >= 0; lane--) {
            int index = graphics[lane] != null ? graphics[lane].index : slots[lane] == null ? -1 : slots[lane].index;
            if (index < 0 || !editor.canTouchLayer(index)) continue;
            int[] r = rectangle(index);
            if (r != null && x >= r[0] && x <= r[0] + r[2] && y >= r[1] && y <= r[1] + r[3]) return index;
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
                    boolean text = l.kind() == Project.TEXT;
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
            player = new ExoPlayer.Builder(getContext()).setLoadControl(buffer).build();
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
                // A paused sound needs no frame while scrubbing. Seek it once on playback.
                boolean start = playing && shown && !player.getPlayWhenReady();
                if ((video != null || playing) && (((switched || start) && error > 25)
                        || (!playing && target != lastTarget) || drift || Math.abs(target - lastTarget) > 450)) {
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

        void idle() {
            if (layer == null) return;
            layer = null;
            uri = null;
            index = -1;
            shown = rendered = false;
            if (video != null) video.setAlpha(0);
            player.pause();
            player.stop();
            player.clearMediaItems();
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
