package com.salep.editor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Source times and timeline times are milliseconds. Edits never modify the input files. */
final class Project {
    static final long MIN_CLIP = 100;
    static final String[] RATIOS = {"Özgün", "16:9", "9:16", "1:1", "4:5"};
    private static final double[] ASPECTS = {0, 16d / 9, 9d / 16, 1, 4d / 5};

    String id;
    String name = "";
    ArrayList<Clip> clips = new ArrayList<>();
    ArrayList<Layer> layers = new ArrayList<>();
    int ratio;
    // Milliseconds across a cut. Positive = black, negative = white, zero = hard cut.
    int outro;
    Music music;
    long cursor;

    Project() { this(UUID.randomUUID().toString()); }
    private Project(String id) { this.id = id; }

    static class Source implements Cloneable {
        String uri, name;
        long duration;
        int volume = 100;

        @Override public Source clone() {
            try {
                return (Source) super.clone();
            } catch (CloneNotSupportedException e) {
                throw new AssertionError(e);
            }
        }
    }

    static final class Music extends Source {
        long offset;
        boolean loop = true;

        Music() { volume = 35; }
    }

    /** An independent, real-time clip on the project clock. Lane 1 is in front of lane 0. */
    static final class Layer {
        Clip clip;
        long start;
        int lane;
        int x = 94, y = 7, size = 38, opacity = 100;
        boolean hidden;

        long end() { return start + clip.out - clip.in; }
        boolean contains(long ms) { return ms >= start && ms < end(); }

        Layer copy() {
            Layer l = new Layer();
            l.clip = clip.copy();
            l.start = start;
            l.lane = lane;
            l.x = x;
            l.y = y;
            l.size = size;
            l.opacity = opacity;
            l.hidden = hidden;
            return l;
        }

        // The coordinates describe the available travel of the fitted rectangle.
        // Preview and export use the same geometry, including portrait phone footage.
        void bounds(int width, int height, int[] rect) {
            double scale = Math.min((double) width / clip.width, (double) height / clip.height) * size / 100;
            int w = Math.max(1, Math.min(width, (int) Math.round(clip.width * scale)));
            int h = Math.max(1, Math.min(height, (int) Math.round(clip.height * scale)));
            rect[0] = Math.round((width - w) * x / 100f);
            rect[1] = Math.round((height - h) * y / 100f);
            rect[2] = w;
            rect[3] = h;
        }
    }

    /** Times live on the source. Trimming, changing speed and reordering keep text on its frame. */
    static final class Title implements Cloneable {
        String value = "";
        long from, to;
        int size = 5, color;
        boolean box = true;
        // Position within the available space after the text is measured.
        int x = 50, y = 94;

        Title copy() {
            try { return (Title) super.clone(); }
            catch (CloneNotSupportedException e) { throw new AssertionError(e); }
        }
    }

    static final class Clip extends Source {
        int width, height;
        boolean hasAudio;
        float fps;
        long in, out;
        int speed = 100;
        int rotation, zoom = 100;
        int panX, panY, endZoom, endX, endY;
        int entry;
        boolean mirror, fill;
        int brightness, contrast, saturation, warmth;
        int fadeIn, fadeOut;
        ArrayList<Title> titles = new ArrayList<>();
        // Version 1.0 saved a single caption directly on the clip.
        String text = "";
        int textPosition = 2, textSize = 5, textColor;
        boolean textBox = true;

        int displayWidth() { return rotation % 180 == 0 ? width : height; }
        int displayHeight() { return rotation % 180 == 0 ? height : width; }

        long lengthUs() { return Math.round((out - in) * 100000d / speed); }
        long length() { return Math.max(1, Math.round((out - in) * 100d / speed)); }
        long sourceAt(long localTime) {
            return clamp(in + Math.round(localTime * (double) speed / 100), in, out);
        }
        long localAt(long sourceTime) {
            return clamp(Math.round((sourceTime - in) * 100d / speed), 0, length());
        }

        void upgradeText() {
            if (text == null || text.isEmpty()) return;
            Title title = new Title();
            title.value = text;
            title.to = duration;
            title.y = textPosition == 0 ? 6 : textPosition == 1 ? 50 : 94;
            title.color = textColor;
            title.size = textSize;
            title.box = textBox;
            titles.add(title);
            text = "";
        }

