package id.localvideo.studio;

import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import id.localvideo.studio.core.Yuv;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;

/** RGB → MP4 (H.264) memakai encoder bawaan Android. */
final class VideoEncoder {
    private VideoEncoder() {
    }

    private static final long TIMEOUT_US = 10_000;

    static void encode(byte[][] frames, int[] order, int width, int height, int fps, File out) throws IOException {
        MediaFormat format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height);
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        format.setInteger(MediaFormat.KEY_BIT_RATE, Math.max(2_000_000, width * height * 16));
        format.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);

        MediaCodec codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        MediaMuxer muxer = null;
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            codec.start();
            muxer = new MediaMuxer(out.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int queued = 0;
            boolean inputDone = false;
            boolean outputDone = false;
            int track = -1;
            long deadline = System.currentTimeMillis() + 60_000;
            while (!outputDone) {
                if (System.currentTimeMillis() > deadline) throw new IOException("Encoder video tidak merespons");
                if (!inputDone) {
                    int index = codec.dequeueInputBuffer(TIMEOUT_US);
                    if (index >= 0) {
                        long pts = queued * 1_000_000L / fps;
                        if (queued == order.length) {
                            codec.queueInputBuffer(index, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            Image image = codec.getInputImage(index);
                            if (image == null) throw new IOException("Encoder tidak menyediakan buffer gambar");
                            Image.Plane[] planes = image.getPlanes();
                            Yuv.fill(frames[order[queued]], width, height,
                                    planes[0].getBuffer(), planes[0].getRowStride(), planes[0].getPixelStride(),
                                    planes[1].getBuffer(), planes[1].getRowStride(), planes[1].getPixelStride(),
                                    planes[2].getBuffer(), planes[2].getRowStride(), planes[2].getPixelStride());
                            codec.queueInputBuffer(index, 0, width * height * 3 / 2, pts, 0);
                            queued++;
                        }
                    }
                }
                int index = codec.dequeueOutputBuffer(info, TIMEOUT_US);
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(codec.getOutputFormat());
                    muxer.start();
                } else if (index >= 0) {
                    ByteBuffer data = codec.getOutputBuffer(index);
                    boolean config = (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                    if (!config && info.size > 0 && track >= 0 && data != null) {
                        data.position(info.offset);
                        data.limit(info.offset + info.size);
                        muxer.writeSampleData(track, data, info);
                    }
                    codec.releaseOutputBuffer(index, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true;
                }
            }
            muxer.stop();
        } finally {
            codec.release();
            if (muxer != null) muxer.release();
        }
    }
}
