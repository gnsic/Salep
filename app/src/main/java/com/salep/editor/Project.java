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
    int ratio;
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

    static final class Clip extends Source {
        int width, height;
        boolean hasAudio;
        float fps;
        long in, out;
        int speed = 100;
        int rotation, zoom = 100;
        boolean mirror, fill;
        int brightness, contrast, saturation, warmth;
        int fadeIn, fadeOut;
        String text = "";
        int textPosition = 2, textSize = 5, textColor;
        boolean textBox = true;

        int displayWidth() { return rotation % 180 == 0 ? width : height; }
        int displayHeight() { return rotation % 180 == 0 ? height : width; }

        long length() { return Math.max(1, Math.round((out - in) * 100d / speed)); }
        long sourceAt(long localTime) {
            return clamp(in + Math.round(localTime * (double) speed / 100), in, out);
        }
        long localAt(long sourceTime) {
            return clamp(Math.round((sourceTime - in) * 100d / speed), 0, length());
        }

        Clip copy() { return (Clip) clone(); }
    }

    Project copy() {
        Project p = new Project(id);
        p.name = name;
        p.ratio = ratio;
        p.cursor = cursor;
        if (music != null) p.music = (Music) music.clone();
        for (Clip c : clips) p.clips.add(c.copy());
        return p;
    }

    Set<String> sources() {
        Set<String> uris = new HashSet<>();
        for (Clip c : clips) uris.add(c.uri);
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
        right.in = cut;
        left.out = cut;
        right.fadeIn = left.fadeOut = 0;
        clips.add(i + 1, right);
        cursor = start(i + 1);
        return true;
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
