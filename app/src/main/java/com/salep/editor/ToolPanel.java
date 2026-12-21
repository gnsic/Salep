package com.salep.editor;

import android.graphics.Color;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;

final class ToolPanel extends Ui {
    static final int TRIM = 0, SPEED = 1, AUDIO = 2, COLOR = 3, CROP = 4, TEXT_TOOL = 5,
            ORDER = 6, MUSIC = 7, TRANSITION = 8, LAYER_LAYOUT = 9, LAYER_TRIM = 10,
            LAYER_TIME = 11, LAYER_AUDIO = 12, LAYER_DURATION = 13, LAYER_TEXT = 14;
    private static final String[] TITLES = {"Kırp", "Hız", "Ses", "Renk", "Kadraj", "Metin",
            "Sırala", "Müzik", "Geçiş", "Yerleşim", "Katmanı kırp", "Katman zamanı", "Katman sesi",
            "Görünme süresi", "Metin katmanı"};
    private final Editor editor;
    private final int type, index;
    private final LinearLayout body;
    private Range range;
    private Project.Title selected;
    private Titles.Live titles;
    private int tab, cut;
    private boolean lastFrame;
    private final Project.Clip clip;
    final Project.Layer layer;
    private SeekBar sizeBar;
    private LinearLayout corners;
    private final long sourceTime;
    final LinearLayout view;
    final Project draft;
    boolean changed;

    ToolPanel(Editor editor, int type) {
        super(editor.context);
        this.editor = editor;
        this.type = type;
        draft = editor.project.copy();
        index = draft.currentIndex();
        layer = type >= LAYER_LAYOUT ? draft.layers.get(editor.selectedLayer) : null;
        clip = layer == null ? draft.current() : layer.clip;
        sourceTime = sourceNow();
        view = column();
        view.setBackgroundColor(PANEL);
        LinearLayout header = add(view, row(), MATCH, 54);
        pad(header, 6, 0);
        add(header, icon(R.drawable.ic_close, "Vazgeç", TEXT, () -> editor.finishTool(false)), 46, 46);
        space(header, 4);
        weight(header, label(TITLES[type], 18, TEXT, true), MATCH);
        if (type != ORDER && type != MUSIC) {
            add(header, icon(R.drawable.ic_reset, "Sıfırla", MUTED, this::reset), 44, 44);
            space(header, 8);
        }
        ImageView accept = icon(R.drawable.ic_check, "Uygula", INK, () -> editor.finishTool(true));
        accept.setBackground(ripple(ACCENT, 11));
        pad(accept, 10, 8);
        add(header, accept, 48, 38);
        space(header, 8);
        line(view);
        ScrollView scroll = weight(view, new ScrollView(context), MATCH);
        scroll.setFillViewport(true);
        body = add(scroll, column(), MATCH, WRAP);
        body.setGravity(Gravity.CENTER_VERTICAL);
        pad(body, 16, 10);
    }

    void open() {
        cut = index > 0 && index == draft.clips.size() - 1 ? index : index + 1;
        if (layer != null && !layer.contains(draft.cursor)) {
            draft.cursor = Math.min(layer.start, draft.duration() - 1);
            editor.seek(draft.cursor);
        }
        if (type == TRANSITION) {
            previewCut();
            editor.seek(draft.cursor);
        }
        if (type == TEXT_TOOL) {
            titles = editor.preview.editTitles(index);
            for (Project.Title t : clip.titles) {
                if (!clip.shows(t)) continue;
                if (selected == null) selected = t;
                if (sourceTime >= t.from && sourceTime < t.to) selected = t;
            }
            if (selected != null) showSelected();
        }
        controls();
        if (type == TEXT_TOOL && selected == null) editCaption(null);
    }

    private void controls() {
        body.removeAllViews();
        range = null;
        editor.preview.stage.setOnTouchListener(null);
        switch (type) {
            case TRIM, LAYER_TRIM -> range = new Range(null);
            case SPEED -> speedControls();
            case AUDIO -> audio();
            case COLOR -> colors();
            case CROP -> crop();
            case TEXT_TOOL -> text();
            case ORDER -> order();
            case MUSIC -> music();
            case TRANSITION -> transition();
            case LAYER_LAYOUT -> layerLayout();
            case LAYER_TIME -> layerTime();
            case LAYER_AUDIO -> {
                if (layer.kind() == Project.SOUND) audio();
                else layerAudio();
            }
            case LAYER_DURATION -> duration();
            case LAYER_TEXT -> layerText();
        }
    }

    void position() {
        if (range != null) range.strip.position(sourceNow());
        if (titles != null) titles.position();
    }

