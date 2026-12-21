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
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.OverScroller;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static com.salep.editor.Ui.*;

final class Timeline extends View {
    interface Listener {
        void onScrubStart();
        void onScrub(long ms);
        void onScrubEnd();
        void onZoom(float scale);
        void selectLayer(int index);
        void beginLayerGesture();
        void shiftLayer(long start);
        void endLayerGesture(boolean cancel);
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
    private final OverScroller scroller;
    private VelocityTracker velocity;
    private final Runnable redraw = this::invalidate;
    private Project project;
    private long duration, cursor;
    private float zoom = 1, initialX;
    private double offset, initialOffset;
    private boolean scaled, pan;
    private long initialTime;
    private int selected;
    private static final int[] COLORS = {0xff92ceff, 0xffcdb2ff, 0xffffd383, 0xff79dcc3};
    private final List<List<Integer>> rows = new ArrayList<>();
    private int[] layerRows;
    private String[] badges;
    private int layerIndex = -1, mainRow;
    private float yScroll, initialY, initialScroll;
    private boolean pendingTouch, vertical, reveal;
    private int touchedLayer = -1;
    private long layerStart;
    private boolean moving;
    private long cachedStep;
    private long firstTick;
    private String[] tickLabels;

    Timeline(Context context, Thumbnails thumbnails, Listener listener) {
        super(context);
        this.thumbnails = thumbnails;
        this.listener = listener;
        d = context.getResources().getDisplayMetrics().density;
        scroller = new OverScroller(context);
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
        scroller.forceFinished(true);
        project = p;
        rows.clear();
        for (int kind = Project.VIDEO; kind <= Project.TEXT; kind++) rows.addAll(p.rows(kind));
        Collections.reverse(rows);
        mainRow = rows.size();
        rows.add(Collections.emptyList());
        rows.addAll(p.rows(Project.SOUND));
        layerRows = new int[p.layers.size()];
        badges = new String[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            List<Integer> row = rows.get(i);
            if (!row.isEmpty()) badges[i] = p.layers.get(row.get(0)).badge();
            for (int clip : row) layerRows[clip] = i;
        }
        reveal = true;
        duration = p.duration();
        if (zoom > maxZoom()) zoom = maxZoom();
        listener.onZoom(zoom);
        cursor(p.cursor);
    }

    void selectLayer(int index) {
        scroller.forceFinished(true);
        reveal = true;
        layerIndex = index;
        invalidate();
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
        drawRuler(canvas);
        float limit = scrollLimit();
        yScroll = Math.min(limit, yScroll);
        if (reveal) {
            int chosen = layerIndex < 0 ? mainRow : layerRows[layerIndex];
            float y = rowTop(chosen);
            yScroll = Math.max(0, Math.min(limit, Math.min(y, Math.max(yScroll, rowTop(chosen + 1) - viewport()))));
            reveal = false;
        }
        canvas.save();
        canvas.clipRect(0, 26*d, getWidth(), getHeight() - 4*d);
        float start = 29*d - yScroll;
        for (int i = rowAt(26*d); i < rows.size(); i++) {
            float top = start + rowTop(i);
            if (top >= getHeight()) break;
            float bottom = start + rowTop(i + 1) - 4*d;
            if (i == mainRow) drawMain(canvas, top, bottom);
            else drawRow(canvas, i, top, bottom);
        }
        if (limit > 0) {
            float thumb = Math.max(16*d, viewport() * viewport() / (limit + viewport()));
            float y = 29*d + yScroll / limit * (viewport() - thumb);
            paint.setColor(0x995d656f);
            canvas.drawRoundRect(getWidth() - 4*d, y, getWidth() - d, y + thumb, d, d, paint);
        }
        canvas.restore();
        float pos = x(cursor);
        paint.setColor(0x99000000);
        canvas.drawRoundRect(pos - 2*d, 21*d, pos + 2*d, getHeight(), d, d, paint);
        paint.setColor(Color.WHITE);
        canvas.drawRoundRect(pos - d, 19*d, pos + d, getHeight(), d, d, paint);
        canvas.drawRoundRect(pos - 4*d, 17*d, pos + 4*d, 24*d, 2*d, 2*d, paint);
    }

