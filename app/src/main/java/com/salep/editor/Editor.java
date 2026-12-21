package com.salep.editor;

import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.function.Consumer;

final class Editor extends Ui implements Timeline.Listener {
    final MainActivity host;
    final LinearLayout view;
    final Preview preview;
    private final History history = new History();
    private final LinearLayout header, workspace, viewer, transport, lower, track, soundtrack;
    private final ScrollView palette;
    private final TextView title, metadata, current, total, music, zoom;
    private final Timeline timeline;
    private final ImageView undo, redo, play, expand;
    private final LinearLayout volumeTool, grid;
    private final LayerTools layerTools;
    private Project gestureBefore;
    int selectedLayer = -1;
    private int lastSelected = -1;
    private ToolPanel panel;
    private boolean fullscreen;
    boolean example;
    Project project;

    Editor(MainActivity activity, Project project, boolean example) {
        super(activity);
        this.host = activity;
        this.project = project;
        this.example = example;
        view = column();
        header = add(view, row(), MATCH, 58);
        pad(header, 4, 0);
        add(header, icon(R.drawable.ic_back, "Projelere dön", TEXT, host::library), 44, 46);
        LinearLayout info = weight(header, column(), MATCH);
        info.setGravity(Gravity.CENTER_VERTICAL);
        title = add(info, label("", 16, TEXT, true), MATCH, 23);
        metadata = add(info, label("", 11, MUTED, false), MATCH, 17);
        info.setTooltipText("Yeniden adlandır");
        tap(info, Color.TRANSPARENT, 9, () -> {
            pause();
            host.input("Proje adı", this.project.name, 48, false, name -> {
                this.project.name = name;
                title.setText(name);
                this.example = false;
                persist();
            });
        });
        undo = add(header, icon(R.drawable.ic_undo, "Geri al", TEXT, () -> restore(true)), 44, 44);
        redo = add(header, icon(R.drawable.ic_redo, "Yinele", TEXT, () -> restore(false)), 44, 44);
        space(header, 6);
        TextView export = button("Dışa aktar", ACCENT, INK, host::exportOptions);
        export.setTextSize(13);
        decorate(export, R.drawable.ic_export, INK, 17);
        pad(export, 11, 0);
        add(header, export, WRAP, 38);
        space(header, 8);

        workspace = weight(view, column(), MATCH);
        viewer = column();
        preview = new Preview(this);
        weight(viewer, preview.stage, MATCH);
        transport = add(viewer, row(), MATCH, 60);
        pad(transport, 10, 0);
        LinearLayout times = weight(transport, column(), WRAP);
        current = add(times, label("", 14, ACCENT, true), MATCH, 20);
        total = add(times, label("", 11, MUTED, false), MATCH, 17);
        current.setTypeface(Typeface.MONOSPACE);
        total.setTypeface(Typeface.MONOSPACE);
        add(transport, icon(R.drawable.ic_previous, "Önceki kare", TEXT, () -> step(-1)), 46, 46);
        play = add(transport, icon(R.drawable.ic_play, "Oynat", TEXT, preview::toggle), 46, 46);
        play.setBackground(ripple(CONTROL, 23));
        add(transport, icon(R.drawable.ic_next, "Sonraki kare", TEXT, () -> step(1)), 46, 46);
        LinearLayout end = weight(transport, row(), MATCH);
        end.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        expand = add(end, icon(R.drawable.ic_expand, "Tam ekran", MUTED, this::expand), 46, 46);

        lower = column();
        palette = add(lower, new ScrollView(context), MATCH, MATCH);
        palette.setFillViewport(true);
        LinearLayout tools = add(palette, column(), MATCH, WRAP);
        track = add(tools, row(), MATCH, 104);
        track.setPadding(dp(6), 0, dp(12), 0);
        timeline = weight(track, new Timeline(context, host.thumbnails, this), MATCH);
        space(track, 3);
        ImageView plus = add(track, icon(R.drawable.ic_plus, "Klip ekle", TEXT,
                () -> host.pick(MainActivity.ADD)), 44, 52);
        plus.setBackground(ripple(CONTROL, 10));
        plus.setTranslationY(dp(11));

        soundtrack = add(tools, row(), MATCH, 50);
        pad(soundtrack, 13, 0);
        music = weight(soundtrack, button("Müzik", PANEL, MUTED, () -> {
            selectLayer(-1);
            if (this.project.music == null) host.pick(MainActivity.MUSIC);
            else tool(ToolPanel.MUSIC);
        }), 40);
        music.setGravity(Gravity.CENTER_VERTICAL);
        music.setTextSize(13);
        pad(music, 9, 0);
        space(soundtrack, 6);
        TextView layer = button("Katman", PANEL, TEXT, this::layerMenu);
        layer.setTextSize(13);
        decorate(layer, R.drawable.ic_layers, ACCENT, 18);
        pad(layer, 9, 0);
        add(soundtrack, layer, WRAP, 40);
        space(soundtrack, 7);
        ImageView copy = icon(R.drawable.ic_copy, "Kopyala", TEXT, this::copyCurrent);
        copy.setBackground(ripple(PANEL, 10));
        pad(copy, 10, 10);
        add(soundtrack, copy, 46, 40);
        space(soundtrack, 7);
        zoom = add(soundtrack, button("", PANEL, TEXT, timeline::toggleZoom), WRAP, 40);
        zoom.setTooltipText("Zaman çizelgesini yakınlaştır");
        zoom.setTextSize(12);
        decorate(zoom, R.drawable.ic_zoom, MUTED, 17);
        pad(zoom, 9, 0);
        line(tools);
        grid = weight(tools, column(), MATCH);
        grid.setMinimumHeight(dp(108));
        grid.setBackgroundColor(PANEL);
        pad(grid, 6, 4);
        LinearLayout first = weight(grid, row(), MATCH);
        weight(first, tool(R.drawable.ic_split, "Böl", this::split), MATCH);
        weight(first, tool(R.drawable.ic_trim, "Kırp", () -> tool(ToolPanel.TRIM)), MATCH);
        weight(first, tool(R.drawable.ic_speed, "Hız", () -> tool(ToolPanel.SPEED)), MATCH);
        volumeTool = weight(first, tool(R.drawable.ic_volume, "Ses", () -> tool(ToolPanel.AUDIO)), MATCH);
        weight(first, tool(R.drawable.ic_color, "Renk", () -> tool(ToolPanel.COLOR)), MATCH);
        LinearLayout second = weight(grid, row(), MATCH);
        weight(second, tool(R.drawable.ic_crop, "Kadraj", () -> tool(ToolPanel.CROP)), MATCH);
        weight(second, tool(R.drawable.ic_text, "Metin", this::textMenu), MATCH);
        weight(second, tool(R.drawable.ic_transition, "Geçiş", () -> tool(ToolPanel.TRANSITION)), MATCH);
        weight(second, tool(R.drawable.ic_reorder, "Sırala", () -> tool(ToolPanel.ORDER)), MATCH);
        weight(second, tool(R.drawable.ic_trash, "Sil", this::remove), MATCH);
        layerTools = new LayerTools(this);
        weight(tools, layerTools.view, MATCH);
        update();
    }

