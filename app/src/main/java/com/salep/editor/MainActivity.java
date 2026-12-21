package com.salep.editor;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import static com.salep.editor.Ui.*;

public final class MainActivity extends Activity {
    static final int NEW = 1, ADD = 2, MUSIC = 3, SAVE = 4, LAYER = 5, PHOTO = 6, SOUND = 7;
    private final ExecutorService imports = Executors.newSingleThreadExecutor();
    private FrameLayout root;
    private LibraryScreen library;
    private ExportUi exports;
    private Editor editor;
    private Ui ui;
    private Dialog loading;
    private boolean active;
    private int screenRevision;
    private String restoringId;
    private Intent waitingResult;
    private int waitingAction;
    Drafts drafts;
    Thumbnails thumbnails;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);
        library = new LibraryScreen(this);
        exports = new ExportUi(this);
        thumbnails = new Thumbnails(this);
        drafts = new Drafts(this);
        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v, windowInsets) -> {
                Insets insets = windowInsets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(insets.left, insets.top, insets.right, insets.bottom);
                return windowInsets;
            });
        }
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0, this::back);
        }
        if (state != null) {
            restoringId = state.getString("project");
            exports.resolution = state.getInt("resolution");
            exports.fps = state.getInt("fps");
            exports.bitrate = state.getInt("bitrate");
            exports.hevc = state.getBoolean("hevc");
        }
        ExportService.Job job = ExportService.current();
        if (job != null) {
            open(job.project.copy(), false);
        } else if (state != null && state.getBoolean("example")) {
            open(library.exampleProject(), true);
        } else library();
    }

    void library() {
        if (editor != null) {
            editor.stop();
            editor = null;
        }
        int revision = ++screenRevision;
        drafts.list(projects -> {
            if (revision != screenRevision || isDestroyed() || isFinishing()) return;
            if (restoringId != null) {
                for (Project p : projects) {
                    if (p.id.equals(restoringId)) {
                        open(p, false);
                        return;
                    }
                }
                restoringId = null;
                waitingResult = null;
            }
            if (loading == null) drafts.releaseUnused(projects);
            root.removeAllViews();
            int width = getResources().getDisplayMetrics().widthPixels;
            root.addView(library.create(projects), new FrameLayout.LayoutParams(
                    Math.min(width, ui.dp(540)), MATCH, Gravity.CENTER_HORIZONTAL));
        });
    }

    void open(Project project, boolean sample) {
        restoringId = null;
        screenRevision++;
        if (editor != null) editor.stop();
        root.removeAllViews();
        thumbnails.stop();
        editor = new Editor(this, project, sample);
        root.addView(editor.view, MATCH, MATCH);
        if (active && ExportService.current() == null) editor.resume();
        if (waitingResult != null) {
            Intent result = waitingResult;
            waitingResult = null;
            accept(waitingAction, result);
        }
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (editor == null) library();
        else editor.layout();
    }

    @Override protected void onStart() {
        super.onStart();
        active = true;
        ExportService.observe(this::refreshExport);
        refreshExport();
    }

    @Override protected void onStop() {
        active = false;
        ExportService.observe(null);
        if (editor != null) editor.stop();
        thumbnails.stop();
        super.onStop();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (editor != null) {
            editor.persist();
            out.putString("project", editor.project.id);
            out.putBoolean("example", editor.example);
        }
        out.putInt("resolution", exports.resolution);
        out.putInt("fps", exports.fps);
        out.putInt("bitrate", exports.bitrate);
        out.putBoolean("hevc", exports.hevc);
    }

    @Override protected void onDestroy() {
        if (loading != null) loading.dismiss();
        exports.close();
        thumbnails.destroy();
        imports.shutdownNow();
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { back(); }

    private void back() {
        if (editor == null) finish();
        else if (!editor.back()) library();
    }

    void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }

    void input(String title, String initial, int limit, boolean caption, Consumer<String> apply) {
        Ui.Sheet sheet = ui.new Sheet(title);
        EditText text = new EditText(this);
        text.setTextColor(TEXT);
        text.setHintTextColor(MUTED);
        text.setHint(caption ? "Metin yaz" : "Proje adı");
        text.setTextSize(17);
        text.setSingleLine(!caption);
        if (caption) text.setMaxLines(3);
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | (caption ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        text.setFilters(new InputFilter[] {new InputFilter.LengthFilter(limit)});
        text.setText(initial);
        text.setSelection(text.length());
        text.setBackground(ui.solid(CONTROL, 11));
        ui.pad(text, 14, 12);
        ui.add(sheet.content, text, MATCH, WRAP);
        ui.space(sheet.content, 16);
        LinearLayout options = ui.add(sheet.content, ui.row(), MATCH, 48);
        Runnable submit = () -> {
            String value = text.getText().toString().trim();
            if (value.isEmpty() && !caption) {
                text.setError("Bir ad gir");
                return;
            }
            sheet.dismiss();
            apply.accept(value);
        };
        ui.weight(options, ui.button("Vazgeç", CONTROL, TEXT, sheet::dismiss), MATCH);
        ui.space(options, 10);
        ui.weight(options, ui.button("Tamam", ACCENT, INK, submit), MATCH);
        if (!caption) {
            text.setImeOptions(EditorInfo.IME_ACTION_DONE);
            text.setOnEditorActionListener((v, action, key) -> {
                if (action != EditorInfo.IME_ACTION_DONE) return false;
                submit.run();
                return true;
            });
        }
        sheet.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        sheet.show();
        text.requestFocus();
    }

    void pick(int action) {
        if (editor != null) editor.pause();
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .setType(action == MUSIC || action == SOUND ? "audio/*" : action == PHOTO ? "image/*" : "video/*")
                .addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, action == NEW || action == ADD)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { startActivityForResult(intent, action); }
        catch (android.content.ActivityNotFoundException e) { toast("Dosya seçici bulunamadı."); }
    }

    @Override protected void onActivityResult(int action, int code, Intent data) {
        super.onActivityResult(action, code, data);
        if (code != RESULT_OK || data == null) return;
        if (action != NEW && editor == null && restoringId != null) {
            waitingResult = data;
            waitingAction = action;
        } else accept(action, data);
    }

    private void accept(int action, Intent data) {
        if (action != NEW && editor == null) return;
        if (action == SAVE) {
            if (data.getData() != null) startExport(data.getData());
            return;
        }
        List<Uri> uris = new ArrayList<>();
        ClipData items = data.getClipData();
        if (items != null) {
            for (int i = 0; i < items.getItemCount(); i++) {
                Uri uri = items.getItemAt(i).getUri();
                if (uri != null && !uris.contains(uri)) uris.add(uri);
            }
        } else if (data.getData() != null) uris.add(data.getData());
        if (uris.isEmpty()) return;
        Ui.Sheet sheet = ui.new Sheet(action == MUSIC ? "Müzik açılıyor" :
                action >= LAYER ? "Katman açılıyor" : "Klipler açılıyor");
        sheet.setCancelable(false);
        ui.add(sheet.content, new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal), MATCH, 8)
                .setIndeterminate(true);
        loading = sheet;
        sheet.show();
        imports.execute(() -> {
            List<Project.Source> sources = new ArrayList<>();
            for (Uri uri : uris) {
                if (Thread.interrupted()) return;
                try {
                    if ("content".equals(uri.getScheme())) {
                        sources.add(SourceReader.read(getApplicationContext(), uri, action));
                    }
                } catch (Exception e) {
                    android.util.Log.w("Salep", "Dosya açılamadı", e);
                }
            }
            runOnUiThread(() -> {
                sheet.dismiss();
                loading = null;
                if (isDestroyed() || isFinishing()) return;
                if (sources.size() < uris.size()) toast((uris.size() - sources.size())
                        + " dosya açılamadı. Cihazdaki desteklenen bir dosyayı seç.");
                if (sources.isEmpty()) return;
                if (action == NEW) {
                    Project p = new Project();
                    for (Project.Source s : sources) p.clips.add((Project.Clip) s);
                    String name = p.clips.get(0).name;
                    int dot = name.lastIndexOf('.');
                    if (dot > 0) name = name.substring(0, dot);
                    p.name = name.substring(0, Math.min(name.length(), 48));
                    drafts.save(p);
                    open(p, false);
                } else if (action >= LAYER && editor != null) {
                    editor.addLayer((Project.Clip) sources.get(0), action == PHOTO ? Project.PHOTO
                            : action == SOUND ? Project.SOUND : Project.VIDEO);
                } else if (editor != null) {
                    editor.append(sources);
                }
            });
        });
    }

    void exportOptions() {
        editor.pause();
        exports.settings(editor.project);
    }

    void startExport(Uri destination) {
        if (editor == null || ExportService.current() != null) return;
        if (destination != null && editor.project.sources().contains(destination.toString())) {
            toast("Kaynak dosyanın üzerine yazılamaz.");
            return;
        }
        editor.stop();
        thumbnails.stop();
        try {
            ExportService.start(this, new ExportService.Job(editor.project, exports.resolution,
                    exports.fps, exports.bitrate, exports.hevc, destination));
        } catch (RuntimeException e) {
            toast("Dışa aktarma hizmeti başlatılamadı.");
        }
        refreshExport();
    }

    private void refreshExport() {
        if (!active) return;
        ExportService.Job job = ExportService.current();
        if (job != null) exports.update(job);
        if (editor != null && (job == null || job.done)) editor.resume();
    }
}
