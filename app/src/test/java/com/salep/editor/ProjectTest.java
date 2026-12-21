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

    @Test public void legacyCaptionMigratesOnceAndKeepsItsStyle() {
        Project.Clip clip = new Gson().fromJson(
                "{\"duration\":8000,\"in\":1000,\"out\":6000,\"text\":\"Merhaba\","
                        + "\"textPosition\":0,\"textSize\":7,\"textColor\":2,\"textBox\":false}",
                Project.Clip.class);
        clip.upgradeText();
        clip.upgradeText();
        assertEquals(1, clip.titles.size());
        Project.Title t = clip.titles.get(0);
        assertEquals("Merhaba", t.value);
        assertEquals(0, t.from);
        assertEquals(8000, t.to);
        assertEquals(6, t.y);
        assertEquals(2, t.color);
        assertEquals(7, t.size);
        assertFalse(t.box);
    }

    @Test public void oldDraftStartsWithNoOverlayTracks() {
        Project p = new Gson().fromJson("{\"clips\":[{\"duration\":500,\"out\":500}]}", Project.class);
        assertTrue(p.layers.isEmpty());
        assertEquals(0, p.laneCount());
        assertEquals(500, p.copy().duration());
    }

    @Test public void overlayTracksShareTimeWithoutReplacingTheirNeighbours() {
        Project p = video();
        Project.Clip c = p.current().copy();
        c.uri = "content://overlay/2";
        c.out = c.in + 1000;
        p.cursor = 500;
        assertEquals(0, p.addLayer(c));
        assertEquals(0, p.layers.get(0).clip.volume);
        assertEquals(100, p.layers.get(0).clip.speed);
        assertEquals(1, p.addLayer(c));
        assertEquals(2, p.addLayer(c));
        assertEquals(3, p.laneCount());
        assertTrue(p.sources().contains(c.uri));
        p.cursor = 1500;
        assertEquals(3, p.addLayer(c));
        assertEquals(java.util.Arrays.asList(0, 3), p.rows(Project.VIDEO).get(0));
        p.moveLayer(p.layers.get(3), 200);
        assertEquals(1500, p.layers.get(3).start);
        assertEquals(4000, p.duration());
    }

    @Test public void movingAndSplittingOverlayPreservesSourceTimeAndHistory() {
        Project p = video();
        p.addLayer(p.current());
        p.layers.get(0).opacity = 70;
        p.cursor = 1000;
        Project original = p.copy();
        p.moveLayer(p.layers.get(0), 400);
        assertEquals(1400, p.cursor);
        assertEquals(1, p.splitLayer(0));
        assertEquals(1400, p.layers.get(0).end());
        assertEquals(2000, p.layers.get(1).clip.in);
        assertEquals(70, p.layers.get(1).opacity);
        assertEquals(5000, original.layers.get(0).clip.out);
        assertEquals(0, original.layers.get(0).start);
        assertEquals(4000, p.duration());
        Gson gson = new Gson();
        Project read = gson.fromJson(gson.toJson(p), Project.class);
        assertEquals(1400, read.layers.get(1).start);
        assertTrue(read.layers.get(0).sameRow(read.layers.get(1)));
        assertEquals(70, read.layers.get(1).opacity);
    }

    @Test public void overlayFitsPortraitAndLandscapeCanvasesWithoutStretching() {
        Project p = video();
        p.addLayer(p.current());
        Project.Layer l = p.layers.get(0);
        l.x = 100;
        l.y = 0;
        l.size = 50;
        int[] rect = new int[4];
        l.bounds(1280, 720, rect);
        assertArrayEquals(new int[]{1077, 0, 203, 360}, rect);
        l.bounds(720, 1280, rect);
        assertArrayEquals(new int[]{360, 0, 360, 640}, rect);
    }

    @Test public void independentRowsKeepTheirTimesAcrossCutsAndRestore() {
        Project p = video();
        Project.Clip photo = new Project.Clip();
        photo.name = "Damga";
        photo.uri = "content://image/1";
        photo.duration = photo.out = 3000;
        photo.width = 300;
        photo.height = 200;
        p.cursor = 300;
        assertEquals(0, p.addLayer(photo, Project.PHOTO));
        assertEquals(1, p.addText("Merhaba"));
        p.layers.get(1).color = 3;
        p.layers.get(1).box = false;
        p.cursor = 800;
        assertEquals(2, p.addText("Üst satır"));
        assertEquals(3, p.addText("Üçüncü satır"));
        assertEquals("M3", p.layers.get(3).badge());
        assertEquals(1, p.laneCount(Project.PHOTO));
        assertTrue(p.split());
        p.current().speed = 100;
        assertEquals(3300, p.layers.get(0).end());
        assertEquals(3300, p.layers.get(1).end());
        p.moveRow(1, 2);
        p.removeLayer(2);
        assertEquals(3, p.laneCount());
        assertEquals("G1", p.layers.get(0).badge());
        assertEquals("M2", p.layers.get(1).badge());
        assertEquals("M1", p.layers.get(2).badge());
        Gson gson = new Gson();
        Project read = gson.fromJson(gson.toJson(p), Project.class);
        assertEquals("Merhaba", read.layers.get(1).title().value);
        assertEquals(3, read.layers.get(1).color);
        assertFalse(read.layers.get(1).box);
        assertTrue(read.sources().contains(photo.uri));
        assertFalse(read.sources().contains(null));
    }

    @Test public void legacyRowsRetainTypeOrderAndBadgeAfterSavingAgain() {
        Gson gson = new Gson();
        String[] old = {"V2", "V3", "G1", "G2", "M1", "M2", "S1", "S2"};
        Project p = video();
        for (int i = 0; i < old.length; i++) {
            Project.Layer l = gson.fromJson("{\"lane\":" + i + "}", Project.Layer.class);
            l.clip = p.current().copy();
            p.layers.add(l);
        }
        p.upgradeLayers();
        p = gson.fromJson(gson.toJson(p), Project.class);
        p.upgradeLayers();
        for (int i = 0; i < old.length; i++) assertEquals(old[i], p.layers.get(i).badge());
        assertEquals("M3", p.layers.get(p.addText("Yeni")).badge());
    }

    @Test public void rowsGrowIndependentlyBeyondBitMasksAndSurviveRoundTrip() {
        Project p = video();
        for (int i = 0; i < 100; i++) {
            for (int kind = Project.VIDEO; kind <= Project.SOUND; kind++) {
                int id = kind == Project.TEXT ? p.addText("Metin " + i) : p.addLayer(p.current(), kind);
                Project.Layer l = p.layers.get(id);
                assertEquals(i, l.lane);
                l.hidden = i == 1;
            }
        }
        Gson gson = new Gson();
        Project read = gson.fromJson(gson.toJson(p), Project.class);
        read.upgradeLayers();
        assertEquals(400, read.laneCount());
        assertEquals("V101", read.layers.get(396).badge());
        assertEquals("G100", read.layers.get(397).badge());
        assertEquals("M100", read.layers.get(398).badge());
        assertEquals("S100", read.layers.get(399).badge());
        read.moveRow(2, 99);
        assertEquals("M100", read.layers.get(2).badge());
        assertEquals("M99", read.layers.get(398).badge());
        assertEquals("S100", read.layers.get(399).badge());
        read.removeLayer(0);
        assertEquals(99, read.laneCount(Project.VIDEO));
        assertEquals(100, read.laneCount(Project.TEXT));
        assertEquals("M1", p.layers.get(2).badge());
    }

    @Test public void insertUsesAWholeIntervalAndMovesEveryPartOfARow() {
        Project p = video();
        p.cursor = 1000;
        p.addText("Sonra");
        p.cursor = 0;
        p.addText("Uzun");
        assertEquals(3000, p.layers.get(1).end());
        assertEquals("M2", p.layers.get(1).badge());
        p.cursor = 600;
        int split = p.splitLayer(1);
        p.addText("Üst");
        p.moveRow(split, 0);
        assertEquals("M1", p.layers.get(1).badge());
        assertEquals("M1", p.layers.get(split).badge());
        assertEquals("M2", p.layers.get(0).badge());
        p.removeLayer(split);
        assertEquals(3, p.laneCount(Project.TEXT));
        p.removeLayer(1);
        assertEquals("M1", p.layers.get(0).badge());
        assertEquals("M2", p.layers.get(1).badge());
    }

    @Test public void sharedPiecesCanBeSeparatedBeforeMovingThemOverEachOther() {
        Project p = video();
        int first = p.addText("İlk");
        p.cursor = 1000;
        int second = p.splitLayer(first);
        Project.Layer part = p.layers.get(second);
        assertTrue(p.sharesRow(part));
        p.separateLayer(second);
        assertFalse(p.sharesRow(part));
        assertEquals(1000, part.start);
        assertEquals(3000, part.end());
        p.moveLayer(part, 0);
        assertEquals(0, part.start);
        assertEquals(1000, p.layers.get(first).end());
        p.separateLayer(second);
        assertEquals(2, p.laneCount(Project.TEXT));
        assertEquals("M3", p.layers.get(p.addText("Üst")).badge());
    }

    @Test public void durationAndSplitDoNotOverwriteNextGraphic() {
        Project p = video();
        p.addText("Yazı");
        Project.Layer first = p.layers.get(0);
        p.resizeStill(first, 800);
        p.cursor = 1200;
        p.addText("Sonraki");
        p.resizeStill(first, 5000);
        assertEquals(1200, first.end());
        p.cursor = 500;
        int right = p.splitLayer(0);
        assertEquals(2, right);
        assertEquals(0, p.layers.get(right).clip.in);
        assertEquals(700, p.layers.get(right).clip.out);
        assertEquals(java.util.Arrays.asList(0, 2, 1), p.rows(Project.TEXT).get(0));
        p.layers.get(right).clip.name = "Yeni";
        assertEquals("Yazı", first.clip.name);
    }

    @Test public void detachPreservesSpeedAdjustedCaptionAndMusicOffset() {
        Project p = video();
        Project.Title t = new Project.Title();
        t.value = "Klip metni";
        t.from = 2000;
        t.to = 5200;
        t.color = 2;
        p.current().titles.add(t);
        assertEquals(0, p.detachTitle(0, t));
        assertTrue(p.current().titles.isEmpty());
        Project.Layer moved = p.layers.get(0);
        assertEquals(500, moved.start);
        assertEquals(2100, moved.end());
        assertEquals(t.color, moved.color);
        p.music = new Project.Music();
        p.music.uri = "content://music/1";
        p.music.duration = 3400;
        p.music.offset = 400;
        assertEquals(-1, p.detachMusic());
        assertNotNull(p.music);
        p.music.loop = false;
        assertEquals(1, p.detachMusic());
        assertNull(p.music);
        Project.Layer audio = p.layers.get(1);
        assertEquals(0, audio.start);
        assertEquals(400, audio.clip.in);
        assertEquals(3000, audio.end());
        assertEquals(35, audio.clip.volume);
        assertTrue(audio.clip.hasAudio);
        p.cursor = 1000;
        audio.clip.fadeIn = audio.clip.fadeOut = 200;
        int right = p.splitLayer(1);
        assertEquals(1400, p.layers.get(right).clip.in);
        assertEquals(0, audio.clip.fadeOut);
        assertEquals(200, p.layers.get(right).clip.fadeOut);
    }

    @Test public void splitPreservesMotionAndCopiesOnlyVisibleTitles() {
        Project p = video();
        Project.Clip left = p.current();
        left.entry = 500;
        left.endZoom = 180;
        left.panX = -40;
        left.endX = 80;
        for (long from : new long[]{1000, 2000, 3000}) {
            Project.Title t = new Project.Title();
            t.from = from;
            t.to = from + 2000;
            left.titles.add(t);
        }
        p.cursor = 1000;
        assertTrue(p.split());
        Project.Clip right = p.current();
        assertEquals(120, left.endZoom);
        assertEquals(-10, left.endX);
        assertEquals(left.endZoom, right.zoom);
        assertEquals(left.endX, right.panX);
        assertEquals(180, right.endZoom);
        assertEquals(500, left.entry);
        assertEquals(0, right.entry);
        assertEquals(2, left.titles.size());
        assertEquals(2, right.titles.size());
        assertEquals(500, right.localAt(right.titles.get(0).to));
        right.titles.get(0).value = "Yeni";
        assertEquals("", left.titles.get(1).value);
    }

    @Test public void transitionsNeverOverlapAfterTrimmingOrSpeedChanges() {
        Project p = video();
        p.duplicate();
        p.transition(0, 3000);
        p.transition(1, -2000);
        p.transition(2, 1000);
        p.current().out = 1500;
        p.current().speed = 400;
        assertEquals(2000, p.fade(0));
        assertEquals(-62, p.fade(1));
        assertEquals(62, p.fade(2));
        assertEquals(1000, p.copy().outro);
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