    void layout() {
        Configuration config = context.getResources().getConfiguration();
        boolean landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE && !fullscreen;
        int height = config.screenHeightDp;
        if (workspace.getChildCount() == 0) {
            workspace.addView(viewer);
            workspace.addView(lower);
        }
        workspace.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        boolean compact = landscape || height < 680;
        header.getLayoutParams().height = dp(compact ? 50 : 58);
        transport.getLayoutParams().height = dp(compact ? 50 : 60);
        int lanes = project.laneCount();
        int shown = Math.min(lanes, compact ? 3 : height >= 730 ? 5 : 4);
        int tray = (compact ? 281 : 315) + Math.max(0, shown - 1) * (compact ? 23 : 28);
        boolean shortTray = landscape && height < 364;
        // Give short landscape screens the full height for the timeline and contextual tools.
        LinearLayout toolbarHost = shortTray ? viewer : view;
        if (header.getParent() != toolbarHost) {
            ((LinearLayout) header.getParent()).removeView(header);
            toolbarHost.addView(header, 0);
        }
        int trackHeight = shortTray ? 76 : 104;
        if (lanes > 0) {
            trackHeight = shortTray ? Math.min(126, 70 + 23 * shown)
                    : (compact ? 88 : 97) + (compact ? 28 : 32) * shown;
        }
        track.getLayoutParams().height = dp(trackHeight);
        boolean tight = shortTray || (compact && lanes > 0);
        soundtrack.getLayoutParams().height = dp(tight ? 46 : 57);
        soundtrack.setPadding(dp(11), 0, dp(11), dp(tight ? 0 : 7));
        if (landscape) {
            viewer.setLayoutParams(new LinearLayout.LayoutParams(0, MATCH, 1f));
            lower.setLayoutParams(new LinearLayout.LayoutParams(dp(Math.min(380,
                    Math.max(280, config.screenWidthDp / 2 - 16))), MATCH));
        } else {
            viewer.setLayoutParams(new LinearLayout.LayoutParams(MATCH, 0, 1f));
            lower.setLayoutParams(new LinearLayout.LayoutParams(MATCH, dp(tray)));
        }
        header.setVisibility(fullscreen || panel != null ? View.GONE : View.VISIBLE);
        lower.setVisibility(fullscreen ? View.GONE : View.VISIBLE);
        expand.setImageResource(fullscreen ? R.drawable.ic_shrink : R.drawable.ic_expand);
        expand.setContentDescription(fullscreen ? "Tam ekrandan çık" : "Tam ekran");
        view.requestLayout();
    }

