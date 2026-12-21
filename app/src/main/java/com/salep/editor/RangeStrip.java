package com.salep.editor;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** Shared source-time filmstrip for clip trimming and caption timing. */
final class RangeStrip extends View {
    interface Listener {
        void edge(boolean left, long sourceTime);
        void scrub(long sourceTime);
    }

    private final Editor editor;
    private final Project.Clip clip;
    private final Listener listener;
    private final float d;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    private final Runnable redraw = this::invalidate;
    private final long low, high;
    private long from, to, cursor;
    private int drag;
    private float initialX;
    private long initialEdge;

    RangeStrip(Editor editor, Project.Clip clip, long low, long high, Listener listener) {
        super(editor.context);
        this.editor = editor;
        this.clip = clip;
        this.low = low;
        this.high = high;
        this.listener = listener;
        d = editor.density;
        setContentDescription("Seçim aralığı");
        setClickable(true);
    }

    void selection(long start, long end) { from = start; to = end; invalidate(); }
    void position(long time) { cursor = time; invalidate(); }
    private float width() { return Math.max(1, getWidth() - 36 * d); }
    private float x(long time) { return 18 * d + (time - low) * width() / (high - low); }

    @Override protected void onDraw(Canvas canvas) {
        float h = getHeight(), top = 6 * d, bottom = h - 6 * d;
        float left = x(from), right = x(to);
        float a = x(low), b = x(high);
        paint.setColor(Ui.CONTROL);
        canvas.drawRect(a, top, b, bottom, paint);
        int count = Math.max(1, Math.round(width() / (46 * d)));
        float span = width() / count;
        if (clip.width == 0) {
            paint.setColor(0xff235145);
            canvas.drawRect(a, top, b, bottom, paint);
            paint.setColor(0xffa0e6c8);
            for (int tick = 1; tick < 32; tick++) {
                float x = a + width() * tick / 32;
                float r = (tick % 4 == 0 ? 10 : 4) * d;
                canvas.drawRect(x - d / 2, h / 2 - r, x + d / 2, h / 2 + r, paint);
            }
        }
        for (int i = 0; clip.width > 0 && i < count; i++) {
            long t = low + (high - low) * i / count;
            Bitmap frame = editor.host.thumbnails.get(clip.uri, t, 180, redraw);
            if (frame == null) continue;
            float cx = a + span * (i + .5f);
            float scale = Math.max(span / frame.getWidth(), (bottom - top) / frame.getHeight());
            float hw = frame.getWidth() * scale / 2, hh = frame.getHeight() * scale / 2;
            rect.set(cx - hw, h / 2 - hh, cx + hw, h / 2 + hh);
            canvas.save();
            canvas.clipRect(a + span * i, top, a + span * (i + 1) + .5f, bottom);
            canvas.drawBitmap(frame, null, rect, paint);
            canvas.restore();
        }
        paint.setColor(0xb5101113);
        canvas.drawRect(a, top, left, bottom, paint);
        canvas.drawRect(right, top, b, bottom, paint);
        paint.setColor(Ui.ACCENT);
        canvas.drawRect(left, top, right, top + 2 * d, paint);
        canvas.drawRect(left, bottom - 2 * d, right, bottom, paint);
        handle(canvas, left, top, bottom, -1);
        handle(canvas, right, top, bottom, 1);
        if (cursor >= low && cursor <= high) {
            float playhead = x(cursor);
            paint.setColor(0x55000000);
            canvas.drawRect(playhead - 2*d, 0, playhead + 2*d, h, paint);
            paint.setColor(Color.WHITE);
            canvas.drawRoundRect(playhead - d, 0, playhead + d, h, d, d, paint);
        }
    }

    private void handle(Canvas canvas, float edge, float top, float bottom, int side) {
        float center = edge + side * 9 * d;
        paint.setColor(drag == side ? Color.WHITE : Ui.ACCENT);
        canvas.drawRoundRect(center - 9*d, top, center + 9*d, bottom, 5*d, 5*d, paint);
        canvas.drawRect(Math.min(center, edge), top, Math.max(center, edge), bottom, paint);
        paint.setColor(Ui.INK);
        float y = (top + bottom) / 2;
        canvas.drawRoundRect(center - 1.25f*d, y - 9*d, center + 1.25f*d, y + 9*d, d, d, paint);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float point = e.getX();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                initialX = point;
                float dl = Math.abs(point - (x(from) - 9 * d));
                float dr = Math.abs(point - (x(to) + 9 * d));
                drag = Math.min(dl, dr) < 23 * d ? (dl < dr ? -1 : 1) : 0;
                initialEdge = drag == -1 ? from : to;
                if (drag == 0) editor.onScrubStart();
                else editor.pause();
                invalidate();
                break;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
                if (drag == 0) {
                    long time = low + Math.round((point - 18*d) / width() * (high - low));
                    listener.scrub(Project.clamp(time, low, high));
                } else {
                    long next = initialEdge + Math.round((point - initialX) / width() * (high - low));
                    if (next != (drag == -1 ? from : to)) listener.edge(drag == -1, next);
                }
                if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                    performClick();
                    finish();
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                finish();
                break;
        }
        return true;
    }

    private void finish() {
        if (drag == 0) editor.onScrubEnd();
        drag = 0;
        invalidate();
    }

    @Override public boolean performClick() { super.performClick(); return true; }
}
