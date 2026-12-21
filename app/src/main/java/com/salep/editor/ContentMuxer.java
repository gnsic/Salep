package com.salep.editor;

import android.content.ContentResolver;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.Metadata;
import androidx.media3.common.MimeTypes;
import androidx.media3.container.Mp4OrientationData;
import androidx.media3.muxer.BufferInfo;
import androidx.media3.muxer.Mp4Muxer;
import androidx.media3.muxer.Muxer;
import androidx.media3.muxer.MuxerException;
import androidx.media3.muxer.SeekableMuxerOutput;
import androidx.media3.transformer.DefaultMuxer;

import com.google.common.collect.ImmutableList;

import java.io.IOException;
import java.nio.ByteBuffer;

/** Let Media3 write directly into a pending MediaStore item, without a second full-size file. */
final class ContentMuxer implements Muxer {
    static final class Factory implements Muxer.Factory {
        private final ContentResolver resolver;
        private final long soundEndUs;

        Factory(ContentResolver resolver, long soundEndUs) {
            this.resolver = resolver;
            this.soundEndUs = soundEndUs;
        }

        @Override public Muxer create(String uri) throws MuxerException {
            try {
                // Only write to a new file. Opening with truncate could erase an existing
                // document before a provider reports a problem or the user cancels.
                ParcelFileDescriptor fd = resolver.openFileDescriptor(Uri.parse(uri), "rw");
                if (fd == null) throw new IOException("Hedef açılamadı");
                if (fd.getStatSize() > 0) {
                    fd.close();
                    throw new IOException("Hedef dosya boş değil");
                }
                return new ContentMuxer(fd, soundEndUs);
            } catch (IOException | SecurityException e) {
                throw new MuxerException("Dosya oluşturulamadı", e);
            }
        }

        @Override public ImmutableList<String> getSupportedSampleMimeTypes(int trackType) {
            return new DefaultMuxer.Factory().getSupportedSampleMimeTypes(trackType);
        }
    }

    private final Mp4Muxer mp4;
    private final long soundEndUs;
    private int mixedAudio = C.INDEX_UNSET;

    private ContentMuxer(ParcelFileDescriptor fd, long soundEndUs) {
        this.soundEndUs = soundEndUs;
        // Local gallery files are seekable. Avoid reserving 400 KB at the front of
        // every file, which can exceed the size of the clip itself after a short cut.
        mp4 = new Mp4Muxer.Builder(SeekableMuxerOutput.of(
                new ParcelFileDescriptor.AutoCloseOutputStream(fd)))
                .setAttemptStreamableOutputEnabled(false).build();
    }

    @Override public int addTrack(Format format) throws MuxerException {
        int id = mp4.addTrack(format);
        if (MimeTypes.isVideo(format.sampleMimeType)) {
            mp4.addMetadataEntry(new Mp4OrientationData(format.rotationDegrees));
        } else if (soundEndUs != C.TIME_UNSET && MimeTypes.isAudio(format.sampleMimeType)) {
            mixedAudio = id;
        }
        return id;
    }

    @Override public void writeSampleData(int id, ByteBuffer bytes, BufferInfo info) throws MuxerException {
        if (id == mixedAudio && info.presentationTimeUs >= soundEndUs) return;
        mp4.writeSampleData(id, bytes, info);
    }

    @Override public void addMetadataEntry(Metadata.Entry entry) {
        // Do not copy private source metadata such as GPS coordinates to the exported file.
    }

    @Override public void close() throws MuxerException {
        try {
            if (mixedAudio != C.INDEX_UNSET) {
                // The final AAC packet can straddle the cut. Keep just its audible portion.
                mp4.writeSampleData(mixedAudio, ByteBuffer.allocateDirect(0),
                        new BufferInfo(soundEndUs, 0, C.BUFFER_FLAG_END_OF_STREAM));
            }
        } finally {
            mp4.close();
        }
    }
}