    private void expand() {
        fullscreen = !fullscreen;
        layout();
    }

    boolean back() {
        if (fullscreen) expand();
        else if (panel != null) finishTool(false);
        else if (selectedLayer >= 0) selectLayer(-1);
        else return false;
        return true;
    }

    void playState(boolean playing) {
        if (play.isSelected() == playing) return;
        play.setSelected(playing);
        play.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        play.setContentDescription(playing ? "Duraklat" : "Oynat");
        play.setTooltipText(play.getContentDescription());
        view.setKeepScreenOn(playing);
    }

    void resume() {
        timeline.invalidate();
        preview.resume();
    }

    void pause() { preview.pause(); }

    void stop() {
        if (gestureBefore != null) endLayerGesture(false);
        preview.stop();
        persist();
    }

    void persist() {
        if (!example) host.drafts.save(project);
    }

    Project display() { return panel != null ? panel.draft : project; }

    void position(long ms) {
        Project p = display();
        p.cursor = Project.clamp(ms, 0, p.duration());
        current.setText(exact(p.cursor));
        if (panel == null) {
            int idx = timeline.cursor(p.cursor);
            if (idx != lastSelected) {
                lastSelected = idx;
                int[] size = p.canvas(0);
                metadata.setText(size[0] + " × " + size[1] + "  ·  " + (idx + 1) + "/" + p.clips.size());
                Project.Clip clip = p.clips.get(idx);
                ((ImageView) volumeTool.getChildAt(0)).setImageResource(
                        !clip.hasAudio || clip.volume == 0 ? R.drawable.ic_mute : R.drawable.ic_volume);
            }
        } else panel.position();
        preview.syncLayers();
    }

    void seek(long ms) {
        position(ms);
        preview.seek(display().cursor);
    }

    private void step(int delta) {
        pause();
        Project p = display();
        Project.Clip c = p.clips.get(p.indexAt(p.cursor + (delta < 0 ? -1 : 0)));
        long frame = Math.max(1, Math.round(100000f / (Math.max(1, c.fps) * c.speed)));
        seek(p.cursor + delta * frame);
    }

