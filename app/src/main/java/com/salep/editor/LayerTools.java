package com.salep.editor;

import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Contextual controls replace the main clip tools while an overlay is selected. */
final class LayerTools extends Ui {
    final LinearLayout view;
    private final Editor editor;
    private final TextView name, timing;
    private final ImageView visibility, order;
    private final LinearLayout sound, trim, layout, text, duration;

    LayerTools(Editor editor) {
        super(editor.context);
        this.editor = editor;
        view = column();
        view.setBackgroundColor(PANEL);
        view.setMinimumHeight(dp(108));
        pad(view, 6, 3);
        LinearLayout top = add(view, row(), MATCH, 49);
        pad(top, 6, 0);
        LinearLayout details = weight(top, column(), MATCH);
        details.setGravity(Gravity.CENTER_VERTICAL);
        name = add(details, label("", 13, TEXT, true), MATCH, 20);
        timing = add(details, label("", 12, ACCENT, false), MATCH, 19);
        details.setTooltipText("Katman zamanını ayarla");
        tap(details, Color.TRANSPARENT, 8, () -> editor.tool(ToolPanel.LAYER_TIME));
        order = add(top, icon(R.drawable.ic_reorder, "Satırların sırasını değiştir", TEXT, this::swap), 43, 43);
        visibility = add(top, icon(R.drawable.ic_visible, "Katmanı gizle", TEXT, this::hide), 43, 43);
        add(top, icon(R.drawable.ic_check, "Ana videoya dön", ACCENT, () -> editor.selectLayer(-1)), 43, 43);
        line(view);
        LinearLayout bar = weight(view, row(), MATCH);
        weight(bar, tool(R.drawable.ic_split, "Böl", this::split), MATCH);
        trim = weight(bar, tool(R.drawable.ic_trim, "Kırp", () -> editor.tool(ToolPanel.LAYER_TRIM)), MATCH);
        duration = weight(bar, tool(R.drawable.ic_trim, "Süre", () -> editor.tool(ToolPanel.LAYER_DURATION)), MATCH);
        text = weight(bar, tool(R.drawable.ic_text, "Metin", () -> editor.tool(ToolPanel.LAYER_TEXT)), MATCH);
        layout = weight(bar, tool(R.drawable.ic_fit, "Yerleşim", () -> editor.tool(ToolPanel.LAYER_LAYOUT)), MATCH);
        weight(bar, tool(R.drawable.ic_time, "Zaman", () -> editor.tool(ToolPanel.LAYER_TIME)), MATCH);
        sound = weight(bar, tool(R.drawable.ic_volume, "Ses", this::volume), MATCH);
        weight(bar, tool(R.drawable.ic_trash, "Sil", this::remove), MATCH);
    }

    void menu() {
        Project p = editor.project;
        Sheet sheet = new Sheet("Katman ekle");
        option(sheet, Project.VIDEO, R.drawable.ic_video, "Telefondan video seç",
                () -> editor.host.pick(MainActivity.LAYER));
        option(sheet, Project.PHOTO, R.drawable.ic_photo, "Görsel seç",
                () -> editor.host.pick(MainActivity.PHOTO));
        option(sheet, Project.TEXT, R.drawable.ic_text, "Metin ekle", editor::addText);
        option(sheet, Project.SOUND, R.drawable.ic_music, "Ses seç",
                () -> editor.host.pick(MainActivity.SOUND));
        if (!p.full(Project.VIDEO)) {
            sheet.option(R.drawable.ic_copy, "Ana klibi kullan", MUTED,
                    () -> editor.addLayer(p.current(), Project.VIDEO));
        }
        if (!p.layers.isEmpty()) {
            space(sheet.content, 8);
            line(sheet.content);
            for (int i = 0; i < p.layers.size(); i++) {
                int pos = i;
                Project.Layer l = p.layers.get(i);
                String stamp = l.start >= p.duration() ? "Video dışında" : exact(l.start);
                sheet.option(l.hidden ? R.drawable.ic_hidden : R.drawable.ic_layers,
                        l.badge() + "   " + stamp + "   " + l.clip.name, TEXT, () -> {
                            editor.selectLayer(pos);
                            editor.seek(Math.min(l.start, p.duration() - 1));
                        });
            }
        }
        sheet.show();
    }

