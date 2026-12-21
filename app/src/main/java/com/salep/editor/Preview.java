package com.salep.editor;

import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoTimeoutException;
import androidx.media3.transformer.CompositionPlayer;

final class Preview extends Ui implements Player.Listener {
    private final Editor editor;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::load;
    private final Runnable tick = this::update;
    private final SurfaceView surface;
    private final ProgressBar loading;
    private final Runnable showLoading;
    private final TextView error;
    private CompositionPlayer player;
    private boolean active, dirty, replacing;
    private long stopAt = Long.MAX_VALUE;
    private Titles.Live titles;
    private LayerPreview layers;
    final FrameLayout stage;

    Preview(Editor editor) {
        super(editor.context);
        this.editor = editor;
        stage = new FrameLayout(context);
        stage.setBackgroundColor(Color.BLACK);
        surface = layer(stage, new SurfaceView(context), MATCH, MATCH, Gravity.CENTER);
        loading = layer(stage, new ProgressBar(context), 32, 32, Gravity.CENTER);
        loading.setVisibility(View.GONE);
        showLoading = () -> loading.setVisibility(View.VISIBLE);
        stage.setOnClickListener(v -> toggle());
        stage.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> resize());
        error = button("Önizleme açılamadı · Yeniden dene", CONTROL, TEXT, this::load);
        layer(stage, error, WRAP, 48, Gravity.CENTER);
        error.setVisibility(View.GONE);
    }

    private void resize() {
        int w = stage.getWidth(), h = stage.getHeight();
        if (w < 1 || h < 1) return;
        int[] size = editor.display().canvas(0);
        float scale = Math.min((float) w / size[0], (float) h / size[1]);
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) surface.getLayoutParams();
        int width = Math.round(size[0] * scale), height = Math.round(size[1] * scale);
        if (p.width != width || p.height != height) {
            p.width = width;
            p.height = height;
            surface.setLayoutParams(p);
            if (titles != null) titles.setLayoutParams(new FrameLayout.LayoutParams(p));
            if (layers != null) layers.setLayoutParams(new FrameLayout.LayoutParams(p));
        }
    }

    Titles.Live editTitles(int index) {
        titles = new Titles.Live(editor, index);
        stage.addView(titles, 1, new FrameLayout.LayoutParams((FrameLayout.LayoutParams) surface.getLayoutParams()));
        if (!editor.display().clips.get(index).titles.isEmpty()) change(false);
        return titles;
    }

    boolean closeTitles() {
        if (titles == null) return false;
        stage.removeView(titles);
        titles = null;
        return true;
    }

    void resume() {
        if (active) return;
        active = true;
        load();
    }

    void stop() {
        active = false;
        main.removeCallbacksAndMessages(null);
        release();
    }

    boolean playing() { return player != null && player.isPlaying(); }

    void syncLayers() {
        if (!active) return;
        if (editor.display().layers.isEmpty()) {
            releaseLayers();
            return;
        }
        if (layers == null) {
            layers = new LayerPreview(editor);
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) surface.getLayoutParams();
            stage.addView(layers, titles == null ? 1 : 2, new FrameLayout.LayoutParams(params));
        }
        layers.sync(playing());
    }

    private void releaseLayers() {
        if (layers == null) return;
        layers.release();
        stage.removeView(layers);
        layers = null;
    }

    private void release() {
        releaseLayers();
        if (player != null) {
            player.removeListener(this);
            player.release();
            player = null;
        }
        main.removeCallbacks(tick);
        main.removeCallbacks(showLoading);
        loading.setVisibility(View.GONE);
        editor.playState(false);
    }

    void change(boolean debounce) {
        pause();
        // Start freeing the previous decoders while edits are coalesced. Otherwise a
        // synchronous player replacement can stall the UI on a slow codec.
        if (!dirty && player != null) player.stop();
        dirty = true;
        main.removeCallbacks(refresh);
        if (active) main.postDelayed(refresh, debounce ? 200 : 70);
    }

    private void load() {
        if (!active) return;
        main.removeCallbacks(refresh);
        dirty = false;
        error.setVisibility(View.GONE);
        resize();
        Project p = editor.display();
        if (titles != null) {
            p = p.copy();
            p.clips.get(titles.index).titles.clear();
        }
        try {
            replacing = player != null;
            if (player == null) {
                player = new CompositionPlayer.Builder(context)
                        .setAudioAttributes(AudioAttributes.DEFAULT, true).build();
                player.addListener(this);
                player.setVideoSurfaceView(surface);
            }
            int[] canvas = p.canvas(0);
            int shortSide = Math.min(720, Math.min(canvas[0], canvas[1]));
            player.setComposition(Montage.basePreview(p, shortSide), Math.min(p.cursor, p.duration() - 1));
            if (player.getPlaybackState() == Player.STATE_IDLE) player.prepare();
            syncLayers();
        } catch (RuntimeException e) {
            failed(e);
        }
    }

    void pause() {
        stopAt = Long.MAX_VALUE;
        if (layers != null) layers.pause();
        if (player != null && player.getPlayWhenReady()) player.pause();
        main.removeCallbacks(tick);
        editor.playState(false);
    }

    void playRange(long start, long end) {
        pause();
        editor.seek(start);
        toggle();
        stopAt = end;
    }

    void toggle() {
        if (dirty || player == null) load();
        if (player == null) return;
        if (player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_ENDED) {
            long at = player.getCurrentPosition();
            pause();
            // A busy decoder can be displaying an older frame than the playback clock.
            // Align the paused frame with the insets without seeking on every playback tick.
            if (layers != null) editor.seek(at);
            return;
        }
        if (player.getPlaybackState() == Player.STATE_ENDED ||
                editor.display().cursor >= editor.display().duration() - 1) {
            editor.position(0);
            player.seekTo(0);
        }
        if (layers != null) layers.prepareAudio();
        player.play();
    }

    void scrub(boolean start) {
        if (start) pause();
        if (player != null) player.setScrubbingModeEnabled(start);
    }

    void seek(long position) {
        if (player != null && !dirty) {
            player.seekTo(Math.min(position, Math.max(0, editor.display().duration() - 1)));
        }
    }

    private void update() {
        if (player == null || !player.isPlaying()) return;
        long position = player.getCurrentPosition();
        if (position >= stopAt) {
            long end = stopAt;
            pause();
            editor.seek(end);
            return;
        }
        editor.position(position);
        main.postDelayed(tick, 40);
    }

    @Override public void onEvents(Player ignored, Player.Events events) {
        if (player == null || player != ignored) return;
        if (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)) {
            main.removeCallbacks(showLoading);
            if (player.getPlaybackState() == Player.STATE_BUFFERING) {
                main.postDelayed(showLoading, 500);
            } else loading.setVisibility(View.GONE);
        }
        boolean ended = player.getPlaybackState() == Player.STATE_ENDED;
        if (ended && player.getPlayWhenReady()) {
            stopAt = Long.MAX_VALUE;
            editor.position(editor.display().duration());
            player.pause();
        }
        editor.playState(player.getPlayWhenReady() && !ended);
        if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
            main.removeCallbacks(tick);
            if (player.isPlaying()) main.post(tick);
            else if (layers != null) layers.pause();
        }
    }

    @Override public void onPlayerError(PlaybackException e) {
        main.post(() -> {
            if (!active || player == null || player.getPlayerError() != e) return;
            // A timeout tearing down the previous composition does not invalidate the edit.
            // A fresh player is never a replacement, so this retry cannot loop.
            if (replacing && releaseTimedOut(e)) {
                release();
                change(true);
            } else failed(e);
        });
    }

    private static boolean releaseTimedOut(Throwable cause) {
        for (Throwable error = cause; error != null; error = error.getCause()) {
            if (error instanceof ExoTimeoutException timeout
                    && timeout.timeoutOperation == ExoTimeoutException.TIMEOUT_OPERATION_RELEASE) return true;
        }
        return false;
    }

    private void failed(Exception e) {
        Log.e("Salep", "Önizleme açılamadı", e);
        release();
        error.setVisibility(View.VISIBLE);
    }
}