    @Override public void onScrubStart() { preview.scrub(true); }
    @Override public void onScrub(long ms) { seek(ms); }
    @Override public void onScrubEnd() { preview.scrub(false); }
    @Override public void onZoom(float scale) {
        zoom.setText(speed(Math.round(scale * 10) * 10));
    }

    private void update() {
        title.setText(project.name);
        enabled(undo, history.canUndo());
        enabled(redo, history.canRedo());
        boolean hasMusic = project.music != null;
        music.setText(hasMusic ? project.music.name : "Müzik");
        music.setContentDescription(hasMusic ? "Müziği düzenle" : "Müzik ekle");
        music.setTextColor(hasMusic ? ACCENT : MUTED);
        decorate(music, R.drawable.ic_music, hasMusic ? ACCENT : MUTED, 18);
        timeline.setProject(project);
        if (selectedLayer >= project.layers.size()) selectedLayer = -1;
        renderSelection();
        lastSelected = -1;
        total.setText(exact(project.duration()));
        position(project.cursor);
        layout();
    }

    private void change(Project result) {
        pause();
        selectedLayer = -1;
        history.commit(project);
        project = result;
        example = false;
        update();
        persist();
        preview.change(false);
    }

    private void edit(Consumer<Project> action) {
        Project result = project.copy();
        action.accept(result);
        change(result);
    }

    private void restore(boolean undo) {
        pause();
        selectedLayer = -1;
        String name = project.name;
        project = undo ? history.undo(project) : history.redo(project);
        project.name = name;
        update();
        persist();
        preview.change(false);
    }

    private void split() {
        pause();
        Project next = project.copy();
        if (!next.split()) {
            host.toast("Bölmek için çizgiyi klibin iki ucundan biraz uzaklaştır.");
            return;
        }
        change(next);
    }

    private void remove() {
        if (project.clips.size() == 1) {
            host.toast("Projede en az bir video olmalı. Önce + ile bir klip ekle.");
            return;
        }
        edit(Project::removeCurrent);
    }

    void append(List<Project.Source> sources) {
        if (sources.get(0) instanceof Project.Music music) {
            if (panel != null) finishTool(false);
            ToolPanel song = new ToolPanel(this, ToolPanel.MUSIC);
            song.draft.music = music;
            song.changed = true;
            showPanel(song);
            previewChanges();
        } else {
            edit(p -> {
                p.cursor = p.duration();
                for (Project.Source s : sources) p.clips.add((Project.Clip) s);
            });
        }
    }

    void tool(int type) {
        pause();
        if (type >= ToolPanel.LAYER_LAYOUT) {
            if (selectedLayer < 0) return;
            Project.Layer l = project.layers.get(selectedLayer);
            if (l.start >= project.duration() && type != ToolPanel.LAYER_TIME) {
                host.toast("Katman video dışında. Zaman ile başlangıcını öne al.");
                return;
            }
            if (l.hidden && type == ToolPanel.LAYER_LAYOUT) {
                host.toast("Yerleşimi düzenlemek için göz simgesine dokunarak katmanı göster.");
                return;
            }
        }
        if (type == ToolPanel.ORDER && project.clips.size() < 2) {
            host.toast("Sıralamak için + ile klip ekle veya bir klibi böl.");
            return;
        }
        if (type == ToolPanel.AUDIO && !project.current().hasAudio) {
            if (project.music != null) tool(ToolPanel.MUSIC);
            else {
                Sheet s = new Sheet("Klipte ses yok");
                s.option(R.drawable.ic_volume, "Ses katmanı ekle", TEXT, () -> host.pick(MainActivity.SOUND));
                s.option(R.drawable.ic_music, "Müzik ekle", TEXT, () -> host.pick(MainActivity.MUSIC));
                s.show();
            }
            return;
        }
        showPanel(new ToolPanel(this, type));
    }

