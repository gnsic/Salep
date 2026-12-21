package com.salep.editor;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Source times and timeline times are milliseconds. Edits never modify the input files. */
final class Project {
    static final int VIDEO = 0, PHOTO = 1, TEXT = 2, SOUND = 3;
    private static final String[] PREFIX = {"V", "G", "M", "S"};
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

    /** An independent interval on the project clock, regardless of cuts or speed changes. */
    static final class Layer {
        Clip clip;
        long start;
        int kind = -1, lane;
        int x = 94, y = 7, size = 38, opacity = 100;
        boolean hidden;
        int color;
        boolean box = true;

        boolean still() { return kind == PHOTO || kind == TEXT; }
        boolean sameRow(Layer other) { return kind == other.kind && lane == other.lane; }
        String badge() { return PREFIX[kind] + (lane + (kind == VIDEO ? 2 : 1)); }

        void resetPlacement() {
            size = kind == TEXT ? 7 : 38;
            opacity = 100;
            if (kind == TEXT) {
                x = 50;
                // Alternate between the bottom and top, leaving previous captions readable.
                int inset = 6 + (lane / 2 % 4) * 14;
                y = lane % 2 == 0 ? 100 - inset : inset;
            } else {
                // Use opposite corners before stacking more insets towards the centre.
                int inset = 6 + (lane / 4 % 5) * 9;
                boolean right = (lane % 4 == 0 || lane % 4 == 3) == (kind == VIDEO);
                x = right ? 100 - inset : inset;
                y = lane % 2 == 0 ? inset + 1 : 99 - inset;
            }
        }

        Title title() {
            Title t = new Title();
            t.value = clip.name;
            t.color = color;
            t.box = box;
            t.size = size;
            t.x = x;
            t.y = y;
            return t;
        }

        void apply(Title t) {
            clip.name = t.value;
            color = t.color;
            box = t.box;
            size = t.size;
            x = t.x;
            y = t.y;
        }

        long end() { return start + clip.out - clip.in; }
        boolean contains(long ms) { return ms >= start && ms < end(); }

        Layer copy() {
            Layer l = new Layer();
            l.clip = clip.copy();
            l.start = start;
            l.kind = kind;
            l.lane = lane;
            l.x = x;
            l.y = y;
            l.size = size;
            l.opacity = opacity;
            l.hidden = hidden;
            l.color = color;
            l.box = box;
            return l;
        }

        // The coordinates describe the available travel of the fitted rectangle.
        // Preview and export use the same geometry, including portrait phone footage.
        void bounds(int width, int height, int[] rect) {
            double scale = Math.min((double) width / clip.width, (double) height / clip.height) * size / 100;
            int w = Math.max(1, Math.min(width, (int) Math.round(clip.width * scale)));
            int h = Math.max(1, Math.min(height, (int) Math.round(clip.height * scale)));
            place(width, height, w, h, rect);
        }

