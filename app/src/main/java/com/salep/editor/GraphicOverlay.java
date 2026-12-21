package com.salep.editor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;

import androidx.media3.common.OverlaySettings;
import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.effect.BitmapOverlay;
import androidx.media3.effect.StaticOverlaySettings;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** One cached texture per media type, independent of the number of rows or GPU samplers. */
final class GraphicOverlay extends BitmapOverlay {
    private final Context context;
    private final List<List<Project.Layer>> rows;
    private final int width, height;
    private final int[] rect = new int[4];
    private final Bitmap empty = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
    private final List<Project.Layer> active = new ArrayList<>();
    private OverlaySettings settings = new StaticOverlaySettings.Builder().build();
    private long from, to;
    private Bitmap bitmap;

    GraphicOverlay(Context context, List<List<Project.Layer>> rows, int width, int height) {
        this.context = context;
        this.rows = rows;
        this.width = width;
        this.height = height;
    }

    @Override public OverlaySettings getOverlaySettings(long timeUs) { return settings; }

    @Override public Bitmap getBitmap(long timeUs) throws VideoFrameProcessingException {
        if (bitmap != null && timeUs >= from && timeUs < to) return bitmap;
        from = Long.MIN_VALUE;
        to = Long.MAX_VALUE;
        active.clear();
        for (List<Project.Layer> row : rows) {
            int lo = 0, hi = row.size();
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (row.get(mid).end() * 1000 <= timeUs) lo = mid + 1;
                else hi = mid;
            }
            if (lo > 0) from = Math.max(from, row.get(lo - 1).end() * 1000);
            if (lo == row.size()) continue;
            Project.Layer l = row.get(lo);
            if (timeUs < l.start * 1000) {
                to = Math.min(to, l.start * 1000);
            } else {
                from = Math.max(from, l.start * 1000);
                to = Math.min(to, l.end() * 1000);
                active.add(l);
            }
        }
        if (active.isEmpty()) {
            settings = new StaticOverlaySettings.Builder().setAlphaScale(0).build();
            return bitmap = empty;
        }
        try {
            return bitmap = render();
        } catch (IOException | RuntimeException error) {
            throw new VideoFrameProcessingException(error);
        }
    }

    private Bitmap render() throws IOException {
        Rect bounds = new Rect();
        List<Titles.Line> lines = new ArrayList<>();
        for (Project.Layer l : active) {
            if (l.kind == Project.TEXT) {
                Titles.Line line = new Titles.Line(l.title(), width, height);
                lines.add(line);
                bounds.union(line.area);
            } else {
                l.bounds(width, height, rect);
                bounds.union(rect[0], rect[1], rect[0] + rect[2], rect[1] + rect[3]);
            }
        }
        StaticOverlaySettings.Builder placement = new StaticOverlaySettings.Builder()
                .setBackgroundFrameAnchor(2f * bounds.left / width - 1f, 1f - 2f * bounds.top / height)
                .setOverlayFrameAnchor(-1f, 1f);
        // Keep the common case of one photo on the direct upload path.
        if (lines.isEmpty() && active.size() == 1) {
            Project.Layer l = active.get(0);
            Bitmap input = Photos.load(context, l.clip.uri, Math.max(rect[2], rect[3]));
            settings = placement.setScale((float) rect[2] / input.getWidth(), (float) rect[3] / input.getHeight())
                    .setAlphaScale(l.opacity / 100f).build();
            return input;
        }
        Bitmap output = Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        canvas.translate(-bounds.left, -bounds.top);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Rect target = new Rect();
        for (int i = 0; i < active.size(); i++) {
            Project.Layer l = active.get(i);
            int alpha = Math.round(l.opacity * 2.55f);
            if (!lines.isEmpty()) {
                Titles.Line line = lines.get(i);
                Rect a = line.area;
                if (alpha < 255) canvas.saveLayerAlpha(a.left, a.top, a.right, a.bottom, alpha);
                line.draw(canvas);
                if (alpha < 255) canvas.restore();
            } else {
                l.bounds(width, height, rect);
                target.set(rect[0], rect[1], rect[0] + rect[2], rect[1] + rect[3]);
                Bitmap image = Photos.load(context, l.clip.uri, Math.max(rect[2], rect[3]));
                paint.setAlpha(alpha);
                canvas.drawBitmap(image, null, target, paint);
                image.recycle();
            }
        }
        settings = placement.build();
        return output;
    }
}