    private void showPanel(ToolPanel next) {
        panel = next;
        palette.setVisibility(View.GONE);
        header.setVisibility(View.GONE);
        add(lower, panel.view, MATCH, MATCH);
        panel.open();
    }

    void previewChanges() {
        Project p = display();
        total.setText(exact(p.duration()));
        position(p.cursor);
        preview.change(true);
    }

    void finishTool(boolean accept) {
        pause();
        preview.stage.setOnTouchListener(null);
        ToolPanel old = panel;
        panel = null;
        lower.removeView(old.view);
        palette.setVisibility(View.VISIBLE);
        header.setVisibility(View.VISIBLE);
        if (accept && old.changed) {
            history.commit(project);
            project = old.draft;
            example = false;
            persist();
        }
        update();
        if (old.layer != null) preview.seek(project.cursor);
        else if (preview.closeTitles() || (!accept && old.changed)) preview.change(false);
        else if (!old.changed) preview.seek(project.cursor);
    }

    private void layerMenu() {
        pause();
        layerTools.menu();
    }

    private void copyCurrent() {
        if (selectedLayer < 0) edit(Project::duplicate);
        else layerTools.copy();
    }

    private void textMenu() {
        pause();
        Sheet sheet = new Sheet("Metin");
        sheet.option(R.drawable.ic_text, "Metin katmanı ekle", ACCENT, this::addText);
        sheet.option(R.drawable.ic_video, project.current().titles.isEmpty() ? "Klibe bağlı metin ekle" : "Klibin metinleri",
                TEXT, () -> tool(ToolPanel.TEXT_TOOL));
        sheet.show();
    }

    void addText() {
        pause();
        host.input("Metin ekle", "", 140, true, value -> {
            if (value.isEmpty()) return;
            Project p = project.copy();
            insert(p, p.addText(value));
        });
    }

    void addLayer(Project.Clip source, int kind) {
        Project p = project.copy();
        insert(p, p.addLayer(source, kind));
    }

    private void insert(Project p, int index) {
        if (index < 0) {
            host.toast("Bu konumda yer yok. Oynatma çizgisini boş bir aralığa taşı.");
            return;
        }
        applyLayers(p, index);
    }

    void applyLayers(Project result, int selected) {
        pause();
        history.commit(project);
        project = result;
        selectedLayer = selected;
        example = false;
        update();
        persist();
        preview.seek(project.cursor);
    }

    boolean canPlaceLayer() { return panel == null || panel.canPlaceLayer(); }
    boolean canTouchLayer(int index) {
        return panel == null || (panel.canPlaceLayer() && selectedLayer == index);
    }

    @Override public void selectLayer(int index) {
        if (panel != null || selectedLayer == index) return;
        selectedLayer = index;
        renderSelection();
        preview.syncLayers();
    }

    private void renderSelection() {
        timeline.selectLayer(selectedLayer);
        grid.setVisibility(selectedLayer >= 0 ? View.GONE : View.VISIBLE);
        layerTools.show(selectedLayer);
    }

    @Override public void beginLayerGesture() {
        if (panel == null) gestureBefore = project.copy();
    }

    @Override public void shiftLayer(long start) {
        if (selectedLayer < 0) return;
        Project.Layer layer = project.layers.get(selectedLayer);
        project.moveLayer(layer, start);
        layerTools.times(layer);
        seek(project.cursor);
    }

    void layerMoved() {
        if (panel != null) panel.placementChanged();
        preview.syncLayers();
    }

    @Override public void endLayerGesture(boolean cancel) {
        if (gestureBefore == null) return;
        Project before = gestureBefore;
        gestureBefore = null;
        if (cancel) {
            project = before;
            update();
            preview.seek(project.cursor);
            return;
        }
        Project.Layer a = before.layers.get(selectedLayer), b = project.layers.get(selectedLayer);
        if (a.start == b.start && a.x == b.x && a.y == b.y && a.size == b.size) return;
        history.commit(before);
        example = false;
        enabled(undo, true);
        enabled(redo, false);
        persist();
    }
}