        boolean shows(Title title) { return title.from < out && title.to > in; }

        Clip copy() {
            Clip other = (Clip) clone();
            other.titles = new ArrayList<>(titles.size());
            for (Title title : titles) other.titles.add(title.copy());
            return other;
        }
    }

    Project copy() {
        Project p = new Project(id);
        p.name = name;
        p.ratio = ratio;
        p.outro = outro;
        p.cursor = cursor;
        if (music != null) p.music = (Music) music.clone();
        for (Clip c : clips) p.clips.add(c.copy());
        for (Layer l : layers) p.layers.add(l.copy());
        return p;
    }

    Set<String> sources() {
        Set<String> uris = new HashSet<>();
        for (Clip c : clips) uris.add(c.uri);
        for (Layer l : layers) uris.add(l.clip.uri);
        if (music != null) uris.add(music.uri);
        return uris;
    }

    static long clamp(long n, long low, long high) {
        return Math.max(low, Math.min(n, high));
    }

    long start(int index) {
        long time = 0;
        for (int i = 0; i < index; i++) time += clips.get(i).length();
        return time;
    }

    long duration() { return start(clips.size()); }

    int indexAt(long time) {
        for (int i = 0; i < clips.size() - 1; i++) {
            time -= clips.get(i).length();
            if (time < 0) return i;
        }
        return clips.size() - 1;
    }

    int currentIndex() { return indexAt(cursor); }
    Clip current() { return clips.get(currentIndex()); }

    int laneCount() {
        int count = 0;
        for (Layer l : layers) count = Math.max(count, l.lane + 1);
        return count;
    }

    int layerAt(int lane, long time) {
        for (int i = 0; i < layers.size(); i++) {
            Layer l = layers.get(i);
            if (l.lane == lane && l.contains(time)) return i;
        }
        return -1;
    }

    long nextStart(int lane, long time) {
        long next = Long.MAX_VALUE;
        for (Layer l : layers) {
            if (l.lane == lane && l.start > time) next = Math.min(next, l.start);
        }
        return next;
    }

    /** Share a decoder between consecutive clips in a lane. Never overwrite another clip. */
    int addLayer(Clip source) {
        long duration = duration();
        long length = Math.min(source.out - source.in, duration);
        if (length < MIN_CLIP) return -1;
        long at = cursor > duration - MIN_CLIP ? duration - length : cursor;
        int lane = -1;
        long best = 0;
        for (int i = 0; i < 2; i++) {
            if (layerAt(i, at) >= 0) continue;
            long room = Math.min(duration, nextStart(i, at)) - at;
            if (room > best) {
                best = room;
                lane = i;
            }
            if (best >= length) break;
        }
        if (best < MIN_CLIP) return -1;
        Layer l = new Layer();
        l.start = at;
        l.lane = lane;
        int other = layerAt(1 - lane, at);
        if (other >= 0) {
            Layer visible = layers.get(other);
            l.x = visible.x > 50 ? 6 : 94;
            l.y = visible.y > 50 ? 7 : 93;
        } else if (lane == 1) { l.x = 6; l.y = 93; }
        Clip c = l.clip = new Clip();
        c.name = source.name;
        c.uri = source.uri;
        c.width = source.width;
        c.height = source.height;
        c.duration = source.duration;
        c.in = source.in;
        c.out = c.in + Math.min(best, length);
        c.volume = 0;
        c.fps = source.fps;
        c.hasAudio = source.hasAudio;
        layers.add(l);
        cursor = at;
        return layers.size() - 1;
    }

    long earliest(Layer layer) {
        long min = 0;
        for (Layer l : layers) {
            if (l.lane == layer.lane && l.start < layer.start) min = Math.max(min, l.end());
        }
        return min;
    }

    long latest(Layer l) {
        return Math.max(earliest(l), Math.min(duration() - MIN_CLIP,
                nextStart(l.lane, l.start) - (l.end() - l.start)));
    }

