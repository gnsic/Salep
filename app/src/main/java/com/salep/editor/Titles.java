package com.salep.editor;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;

import androidx.media3.common.OverlaySettings;
import androidx.media3.effect.BitmapOverlay;
import androidx.media3.effect.StaticOverlaySettings;

import java.util.ArrayList;

/** One texture per clip, updated only when a caption enters or leaves the frame. */
final class Titles extends BitmapOverlay {
    private final Project.Clip clip;
    private final long startUs;
    private final int width, height;
    private long validFrom, validTo;
    private Bitmap bitmap;
    private OverlaySettings settings;

    Titles(Project.Clip c, long startUs, int width, int height) {
        clip = c.copy();
        this.startUs = startUs;
        this.width = width;
        this.height = height;
    }

    @Override public OverlaySettings getOverlaySettings(long timeUs) {
        prepare(timeUs);
        return settings;
    }

    @Override public Bitmap getBitmap(long timeUs) {
        prepare(timeUs);
        return bitmap;
    }

    private void prepare(long timeUs) {
        if (bitmap != null && timeUs >= validFrom && timeUs < validTo) return;
        validFrom = Long.MIN_VALUE;
        validTo = Long.MAX_VALUE;
        Rect bounds = new Rect();
        ArrayList<Line> active = new ArrayList<>();
        for (Project.Title title : clip.titles) {
            if (!clip.shows(title) || title.value.isEmpty()) continue;
            long in = title.from <= clip.in ? Long.MIN_VALUE : startUs + clip.localAt(title.from) * 1000;
            long out = title.to >= clip.out ? Long.MAX_VALUE : startUs + clip.localAt(title.to) * 1000;
            if (timeUs < in) validTo = Math.min(validTo, in);
            else if (timeUs >= out) validFrom = Math.max(validFrom, out);
            else {
                validFrom = Math.max(validFrom, in);
                validTo = Math.min(validTo, out);
                Line line = new Line(title, width, height);
                bounds.union(line.area);
                active.add(line);
            }
        }
        int w = Math.max(1, bounds.width()), h = Math.max(1, bounds.height());
        bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.translate(-bounds.left, -bounds.top);
        for (Line line : active) line.draw(canvas);
        settings = new StaticOverlaySettings.Builder()
                .setOverlayFrameAnchor(-1, 1)
                .setBackgroundFrameAnchor(-1f + 2f * bounds.left / width, 1f - 2f * bounds.top / height)
                .build();
    }

    /** The same tight text texture is used on the preview canvas and in the MP4. */
    static Bitmap render(Project.Layer layer, int width, int height) {
        Line line = new Line(layer.title(), width, height);
        Bitmap bitmap = Bitmap.createBitmap(Math.max(1, line.area.width()), Math.max(1, line.area.height()),
                Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.translate(-line.area.left, -line.area.top);
        line.draw(canvas);
        return bitmap;
    }

    /** During text editing move the already measured labels without restarting the decoder. */
    static final class Live extends View {
        final int index;
        final Project project;
        private final Project.Clip clip;
        private final ArrayList<Line> lines = new ArrayList<>();
        private final long start;
        private final int width, height;
        private long cursor;

        Live(Editor editor, int index) {
            super(editor.context);
            this.index = index;
            project = editor.display();
            clip = project.clips.get(index);
            start = project.start(index);
            int[] size = project.canvas(0);
            size = project.canvas(Math.min(720, Math.min(size[0], size[1])));
            width = size[0];
            height = size[1];
            refresh();
        }

        void refresh() {
            lines.clear();
            for (Project.Title t : clip.titles) {
                if (clip.shows(t)) lines.add(new Line(t, width, height));
            }
            position();
        }

        void position() {
            cursor = project.cursor;
            invalidate();
        }

        boolean needsSeek() { return cursor != project.cursor; }

        float travel(Project.Title title, boolean horizontal) {
            for (Line line : lines) {
                if (line.title == title) {
                    float available = horizontal ? getWidth() * (1f - (float) line.area.width() / width)
                            : getHeight() * (1f - (float) line.area.height() / height);
                    return Math.max(1, available);
                }
            }
            return 1;
        }

        @Override protected void onDraw(Canvas canvas) {
            long local = cursor - start;
            long length = clip.length();
            if (local < 0 || local >= length) return;
            long time = clip.sourceAt(local);
            int fade = Math.abs(project.fade(index + (local < length / 2 ? 0 : 1)));
            float opacity = fade == 0 ? 1 : Math.min(1f, (float) Math.min(local, length - local) / fade);
            canvas.scale((float) getWidth() / width, (float) getHeight() / height);
            for (Line line : lines) {
                if (time < line.title.from || time >= line.title.to) continue;
                line.position(width, height);
                if (opacity < 1) canvas.saveLayerAlpha(null, Math.round(opacity * 255));
                line.draw(canvas);
                if (opacity < 1) canvas.restore();
            }
        }
    }

    private static final class Line {
        final Rect area = new Rect();
        final StaticLayout layout;
        final Project.Title title;
        final int pad;
        final Paint backing = new Paint(Paint.ANTI_ALIAS_FLAG);

        Line(Project.Title t, int width, int height) {
            title = t;
            TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Montage.COLORS[t.color]);
            paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            float size = Math.min(width, height) * t.size / 100f;
            StaticLayout lines;
            do {
                paint.setTextSize(size);
                int wrap = Math.max(1, Math.min((int) (width * .84f),
                        (int) Math.ceil(Layout.getDesiredWidth(t.value, paint)) + 1));
                lines = StaticLayout.Builder.obtain(t.value, 0, t.value.length(), paint, wrap)
                        .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build();
                size *= .92f;
            } while (lines.getHeight() > height * .66f && size > 4);
            layout = lines;
            pad = Math.max(1, Math.round(paint.getTextSize() * .32f));
            if (!t.box) paint.setShadowLayer(pad * .45f, 0, 1, 0xbb000000);
            backing.setColor(title.color == Montage.COLORS.length - 1 ? 0xe6ffffff : 0xb0000000);
            position(width, height);
        }

        void position(int width, int height) {
            int w = layout.getWidth() + pad * 2, h = layout.getHeight() + pad * 2;
            int left = Math.max(0, Math.round((width - w) * title.x / 100f));
            int top = Math.max(0, Math.round((height - h) * title.y / 100f));
            area.set(left, top, left + w, top + h);
        }

        void draw(Canvas canvas) {
            if (title.box) {
                canvas.drawRoundRect(area.left, area.top, area.right, area.bottom, pad / 2f, pad / 2f, backing);
            }
            canvas.save();
            canvas.translate(area.left + pad, area.top + pad);
            layout.draw(canvas);
            canvas.restore();
        }
    }
}