    private long sourceNow() { return clip.sourceAt(draft.cursor - (layer == null ? draft.start(index) : layer.start)); }
    private void anchor(long source) {
        if (layer == null) draft.anchor(index, source);
        else draft.cursor = Math.min(draft.duration() - 1,
                layer.start + Math.min(clip.localAt(source), clip.length() - 1));
    }
    private long frame() {
        if (layer != null && layer.kind() == Project.SOUND && type == LAYER_TRIM) return 10;
        float rate = layer != null && (type == LAYER_TIME || layer.still()) ? draft.current().fps : clip.fps;
        return Math.max(1, Math.round(1000 / Math.max(1, rate)));
    }

    private void modified() {
        changed = true;
        if (layer != null) {
            editor.pause();
            if (type == LAYER_TEXT) layer.apply(selected);
            if (type == LAYER_TRIM || type == LAYER_TIME || type == LAYER_DURATION) editor.seek(draft.cursor);
            else editor.preview.syncLayers();
            return;
        }
        if (titles != null) {
            editor.pause();
            if (selected != null && tab != 1) showSelected();
            if (titles.needsSeek()) editor.seek(draft.cursor);
            if (tab == 0) titles.refresh();
            else titles.invalidate();
            return;
        }
        if (type == CROP && tab == 1 && clip.endZoom > 0) {
            draft.anchor(index, lastFrame ? clip.out - frame() : clip.in);
        } else if (type != ORDER && type != MUSIC && draft.currentIndex() != index) {
            draft.cursor = draft.start(index);
        }
        editor.previewChanges();
    }

    private void reset() {
        switch (type) {
            case TRIM -> { clip.in = 0; clip.out = clip.duration; }
            case SPEED -> clip.speed = 100;
            case AUDIO -> { clip.volume = 100; clip.fadeIn = clip.fadeOut = 0; }
            case COLOR -> clip.brightness = clip.contrast = clip.saturation = clip.warmth = 0;
            case CROP -> {
                clip.zoom = 100;
                clip.panX = clip.panY = clip.endZoom = clip.endX = clip.endY = 0;
                clip.rotation = draft.ratio = 0;
                clip.mirror = clip.fill = false;
                lastFrame = false;
            }
            case TEXT_TOOL -> {
                if (selected == null) return;
                tab = 0;
                selected.x = 50;
                selected.y = 94;
                selected.size = 5;
                selected.color = 0;
                selected.box = true;
                selected.from = clip.in;
                selected.to = clip.out;
            }
            case TRANSITION -> draft.transition(cut, 0);
            case LAYER_LAYOUT -> {
                layer.x = layer.kind() == Project.TEXT ? 50 : layer.lane == 0 ? 94 : 6;
                layer.y = layer.kind() == Project.TEXT ? 90 : (layer.lane & 1) == 0 ? 7 : 93;
                layer.size = layer.kind() == Project.TEXT ? 7 : 38;
                layer.opacity = 100;
            }
            case LAYER_TIME -> draft.moveLayer(layer, draft.earliest(layer));
            case LAYER_TEXT -> {
                layer.color = 0;
                layer.box = true;
                layer.size = 7;
            }
            case LAYER_DURATION -> draft.resizeStill(layer, 3000);
            case LAYER_AUDIO -> {
                clip.volume = layer.kind() == Project.SOUND ? 70 : 0;
                clip.fadeIn = clip.fadeOut = 0;
            }
            case LAYER_TRIM -> {
                clip.in = 0;
                clip.out = Math.min(clip.duration, layerRoom());
            }
        }
        anchor(sourceTime);
        controls();
        modified();
    }