    void moveLayer(Layer layer, long ms) {
        long offset = clamp(cursor - layer.start, 0, layer.clip.length() - 1);
        layer.start = clamp(ms, earliest(layer), latest(layer));
        cursor = Math.min(duration() - 1, layer.start + offset);
    }

    int splitLayer(int index) {
        Layer l = layers.get(index);
        if (cursor - l.start < MIN_CLIP || Math.min(duration(), l.end()) - cursor < MIN_CLIP) return -1;
        Layer right = l.copy();
        right.start = cursor;
        l.clip.out = right.clip.in = l.clip.in + cursor - l.start;
        layers.add(right);
        return layers.size() - 1;
    }

    void removeLayer(int index) {
        layers.remove(index);
        for (Layer l : layers) if (l.lane == 0) return;
        for (Layer l : layers) l.lane = 0;
    }

    int transition(int cut) { return cut == clips.size() ? outro : clips.get(cut).entry; }

    void transition(int cut, int value) {
        if (cut == clips.size()) outro = value;
        else clips.get(cut).entry = value;
    }

    // Each adjacent clip contributes at most half its duration, so effects never overlap.
    int maxTransition(int cut) {
        long available = 3000;
        if (cut > 0) available = Math.min(available, clips.get(cut - 1).length() / 2);
        if (cut < clips.size()) available = Math.min(available, clips.get(cut).length() / 2);
        return (int) Math.min(3000, available * sides(cut));
    }

    private int sides(int cut) { return cut == 0 || cut == clips.size() ? 1 : 2; }

    int fade(int cut) {
        int max = maxTransition(cut);
        return (int) clamp(transition(cut), -max, max) / sides(cut);
    }

    // Pin the cursor to the same source frame when changing speed or trim points.
    void anchor(int index, long sourceTime) {
        Clip c = clips.get(index);
        cursor = start(index) + Math.min(c.localAt(sourceTime), c.length() - 1);
    }

    boolean split() {
        int i = currentIndex();
        Clip left = clips.get(i);
        long cut = left.sourceAt(cursor - start(i));
        if (cut - left.in < MIN_CLIP || left.out - cut < MIN_CLIP) return false;
        Clip right = left.copy();
        if (left.endZoom > 0) {
            float fraction = (float) (cut - left.in) / (left.out - left.in);
            right.zoom = left.endZoom = interpolate(left.zoom, left.endZoom, fraction);
            right.panX = left.endX = interpolate(left.panX, left.endX, fraction);
            right.panY = left.endY = interpolate(left.panY, left.endY, fraction);
        }
        right.in = cut;
        left.out = cut;
        right.entry = 0;
        left.titles.removeIf(t -> t.from >= cut);
        right.titles.removeIf(t -> t.to <= cut);
        right.fadeIn = left.fadeOut = 0;
        clips.add(i + 1, right);
        cursor = start(i + 1);
        return true;
    }

    private static int interpolate(int a, int b, float t) {
        return Math.round(a + (b - a) * t);
    }

    void duplicate() {
        int i = currentIndex();
        clips.add(i + 1, clips.get(i).copy());
        cursor = start(i + 1);
    }

    void removeCurrent() {
        if (clips.size() == 1) return;
        int i = currentIndex();
        clips.remove(i);
        cursor = start(Math.min(i, clips.size() - 1));
    }

    void move(int from, int to) {
        int current = currentIndex();
        Clip selected = current();
        long time = cursor - start(current);
        Collections.rotate(clips.subList(Math.min(from, to), Math.max(from, to) + 1),
                from < to ? -1 : 1);
        cursor = start(clips.indexOf(selected)) + time;
    }

    /** A common, even-sized canvas for all clips. A zero shortSide uses source resolution. */
    int[] canvas(int shortSide) {
        Clip first = clips.get(0);
        double aspect = ratio == 0 ? (double) first.displayWidth() / first.displayHeight()
                : ASPECTS[ratio];
        if (shortSide == 0) shortSide = Math.min(first.width, first.height);
        int width = aspect > 1 ? even(shortSide * aspect) : even(shortSide);
        int height = aspect > 1 ? even(shortSide) : even(shortSide / aspect);
        return new int[]{width, height};
    }

    private static int even(double size) { return Math.max(2, (int) Math.round(size / 2) * 2); }
}
