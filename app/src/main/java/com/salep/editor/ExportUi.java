package com.salep.editor;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.media3.common.MimeTypes;
import androidx.media3.transformer.EncoderUtil;

import java.util.Locale;

final class ExportUi extends Ui {
    private final MainActivity host;
    private Sheet progress;
    private ProgressBar bar;
    private TextView percent;
    int resolution, fps, bitrate;
    boolean hevc;

    ExportUi(MainActivity activity) {
        super(activity);
        host = activity;
    }

    void settings(Project project) {
        Sheet s = new Sheet("Dışa aktar");
        LinearLayout box = s.content;
        TextView description = add(box, label("", 14, MUTED, false), MATCH, 28);
        boolean audio = project.music != null && project.music.volume > 0;
        for (Project.Clip clip : project.clips) audio |= clip.hasAudio && clip.volume > 0;
        for (Project.Layer l : project.layers) {
            audio |= !l.hidden && l.start < project.duration() && l.clip.hasAudio && l.clip.volume > 0;
        }
        double audioMbps = audio ? .128 : 0;
        long duration = project.duration();
        TextView bitrateValue = label("", 14, ACCENT, true);
        Runnable describe = () -> {
            int[] size = project.canvas(resolution);
            description.setText(size[0] + " × " + size[1] + "   ·   " + exact(duration)
                    + "   ·   MP4 / " + (hevc ? "HEVC" : "H.264"));
            String target = "Otomatik";
            if (bitrate > 0) {
                double mb = (bitrate + audioMbps) * duration / 8000d;
                target = bitrate + " Mb/sn  ·  ≈ " + (mb < .1 ? "< 0,1"
                        : String.format(Locale.ROOT, "%.1f", mb).replace('.', ',')) + " MB";
            }
            bitrateValue.setText(target);
        };
        resolution = Math.min(project.canvas(0)[0], project.canvas(0)[1]) > 1080 ? 1080 : 0;
        fps = bitrate = 0;
        hevc = false;
        describe.run();
        space(box, 8);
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
        if (supportsHevc()) {
            space(box, 12);
            add(box, label("Video kodlayıcı", 15, TEXT, true), MATCH, 38);
            add(box, choices(new String[]{"H.264", "HEVC (H.265)"}, 0, choice -> {
                hevc = choice == 1;
                describe.run();
            }), MATCH, 44);
        }
        space(box, 14);
        LinearLayout bitrateRow = add(box, row(), MATCH, 36);
        add(bitrateRow, label("Bit hızı", 15, TEXT, true), WRAP, MATCH);
        weight(bitrateRow, bitrateValue, MATCH);
        bitrateValue.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        SeekBar target = add(box, new SeekBar(context), MATCH, 44);
        target.setContentDescription("Video bit hızı");
        target.setMax(60);
        target.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int n, boolean user) {
                bitrate = n;
                describe.run();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        space(box, 10);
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

    private static boolean supportsHevc() {
        try { return !EncoderUtil.getSupportedEncoders(MimeTypes.VIDEO_H265).isEmpty(); }
        catch (RuntimeException unavailable) { return false; }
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
            if (job.summary != null) add(saved.content, label(job.summary, 14, ACCENT, true), MATCH, 34);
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