    private SeekBar slider(String name, int min, int max, int value, IntFunction<String> format,
                           IntConsumer action) {
        LinearLayout line = add(body, row(), MATCH, 46);
        add(line, label(name, 14, TEXT, false), 78, MATCH);
        SeekBar slider = weight(line, new SeekBar(context), MATCH);
        slider.setContentDescription(name);
        slider.setMax(max);
        slider.setMin(min);
        slider.setProgress(value);
        TextView number = add(line, label(format.apply(value), 14, ACCENT, true),
                type == LAYER_TIME || type == LAYER_DURATION || type == LAYER_TRIM ? 81 : 56, MATCH);
        number.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int n, boolean user) {
                number.setText(format.apply(n));
                if (user) {
                    action.accept(n);
                    modified();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { editor.pause(); }
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        return slider;
    }

    /** Both tools edit source times, even when the clip has a speed adjustment. */
    private final class Range implements RangeStrip.Listener {
        final Project.Title title;
        final long low, high;
        final RangeStrip strip;
        final TextView start, end, length;
        final boolean sound = layer != null && layer.kind() == Project.SOUND;
        final SeekBar offset;

        Range(Project.Title title) {
            this.title = title;
            low = title == null ? 0 : clip.in;
            high = title == null ? clip.duration : clip.out;
            length = title == null ? add(body, label("", 14, MUTED, true), MATCH, 33) : null;
            strip = add(body, new RangeStrip(editor, clip, low, high, this), MATCH,
                    sound ? 48 : title == null ? 76 : 55);
            space(body, 4);
            start = endpoint(true);
            end = endpoint(false);
            offset = sound ? slider("Kaynak", 0, limit(), (int) from(), Ui::exact, n -> {
                long len = to() - from();
                clip.in = n;
                clip.out = n + len;
                anchor(clip.in);
                refresh();
            }) : null;
            if (sound) add(body, button("Seçimi dinle", TINT, ACCENT, () ->
                    editor.preview.playRange(layer.start, Math.min(layer.end(), draft.duration()) - 1)), MATCH, 42);
            refresh();
        }

        private int limit() {
            return (int) Math.min(Integer.MAX_VALUE, Math.max(0, clip.duration - (to() - from())));
        }

        private long from() { return title == null ? clip.in : Math.max(low, title.from); }
        private long to() {
            if (layer != null) return Math.min(clip.out, clip.in + layerRoom());
            return title == null ? clip.out : Math.min(high, title.to);
        }

        private TextView endpoint(boolean left) {
            String name = left ? "Başlangıç" : "Bitiş";
            LinearLayout line = add(body, row(), MATCH, 44);
            LinearLayout time = weight(line, column(), MATCH);
            time.setGravity(Gravity.CENTER_VERTICAL);
            add(time, label(name, 11, MUTED, false), MATCH, 16);
            TextView value = add(time, label("", 14, TEXT, true), MATCH, 21);
            tap(time, Color.TRANSPARENT, 6, () -> scrub(left ? from() : Math.max(from(), to() - frame())));
            add(line, icon(R.drawable.ic_previous, name + (sound ? " 10 ms geri" : " bir kare geri"), TEXT,
                    () -> edge(left, (left ? from() : to()) - frame())), 44, 44);
            add(line, icon(R.drawable.ic_next, name + (sound ? " 10 ms ileri" : " bir kare ileri"), TEXT,
                    () -> edge(left, (left ? from() : to()) + frame())), 44, 44);
            space(line, 10);
            TextView mark = add(line, button("Burada", CONTROL, TEXT,
                    () -> edge(left, sourceNow())), 82, 38);
            mark.setContentDescription(name + " noktasını burada ayarla");
            return value;
        }

        private void refresh() {
            if (offset != null) {
                offset.setMax(limit());
                offset.setProgress((int) from());
                enabled(offset, offset.getMax() > 0);
            }
            strip.selection(from(), to());
            strip.position(sourceNow());
            start.setText(exact(title == null ? from() : clip.localAt(from())));
            end.setText(exact(title == null ? to() : clip.localAt(to())));
            if (length != null) length.setText("Seçili süre    " + exact(layer == null ? clip.length() : to() - from()));
        }

        @Override public void edge(boolean left, long time) {
            long a = from(), b = to();
            long minimum = Math.min(Project.MIN_CLIP, b - a);
            if (left) a = Project.clamp(time, layer == null ? low : Math.max(low, b - layerRoom()), b - minimum);
            else b = Project.clamp(time, a + minimum, layer == null ? high : Math.min(high, a + layerRoom()));
            long target = left ? a : Math.max(a, b - frame());
            if (a == from() && b == to()) {
                scrub(target);
                return;
            }
            if (title == null) {
                clip.in = a;
                clip.out = b;
            } else if (left) title.from = a;
            else title.to = b;
            anchor(target);
            refresh();
            modified();
        }

        @Override public void scrub(long sourceTime) {
            editor.pause();
            anchor(sourceTime);
            editor.seek(draft.cursor);
        }
    }

    private long layerRoom() {
        return Math.max(1, draft.room(layer));
    }

    boolean canPlaceLayer() { return type == LAYER_LAYOUT; }

    void placementChanged() {
        changed = true;
        sizeBar.setProgress(layer.size);
        markChoice(corners, -1);
    }

    private void layerLayout() {
        add(body, body("Önizlemede sürükle veya iki parmakla boyutlandır."), MATCH, WRAP);
        space(body, 10);
        int[] horizontal = {6, 94, 50, 6, 94}, vertical = {7, 7, 50, 93, 93};
        int chosen = -1;
        for (int i = 0; i < horizontal.length; i++) {
            if (layer.x == horizontal[i] && layer.y == vertical[i]) chosen = i;
        }
        corners = add(body, choices(new String[]{"Sol üst", "Sağ üst", "Orta", "Sol alt", "Sağ alt"},
                chosen, n -> {
                    layer.x = horizontal[n];
                    layer.y = vertical[n];
                    modified();
                }), MATCH, 42);
        space(body, 6);
        boolean isText = layer.kind() == Project.TEXT;
        sizeBar = slider("Boyut", isText ? 3 : 5, isText ? 16 : 100, layer.size, n -> "%" + n, n -> layer.size = n);
        slider("Opaklık", 1, 100, layer.opacity, n -> "%" + n, n -> layer.opacity = n);
    }

    private void layerText() {
        selected = layer.title();
        TextView field = add(body, button(selected.value, CONTROL, TEXT, () ->
                editor.host.input("Metni düzenle", selected.value, 140, true, value -> {
                    if (value.isEmpty()) return;
                    selected.value = value;
                    modified();
                    controls();
                })), MATCH, 43);
        field.setGravity(Gravity.CENTER_VERTICAL);
        decorate(field, R.drawable.ic_rename, MUTED, 18);
        space(body, 8);
        style();
    }

    private void duration() {
        int max = (int) Math.min(Integer.MAX_VALUE, layerRoom());
        int min = Math.min((int) Project.MIN_CLIP, max);
        int length = (int) Math.min(clip.length(), max);
        TextView end = add(body, label("Bitiş    " + exact(layer.start + length), 14, MUTED, false), MATCH, 32);
        SeekBar bar = slider("Süre", min, max, length, Ui::exact, n -> {
            draft.resizeStill(layer, n);
            end.setText("Bitiş    " + exact(layer.end()));
        });
        enabled(bar, max > min);
        LinearLayout line = add(body, row(), MATCH, 46);
        add(line, icon(R.drawable.ic_previous, "Bir kare kısalt", TEXT,
                () -> resize(bar.getProgress() - frame())), 44, MATCH);
        weight(line, button("Aralığı doldur", CONTROL, TEXT, () -> resize(max)), 40);
        add(line, icon(R.drawable.ic_next, "Bir kare uzat", TEXT,
                () -> resize(bar.getProgress() + frame())), 44, MATCH);
        space(body, 12);
        add(body, button("Katmanı oynat", TINT, ACCENT, () -> editor.preview.playRange(layer.start,
                Math.min(layer.end(), draft.duration()) - 1)), MATCH, 44);
    }

    private void resize(long length) {
        draft.resizeStill(layer, length);
        controls();
        modified();
    }

    private void layerTime() {
        TextView end = add(body, label("", 14, MUTED, false), MATCH, 34);
        Runnable refresh = () -> end.setText("Bitiş    " + exact(Math.min(layer.end(), draft.duration()))
                + "     ·     Süre    " + exact(Math.min(clip.length(), layerRoom())));
        refresh.run();
        int min = (int) draft.earliest(layer), max = (int) draft.latest(layer);
        SeekBar time = slider("Başlangıç", min, max, (int) layer.start, Ui::exact, n -> {
            draft.moveLayer(layer, n);
            draft.cursor = layer.start;
            refresh.run();
        });
        enabled(time, max > min);
        LinearLayout line = add(body, row(), MATCH, 44);
        add(line, icon(R.drawable.ic_previous, "Katmanı bir kare geri al", TEXT,
                () -> moveLayer(layer.start - frame())), 44, MATCH);
        weight(line, button("Çizgide başlat", CONTROL, TEXT, () -> moveLayer(editor.project.cursor)), 40);
        add(line, icon(R.drawable.ic_next, "Katmanı bir kare ileri al", TEXT,
                () -> moveLayer(layer.start + frame())), 44, MATCH);
        space(body, 12);
        add(body, button("Katmanı oynat", TINT, ACCENT, () -> editor.preview.playRange(layer.start,
                Math.min(layer.end(), draft.duration()) - 1)), MATCH, 44);
    }

    private void moveLayer(long start) {
        draft.moveLayer(layer, start);
        draft.cursor = layer.start;
        controls();
        modified();
    }

    private void layerAudio() {
        add(body, label(clip.name, 14, MUTED, true), MATCH, 34);
        LinearLayout presets = add(body, choices(new String[]{"Sessiz", "%25", "%50", "%75", "%100"},
                clip.volume % 25 == 0 ? clip.volume / 25 : -1, n -> {
                    clip.volume = n * 25;
                    controls();
                    modified();
                }), MATCH, 42);
        space(body, 8);
        slider("Ses", 0, 100, clip.volume, n -> "%" + n, n -> {
            clip.volume = n;
            markChoice(presets, n % 25 == 0 ? n / 25 : -1);
        });
    }

    private void speedControls() {
        int[] speeds = {25, 50, 100, 150, 200, 400};
        int selected = -1;
        for (int i = 0; i < speeds.length; i++) if (speeds[i] == clip.speed) selected = i;
        TextView duration = label("Klip süresi   " + exact(clip.length()), 14, MUTED, false);
        add(body, duration, MATCH, 40);
        LinearLayout presets = add(body, choices(new String[]{"0,25×", "0,5×", "1×", "1,5×", "2×", "4×"},
                selected, i -> {
                    clip.speed = speeds[i];
                    draft.anchor(index, sourceTime);
                    modified();
                    controls();
                }), MATCH, 44);
        space(body, 10);
        slider("Hız", 25, 400, clip.speed, Ui::speed, n -> {
            clip.speed = n;
            draft.anchor(index, sourceTime);
            duration.setText("Klip süresi   " + exact(clip.length()));
            int choice = -1;
            for (int i = 0; i < speeds.length; i++) if (n == speeds[i]) choice = i;
            markChoice(presets, choice);
        });
        if (clip.hasAudio) add(body, body("Ses perdesi korunur."), MATCH, 36);
    }

    private void audio() {
        TextView mute = button(clip.volume == 0 ? "Sesi aç" : "Sessize al", CONTROL, TEXT, () -> {
            clip.volume = clip.volume == 0 ? 100 : 0;
            controls();
            modified();
        });
        slider("Ses", 0, 100, clip.volume, n -> "%" + n, n -> {
            clip.volume = n;
            mute.setText(n == 0 ? "Sesi aç" : "Sessize al");
        });
        int max = (int) Math.min(50, clip.length() / 200);
        IntFunction<String> seconds = n -> String.valueOf(n / 10f).replace('.', ',') + " sn";
        if (max > 0) {
            slider("Açılma", 0, max, Math.min(max, clip.fadeIn / 100), seconds, n -> clip.fadeIn = n * 100);
            slider("Kısılma", 0, max, Math.min(max, clip.fadeOut / 100), seconds, n -> clip.fadeOut = n * 100);
        }
        space(body, 8);
        add(body, mute, MATCH, 42);
    }

    private void colors() {
        IntFunction<String> signed = n -> (n > 0 ? "+" : "") + n;
        slider("Parlaklık", -100, 100, clip.brightness, signed, n -> clip.brightness = n);
        slider("Kontrast", -100, 100, clip.contrast, signed, n -> clip.contrast = n);
        slider("Doygunluk", -100, 100, clip.saturation, signed, n -> clip.saturation = n);
        slider("Sıcaklık", -100, 100, clip.warmth, signed, n -> clip.warmth = n);
    }

    private void tabs(String... names) {
        add(body, choices(names, tab, choice -> {
            tab = choice;
            editor.pause();
            if (type == CROP && tab == 1 && clip.endZoom > 0) {
                draft.anchor(index, lastFrame ? clip.out - frame() : clip.in);
                editor.seek(draft.cursor);
            }
            if (type == TEXT_TOOL && tab != 1) showSelected();
            controls();
        }), MATCH, 40);
        space(body, 8);
    }

    private void crop() {
        tabs("Oran ve yön", "Hareket");
        if (tab == 1) {
            motion();
            return;
        }
        add(body, label("Proje oranı", 13, MUTED, true), MATCH, 27);
        add(body, choices(Project.RATIOS, draft.ratio, choice -> {
            draft.ratio = choice;
            modified();
        }), MATCH, 42);
        space(body, 10);
        LinearLayout line = add(body, row(), MATCH, 44);
        weight(line, choices(new String[]{"Sığdır", "Doldur"}, clip.fill ? 1 : 0, choice -> {
            clip.fill = choice == 1;
            modified();
        }), MATCH);
        space(line, 8);
        ImageView rotate = icon(R.drawable.ic_rotate, "Sağa döndür", TEXT, () -> {
            clip.rotation = (clip.rotation + 90) % 360;
            modified();
        });
        rotate.setBackground(ripple(CONTROL, 10));
        add(line, rotate, 51, MATCH);
        space(line, 6);
        ImageView mirror = icon(R.drawable.ic_mirror, "Yansıt", clip.mirror ? ACCENT : TEXT, () -> {
            clip.mirror = !clip.mirror;
            controls();
            modified();
        });
        mirror.setBackground(ripple(clip.mirror ? TINT : CONTROL, 10));
        add(line, mirror, 51, MATCH);
        space(body, 8);
        if (clip.endZoom == 0) {
            slider("Yakınlık", 100, 300, clip.zoom, n -> "%" + n, n -> clip.zoom = n);
        } else {
            add(body, button("Hareketi oynat", CONTROL, TEXT, this::playClip), MATCH, 42);
        }
    }

    private void playClip() {
        long start = draft.start(index);
        editor.preview.playRange(start, start + clip.length() - 1);
    }

    private void motion() {
        LinearLayout row = add(body, row(), MATCH, 42);
        weight(row, choices(new String[]{"Sabit", "Başlangıç", "Bitiş"},
                clip.endZoom == 0 ? 0 : lastFrame ? 2 : 1, choice -> {
                    editor.pause();
                    boolean wasStatic = clip.endZoom == 0;
                    lastFrame = choice == 2;
                    if (choice == 0) {
                        clip.endZoom = clip.endX = clip.endY = 0;
                    } else if (wasStatic) {
                        clip.endZoom = clip.zoom <= 280 ? clip.zoom + 20 : clip.zoom - 20;
                        clip.endX = clip.panX;
                        clip.endY = clip.panY;
                    }
                    draft.anchor(index, lastFrame ? clip.out - frame() : clip.in);
                    if (wasStatic || choice == 0) modified();
                    else editor.seek(draft.cursor);
                    controls();
                }), MATCH);
        space(row, 4);
        add(row, icon(R.drawable.ic_play, "Hareketi oynat", ACCENT, this::playClip), 42, 42);
        space(body, 4);
        SeekBar[] pan = new SeekBar[2];
        int[] canvas = draft.canvas(0);
        float aspect = ((float) clip.displayWidth() / clip.displayHeight()) / ((float) canvas[0] / canvas[1]);
        float base = clip.fill ? Math.max(1, aspect) : Math.min(1, aspect);
        IntConsumer enablePan = zoom -> {
            float width = base * zoom / 100;
            enabled(pan[0], width > 1.001f);
            enabled(pan[1], width / aspect > 1.001f);
        };
        int zoom = lastFrame ? clip.endZoom : clip.zoom;
        slider("Yakınlık", 100, 300, zoom, n -> "%" + n, n -> {
            if (lastFrame) clip.endZoom = n;
            else clip.zoom = n;
            enablePan.accept(n);
        });
        pan[0] = slider("Yatay", -100, 100, lastFrame ? clip.endX : clip.panX, String::valueOf, n -> {
            if (lastFrame) clip.endX = n;
            else clip.panX = n;
        });
        pan[1] = slider("Dikey", -100, 100, lastFrame ? clip.endY : clip.panY, String::valueOf, n -> {
            if (lastFrame) clip.endY = n;
            else clip.panY = n;
        });
        enablePan.accept(zoom);
    }

    private void transition() {
        int count = draft.clips.size();
        add(body, choices(new String[]{
                index == 0 ? "Video başı" : index + " → " + (index + 1),
                index + 1 == count ? "Video sonu" : (index + 1) + " → " + (index + 2)
        }, cut - index, choice -> {
            editor.pause();
            cut = index + choice;
            previewCut();
            editor.seek(draft.cursor);
            controls();
        }), MATCH, 43);
        space(body, 12);
        int value = draft.transition(cut);
        int max = draft.maxTransition(cut);
        int duration = Math.min(Math.abs(value), max);
        int sign = Integer.signum(value);
        add(body, choices(new String[]{"Kesme", "Siyah", "Beyaz"},
                value == 0 ? 0 : value > 0 ? 1 : 2, choice -> {
                    int length = duration == 0 ? Math.min(600, max) : duration;
                    draft.transition(cut, choice == 0 ? 0 : choice == 1 ? length : -length);
                    previewCut();
                    modified();
                    controls();
                }), MATCH, 43);
        space(body, 8);
        if (value == 0) {
            add(body, label("Yumuşak geçiş için bir renk seç.", 14, MUTED, false), MATCH, 46);
        } else {
            int steps = (max + 49) / 50;
            SeekBar bar = slider("Süre", 1, steps, (duration + 49) / 50,
                    n -> String.valueOf(Math.min(n * 50, max) / 1000f).replace('.', ',') + " sn", n -> {
                        draft.transition(cut, sign * Math.min(n * 50, max));
                        previewCut();
                    });
            enabled(bar, steps > 1);
        }
        space(body, 8);
        add(body, button("Geçişi oynat", CONTROL, TEXT, () -> {
            long at = draft.start(cut);
            long span = Math.max(800, Math.abs(draft.fade(cut)) + 450);
            long start = cut == 0 ? 0 : Math.max(draft.start(cut - 1), at - span);
            long end = cut == count ? at : Math.min(draft.start(cut + 1), at + span);
            editor.preview.playRange(start, end - 1);
        }), MATCH, 44);
    }

    private void previewCut() {
        long distance = Math.max(1, Math.abs(draft.fade(cut)) / 2);
        if (draft.fade(cut) == 0) distance = Math.min(clip.length() / 2, Math.max(1, frame() * 100 / clip.speed));
        draft.cursor = draft.start(cut) + (cut == index ? distance : -distance);
    }

    private void showSelected() {
        long now = sourceNow();
        if (now >= selected.from && now < selected.to && draft.currentIndex() == index) return;
        draft.anchor(index, Math.max(clip.in, selected.from));
        editor.seek(draft.cursor);
    }

    private void editCaption(Project.Title existing) {
        editor.pause();
        editor.host.input(existing == null ? "Metin ekle" : "Metni düzenle",
                existing == null ? "" : existing.value, 140, true, value -> {
            if (value.isEmpty()) return;
            selected = existing;
            if (selected == null) {
                selected = new Project.Title();
                selected.from = Project.clamp(sourceNow(), clip.in, clip.out - Project.MIN_CLIP);
                selected.to = Math.min(clip.out, selected.from + 3000);
                for (Project.Title other : clip.titles) {
                    if (other.from < selected.to && other.to > selected.from && other.y > 75) {
                        selected.y = 6;
                        break;
                    }
                }
                clip.titles.add(selected);
                tab = 0;
            }
            selected.value = value;
            tab = 0;
            showSelected();
            controls();
            modified();
        });
    }

    private void selectCaption() {
        editor.pause();
        Sheet sheet = new Sheet("Metinler");
        for (Project.Title t : clip.titles) {
            if (!clip.shows(t)) continue;
            String time = exact(clip.localAt(t.from));
            sheet.option(R.drawable.ic_text, time + "    " + t.value, t == selected ? ACCENT : TEXT, () -> {
                selected = t;
                showSelected();
                controls();
            });
        }
        sheet.show();
    }

    private void text() {
        if (selected == null) {
            add(body, button("Metin ekle", CONTROL, TEXT, () -> editCaption(null)), MATCH, 48);
            return;
        }
        LinearLayout heading = add(body, row(), MATCH, 42);
        int n = 0, pos = 0;
        for (Project.Title t : clip.titles) {
            if (!clip.shows(t)) continue;
            n++;
            if (t == selected) pos = n;
        }
        if (n > 1) {
            TextView count = add(heading, button(pos + "/" + n, TINT, ACCENT, this::selectCaption), WRAP, MATCH);
            count.setMinimumWidth(dp(44));
            count.setTooltipText("Metin seç");
            space(heading, 6);
        }
        TextView field = weight(heading, button(selected.value, CONTROL, TEXT, () -> editCaption(selected)), MATCH);
        field.setGravity(Gravity.CENTER_VERTICAL);
        decorate(field, R.drawable.ic_rename, MUTED, 18);
        space(heading, 4);
        add(heading, icon(R.drawable.ic_plus, "Metin ekle", ACCENT, () -> editCaption(null)), 44, MATCH);
        add(heading, icon(R.drawable.ic_trash, "Metni kaldır", RED, () -> {
            clip.titles.remove(selected);
            tab = 0;
            selected = null;
            for (Project.Title t : clip.titles) if (clip.shows(t)) selected = t;
            if (selected != null) showSelected();
            controls();
            modified();
        }), 44, MATCH);
        space(body, 6);
        tabs("Biçim", "Süre", "Konum");
        if (tab == 1) range = new Range(selected);
        else if (tab == 2) placement();
        else {
            style();
            add(body, button("Metni katmana taşı", TINT, ACCENT, this::detach), MATCH, 42);
        }
    }

    private void detach() {
        editor.pause();
        if (type == MUSIC && draft.music.loop && draft.music.duration - draft.music.offset < draft.duration()) {
            editor.host.toast("Katmana taşımak için önce Bir kez çal seçeneğine dokun.");
            return;
        }
        int id = type == MUSIC ? draft.detachMusic() : draft.detachTitle(index, selected);
        if (id < 0) {
            editor.host.toast("Süreyi korumak için bu aralıkta boş bir katman gerekiyor.");
            return;
        }
        changed = true;
        if (type == MUSIC) editor.preview.change(false);
        editor.finishTool(true);
        editor.selectLayer(id);
    }

    private void placement() {
        add(body, label("Önizlemede sürükleyerek konumlandır.", 13, MUTED, false), MATCH, 34);
        SeekBar x = slider("Yatay", 0, 100, selected.x, n -> "%" + n, n -> selected.x = n);
        SeekBar y = slider("Dikey", 0, 100, selected.y, n -> "%" + n, n -> selected.y = n);
        editor.preview.stage.setOnTouchListener(new View.OnTouchListener() {
            float startX, startY;
            int initialX, initialY;

            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    editor.pause();
                    showSelected();
                    startX = e.getX();
                    startY = e.getY();
                    initialX = selected.x;
                    initialY = selected.y;
                } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    int dx = Math.round((e.getX() - startX) * 100 / titles.travel(selected, true));
                    int dy = Math.round((e.getY() - startY) * 100 / titles.travel(selected, false));
                    x.setProgress(initialX + dx);
                    y.setProgress(initialY + dy);
                    if (selected.x == x.getProgress() && selected.y == y.getProgress()) return true;
                    selected.x = x.getProgress();
                    selected.y = y.getProgress();
                    modified();
                }
                return true;
            }
        });
    }

    private void style() {
        int pos = selected.y <= 10 ? 0 : selected.y == 50 ? 1 : selected.y >= 90 ? 2 : -1;
        add(body, choices(new String[]{"Üst", "Orta", "Alt"}, pos, choice -> {
            selected.y = choice == 0 ? 6 : choice == 1 ? 50 : 94;
            modified();
        }), MATCH, 41);
        slider("Boyut", 3, layer == null ? 12 : 16, selected.size, n -> "%" + n, n -> selected.size = n);
        LinearLayout swatches = add(body, row(), MATCH, 43);
        String[] names = {"Beyaz", "Sarı", "Turkuaz", "Pembe", "Siyah"};
        for (int i = 0; i < Montage.COLORS.length; i++) {
            int choice = i;
            LinearLayout item = weight(swatches, row(), MATCH);
            item.setGravity(Gravity.CENTER);
            item.setContentDescription(names[i]);
            tap(item, Color.TRANSPARENT, 18, () -> {
                selected.color = choice;
                modified();
                controls();
            });
            ImageView check = image(R.drawable.ic_check, i == 4 ? TEXT : INK);
            if (selected.color != choice) check.setImageDrawable(null);
            check.setBackground(solid(Montage.COLORS[i], 16));
            pad(check, 6, 6);
            add(item, check, 31, 31);
        }
        space(swatches, 6);
        add(swatches, button("Zemin", selected.box ? TINT : CONTROL, selected.box ? ACCENT : TEXT, () -> {
            selected.box = !selected.box;
            modified();
            controls();
        }), 74, 42);
    }

    private void order() {
        for (int i = 0; i < draft.clips.size(); i++) {
            int pos = i;
            Project.Clip c = draft.clips.get(i);
            LinearLayout line = add(body, row(), MATCH, 60);
            add(line, label(String.valueOf(i + 1), 14, MUTED, true), 28, MATCH);
            ImageView cover = add(line, editor.host.thumbnails.cover(context, c, 180), 52, 40);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.setBackground(solid(CONTROL, 6));
            cover.setClipToOutline(true);
            space(line, 12);
            weight(line, label(c.name, 14, c == draft.current() ? ACCENT : TEXT, true), MATCH);
            tap(line, Color.TRANSPARENT, 10, () -> {
                draft.cursor = draft.start(pos);
                editor.position(draft.cursor);
                editor.preview.seek(draft.cursor);
                controls();
            });
            enabled(add(line, icon(R.drawable.ic_up, "Yukarı taşı", TEXT, () -> move(pos, -1)), 44, 44), i > 0);
            enabled(add(line, icon(R.drawable.ic_down, "Aşağı taşı", TEXT, () -> move(pos, 1)), 44, 44),
                    i < draft.clips.size() - 1);
        }
    }

    private void move(int from, int direction) {
        draft.move(from, from + direction);
        controls();
        modified();
    }

    private void music() {
        Project.Music music = draft.music;
        add(body, label(music.name, 14, MUTED, true), MATCH, 30);
        slider("Ses", 0, 100, music.volume, n -> "%" + n, n -> music.volume = n);
        int max = (int) Math.max(0, (music.duration - 250) / 100);
        slider("Başlangıç", 0, max, (int) (music.offset / 100), n -> time(n * 100L) + "," + n % 10,
                n -> music.offset = n * 100L);
        add(body, choices(new String[]{"Bir kez çal", "Tekrarla"}, music.loop ? 1 : 0, choice -> {
            music.loop = choice == 1;
            modified();
        }), MATCH, 40);
        space(body, 6);
        add(body, button("Sesi katmana taşı", TINT, ACCENT, this::detach), MATCH, 42);
        LinearLayout options = add(body, row(), MATCH, 42);
        weight(options, button("Değiştir", Color.TRANSPARENT, TEXT,
                () -> editor.host.pick(MainActivity.MUSIC)), MATCH);
        weight(options, button("Kaldır", Color.TRANSPARENT, RED, () -> {
            draft.music = null;
            changed = true;
            editor.previewChanges();
            editor.finishTool(true);
        }), MATCH);
    }
}
