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
    private final LinearLayout sound;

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
        weight(bar, tool(R.drawable.ic_trim, "Kırp", () -> editor.tool(ToolPanel.LAYER_TRIM)), MATCH);
        weight(bar, tool(R.drawable.ic_fit, "Yerleşim", () -> editor.tool(ToolPanel.LAYER_LAYOUT)), MATCH);
        weight(bar, tool(R.drawable.ic_time, "Zaman", () -> editor.tool(ToolPanel.LAYER_TIME)), MATCH);
        sound = weight(bar, tool(R.drawable.ic_volume, "Ses", this::volume), MATCH);
        weight(bar, tool(R.drawable.ic_trash, "Sil", this::remove), MATCH);
    }

    void menu() {
        Project p = editor.project;
        Sheet sheet = new Sheet("Video katmanı");
        if (p.cursor <= p.duration() - Project.MIN_CLIP && p.layerAt(0, p.cursor) >= 0
                && p.layerAt(1, p.cursor) >= 0) {
            add(sheet.content, body("İki satır da dolu. Yeni video için çizgiyi boş bir aralığa taşı."), MATCH, WRAP);
        } else {
            sheet.option(R.drawable.ic_plus, "Telefondan video seç", ACCENT,
                    () -> editor.host.pick(MainActivity.LAYER));
            sheet.option(R.drawable.ic_video, editor.selectedLayer < 0 ? "Seçili klibi kullan" : "Ana klibi kullan",
                    TEXT, () -> editor.addLayer(p.current()));
        }
        if (!p.layers.isEmpty()) {
            space(sheet.content, 8);
            line(sheet.content);
            for (int i = 0; i < p.layers.size(); i++) {
                int pos = i;
                Project.Layer l = p.layers.get(i);
                String stamp = l.start >= p.duration() ? "Video dışında" : exact(l.start);
                sheet.option(l.hidden ? R.drawable.ic_hidden : R.drawable.ic_layers,
                        "V" + (l.lane + 2) + "   " + stamp + "   " + l.clip.name, TEXT, () -> {
                            editor.selectLayer(pos);
                            editor.seek(Math.min(l.start, p.duration() - 1));
                        });
            }
        }
        sheet.show();
    }

    void show(int index) {
        view.setVisibility(index < 0 ? View.GONE : View.VISIBLE);
        if (index < 0) return;
        Project.Layer l = editor.project.layers.get(index);
        name.setText("V" + (l.lane + 2) + "   " + l.clip.name);
        times(l);
        order.setVisibility(editor.project.laneCount() > 1 ? View.VISIBLE : View.GONE);
        visibility.setImageResource(l.hidden ? R.drawable.ic_hidden : R.drawable.ic_visible);
        visibility.setContentDescription(l.hidden ? "Katmanı göster" : "Katmanı gizle");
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
        for (Project.Layer l : p.layers) l.lane = 1 - l.lane;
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
        int index = p.addLayer(l.clip);
        if (index < 0) {
            editor.host.toast("Kopya için boş bir aralık yok.");
            return;
        }
        Project.Layer copy = p.layers.get(index);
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
