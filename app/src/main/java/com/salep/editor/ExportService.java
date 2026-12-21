package com.salep.editor;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.util.Log;

import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.Clock;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.DefaultAssetLoaderFactory;
import androidx.media3.transformer.DefaultDecoderFactory;
import androidx.media3.transformer.DefaultEncoderFactory;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.Transformer;
import androidx.media3.transformer.VideoEncoderSettings;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class ExportService extends Service {
    private static final String CHANNEL = "video_export";
    private static final int NOTIFICATION = 31;

    // The service and UI share one main looper. Never keep an Activity after onStop.
    static final class Job {
        final Project project;
        final int resolution, fps, bitrate;
        final boolean gallery, hevc;
        Uri output;
        int percent = -1;
        boolean done, cancelled;
        String error, summary;

        Job(Project p, int resolution, int fps, int bitrate, boolean hevc, Uri destination) {
            project = p.copy();
            this.resolution = resolution;
            this.fps = fps;
            this.bitrate = bitrate;
            this.hevc = hevc;
            gallery = destination == null;
            output = destination;
        }
    }

    private static Job current;
    private static ExportService running;
    private static Runnable observer;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ProgressHolder progress = new ProgressHolder();
    private Transformer transformer;
    private PowerManager.WakeLock lock;
    private Job job;

    static Job current() { return current; }
    static void observe(Runnable listener) { observer = listener; }
    static void acknowledge() { if (current != null && current.done) current = null; }

    static void start(Context context, Job request) {
        if (current != null && !current.done) return;
        current = request;
        try {
            context.startForegroundService(new Intent(context, ExportService.class));
        } catch (RuntimeException e) {
            current = null;
            throw e;
        }
    }

    static String fileName(String title) {
        String safe = title.replaceAll("[^\\p{L}\\p{N} ._-]", "").trim();
        if (safe.isEmpty()) safe = "Salep";
        return safe + "_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(new Date()) + ".mp4";
    }

    static void cancel() {
        if (current == null || current.done) return;
        current.cancelled = true;
        if (running != null) running.cancelActive();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (current == null || current.done) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (transformer != null) return START_NOT_STICKY;
        running = this;
        job = current;
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,
                    "Video dışa aktarma", NotificationManager.IMPORTANCE_LOW));
            if (Build.VERSION.SDK_INT >= 29) {
                int type = Build.VERSION.SDK_INT >= 35 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
                        : ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC;
                startForeground(NOTIFICATION, notification(), type);
            } else startForeground(NOTIFICATION, notification());
            if (job.cancelled) {
                finish(null);
                return START_NOT_STICKY;
            }
            lock = getSystemService(PowerManager.class).newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK, "Salep:Export");
            lock.acquire(6 * 60 * 60 * 1000L);
            if (job.gallery) {
                ContentValues fields = new ContentValues();
                fields.put(MediaStore.Video.Media.DISPLAY_NAME, fileName(job.project.name));
                fields.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
                fields.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Salep");
                fields.put(MediaStore.Video.Media.IS_PENDING, 1);
                job.output = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, fields);
            }
            if (job.output == null) throw new IOException("Hedef oluşturulamadı");
            Composition composition = Montage.build(this, job.project, job.resolution, job.fps);
            Transformer.Builder builder = new Transformer.Builder(this)
                    .setVideoMimeType(job.hevc ? MimeTypes.VIDEO_H265 : MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .setAssetLoaderFactory(new DefaultAssetLoaderFactory(this,
                            new DefaultDecoderFactory.Builder(this).setEnableDecoderFallback(true).build(),
                            Clock.DEFAULT, null))
                    .setUsePlatformDiagnostics(false)
                    .setMuxerFactory(new ContentMuxer.Factory(getContentResolver(),
                            LayerComposition.soundEndUs(job.project)))
                    .setMaxDelayBetweenMuxerSamplesMs(60_000)
                    .addListener(new Transformer.Listener() {
                        @Override public void onCompleted(Composition c, ExportResult result) {
                            String codec = MimeTypes.VIDEO_H265.equals(result.videoMimeType) ? "HEVC"
                                    : MimeTypes.VIDEO_H264.equals(result.videoMimeType) ? "H.264" : "Video";
                            if (result.width > 0 && result.height > 0) {
                                job.summary = result.width + " × " + result.height + "   ·   MP4 / " + codec;
                            }
                            finish(result.videoFrameCount == 0 ? "Videoda okunabilir kare bulunamadı." : null);
                        }

                        @Override public void onError(Composition c, ExportResult r, ExportException e) {
                            Log.e("Salep", "Dışa aktarma hatası", e);
                            finish(message(e));
                        }
                    });
            if (job.bitrate > 0) {
                VideoEncoderSettings settings = new VideoEncoderSettings.Builder()
                        .setBitrate(job.bitrate * 1_000_000).build();
                builder.setEncoderFactory(new DefaultEncoderFactory.Builder(this)
                        .setRequestedVideoEncoderSettings(settings).build());
            }
            transformer = builder.build();
            transformer.start(composition, job.output.toString());
            handler.postDelayed(this::update, 400);
        } catch (IOException | RuntimeException ex) {
            Log.e("Salep", "Dışa aktarma başlatılamadı", ex);
            finish("Dosya oluşturulamadı. Kaynakları ve depolama alanını kontrol et.");
        }
        return START_NOT_STICKY;
    }

    private String message(ExportException e) {
        String description;
        if (e.errorCode >= 2000 && e.errorCode < 3000) description = "Kaynak dosyaya erişilemiyor.";
        else if (e.errorCode == ExportException.ERROR_CODE_DECODER_INIT_FAILED && !job.project.layers.isEmpty()) {
            description = "Cihaz medyayı açamadı. Aynı anda çalışan video veya ses katmanlarını azaltmayı dene.";
        } else if (e.errorCode >= 3000 && e.errorCode < 4000) description = "Bu cihaz kaynağı çözemiyor.";
        else if (e.errorCode == ExportException.ERROR_CODE_MUXING_FAILED) description = "Video yazılamadı. Boş alanı kontrol et.";
        else description = "Video işlenemedi. Daha düşük çözünürlük veya kare hızı dene.";
        return description + " (" + e.errorCode + ")";
    }

    private Notification notification() {
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_export).setColor(Ui.ACCENT)
                .setContentTitle("Video dışa aktarılıyor")
                .setContentText(job.percent < 0 ? job.project.name : "%" + job.percent + "  ·  " + job.project.name)
                .setProgress(100, Math.max(0, job.percent), job.percent < 0)
                .setOnlyAlertOnce(true).setOngoing(true)
                .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
                .build();
    }

    private void update() {
        if (job.done || transformer == null) return;
        if (transformer.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE
                && progress.progress != job.percent) {
            job.percent = progress.progress;
            getSystemService(NotificationManager.class).notify(NOTIFICATION, notification());
            if (observer != null) observer.run();
        }
        handler.postDelayed(this::update, 500);
    }

    private void cancelActive() {
        if (transformer != null) transformer.cancel();
        finish(null);
    }

    private void finish(String error) {
        if (job == null || job.done) return;
        handler.removeCallbacksAndMessages(null);
        transformer = null;
        if (!job.cancelled && error == null && job.gallery) {
            try {
                ContentValues ready = new ContentValues();
                ready.put(MediaStore.Video.Media.IS_PENDING, 0);
                if (getContentResolver().update(job.output, ready, null, null) == 0) {
                    error = "Video galeriye eklenemedi.";
                }
            } catch (RuntimeException ex) {
                error = "Video galeriye eklenemedi.";
            }
        }
        if (job.gallery && job.output != null && (error != null || job.cancelled)) {
            try { getContentResolver().delete(job.output, null, null); }
            catch (RuntimeException e) { Log.w("Salep", "Yarım kalan çıktı silinemedi", e); }
        }
        job.done = true;
        job.error = error;
        if (lock != null && lock.isHeld()) lock.release();
        running = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        if (observer != null) observer.run();
    }

    @Override public void onTimeout(int startId, int fgsType) {
        if (transformer != null) transformer.cancel();
        finish("Android işlem süresini sınırladı. Daha kısa bir video dene.");
    }

    @Override public void onDestroy() {
        if (job != null && !job.done) {
            if (transformer != null) transformer.cancel();
            finish("Dışa aktarma yarıda kesildi. Taslağından yeniden deneyebilirsin.");
        }
        super.onDestroy();
    }
}
