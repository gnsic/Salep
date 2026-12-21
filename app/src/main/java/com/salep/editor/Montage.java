package com.salep.editor;

import android.content.Context;

import androidx.media3.common.C;
import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.SpeedParameters;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.GainProcessor;
import androidx.media3.common.audio.SpeedProvider;
import androidx.media3.effect.Brightness;
import androidx.media3.effect.Contrast;
import androidx.media3.effect.HslAdjustment;
import androidx.media3.effect.OverlayEffect;
import androidx.media3.effect.Presentation;
import androidx.media3.effect.RgbAdjustment;
import androidx.media3.effect.ScaleAndRotateTransformation;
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

    static Composition basePreview(Project project, int shortSide) {
        return build(null, project, shortSide, 30);
    }

    static Composition build(Context context, Project project, int shortSide, int maxFps) {
        boolean layered = context != null && !project.layers.isEmpty();
        int[] size = project.canvas(shortSide);
        List<EditedMediaItem> items = new ArrayList<>();
        boolean audio = false;
        long startUs = 0;
        for (int i = 0; i < project.clips.size(); i++) {
            Project.Clip c = project.clips.get(i);
            boolean audible = c.hasAudio && c.volume > 0;
            audio |= audible;
            EditedMediaItem.Builder clip = source(c, c.in, c.out)
                    .setRemoveAudio(!audible)
                    .setEffects(new Effects(audible
                            ? gain(c.volume, c.fadeIn, c.fadeOut, c.length()) : Collections.emptyList(),
                            picture(c, size[0], size[1], startUs, project.fade(i), project.fade(i + 1))));
            startUs += c.lengthUs();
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
        LayerComposition layout = layered
                ? LayerComposition.append(project, size[0], size[1], maxFps, sequences) : null;
        sequences.add(audio ? EditedMediaItemSequence.withAudioAndVideoFrom(items)
                : EditedMediaItemSequence.withVideoFrom(items));
        if (layered) LayerComposition.sounds(project, sequences);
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
        Composition.Builder result = new Composition.Builder(sequences);
        if (layout != null) result.setVideoCompositorSettings(layout);
        if (layered && LayerComposition.graphics(context, project, size, result)) passthrough = false;
        return result
                .setHdrMode(passthrough ? Composition.HDR_MODE_KEEP_HDR
                        : Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
                .build();
    }

    static EditedMediaItem.Builder source(Project.Source s, long start, long end) {
        MediaItem.Builder item = new MediaItem.Builder().setUri(s.uri);
        if (start > 0 || end < s.duration) {
            MediaItem.ClippingConfiguration.Builder clip = new MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(start);
            if (end < s.duration) clip.setEndPositionMs(end);
            item.setClippingConfiguration(clip.build());
        }
        return new EditedMediaItem.Builder(item.build()).setDurationUs(s.duration * 1000L);
    }

    static List<AudioProcessor> gain(int volume, int fadeIn, int fadeOut, long length) {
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

    private static List<Effect> picture(Project.Clip c, int w, int h, long startUs,
                                        int intro, int outro) {
        List<Effect> fx = new ArrayList<>();
        if (c.rotation != 0 || c.mirror) {
            fx.add(new ScaleAndRotateTransformation.Builder().setScale(c.mirror ? -1 : 1, 1)
                    .setRotationDegrees(-c.rotation).build());
        }
        if (c.zoom > 100 || c.endZoom > 0 || c.panX != 0 || c.panY != 0) {
            fx.add(new Framing(c, startUs, w, h));
        } else if (w != c.displayWidth() || h != c.displayHeight()) {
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
        for (Project.Title t : c.titles) {
            if (!c.shows(t)) continue;
            fx.add(new OverlayEffect(Collections.singletonList(new Titles(c, startUs, w, h))));
            break;
        }
        if (intro != 0 || outro != 0) fx.add(new Dip(startUs, c.lengthUs(), intro, outro));
        return fx;
    }

    /** The same matrix handles a static crop and a move between two framing keyframes. */
    private static final class Framing implements androidx.media3.effect.GlMatrixTransformation {
        final float[] matrix = new float[16];
        final Project.Clip clip;
        final long startUs, lengthUs;
        final int width, height;
        float baseX, baseY;

        Framing(Project.Clip clip, long startUs, int width, int height) {
            this.clip = clip.copy();
            this.startUs = startUs;
            this.lengthUs = clip.lengthUs();
            this.width = width;
            this.height = height;
            matrix[10] = matrix[15] = 1;
        }

        @Override public androidx.media3.common.util.Size configure(int inputWidth, int inputHeight) {
            float ratio = ((float) inputWidth / inputHeight) / ((float) width / height);
            baseX = clip.fill ? Math.max(1, ratio) : Math.min(1, ratio);
            baseY = baseX / ratio;
            return new androidx.media3.common.util.Size(width, height);
        }

        @Override public float[] getGlMatrixArray(long timeUs) {
            float t = clip.endZoom == 0 ? 0 : Math.min(1, Math.max(0, (float) (timeUs - startUs) / lengthUs));
            float scale = (clip.zoom + (clip.endZoom - clip.zoom) * t) / 100f;
            float x = (clip.panX + (clip.endX - clip.panX) * t) / 100f;
            float y = (clip.panY + (clip.endY - clip.panY) * t) / 100f;
            matrix[0] = baseX * scale;
            matrix[5] = baseY * scale;
            matrix[12] = -x * Math.max(0, matrix[0] - 1);
            matrix[13] = y * Math.max(0, matrix[5] - 1);
            return matrix;
        }
    }

    /** Dip to black or white. Media3 combines this with adjacent colour operations on the GPU. */
    private static final class Dip implements androidx.media3.effect.RgbMatrix {
        final float[] matrix = new float[16];
        final long startUs, lengthUs, introUs, outroUs;

        Dip(long startUs, long lengthUs, int intro, int outro) {
            this.startUs = startUs;
            this.lengthUs = lengthUs;
            introUs = intro * 1000L;
            outroUs = outro * 1000L;
            matrix[15] = 1;
        }

        @Override public float[] getMatrix(long timeUs, boolean useHdr) {
            long local = Project.clamp(timeUs - startUs, 0, lengthUs);
            boolean first = local <= lengthUs / 2;
            long duration = first ? introUs : outroUs;
            float amount = duration == 0 ? 1 : Math.min(1f,
                    (float) (first ? local : lengthUs - local) / Math.abs(duration));
            matrix[0] = matrix[5] = matrix[10] = amount;
            matrix[12] = matrix[13] = matrix[14] = duration < 0 ? 1f - amount : 0;
            return matrix;
        }
    }
}
