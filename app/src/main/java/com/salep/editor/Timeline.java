package com.salep.editor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import static com.salep.editor.Ui.*;

final class Timeline extends View {
    interface Listener {
        void onScrubStart();
        void onScrub(long ms);
        void onScrubEnd();
        void onZoom(float scale);
    }

    private static final long[] STEPS = {100, 200, 500, 1000, 2000, 5000, 10000, 15000, 30000,
            60000, 120000, 300000, 600000, 900000, 1800000, 3600000, 7200000, 14400000};
    private final float d;
    private final Thumbnails thumbnails;
    private final Listener listener;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final Rect source = new Rect();
    private final Path path = new Path();
    private final Path shade = new Path();
    private final ScaleGestureDetector pinch;
    private final Runnable redraw = this::invalidate;
    private Project project;
    private long duration, cursor;
    private float zoom = 1, initialX;
    private double offset, initialOffset;
    private boolean scaled, pan;
    private long initialTime;
    private int selected;
    private long cachedStep;
    private long firstTick;
    private String[] tickLabels;

    Timeline(Context context, Thumbnails thumbnails, Listener listener) {
        super(context);
        this.thumbnails = thumbnails;
        this.listener = listener;
        d = context.getResources().getDisplayMetrics().density;
        setFocusable(true);
        setClickable(true);
        setContentDescription("Zaman çizelgesi");
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                scaled = true;
                changeZoom(zoom * detector.getScaleFactor(), detector.getFocusX());
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);
    }

    void setProject(Project p) {
        project = p;
        duration = p.duration();
        if (zoom > maxZoom()) zoom = maxZoom();
        listener.onZoom(zoom);
        cursor(p.cursor);
    }

    int cursor(long ms) {
        cursor = Project.clamp(ms, 0, duration);
        selected = project.indexAt(cursor);
        if (zoom > 1 && (cursor < offset || cursor > offset + duration / zoom)) {
            offset = bound(cursor - duration * .3 / zoom);
        } else {
            offset = bound(offset);
        }
        invalidate();
        return selected;
    }

    void toggleZoom() {
        if (zoom >= maxZoom() - .01f) changeZoom(1, getWidth() / 2f);
        else changeZoom(zoom * 2f, x(cursor));
    }

    private float maxZoom() { return Math.min(5000f, Math.max(1, duration / 600f)); }
    private double bound(double time) { return Math.max(0, Math.min(duration - duration / (double) zoom, time)); }
    private double scale() { return Math.max(1, getWidth() - 16 * d) * (double) zoom / duration; }
    private float x(long time) { return (float) ((time - offset) * scale() + 8 * d); }
    private long at(float x) { return Project.clamp(Math.round(offset + (x - 8 * d) / scale()), 0, duration); }

    private void changeZoom(float value, float anchor) {
        long focus = at(anchor);
        zoom = Math.max(1, Math.min(maxZoom(), value));
        listener.onZoom(zoom);
        offset = bound(focus - (anchor - 8 * d) / scale());
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (project == null || duration <= 0) return;
        float top = 29 * d, bottom = getHeight() - 7 * d;
        drawRuler(canvas);
        long start = 0;
        for (int index = 0; index < project.clips.size(); index++) {
            Project.Clip c = project.clips.get(index);
            long end = start + c.length();
            float left = x(start), right = x(end);
            if (left > getWidth()) break;
            if (right >= 0) drawClip(canvas, c, left, right, top, bottom, index);
            start = end;
        }
        float pos = x(cursor);
        paint.setColor(0x99000000);
        canvas.drawRoundRect(pos - 2*d, 21*d, pos + 2*d, getHeight(), d, d, paint);
        paint.setColor(Color.WHITE);
        canvas.drawRoundRect(pos - d, 19*d, pos + d, getHeight(), d, d, paint);
        canvas.drawRoundRect(pos - 4*d, 17*d, pos + 4*d, 24*d, 2*d, 2*d, paint);
    }

    private void drawRuler(Canvas canvas) {
        long step = STEPS[STEPS.length - 1];
        for (long candidate : STEPS) {
            if (candidate * scale() >= (duration >= 3600000 ? 72 : 51) * d) {
                step = candidate;
                break;
            }
        }
        long first = (long) (offset / step) * step;
        int count = (int) Math.ceil(duration / (zoom * step)) + 2;
        if (tickLabels == null || cachedStep != step || firstTick != first || count != tickLabels.length) {
            cachedStep = step;
            firstTick = first;
            tickLabels = new String[count];
            for (int i = 0; i < count; i++) {
                long ms = first + i * step;
                tickLabels[i] = step < 1000 ? exact(ms) : time(ms);
            }
        }
        paint.setColor(MUTED);
        paint.setTextSize(10 * d);
        for (int i = 0; i < count; i++) {
            long ms = first + i * step;
            if (ms > duration) break;
            String label = tickLabels[i];
            float w = paint.measureText(label);
            float pos = x(ms);
            if (pos >= 0 && pos <= getWidth()) {
                canvas.drawText(label, Math.max(2*d, Math.min(getWidth() - w - 2*d, pos - w/2)), 11*d, paint);
            }
            paint.setColor(0xff666b70);
            for (int tick = 0; tick < 4; tick++) {
                long t = ms + step * tick / 4;
                if (t > duration) break;
                canvas.drawRect(x(t) - .5f*d, (tick == 0 ? 16 : 19) * d, x(t) + .5f*d, 22*d, paint);
            }
            paint.setColor(MUTED);
        }
    }

    private void drawClip(Canvas canvas, Project.Clip clip, float left, float right,
                          float top, float bottom, int index) {
        boolean active = index == selected;
        float w = Math.max(d, right - left - 2 * d);
        float radius = Math.min(6 * d, w / 4);
        box.set(left + d, top, left + d + w, bottom);
        paint.setColor(CONTROL);
        canvas.drawRoundRect(box, radius, radius, paint);
        canvas.save();
        path.rewind();
        path.addRoundRect(box, radius, radius, Path.Direction.CW);
        canvas.clipPath(path);
        int count = Math.max(1, Math.round(w / (50 * d)));
        float tile = w / count;
        int first = Math.max(0, (int) (-left / tile));
        Bitmap fallback = null;
        for (int i = first; i < count; i++) {
            float a = left + d + i * tile;
            if (a > getWidth()) break;
            long sample = clip.in + (clip.out - clip.in) * i / count;
            long interval = Math.max(50, (clip.out - clip.in) / count / 4);
            sample = Math.max(clip.in, sample / interval * interval);
            Bitmap frame = thumbnails.get(clip.uri, sample, 180, redraw);
            if (frame == null) frame = fallback;
            if (frame == null) continue;
            fallback = frame;
            float factor = Math.max(tile / frame.getWidth(), (bottom - top) / frame.getHeight());
            int hw = Math.max(1, Math.round(tile / (2 * factor)));
            int hh = Math.max(1, Math.round((bottom - top) / (2 * factor)));
            int cx = frame.getWidth()/2, cy = frame.getHeight()/2;
            source.set(cx - hw, cy - hh, cx + hw, cy + hh);
            box.set(a, top, a + tile + 1, bottom);
            canvas.drawBitmap(frame, source, box, paint);
        }
        if (!active) canvas.drawColor(0x41000000);
        drawDip(canvas, project.fade(index), left, top, bottom, 1);
        drawDip(canvas, project.fade(index + 1), right, top, bottom, -1);
        boolean titled = false;
        for (Project.Title t : clip.titles) {
            if (!clip.shows(t)) continue;
            titled = true;
            float a = left + (float) (clip.localAt(t.from) * scale());
            float b = left + (float) (clip.localAt(t.to) * scale());
            paint.setColor(0x99000000);
            canvas.drawRect(a, bottom - 10*d, b, bottom - 4*d, paint);
            paint.setColor(0xffa1dafa);
            canvas.drawRect(a + d, bottom - 9*d, Math.max(a + 2*d, b - d), bottom - 5*d, paint);
        }
        if (w > 46*d && (clip.speed != 100 || titled || (clip.hasAudio && clip.volume == 0))) {
            String badge = clip.speed != 100 ? speed(clip.speed) : titled ? "T" : "Sessiz";
            paint.setTextSize(10*d);
            paint.setColor(0xc0101113);
            float x = Math.max(left, 0) + 6*d;
            canvas.drawRoundRect(x, top + 5*d, x + paint.measureText(badge) + 8*d, top + 22*d, 4*d, 4*d, paint);
            paint.setColor(Color.WHITE);
            canvas.drawText(badge, x + 4*d, top + 17*d, paint);
        }
        canvas.restore();
        if (active) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2*d);
            paint.setColor(ACCENT);
            canvas.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    private void drawDip(Canvas canvas, int fade, float x, float top, float bottom, int direction) {
        if (fade == 0) return;
        shade.rewind();
        shade.moveTo(x, top);
        shade.lineTo(x, bottom);
        shade.lineTo(x + direction * (float) (Math.abs(fade) * scale()), bottom);
        shade.close();
        paint.setColor(fade > 0 ? 0xc0000000 : 0xc0ffffff);
        canvas.drawPath(shade, paint);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (project == null || !isEnabled()) return false;
        pinch.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                initialOffset = offset;
                initialX = e.getX();
                initialTime = cursor;
                pan = zoom > 1 && e.getY() > 26*d && Math.abs(x(cursor) - initialX) > 20*d;
                scaled = false;
                listener.onScrubStart();
                break;
            case MotionEvent.ACTION_MOVE:
                if (scaled || e.getPointerCount() != 1) break;
                if (pan) {
                    offset = bound(initialOffset + (initialX - e.getX()) / scale());
                    listener.onScrub(Project.clamp(Math.round(initialTime + offset - initialOffset), 0, duration));
                } else listener.onScrub(at(e.getX()));
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                scaled = true;
                break;
            case MotionEvent.ACTION_UP:
                if (!scaled && (!pan || Math.abs(initialX - e.getX()) < 5*d)) {
                    listener.onScrub(at(e.getX()));
                    performClick();
                }
                listener.onScrubEnd();
                break;
            case MotionEvent.ACTION_CANCEL:
                listener.onScrubEnd();
                break;
        }
        return true;
    }

    @Override public boolean performClick() { super.performClick(); return true; }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.SeekBar");
        info.setScrollable(true);
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 0, duration, cursor));
        info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
    }

    @Override public boolean performAccessibilityAction(int action, android.os.Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            listener.onScrubStart();
            listener.onScrub(Project.clamp(cursor +
                    (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 500 : -500), 0, duration));
            listener.onScrubEnd();
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }
}
