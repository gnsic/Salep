package com.salep.editor;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import androidx.media3.common.C;
import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.OverlaySettings;
import androidx.media3.common.SpeedParameters;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.GainProcessor;
import androidx.media3.common.audio.SpeedProvider;
import androidx.media3.effect.BitmapOverlay;
import androidx.media3.effect.Brightness;
import androidx.media3.effect.Contrast;
import androidx.media3.effect.Crop;
import androidx.media3.effect.HslAdjustment;
import androidx.media3.effect.OverlayEffect;
import androidx.media3.effect.Presentation;
import androidx.media3.effect.RgbAdjustment;
import androidx.media3.effect.ScaleAndRotateTransformation;
import androidx.media3.effect.StaticOverlaySettings;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.EditedMediaItemSequence;
import androidx.media3.transformer.Effects;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The same non-destructive edit list feeds both CompositionPlayer and Transformer. */
final class Montage {
    static final int[] COLORS = {0xffffffff, 0xffffdf60, 0xff71f4d3, 0xffff9a96, 0xff121314};

    private Montage() {}

    static Composition build(Project project, int shortSide, int maxFps) {
        int[] size = project.canvas(shortSide);
        List<EditedMediaItem> items = new ArrayList<>();
        boolean audio = false;
        for (Project.Clip c : project.clips) {
            boolean audible = c.hasAudio && c.volume > 0;
            audio |= audible;
            EditedMediaItem.Builder clip = source(c, c.in, c.out)
                    .setRemoveAudio(!audible)
                    .setEffects(new Effects(audible
                            ? gain(c.volume, c.fadeIn, c.fadeOut, c.length()) : Collections.emptyList(),
                            picture(c, size[0], size[1])));
            if (c.speed != 100) {
                float factor = c.speed / 100f;
                clip.setSpeed(new SpeedParameters(new SpeedProvider() {
                    @Override public float getSpeed(long timeUs) { return factor; }
                    @Override public long getNextSpeedChangeTimeUs(long timeUs) { return C.TIME_UNSET; }
                }, true));
            }
            if (maxFps > 0) clip.setFrameRate(maxFps);
            items.add(clip.build());
        }
        List<EditedMediaItemSequence> sequences = new ArrayList<>();
        sequences.add(audio ? EditedMediaItemSequence.withAudioAndVideoFrom(items)
                : EditedMediaItemSequence.withVideoFrom(items));
        Project.Music music = project.music;
        if (music != null && music.volume > 0) {
            long end = Math.min(music.duration, music.offset + project.duration());
            EditedMediaItem track = source(music, music.offset, end)
                    .setRemoveVideo(true)
                    .setEffects(new Effects(gain(music.volume, 0, 0, end - music.offset),
                            Collections.emptyList())).build();
            sequences.add(new EditedMediaItemSequence.Builder(Collections.singleton(C.TRACK_TYPE_AUDIO))
                    .addItem(track).setIsLooping(music.loop && end - music.offset < project.duration())
                    .build());
        }
        // Setting a tone-map mode unconditionally forces even unchanged SDR video to re-encode.
        // Leave a simple clip eligible for Media3's passthrough path (for example, mute or end trim).
        boolean passthrough = sequences.size() == 1 && items.size() == 1 && maxFps == 0
                && items.get(0).effects.videoEffects.isEmpty() && project.clips.get(0).speed == 100
                && project.clips.get(0).in == 0;
        return new Composition.Builder(sequences)
                .setHdrMode(passthrough ? Composition.HDR_MODE_KEEP_HDR
                        : Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
                .build();
    }

    private static EditedMediaItem.Builder source(Project.Source s, long start, long end) {
        MediaItem.Builder item = new MediaItem.Builder().setUri(s.uri);
        if (start > 0 || end < s.duration) {
            MediaItem.ClippingConfiguration.Builder clip = new MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(start);
            if (end < s.duration) clip.setEndPositionMs(end);
            item.setClippingConfiguration(clip.build());
        }
        return new EditedMediaItem.Builder(item.build()).setDurationUs(s.duration * 1000L);
    }

    private static List<AudioProcessor> gain(int volume, int fadeIn, int fadeOut, long length) {
        if (volume == 100 && fadeIn == 0 && fadeOut == 0) return Collections.emptyList();
        float level = volume / 100f;
        long in = Math.min(fadeIn, length / 2);
        long out = Math.min(fadeOut, length / 2);
        // Keep the per-sample path allocation-free. Use the same integer boundaries for the
        // fade and the unity fast path, including at 44.1 kHz and fractional-second cuts.
        GainProcessor.GainProvider gain = new GainProcessor.GainProvider() {
            @Override public float getGainFactorAtSamplePosition(long frame, int rate) {
                if (in == 0 && out == 0) return level;
                long time = frame * 1000;
                if (time < in * rate) return level * time / (in * rate);
                long remaining = length * rate - time;
                if (out > 0 && remaining < out * rate) return level * Math.max(0, remaining) / (out * rate);
                return level;
            }

            @Override public long isUnityUntil(long frame, int rate) {
                if (volume != 100 || frame * 1000 < in * rate) return C.TIME_UNSET;
                if (out == 0) return C.TIME_END_OF_SOURCE;
                long boundary = (length - out) * rate / 1000 + 1;
                return frame < boundary ? boundary : C.TIME_UNSET;
            }
        };
        return Collections.singletonList(new GainProcessor(gain));
    }

    private static List<Effect> picture(Project.Clip c, int w, int h) {
        List<Effect> fx = new ArrayList<>();
        if (c.rotation != 0 || c.mirror) {
            fx.add(new ScaleAndRotateTransformation.Builder().setScale(c.mirror ? -1 : 1, 1)
                    .setRotationDegrees(-c.rotation).build());
        }
        if (c.zoom > 100) {
            float edge = 100f / c.zoom;
            fx.add(new Crop(-edge, edge, -edge, edge));
        }
        if (w != c.displayWidth() || h != c.displayHeight() || c.zoom > 100) {
            fx.add(Presentation.createForWidthAndHeight(w, h, c.fill
                    ? Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP : Presentation.LAYOUT_SCALE_TO_FIT));
        }
        if (c.brightness != 0) fx.add(new Brightness(c.brightness * .0025f));
        if (c.contrast != 0) fx.add(new Contrast(c.contrast * .006f));
        if (c.warmth != 0) fx.add(new RgbAdjustment.Builder().setRedScale(1 + c.warmth * .003f)
                .setBlueScale(1 - c.warmth * .003f).build());
        if (c.saturation != 0) {
            fx.add(new HslAdjustment.Builder().adjustSaturation(c.saturation).build());
        }
        if (!c.text.isEmpty()) {
            fx.add(new OverlayEffect(Collections.singletonList(new Caption(c.copy(), w, h))));
        }
        return fx;
    }

    /** Render the text once, lazily on the processing thread, at the actual output resolution. */
    private static final class Caption extends BitmapOverlay {
        private final Project.Clip clip;
        private final int width, height;
        private final OverlaySettings settings;
        private Bitmap image;

        Caption(Project.Clip c, int w, int h) {
            clip = c;
            width = w;
            height = h;
            int anchor = 1 - c.textPosition;
            settings = new StaticOverlaySettings.Builder()
                    .setOverlayFrameAnchor(0, anchor)
                    .setBackgroundFrameAnchor(0, .84f * anchor).build();
        }

        @Override public OverlaySettings getOverlaySettings(long timeUs) { return settings; }

        @Override public Bitmap getBitmap(long timeUs) {
            if (image != null) return image;
            TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(COLORS[clip.textColor]);
            paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            float size = Math.min(width, height) * clip.textSize / 100f;
            StaticLayout lines;
            do {
                paint.setTextSize(size);
                int wrap = Math.max(1, Math.min((int) (width * .84f),
                        (int) Math.ceil(Layout.getDesiredWidth(clip.text, paint)) + 1));
                lines = StaticLayout.Builder.obtain(clip.text, 0, clip.text.length(), paint, wrap)
                        .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build();
                size *= .92f;
            } while (lines.getHeight() > height * .66f && size > 4);
            int pad = Math.max(1, Math.round(paint.getTextSize() * .32f));
            image = Bitmap.createBitmap(lines.getWidth() + 2 * pad, lines.getHeight() + pad * 2,
                    Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(image);
            if (clip.textBox) {
                Paint backing = new Paint(Paint.ANTI_ALIAS_FLAG);
                backing.setColor(clip.textColor == COLORS.length - 1 ? 0xe6ffffff : 0xb0000000);
                canvas.drawRoundRect(0, 0, image.getWidth(), image.getHeight(), pad / 2f, pad / 2f, backing);
            } else {
                paint.setShadowLayer(pad * .45f, 0, 1, 0xbb000000);
            }
            canvas.translate(pad, pad);
            lines.draw(canvas);
            return image;
        }
    }
}
