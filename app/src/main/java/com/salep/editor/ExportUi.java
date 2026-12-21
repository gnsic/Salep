package com.salep.editor;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;


final class ExportUi extends Ui {
    private final MainActivity host;
    private Sheet progress;
    private ProgressBar bar;
    private TextView percent;
    int resolution, fps;

    ExportUi(MainActivity activity) {
        super(activity);
        host = activity;
    }

    void settings(Project project) {
        Sheet s = new Sheet("Dışa aktar");
        LinearLayout box = s.content;
        TextView description = add(box, label("", 14, MUTED, false), MATCH, 32);
        Runnable describe = () -> {
            int[] size = project.canvas(resolution);
            description.setText(size[0] + " × " + size[1] + "   ·   " + time(project.duration())
                    + "   ·   MP4 / H.264");
        };
        resolution = Math.min(project.canvas(0)[0], project.canvas(0)[1]) > 1080 ? 1080 : 0;
        fps = 0;
        describe.run();
        space(box, 16);
        add(box, label("Çözünürlük", 15, TEXT, true), MATCH, 38);
        int[] resolutions = {0, 1080, 720, 480};
        add(box, choices(new String[]{"Özgün", "1080p", "720p", "480p"},
                resolution == 0 ? 0 : 1, choice -> {
                    resolution = resolutions[choice];
                    describe.run();
                }), MATCH, 44);
        space(box, 12);
        add(box, label("Kare hızı sınırı", 15, TEXT, true), MATCH, 38);
        int[] rates = {0, 24, 30, 60};
        add(box, choices(new String[]{"Yok", "24 fps", "30 fps", "60 fps"}, 0,
                choice -> fps = rates[choice]), MATCH, 44);
        space(box, 20);
        add(box, body(Build.VERSION.SDK_INT >= 29 ? "Galeriye yeni bir video olarak kaydedilir."
                : "Kaydedilecek klasörü sonraki ekranda seç."), MATCH, WRAP);
        space(box, 18);
        add(box, primary("Videoyu kaydet", 0, () -> {
            s.dismiss();
            if (Build.VERSION.SDK_INT >= 29) host.startExport(null);
            else {
                Intent save = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("video/mp4")
                        .putExtra(Intent.EXTRA_TITLE, ExportService.fileName(project.name));
                try { host.startActivityForResult(save, MainActivity.SAVE); }
                catch (ActivityNotFoundException e) { host.toast("Dosya seçici bulunamadı."); }
            }
        }), MATCH, 52);
        s.show();
    }

    void close() {
        if (progress != null) progress.dismiss();
        progress = null;
    }

    void update(ExportService.Job job) {
        if (job.done) {
            close();
            ExportService.acknowledge();
            if (job.cancelled) {
                host.toast("Dışa aktarma iptal edildi.");
                return;
            }
            if (job.error != null) {
                Sheet error = new Sheet("Video kaydedilemedi");
                add(error.content, body(job.error), MATCH, WRAP);
                space(error.content, 20);
                add(error.content, button("Ayarlara dön", CONTROL, TEXT, () -> {
                    error.dismiss();
                    host.exportOptions();
                }), MATCH, 48);
                error.show();
                return;
            }
            Sheet saved = new Sheet("Video kaydedildi");
            add(saved.content, body(job.gallery ? "Videoyu galerindeki Salep albümünde bulabilirsin."
                    : "Video seçtiğin konuma kaydedildi."), MATCH, WRAP);
            space(saved.content, 18);
            saved.option(R.drawable.ic_play, "Videoyu aç", TEXT, () -> openVideo(job.output, false));
            saved.option(R.drawable.ic_share, "Paylaş", TEXT, () -> openVideo(job.output, true));
            space(saved.content, 10);
            add(saved.content, button("Tamam", ACCENT, INK, saved::dismiss), MATCH, 48);
            saved.show();
            return;
        }
        if (progress == null) {
            progress = new Sheet("Dışa aktarılıyor");
            progress.setCancelable(false);
            LinearLayout box = progress.content;
            LinearLayout row = add(box, row(), MATCH, 46);
            bar = weight(row, new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal), 10);
            bar.setMax(100);
            percent = add(row, label("", 15, ACCENT, true), 64, MATCH);
            percent.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            add(box, body("İşlem arka planda devam edebilir."), MATCH, WRAP);
            space(box, 20);
            add(box, button("İptal et", CONTROL, TEXT, ExportService::cancel), MATCH, 48);
            progress.show();
        }
        bar.setIndeterminate(job.percent < 0);
        if (job.percent >= 0) bar.setProgress(job.percent);
        percent.setText(job.percent < 0 ? "…" : "%" + job.percent);
    }

    private void openVideo(Uri uri, boolean share) {
        Intent action = share ? new Intent(Intent.ACTION_SEND).setType("video/mp4")
                .putExtra(Intent.EXTRA_STREAM, uri) : new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4");
        action.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { host.startActivity(share ? Intent.createChooser(action, "Videoyu paylaş") : action); }
        catch (ActivityNotFoundException | SecurityException e) { host.toast("Uygun uygulama bulunamadı."); }
    }
}