    private void drawMain(Canvas canvas, float top, float bottom) {
        long start = 0;
        for (int index = 0; index < project.clips.size(); index++) {
            Project.Clip c = project.clips.get(index);
            long end = start + c.length();
            float left = x(start), right = x(end);
            if (left > getWidth()) break;
            if (right >= 0) drawClip(canvas, c, left, right, top, bottom, index);
            start = end;
        }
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

    private float viewport() { return Math.max(1, getHeight() - 32*d); }
    private float rowHeight() { return Math.max(32*d, viewport() / (rows.size() + .3f)); }
    private float rowTop(int i) { return rowHeight() * (i > mainRow ? i + .3f : i); }
    private float scrollLimit() {
        float max = rowTop(rows.size()) - viewport();
        return max < 1 ? 0 : max;
    }

    private int rowAt(float y) {
        float pos = Math.max(0, y - 29*d + yScroll) / rowHeight();
        return pos < mainRow ? (int) pos : Math.max(mainRow, (int) (pos - .3f));
    }

    private int firstVisible(List<Integer> row, long time) {
        int lo = 0, hi = row.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (project.layers.get(row.get(mid)).end() < time) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    private void drawRow(Canvas canvas, int line, float top, float bottom) {
        paint.setColor(PANEL);
        canvas.drawRoundRect(8*d, top, getWidth() - 8*d, bottom, 5*d, 5*d, paint);
        List<Integer> row = rows.get(line);
        for (int j = firstVisible(row, at(0)); j < row.size(); j++) {
            int i = row.get(j);
            Project.Layer l = project.layers.get(i);
            if (l.start >= duration || x(l.start) > getWidth()) break;
            long end = Math.min(duration, l.end());
            float a = x(l.start), b = x(end);
            if (b < 0) continue;
            float width = Math.max(2*d, b - a - 2*d);
            float r = Math.min(width / 4, 5*d);
            boolean active = i == layerIndex;
            int color = COLORS[l.kind];
            box.set(a + d, top, a + d + width, bottom);
            path.rewind();
            path.addRoundRect(box, r, r, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(path);
            paint.setColor(CONTROL);
            canvas.drawRect(box, paint);
            if (!l.hidden) {
                if (l.kind == Project.VIDEO) frames(canvas, l.clip, end - l.start, a, width, top, bottom);
                else drawItem(canvas, l, a, b, top, bottom, color, badges[line]);
            }
            canvas.drawColor(l.hidden ? 0x99101113 : 0x33000000);
            paint.setColor(active ? ACCENT : color);
            canvas.drawRect(a, bottom - 2*d, b, bottom, paint);
            if (width > 25*d) {
                String badge = l.hidden ? (l.kind == Project.SOUND ? "Sessiz" : "Gizli") : badges[line];
                paint.setTextSize(10*d);
                float left = Math.max(0, a) + 5*d;
                float center = (top + bottom) / 2;
                paint.setColor(0xda101113);
                canvas.drawRoundRect(left, center - 8*d, left + paint.measureText(badge) + 8*d,
                        center + 8*d, 4*d, 4*d, paint);
                paint.setColor(l.hidden ? MUTED : active ? ACCENT : color);
                canvas.drawText(badge, left + 4*d, center + 3*d, paint);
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
    }

    private void drawItem(Canvas canvas, Project.Layer l, float a, float b, float top, float bottom, int color, String badge) {
        paint.setColor((color & 0xffffff) | 0x39000000);
        canvas.drawRect(a, top, b, bottom, paint);
        paint.setTextSize(10*d);
        float x = Math.max(a, 0) + Math.max(32*d, paint.measureText(badge) + 18*d);
        if (l.kind == Project.PHOTO) {
            Bitmap image = thumbnails.get(l.clip.uri, -1, 132, redraw);
            if (image != null) {
                float h = bottom - top - 6*d;
                float w = Math.min(42*d, h * image.getWidth() / image.getHeight());
                box.set(x, top + 3*d, x + w, bottom - 3*d);
                paint.setColor(Color.WHITE);
                canvas.drawBitmap(image, null, box, paint);
                x += w + 5*d;
            }
        }
        if (l.kind == Project.SOUND) {
            float level = (bottom - top - 5*d) * l.clip.volume / 100f;
            long max = (Math.min(l.end(), duration) - l.start) / 2;
            float start = (float) (scale() * Math.min(l.clip.fadeIn, max));
            float end = (float) (scale() * Math.min(l.clip.fadeOut, max));
            shade.rewind();
            shade.moveTo(a, bottom);
            shade.lineTo(a + start, bottom - level);
            shade.lineTo(b - end, bottom - level);
            shade.lineTo(b, bottom);
            shade.close();
            paint.setColor((color & 0xffffff) | 0x55000000);
            canvas.drawPath(shade, paint);
        }
        float room = b - x - 4*d;
        if (room < 16*d) return;
        paint.setColor(0xfff6f7fa);
        paint.setTextSize(11*d);
        String name = l.clip.name;
        int n = name.indexOf('\n');
        if (n < 0) n = name.length();
        float baseline = (top + bottom) / 2 + 4*d;
        if (paint.measureText(name, 0, n) <= room) {
            canvas.drawText(name, 0, n, x, baseline, paint);
        } else {
            int end = paint.breakText(name, 0, n, true, room - paint.measureText("…"), null);
            if (end < 2) return;
            canvas.drawText(name, 0, end, x, baseline, paint);
            canvas.drawText("…", x + paint.measureText(name, 0, end), baseline, paint);
        }
    }

    private int hitLayer(float x, float y) {
        if (rows.size() == 1 || y < 26*d) return -1;
        int line = rowAt(y);
        if (line == mainRow || line >= rows.size()) return -1;
        List<Integer> row = rows.get(line);
        long time = at(x);
        int index = -1;
        float near = 9*d;
        for (int j = firstVisible(row, at(x - near)); j < row.size(); j++) {
            int i = row.get(j);
            Project.Layer l = project.layers.get(i);
            if (l.start >= duration || x(l.start) > x + near) break;
            if (l.contains(time)) return i;
            float dist = Math.min(Math.abs(x - x(l.start)), Math.abs(x - x(l.end())));
            if (dist < near) {
                index = i;
                near = dist;
            }
        }
        return index;
    }

    private void frames(Canvas canvas, Project.Clip clip, long length, float left,
                        float w, float top, float bottom) {
        int count = Math.max(1, Math.round(w / (50 * d)));
        float tile = w / count;
        int first = Math.max(0, (int) (-left / tile));
        Bitmap fallback = null;
        for (int i = first; i < count; i++) {
            float a = left + d + i * tile;
            if (a > getWidth()) break;
            long sample = clip.in + length * i / count;
            long interval = Math.max(50, length / count / 4);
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
    }

    private void drawClip(Canvas canvas, Project.Clip clip, float left, float right,
                          float top, float bottom, int index) {
        boolean active = layerIndex < 0 && index == selected;
        float w = Math.max(d, right - left - 2 * d);
        float radius = Math.min(6 * d, w / 4);
        box.set(left + d, top, left + d + w, bottom);
        paint.setColor(CONTROL);
        canvas.drawRoundRect(box, radius, radius, paint);
        canvas.save();
        path.rewind();
        path.addRoundRect(box, radius, radius, Path.Direction.CW);
        canvas.clipPath(path);
        frames(canvas, clip, clip.out - clip.in, left, w, top, bottom);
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

    private void touchRow() {
        if (touchedLayer >= 0) {
            Project.Layer l = project.layers.get(touchedLayer);
            layerStart = l.start;
            listener.selectLayer(touchedLayer);
            listener.onScrub(Project.clamp(at(initialX), l.start, Math.min(duration, l.end()) - 1));
        } else if (initialY >= 26*d) listener.selectLayer(-1);
    }

    @Override public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            yScroll = scroller.getCurrY();
            postInvalidateOnAnimation();
        }
    }

    private void finishScroll(boolean fling) {
        if (velocity == null) return;
        if (fling && vertical && !scaled) {
            ViewConfiguration config = ViewConfiguration.get(getContext());
            velocity.computeCurrentVelocity(1000, config.getScaledMaximumFlingVelocity());
            int speed = Math.round(-velocity.getYVelocity());
            if (Math.abs(speed) >= config.getScaledMinimumFlingVelocity()) {
                scroller.fling(0, Math.round(yScroll), 0, speed, 0, 0, 0, Math.round(scrollLimit()));
                postInvalidateOnAnimation();
            }
        }
        velocity.recycle();
        velocity = null;
    }

    @Override protected void onDetachedFromWindow() {
        scroller.forceFinished(true);
        finishScroll(false);
        super.onDetachedFromWindow();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (project == null || !isEnabled()) return false;
        pinch.onTouchEvent(e);
        if (velocity != null) velocity.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                finishScroll(false);
                boolean stopping = !scroller.isFinished();
                scroller.forceFinished(true);
                getParent().requestDisallowInterceptTouchEvent(true);
                initialOffset = offset;
                initialX = e.getX();
                initialTime = cursor;
                pan = zoom > 1 && e.getY() > 26*d && Math.abs(x(cursor) - initialX) > 20*d;
                scaled = false;
                listener.onScrubStart();
                moving = false;
                initialY = e.getY();
                initialScroll = yScroll;
                touchedLayer = hitLayer(initialX, initialY);
                pendingTouch = scrollLimit() > 0 && initialY >= 26*d;
                vertical = stopping && pendingTouch;
                if (pendingTouch) {
                    velocity = VelocityTracker.obtain();
                    velocity.addMovement(e);
                    if (vertical) pendingTouch = false;
                } else touchRow();
                break;
            case MotionEvent.ACTION_MOVE:
                if (scaled || e.getPointerCount() != 1) break;
                if (pendingTouch) {
                    float dy = Math.abs(e.getY() - initialY), dx = Math.abs(e.getX() - initialX);
                    if (Math.max(dx, dy) < 6*d) break;
                    pendingTouch = false;
                    vertical = dy > dx;
                    if (!vertical) touchRow();
                }
                if (vertical) {
                    yScroll = Math.max(0, Math.min(scrollLimit(), initialScroll + initialY - e.getY()));
                    invalidate();
                    break;
                }
                if (touchedLayer >= 0) {
                    if (!moving && Math.abs(e.getX() - initialX) < 6*d) break;
                    if (!moving) listener.beginLayerGesture();
                    moving = true;
                    listener.shiftLayer(layerStart + Math.round((e.getX() - initialX) / scale()));
                } else if (pan) {
                    offset = bound(initialOffset + (initialX - e.getX()) / scale());
                    listener.onScrub(Project.clamp(Math.round(initialTime + offset - initialOffset), 0, duration));
                } else listener.onScrub(at(e.getX()));
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                scaled = true;
                if (moving) listener.endLayerGesture(true);
                moving = false;
                break;
            case MotionEvent.ACTION_UP:
                finishScroll(true);
                if (moving) listener.endLayerGesture(false);
                if (pendingTouch && !scaled) touchRow();
                if (!scaled && !vertical && touchedLayer < 0 && (!pan || Math.abs(initialX - e.getX()) < 5*d)) {
                    listener.onScrub(at(e.getX()));
                    performClick();
                }
                listener.onScrubEnd();
                break;
            case MotionEvent.ACTION_CANCEL:
                finishScroll(false);
                if (moving) listener.endLayerGesture(true);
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
