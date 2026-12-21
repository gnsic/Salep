package com.salep.editor;

import android.graphics.Canvas;
import android.graphics.Paint;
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

/** Native video surfaces, limited to one player per active row. The main player owns the clock. */
final class LayerPreview extends FrameLayout {
    private final Editor editor;
    private final Slot[] slots = new Slot[2];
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
        for (int lane = 0; lane < slots.length; lane++) {
            int index = p.layerAt(lane, at);
            if (index < 0 && playing) {
                long next = p.nextStart(lane, at);
                if (next < duration && next <= at + 300) index = p.layerAt(lane, next);
            }
            if (index < 0 || p.layers.get(index).hidden) {
                if (slots[lane] != null) slots[lane].idle();
                continue;
            }
            if (slots[lane] == null) {
                slots[lane] = new Slot();
                addView(slots[lane].video, lane == 0 ? 0 : getChildCount(), new LayoutParams(1, 1));
            }
            slots[lane].set(index, p.layers.get(index), at, playing);
        }
        invalidate();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        for (Slot slot : slots) if (slot != null && slot.layer != null) slot.place();
    }

    void pause() {
        for (Slot slot : slots) {
            if (slot == null || !slot.player.getPlayWhenReady()) continue;
            slot.player.pause();
            if (slot.shown && Math.abs(slot.player.getCurrentPosition() - slot.lastTarget) > 25) {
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

    @Override protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (!editor.canPlaceLayer() || editor.preview.playing()) return;
        for (Slot slot : slots) {
            if (slot == null || !slot.shown || slot.index != editor.selectedLayer) continue;
            int[] r = slot.rect;
            float stroke = border.getStrokeWidth() / 2;
            canvas.drawRect(r[0] + stroke, r[1] + stroke, r[0] + r[2] - stroke,
                    r[1] + r[3] - stroke, border);
        }
    }

    private int hit(float x, float y) {
        for (int lane = 1; lane >= 0; lane--) {
            Slot slot = slots[lane];
            if (slot == null || !slot.shown || !editor.canTouchLayer(slot.index)) continue;
            int[] r = slot.rect;
            if (x >= r[0] && x <= r[0] + r[2] && y >= r[1] && y <= r[1] + r[3]) return slot.index;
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
                    l.size = (int) Project.clamp(Math.round(initialSize * distance(e) / pinch), 10, 100);
                } else if (pinch == 0) {
                    int[] rect = slots[l.lane].rect;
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
        final TextureView video = new TextureView(getContext());
        final ExoPlayer player;
        int index = -1;
        Project.Layer layer;
        private String uri;
        private long lastTarget = -1, lastResync;
        private boolean audible, rendered, shown;

        Slot() {
            video.setOpaque(false);
            video.setAlpha(0);
            DefaultLoadControl buffer = new DefaultLoadControl.Builder()
                    .setBufferDurationsMs(1000, 3000, 150, 400)
                    .setTargetBufferBytes(8 * 1024 * 1024).build();
            player = new ExoPlayer.Builder(getContext()).setLoadControl(buffer).build();
            player.setVideoTextureView(video);
            player.addListener(this);
        }

        void place() {
            if (getWidth() == 0 || getHeight() == 0) return;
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

        void set(int index, Project.Layer layer, long time, boolean playing) {
            boolean switched = this.index != index;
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
                if ((switched && error > 25) || (!playing && target != lastTarget)
                        || drift || Math.abs(target - lastTarget) > 450) {
                    player.seekTo(target);
                    lastResync = now;
                }
            }
            lastTarget = target;
            float volume = shown && sound ? c.volume / 100f : 0;
            if (player.getVolume() != volume) player.setVolume(volume);
            if (player.getPlayWhenReady() != (playing && shown)) player.setPlayWhenReady(playing && shown);
            place();
        }

        void idle() {
            if (layer == null) return;
            layer = null;
            uri = null;
            index = -1;
            shown = rendered = false;
            video.setAlpha(0);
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
            video.setAlpha(0);
            Log.w("Salep", "Katman önizlemesi açılamadı", error);
            editor.host.toast("Katman oynatılamadı. Videoyu veya cihazın oynatma sınırını kontrol et.");
        }
    }
}