    private void option(Sheet sheet, int kind, int icon, String label, Runnable add) {
        if (editor.project.full(kind)) {
            sheet.option(icon, label + "  ·  Satırlar dolu", MUTED,
                    () -> editor.host.toast("Bu noktada iki satır da dolu. Çizgiyi boş bir aralığa taşı."));
        } else sheet.option(icon, label, TEXT, add);
    }

    void show(int index) {
        view.setVisibility(index < 0 ? View.GONE : View.VISIBLE);
        if (index < 0) return;
        Project.Layer l = editor.project.layers.get(index);
        name.setText(l.badge() + "   " + l.clip.name);
        boolean audio = l.kind() == Project.SOUND;
        trim.setVisibility(l.still() ? View.GONE : View.VISIBLE);
        duration.setVisibility(l.still() ? View.VISIBLE : View.GONE);
        text.setVisibility(l.kind() == Project.TEXT ? View.VISIBLE : View.GONE);
        layout.setVisibility(audio ? View.GONE : View.VISIBLE);
        sound.setVisibility(l.still() ? View.GONE : View.VISIBLE);
        times(l);
        order.setVisibility((editor.project.occupied() & (1 << (l.lane ^ 1))) != 0 ? View.VISIBLE : View.GONE);
        visibility.setImageResource(audio ? l.hidden ? R.drawable.ic_mute : R.drawable.ic_volume
                : l.hidden ? R.drawable.ic_hidden : R.drawable.ic_visible);
        visibility.setContentDescription(audio ? l.hidden ? "Sesi etkinleştir" : "Sesi kapat"
                : l.hidden ? "Katmanı göster" : "Katmanı gizle");
        visibility.setTooltipText(visibility.getContentDescription());
        ((ImageView) sound.getChildAt(0)).setImageResource(l.clip.volume > 0
                ? R.drawable.ic_volume : R.drawable.ic_mute);
        enabled(sound, l.clip.hasAudio);
    }

    void times(Project.Layer l) {
        long duration = editor.project.duration();
        timing.setText(l.start < duration ? exact(l.start) + "  –  " + exact(Math.min(duration, l.end()))
                : "Video dışında");
    }

    private void volume() { editor.tool(ToolPanel.LAYER_AUDIO); }

    private void swap() {
        Project p = editor.project.copy();
        p.swapRows(p.layers.get(editor.selectedLayer).kind());
        editor.applyLayers(p, editor.selectedLayer);
    }

    private void hide() {
        Project p = editor.project.copy();
        Project.Layer l = p.layers.get(editor.selectedLayer);
        l.hidden = !l.hidden;
        editor.applyLayers(p, editor.selectedLayer);
    }

    private void split() {
        Project p = editor.project.copy();
        int index = p.splitLayer(editor.selectedLayer);
        if (index < 0) {
            editor.host.toast("Oynatma çizgisini katmanın içine taşı.");
            return;
        }
        editor.applyLayers(p, index);
    }

    void copy() {
        Project p = editor.project.copy();
        Project.Layer l = p.layers.get(editor.selectedLayer);
        p.cursor = l.end() <= p.duration() - Project.MIN_CLIP ? l.end() : l.start;
        int index = p.addLayer(l.clip, l.kind());
        if (index < 0) {
            editor.host.toast("Kopya için boş bir aralık yok.");
            return;
        }
        Project.Layer copy = p.layers.get(index);
        copy.color = l.color;
        copy.box = l.box;
        copy.clip.fadeIn = l.clip.fadeIn;
        copy.clip.fadeOut = l.clip.fadeOut;
        copy.size = l.size;
        copy.opacity = l.opacity;
        copy.x = l.contains(copy.start) ? 100 - l.x : l.x;
        copy.y = l.contains(copy.start) ? 100 - l.y : l.y;
        if (!l.contains(copy.start)) copy.clip.volume = l.clip.volume;
        editor.applyLayers(p, index);
    }

    private void remove() {
        Project p = editor.project.copy();
        p.removeLayer(editor.selectedLayer);
        editor.applyLayers(p, -1);
    }
}
