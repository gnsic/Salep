package com.salep.editor;

import android.content.Context;
import android.content.Intent;
import android.content.UriPermission;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;
import android.util.Log;
import android.widget.Toast;

import com.google.gson.Gson;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** A single ordered queue prevents a late autosave from resurrecting a deleted draft. */
final class Drafts {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Gson JSON = new Gson();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Context app;
    private final File directory;
    private boolean allDraftsRead;

    Drafts(Context context) {
        app = context.getApplicationContext();
        directory = new File(app.getFilesDir(), "drafts");
    }

    void list(Consumer<List<Project>> callback) {
        IO.execute(() -> {
            List<Project> result = new ArrayList<>();
            File[] files = directory.listFiles((d, name) -> name.endsWith(".json"));
            if (files != null) {
                Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
                for (File file : files) {
                    try {
                        String json = new String(new AtomicFile(file).readFully(), StandardCharsets.UTF_8);
                        Project p = JSON.fromJson(json, Project.class);
                        if (!file.getName().equals(p.id + ".json") || p.clips.isEmpty()) continue;
                        for (Project.Clip clip : p.clips) clip.upgradeText();
                        p.upgradeLayers();
                        p.cursor = Project.clamp(p.cursor, 0, p.duration());
                        result.add(p);
                    } catch (IOException | RuntimeException e) {
                        Log.w("Salep", "Taslak okunamadı", e);
                    }
                }
            }
            main.post(() -> {
                allDraftsRead = files != null && files.length == result.size();
                callback.accept(result);
            });
        });
    }

    void save(Project project) {
        Project snapshot = project.copy();
        IO.execute(() -> {
            AtomicFile f = new AtomicFile(new File(directory, snapshot.id + ".json"));
            FileOutputStream out = null;
            try {
                out = f.startWrite();
                out.write(JSON.toJson(snapshot).getBytes(StandardCharsets.UTF_8));
                f.finishWrite(out);
            } catch (IOException | RuntimeException e) {
                f.failWrite(out);
                Log.e("Salep", "Taslak kaydedilemedi", e);
                main.post(() -> Toast.makeText(app, "Taslak kaydedilemedi. Depolama alanını kontrol et.",
                        Toast.LENGTH_LONG).show());
            }
        });
    }

    void delete(Project project) {
        IO.execute(() -> new AtomicFile(new File(directory, project.id + ".json")).delete());
    }

    // Only called at the project list, with no live undo stack or active import.
    void releaseUnused(List<Project> projects) {
        if (!allDraftsRead) return;
        Set<String> inUse = new HashSet<>();
        for (Project p : projects) inUse.addAll(p.sources());
        IO.execute(() -> {
            for (UriPermission permission : app.getContentResolver().getPersistedUriPermissions()) {
                if (permission.isReadPermission() && !permission.isWritePermission()
                        && !inUse.contains(permission.getUri().toString())) {
                    try {
                        app.getContentResolver().releasePersistableUriPermission(
                                permission.getUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    } catch (SecurityException ignored) {
                        // The provider can revoke this grant independently.
                    }
                }
            }
        });
    }
}
