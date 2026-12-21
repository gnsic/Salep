package com.salep.editor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;

import java.io.IOException;
import java.io.InputStream;

/** Decode near the displayed size. Keep alpha, including transparent PNGs, and phone orientation. */
final class Photos {
    private Photos() {}

    static void inspect(Context context, Project.Clip clip) throws IOException {
        Uri uri = Uri.parse(clip.uri);
        BitmapFactory.Options opts = bounds(context, uri);
        int angle = orientation(context, uri);
        boolean flip = angle >= 5 && angle <= 8;
        clip.width = flip ? opts.outHeight : opts.outWidth;
        clip.height = flip ? opts.outWidth : opts.outHeight;
        clip.duration = clip.out = 3000;
        clip.fps = 30;
    }

    private static BitmapFactory.Options bounds(Context context, Uri uri) throws IOException {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        try (InputStream stream = context.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(stream, null, opts);
        }
        if (opts.outWidth <= 0 || opts.outHeight <= 0) throw new IOException("Görsel okunamadı");
        return opts;
    }

    private static int orientation(Context context, Uri uri) {
        try (InputStream stream = context.getContentResolver().openInputStream(uri)) {
            if (stream != null) return new ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
        } catch (IOException | RuntimeException ignored) {
            // Formats without EXIF already use their display orientation.
        }
        return 1;
    }

    static Bitmap load(Context context, String path, int px) throws IOException {
        Uri uri = Uri.parse(path);
        BitmapFactory.Options opts = bounds(context, uri);
        int edge = Math.max(opts.outWidth, opts.outHeight);
        int target = Math.max(1, Math.min(px, 4096));
        opts.inJustDecodeBounds = false;
        opts.inSampleSize = Math.max(1, Integer.highestOneBit(edge / target));
        while ((long) (opts.outWidth / opts.inSampleSize) * (opts.outHeight / opts.inSampleSize) > 9_000_000) {
            opts.inSampleSize *= 2;
        }
        Bitmap input;
        try (InputStream stream = context.getContentResolver().openInputStream(uri)) {
            input = BitmapFactory.decodeStream(stream, null, opts);
        }
        if (input == null) throw new IOException("Görsel açılamadı");
        Matrix matrix = new Matrix();
        switch (orientation(context, uri)) {
            case 2 -> matrix.setScale(-1, 1);
            case 3 -> matrix.setRotate(180);
            case 4 -> matrix.setScale(1, -1);
            case 5 -> { matrix.setRotate(90); matrix.postScale(-1, 1); }
            case 6 -> matrix.setRotate(90);
            case 7 -> { matrix.setRotate(-90); matrix.postScale(-1, 1); }
            case 8 -> matrix.setRotate(-90);
        }
        float scale = Math.min(1f, (float) target / Math.max(input.getWidth(), input.getHeight()));
        matrix.postScale(scale, scale);
        Bitmap output = Bitmap.createBitmap(input, 0, 0, input.getWidth(), input.getHeight(), matrix, true);
        if (output != input) input.recycle();
        output.setDensity(Bitmap.DENSITY_NONE);
        return output;
    }
}
