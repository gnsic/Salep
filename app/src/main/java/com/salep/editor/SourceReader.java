package com.salep.editor;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.IOException;

import static android.media.MediaMetadataRetriever.*;

final class SourceReader {
    private SourceReader() {}

    static Project.Source read(Context context, Uri uri, int action) throws IOException {
        boolean music = action == MainActivity.MUSIC;
        boolean sound = action == MainActivity.SOUND;
        boolean picture = action == MainActivity.PHOTO;
        Project.Source source = music ? new Project.Music() : new Project.Clip();
        source.uri = uri.toString();
        source.name = name(context, uri, music ? "Müzik" : sound ? "Ses" : picture ? "Görsel" : "Video");
        if (picture) {
            Photos.inspect(context, (Project.Clip) source);
        } else readMedia(context, uri, source, music, sound);

        if ("content".equals(uri.getScheme())) {
            context.getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        return source;
    }

    private static void readMedia(Context context, Uri uri, Project.Source source,
                                  boolean music, boolean sound) throws IOException {

        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(context, uri);
            source.duration = Long.parseLong(r.extractMetadata(METADATA_KEY_DURATION));
            boolean audio = "yes".equals(r.extractMetadata(METADATA_KEY_HAS_AUDIO));
            if (music || sound) {
                if (!audio || source.duration < (music ? 250 : Project.MIN_CLIP)) throw new IOException("Ses parçası yok");
                if (sound) {
                    Project.Clip c = (Project.Clip) source;
                    c.hasAudio = true;
                    c.out = c.duration;
                    c.volume = 70;
                }
            } else {
                Project.Clip c = (Project.Clip) source;
                if (source.duration < Project.MIN_CLIP ||
                        !"yes".equals(r.extractMetadata(METADATA_KEY_HAS_VIDEO))) {
                    throw new IOException("Video parçası yok");
                }
                c.width = integer(r, METADATA_KEY_VIDEO_WIDTH);
                c.height = integer(r, METADATA_KEY_VIDEO_HEIGHT);
                if (c.width <= 0 || c.height <= 0) throw new IOException("Geçersiz video boyutu");
                if (integer(r, METADATA_KEY_VIDEO_ROTATION) % 180 != 0) {
                    int temp = c.width;
                    c.width = c.height;
                    c.height = temp;
                }
                c.hasAudio = audio;
                c.out = c.duration;
                if (android.os.Build.VERSION.SDK_INT >= 28) {
                    c.fps = integer(r, METADATA_KEY_VIDEO_FRAME_COUNT) * 1000f / c.duration;
                }
                if (c.fps < 1 || c.fps > 240) c.fps = 30;
            }
        } finally {
            r.release();
        }
    }

    private static int integer(MediaMetadataRetriever r, int key) {
        try {
            return Integer.parseInt(r.extractMetadata(key));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static String name(Context context, Uri uri, String fallback) {
        try (Cursor cursor = context.getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String displayName = cursor.getString(0);
                if (displayName != null && !displayName.trim().isEmpty()) return displayName;
            }
        } catch (RuntimeException ignored) {
            // A display name is optional for content providers.
        }
        return fallback;
    }
}
