package com.salep.editor;

import android.content.Context;
import android.graphics.Bitmap;

import androidx.media3.common.OverlaySettings;
import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.effect.BitmapOverlay;
import androidx.media3.effect.StaticOverlaySettings;

import java.io.IOException;
import java.util.List;

/** One texture per occupied still-image or text row. Change it only at edit boundaries. */
final class GraphicOverlay extends BitmapOverlay {
    private final Context context;
    private final List<Project.Layer> row;
    private final int width, height;
    private final int[] rect = new int[4];
    private final Bitmap empty = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
    private OverlaySettings settings = new StaticOverlaySettings.Builder().build();
    private long from, to;
    private Bitmap bitmap;

    GraphicOverlay(Context context, List<Project.Layer> row, int width, int height) {
        this.context = context;
        this.row = row;
        this.width = width;
        this.height = height;
    }

    @Override public OverlaySettings getOverlaySettings(long timeUs) { return settings; }

    @Override public Bitmap getBitmap(long timeUs) throws VideoFrameProcessingException {
        if (bitmap != null && timeUs >= from && timeUs < to) return bitmap;
        from = Long.MIN_VALUE;
        to = Long.MAX_VALUE;
        for (Project.Layer l : row) {
            if (timeUs >= l.end() * 1000) {
                from = l.end() * 1000;
                continue;
            }
            if (timeUs < l.start * 1000) {
                to = l.start * 1000;
                break;
            }
            from = l.start * 1000;
            to = l.end() * 1000;
            if (l.kind() == Project.TEXT) {
                bitmap = Titles.render(l, width, height);
                l.place(width, height, bitmap.getWidth(), bitmap.getHeight(), rect);
            } else {
                l.bounds(width, height, rect);
                try {
                    bitmap = Photos.load(context, l.clip.uri, Math.max(rect[2], rect[3]));
                } catch (IOException | RuntimeException error) {
                    throw new VideoFrameProcessingException(error);
                }
            }
            settings = new StaticOverlaySettings.Builder()
                    .setScale((float) rect[2] / bitmap.getWidth(), (float) rect[3] / bitmap.getHeight())
                    .setBackgroundFrameAnchor(2f * rect[0] / width - 1f, 1f - 2f * rect[1] / height)
                    .setOverlayFrameAnchor(-1f, 1f).setAlphaScale(l.opacity / 100f).build();
            return bitmap;
        }
        settings = new StaticOverlaySettings.Builder().setAlphaScale(0).build();
        return bitmap = empty;
    }
}
