package com.salep.editor;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.OverlaySettings;
import androidx.media3.common.VideoCompositorSettings;
import androidx.media3.common.util.Size;
import androidx.media3.effect.Presentation;
import androidx.media3.effect.StaticOverlaySettings;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.EditedMediaItemSequence;
import androidx.media3.transformer.Effects;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Each occupied lane is one Media3 sequence, even when it contains many different files. */
final class LayerComposition implements VideoCompositorSettings {
    private static final OverlaySettings CLEAR = new StaticOverlaySettings.Builder().setAlphaScale(0).build();
    private static final OverlaySettings BASE = new StaticOverlaySettings.Builder().build();
    private final Size output;
    private final List<List<Span>> spans = new ArrayList<>(2);

    private LayerComposition(int width, int height) {
        output = new Size(width, height);
    }

    static LayerComposition append(Project project, int width, int height, int maxFps,
                                   List<EditedMediaItemSequence> sequences) {
        long duration = project.duration();
        LayerComposition layout = new LayerComposition(width, height);
        // Media3 draws in reverse sequence order. Its frontmost stream supplies all output
        // timestamps. A transparent two-pixel still keeps the cadence of the main timeline
        // independent of gaps or slow overlays, without allocating another video decoder.
        int fps = 1;
        for (Project.Clip c : project.clips) fps = Math.max(fps, Math.round(c.fps * c.speed / 100f));
        for (Project.Layer layer : project.layers) {
            if (!layer.hidden && layer.start < duration) fps = Math.max(fps, Math.round(layer.clip.fps));
        }
        fps = Math.min(fps, maxFps == 0 ? 60 : maxFps);
        for (int lane = 1; lane >= 0; lane--) {
            List<Project.Layer> row = new ArrayList<>();
            boolean audio = false;
            for (Project.Layer layer : project.layers) {
                if (layer.hidden || layer.lane != lane || layer.start >= duration) continue;
                row.add(layer);
                audio |= layer.clip.hasAudio && layer.clip.volume > 0;
            }
            if (row.isEmpty()) continue;
            if (sequences.isEmpty()) {
                MediaItem clock = new MediaItem.Builder()
                        .setUri("android.resource://com.salep.editor/" + R.raw.timing)
                        .setMimeType(MimeTypes.IMAGE_PNG).setImageDurationMs(duration).build();
                sequences.add(EditedMediaItemSequence.withVideoFrom(Collections.singletonList(
                        new EditedMediaItem.Builder(clock).setFrameRate(fps).build())));
            }
            row.sort(Comparator.comparingLong(l -> l.start));
            Set<Integer> tracks = new HashSet<>();
            tracks.add(C.TRACK_TYPE_VIDEO);
            if (audio) tracks.add(C.TRACK_TYPE_AUDIO);
            EditedMediaItemSequence.Builder sequence = new EditedMediaItemSequence.Builder(tracks);
            List<Span> spans = new ArrayList<>();
            long previous = 0;
            int[] rect = new int[4];
            for (Project.Layer l : row) {
                if (l.start > previous) sequence.addGap((l.start - previous) * 1000);
                long end = Math.min(duration, l.end());
                l.bounds(width, height, rect);
                Project.Clip c = l.clip;
                boolean audible = c.hasAudio && c.volume > 0;
                // Resize before compositing so the queued GL textures only cover the inset.
                Presentation fit = Presentation.createForWidthAndHeight(rect[2], rect[3],
                        Presentation.LAYOUT_STRETCH_TO_FIT);
                sequence.addItem(Montage.source(c, c.in, c.in + end - l.start)
                        .setRemoveAudio(!audible)
                        .setFrameRate(fps)
                        .setEffects(new Effects(audible ? Montage.gain(c.volume, 0, 0, end - l.start)
                                : Collections.emptyList(), Collections.singletonList(fit))).build());
                spans.add(new Span(l.start, end, new StaticOverlaySettings.Builder()
                        .setBackgroundFrameAnchor(2f * rect[0] / width - 1f, 1f - 2f * rect[1] / height)
                        .setOverlayFrameAnchor(-1f, 1f)
                        .setAlphaScale(l.opacity / 100f).build()));
                previous = end;
            }
            if (previous < duration) sequence.addGap((duration - previous) * 1000);
            sequences.add(sequence.build());
            layout.spans.add(spans);
        }
        return layout.spans.isEmpty() ? null : layout;
    }

    @Override public Size getOutputSize(List<Size> inputs) { return output; }

    @Override public OverlaySettings getOverlaySettings(int input, long timeUs) {
        if (input == 0) return CLEAR;
        if (input > spans.size()) return BASE;
        List<Span> row = spans.get(input - 1);
        int low = 0, high = row.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            Span span = row.get(mid);
            if (timeUs < span.startUs) high = mid;
            else if (timeUs >= span.endUs) low = mid + 1;
            else return span.settings;
        }
        return CLEAR;
    }

    private static final class Span {
        final long startUs, endUs;
        final OverlaySettings settings;
        Span(long from, long to, OverlaySettings settings) {
            startUs = from * 1000;
            endUs = to * 1000;
            this.settings = settings;
        }
    }
}
