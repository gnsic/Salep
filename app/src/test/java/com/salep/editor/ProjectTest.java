package com.salep.editor;

import static org.junit.Assert.*;

import com.google.gson.Gson;
import org.junit.Test;

public class ProjectTest {
    private Project video() {
        Project p = new Project();
        Project.Clip c = new Project.Clip();
        c.uri = "content://video/1";
        c.width = 1080;
        c.height = 1920;
        c.duration = 10000;
        c.in = 1000;
        c.out = 9000;
        c.speed = 200;
        p.clips.add(c);
        return p;
    }

    @Test public void splitRespectsSourceOffsetSpeedAndBoundarySelection() {
        Project p = video();
        p.cursor = 1200;
        p.current().fadeIn = p.current().fadeOut = 200;
        assertTrue(p.split());
        assertEquals(4000, p.duration());
        assertEquals(3400, p.clips.get(0).out);
        assertEquals(3400, p.clips.get(1).in);
        assertEquals(0, p.clips.get(0).fadeOut);
        assertEquals(0, p.clips.get(1).fadeIn);
        assertEquals(1, p.currentIndex());
        assertFalse(p.split());
        p.cursor = p.duration();
        assertEquals(1, p.currentIndex());
        assertFalse(p.split());
    }

    @Test public void frameAnchorSurvivesSpeedChange() {
        Project p = video();
        long frame = p.current().sourceAt(1500);
        p.current().speed = 50;
        p.anchor(0, frame);
        assertEquals(6000, p.cursor);
        assertEquals(frame, p.current().sourceAt(p.cursor));
    }

    @Test public void moveAndUndoKeepClipsIndependent() {
        Project p = video();
        p.music = new Project.Music();
        Project before = p.copy();
        History h = new History();
        h.commit(before);
        p.duplicate();
        p.current().text = "İkinci";
        p.music.volume = 0;
        p.cursor += 230;
        p.move(1, 0);
        assertEquals("İkinci", p.current().text);
        assertEquals(230, p.cursor);
        Project restored = h.undo(p);
        assertEquals(1, restored.clips.size());
        assertEquals("", restored.current().text);
        assertEquals(35, restored.music.volume);
        assertEquals("İkinci", h.redo(restored).current().text);
        p.removeCurrent();
        p.removeCurrent();
        assertEquals(1, p.clips.size());
        assertEquals("", p.current().text);
    }

    @Test public void orientationAndRatioProduceEvenFrames() {
        Project p = video();
        assertArrayEquals(new int[]{720, 1280}, p.canvas(720));
        p.current().rotation = 90;
        assertArrayEquals(new int[]{1920, 1080}, p.canvas(0));
        p.ratio = 4;
        assertArrayEquals(new int[]{1080, 1350}, p.canvas(1080));
        p.ratio = 3;
        assertArrayEquals(new int[]{480, 480}, p.canvas(480));
    }

    @Test public void draftRoundTrip() {
        Gson gson = new Gson();
        Project p = video();
        p.cursor = 847;
        p.split();
        p.current().text = "Örnek";
        p.music = new Project.Music();
        p.music.uri = "content://audio/2";
        Project read = gson.fromJson(gson.toJson(p), Project.class);
        assertEquals(p.id, read.id);
        assertEquals(p.duration(), read.duration());
        assertEquals(p.current().text, read.current().text);
        assertEquals(p.sources(), read.sources());
    }
}