        void place(int width, int height, int w, int h, int[] rect) {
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
        for (Layer l : layers) if (l.clip.uri != null) uris.add(l.clip.uri);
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

    // In 1.2 and 1.3 the media type was encoded in the global row number.
    void upgradeLayers() {
        for (Layer l : layers) {
            if (l.kind == -1) {
                l.kind = l.lane / 2;
                l.lane %= 2;
            }
            if (l.kind < VIDEO || l.kind > SOUND || l.lane < 0 || l.lane > layers.size()) {
                throw new IllegalArgumentException("Geçersiz katman satırı");
            }
        }
    }

    int laneCount(int kind) {
        int count = 0;
        for (Layer l : layers) if (l.kind == kind) count = Math.max(count, l.lane + 1);
        return count;
    }

    int laneCount() {
        return laneCount(VIDEO) + laneCount(PHOTO) + laneCount(TEXT) + laneCount(SOUND);
    }

    /** Group once per edit, so scrolling only needs to visit visible rows. */
    List<List<Integer>> rows(int kind) {
        List<List<Integer>> rows = new ArrayList<>();
        for (int i = 0; i < layers.size(); i++) {
            Layer l = layers.get(i);
            if (l.kind != kind) continue;
            while (rows.size() <= l.lane) rows.add(new ArrayList<>());
            rows.get(l.lane).add(i);
        }
        Comparator<Integer> byTime = Comparator.comparingLong(i -> layers.get(i).start);
        for (List<Integer> row : rows) if (row.size() > 1) row.sort(byTime);
        return rows;
    }

    private long nextStart(Layer layer) {
        long next = Long.MAX_VALUE;
        for (Layer l : layers) {
            if (l.sameRow(layer) && l.start > layer.start) next = Math.min(next, l.start);
        }
        return next;
    }

    int addLayer(Clip source) { return addLayer(source, VIDEO); }

    int addText(String value) {
        Clip c = new Clip();
        c.name = value;
        c.duration = c.out = 3000;
        return addLayer(c, TEXT);
    }

    // Move an existing caption without losing its visible interval on a sped-up or trimmed clip.
    int detachTitle(int index, Title title) {
        Clip c = clips.get(index);
        if (!c.titles.contains(title)) return -1;
        long from = c.localAt(title.from), to = c.localAt(title.to);
        Clip item = new Clip();
        item.name = title.value;
        item.duration = item.out = to - from;
        int id = insertWhole(item, TEXT, start(index) + from);
        if (id >= 0) {
            layers.get(id).apply(title);
            c.titles.remove(title);
        }
        return id;
    }

    int detachMusic() {
        if (music == null || (music.loop && music.duration - music.offset < duration())) return -1;
        Clip item = new Clip();
        item.name = music.name;
        item.uri = music.uri;
        item.duration = music.duration;
        item.in = music.offset;
        item.out = Math.min(item.duration, item.in + duration());
        item.volume = music.volume;
        item.hasAudio = true;
        int id = insertWhole(item, SOUND, 0);
        if (id >= 0) music = null;
        return id;
    }

    private int insertWhole(Clip source, int kind, long at) {
        long oldCursor = cursor;
        cursor = at;
        int id = addLayer(source, kind);
        if (id >= 0 && layers.get(id).clip.out == source.out) return id;
        if (id >= 0) layers.remove(id);
        cursor = oldCursor;
        return -1;
    }

    int addLayer(Clip source, int kind) {
        long duration = duration();
        long length = Math.min(source.out - source.in, duration);
        if (length < MIN_CLIP) return -1;
        long at = cursor > duration - MIN_CLIP ? duration - length : cursor;
        // Reuse a row only when the entire visible interval fits between its neighbours.
        long end = Math.min(duration, at + length);
        BitSet busy = new BitSet();
        for (Layer other : layers) {
            if (other.kind == kind && other.start < end && other.end() > at) busy.set(other.lane);
        }
        Layer l = new Layer();
        l.start = at;
        l.kind = kind;
        l.lane = busy.nextClearBit(0);
        l.resetPlacement();
        Clip c = l.clip = new Clip();
        c.name = source.name;
        c.uri = source.uri;
        c.width = source.width;
        c.height = source.height;
        c.duration = source.duration;
        c.in = source.in;
        c.out = c.in + (end - at);
        c.volume = kind == SOUND ? source.volume : 0;
        c.fps = source.fps;
        c.hasAudio = source.hasAudio;
        layers.add(l);
        cursor = at;
        return layers.size() - 1;
    }

    long earliest(Layer layer) {
        long min = 0;
        for (Layer l : layers) {
            if (l.sameRow(layer) && l.start < layer.start) min = Math.max(min, l.end());
        }
        return min;
    }

    long latest(Layer l) {
        return Math.max(earliest(l), Math.min(duration() - MIN_CLIP,
                nextStart(l) - (l.end() - l.start)));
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
        if (l.still()) {
            l.clip.duration = l.clip.out = l.clip.out - l.clip.in;
            right.clip.duration = right.clip.out = right.clip.out - right.clip.in;
            l.clip.in = right.clip.in = 0;
        } else {
            l.clip.fadeOut = right.clip.fadeIn = 0;
        }
        layers.add(right);
        return layers.size() - 1;
    }

    boolean sharesRow(Layer layer) {
        for (Layer l : layers) if (l != layer && l.sameRow(layer)) return true;
        return false;
    }

    void separateLayer(int index) {
        Layer layer = layers.get(index);
        if (sharesRow(layer)) layer.lane = laneCount(layer.kind);
    }

    void removeLayer(int index) {
        Layer removed = layers.remove(index);
        if (sharesRow(removed)) return;
        for (Layer l : layers) {
            if (l.kind == removed.kind && l.lane > removed.lane) l.lane--;
        }
    }

    /** Move the whole row. Sequential pieces stay together and other media keep their order. */
    void moveRow(int index, int to) {
        Layer selected = layers.get(index);
        int from = selected.lane;
        if (from == to || to < 0 || to >= laneCount(selected.kind)) return;
        for (Layer l : layers) {
            if (l.kind != selected.kind) continue;
            if (l.lane == from) l.lane = to;
            else if (from < l.lane && l.lane <= to) l.lane--;
            else if (to <= l.lane && l.lane < from) l.lane++;
        }
    }

    long room(Layer l) {
        return Math.max(0, Math.min(duration(), nextStart(l)) - l.start);
    }

    void resizeStill(Layer layer, long length) {
        if (!layer.still() || room(layer) == 0) return;
        long max = room(layer);
        layer.clip.in = 0;
        layer.clip.duration = layer.clip.out = clamp(length, Math.min(MIN_CLIP, max), max);
        cursor = clamp(cursor, layer.start, layer.end() - 1);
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
