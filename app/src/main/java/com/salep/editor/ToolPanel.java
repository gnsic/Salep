package com.salep.editor;

import android.graphics.Color;
import android.view.Gravity;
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
            ORDER = 6, MUSIC = 7;
    private static final String[] TITLES = {"Kırp", "Hız", "Ses", "Renk", "Kadraj", "Metin", "Sırala", "Müzik"};
    private final Editor editor;
    private final int type, index;
    private final LinearLayout body;
    private TextView trimLength;
    private final Project.Clip clip;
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
        clip = draft.current();
        sourceTime = clip.sourceAt(draft.cursor - draft.start(index));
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
        controls();
        if (type == TEXT_TOOL && clip.text.isEmpty()) editCaption();
    }

    private void controls() {
        body.removeAllViews();
        switch (type) {
            case TRIM -> trim();
            case SPEED -> speedControls();
            case AUDIO -> audio();
            case COLOR -> colors();
            case CROP -> crop();
            case TEXT_TOOL -> text();
            case ORDER -> order();
            case MUSIC -> music();
        }
    }

    private void modified() {
        changed = true;
        if (type != ORDER && type != MUSIC && draft.currentIndex() != index) draft.cursor = draft.start(index);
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
                clip.rotation = draft.ratio = 0;
                clip.mirror = clip.fill = false;
            }
            case TEXT_TOOL -> {
                clip.text = "";
                clip.textColor = 0;
                clip.textPosition = 2;
                clip.textSize = 5;
                clip.textBox = true;
            }
        }
        draft.anchor(index, sourceTime);
        controls();
        modified();
    }

    private SeekBar slider(String name, int min, int max, int value, IntFunction<String> format,
                           IntConsumer action) {
        LinearLayout line = add(body, row(), MATCH, 50);
        add(line, label(name, 14, TEXT, false), 78, MATCH);
        SeekBar slider = weight(line, new SeekBar(context), MATCH);
        slider.setContentDescription(name);
        slider.setMin(min);
        slider.setMax(max);
        slider.setProgress(value);
        TextView number = add(line, label(format.apply(value), 14, ACCENT, true), 56, MATCH);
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

    private void trim() {
        trimEdge(true);
        trimEdge(false);
        trimLength = add(body, label("Seçili süre   " + exact(clip.length()), 13, MUTED, false), MATCH, 32);
        trimLength.setGravity(Gravity.CENTER);
    }

    private void trimEdge(boolean start) {
        LinearLayout head = add(body, row(), MATCH, 41);
        String title = start ? "Başlangıç" : "Bitiş";
        weight(head, label(title, 15, TEXT, true), MATCH);
        TextView value = add(head, label(exact(start ? clip.in : clip.out), 15, ACCENT, true), WRAP, MATCH);
        space(head, 14);
        add(head, button("Burada kes", CONTROL, TEXT, () -> {
            long pos = clip.sourceAt(draft.cursor - draft.start(index));
            markTrim(start, pos);
            controls();
        }), WRAP, 36);
        LinearLayout strip = add(body, row(), MATCH, 44);
        long step = Math.max(1, Math.round(1000 / Math.max(1, clip.fps)));
        add(strip, icon(R.drawable.ic_previous, title + " bir kare geri", MUTED, () -> {
            markTrim(start, (start ? clip.in : clip.out) - step);
            controls();
        }), 44, 44);
        SeekBar slider = weight(strip, new SeekBar(context), MATCH);
        slider.setMax((int) Math.min(Integer.MAX_VALUE, clip.duration));
        slider.setProgress((int) (start ? clip.in : clip.out));
        slider.setContentDescription(title);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int n, boolean user) {
                if (!user) return;
                markTrim(start, n);
                value.setText(exact(start ? clip.in : clip.out));
                trimLength.setText("Seçili süre   " + exact(clip.length()));
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { editor.pause(); }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                bar.setProgress((int) (start ? clip.in : clip.out));
            }
        });
        add(strip, icon(R.drawable.ic_next, title + " bir kare ileri", MUTED, () -> {
            markTrim(start, (start ? clip.in : clip.out) + step);
            controls();
        }), 44, 44);
    }

    private void markTrim(boolean start, long ms) {
        if (start) clip.in = Project.clamp(ms, 0, clip.out - Project.MIN_CLIP);
        else clip.out = Project.clamp(ms, clip.in + Project.MIN_CLIP, clip.duration);
        draft.anchor(index, start ? clip.in : Math.max(clip.in, clip.out - Math.round(1000 / Math.max(1, clip.fps))));
        modified();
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

    private void crop() {
        add(body, label("Proje oranı", 14, MUTED, true), MATCH, 30);
        add(body, choices(Project.RATIOS, draft.ratio, choice -> {
            draft.ratio = choice;
            modified();
        }), MATCH, 43);
        space(body, 12);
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
        slider("Yakınlık", 100, 300, clip.zoom, n -> "%" + n, n -> clip.zoom = n);
    }

    private void editCaption() {
        editor.pause();
        editor.host.input("Klip metni", clip.text, 100, true, value -> {
            clip.text = value;
            controls();
            modified();
        });
    }

    private void text() {
        LinearLayout heading = add(body, row(), MATCH, 44);
        TextView field = weight(heading, button(clip.text.isEmpty() ? "Metin ekle" : clip.text,
                CONTROL, TEXT, this::editCaption), MATCH);
        field.setGravity(Gravity.CENTER_VERTICAL);
        decorate(field, R.drawable.ic_rename, MUTED, 18);
        if (!clip.text.isEmpty()) {
            space(heading, 5);
            add(heading, icon(R.drawable.ic_trash, "Metni kaldır", RED, () -> {
                clip.text = "";
                controls();
                modified();
            }), 44, 44);
        }
        space(body, 12);
        add(body, choices(new String[]{"Üst", "Orta", "Alt"}, clip.textPosition, choice -> {
            clip.textPosition = choice;
            modified();
        }), MATCH, 42);
        slider("Boyut", 3, 10, clip.textSize, n -> "%" + n, n -> clip.textSize = n);
        LinearLayout swatches = add(body, row(), MATCH, 44);
        String[] names = {"Beyaz", "Sarı", "Turkuaz", "Pembe", "Siyah"};
        for (int i = 0; i < Montage.COLORS.length; i++) {
            int choice = i;
            LinearLayout item = weight(swatches, row(), MATCH);
            item.setGravity(Gravity.CENTER);
            item.setContentDescription(names[i]);
            tap(item, Color.TRANSPARENT, 18, () -> {
                clip.textColor = choice;
                controls();
                modified();
            });
            ImageView check = image(R.drawable.ic_check, i == 4 ? TEXT : INK);
            if (clip.textColor != choice) check.setImageDrawable(null);
            check.setBackground(solid(Montage.COLORS[i], 16));
            pad(check, 6, 6);
            add(item, check, 31, 31);
        }
        space(swatches, 6);
        add(swatches, button("Zemin", clip.textBox ? TINT : CONTROL, clip.textBox ? ACCENT : TEXT, () -> {
            clip.textBox = !clip.textBox;
            controls();
            modified();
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
