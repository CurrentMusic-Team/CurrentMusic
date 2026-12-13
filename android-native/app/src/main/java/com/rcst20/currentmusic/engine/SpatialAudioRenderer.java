package com.rcst20.currentmusic.engine;

import android.content.Context;
import android.os.Handler;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.common.util.Util;
import androidx.media3.decoder.CryptoConfig;
import androidx.media3.decoder.DecoderException;
import androidx.media3.decoder.DecoderInputBuffer;
import androidx.media3.decoder.SimpleDecoder;
import androidx.media3.decoder.SimpleDecoderOutputBuffer;
import androidx.media3.exoplayer.audio.AudioRendererEventListener;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DecoderAudioRenderer;

import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Software extension renderer for spatial audio. Platform JOC decoding stays the first choice; this
 * renderer only takes over AV3A tracks and E-AC-3 / JOC streams the device cannot decode natively.
 */
@UnstableApi
public final class SpatialAudioRenderer extends DecoderAudioRenderer<SpatialAudioRenderer.SpatialDecoder> {
    private static final int MAX_FRAME_BYTES = 1024 * 1024;
    private final Context context;

    public SpatialAudioRenderer(Context context, Handler eventHandler, AudioRendererEventListener eventListener,
                                AudioSink audioSink) {
        super(eventHandler, eventListener, audioSink);
        this.context = context.getApplicationContext();
    }

    @Override
    public String getName() {
        return "OpenCM spatial PCM";
    }

    @Override
    protected int supportsFormatInternal(Format format) {
        if (!NativeSpatial.AVAILABLE) return C.FORMAT_UNSUPPORTED_TYPE;
        String mime = format.sampleMimeType;
        boolean supported = NativeSpatial.AV3A_MIME.equals(mime)
                || (NativeSpatial.softwareJoc && MimeTypes.AUDIO_E_AC3_JOC.equals(mime));
        if (!supported) return C.FORMAT_UNSUPPORTED_TYPE;
        if (format.cryptoType != C.CRYPTO_TYPE_NONE) return C.FORMAT_UNSUPPORTED_DRM;
        int sampleRate = format.sampleRate > 0 ? format.sampleRate : 48_000;
        return sinkSupportsFormat(Util.getPcmFormat(C.ENCODING_PCM_16BIT, 2, sampleRate))
                ? C.FORMAT_HANDLED : C.FORMAT_UNSUPPORTED_SUBTYPE;
    }

    @Override
    protected SpatialDecoder createDecoder(Format format, CryptoConfig cryptoConfig) throws SpatialException {
        return new SpatialDecoder(format, context);
    }

    @Override
    protected Format getOutputFormat(SpatialDecoder decoder) {
        return Util.getPcmFormat(C.ENCODING_PCM_16BIT, 2, decoder.sampleRate);
    }

    static final class SpatialException extends DecoderException {
        SpatialException(Throwable cause) {
            super("空间音频解码失败", cause);
        }
    }

    static final class SpatialDecoder
            extends SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, SpatialException> {
        final int sampleRate;
        private long handle;
        private final boolean stereo = NativeSpatial.stereo;

        SpatialDecoder(Format format, Context context) throws SpatialException {
            super(new DecoderInputBuffer[8], new SimpleDecoderOutputBuffer[8]);
            sampleRate = format.sampleRate > 0 ? format.sampleRate : 48_000;
            try {
                int kind = NativeSpatial.AV3A_MIME.equals(format.sampleMimeType)
                        ? NativeSpatial.KIND_AV3A : NativeSpatial.KIND_JOC;
                if (!stereo && kind == NativeSpatial.KIND_JOC) NativeSpatial.ensureHrtf(context);
                handle = NativeSpatial.open(kind, stereo);
            } catch (Exception error) {
                release();
                throw new SpatialException(error);
            }
            int inputSize = format.maxInputSize > 0 ? format.maxInputSize : 65536;
            setInitialInputBufferSize(Math.max(65536, Math.min(MAX_FRAME_BYTES, inputSize)));
        }

        @Override
        public String getName() {
            return stereo ? "OpenCM stereo" : "OpenCM binaural";
        }

        @Override
        protected DecoderInputBuffer createInputBuffer() {
            return new DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT);
        }

        @Override
        protected SimpleDecoderOutputBuffer createOutputBuffer() {
            return new SimpleDecoderOutputBuffer(this::releaseOutputBuffer);
        }

        @Override
        protected SpatialException createUnexpectedDecodeException(Throwable error) {
            return new SpatialException(error);
        }

        @Override
        protected SpatialException decode(DecoderInputBuffer input, SimpleDecoderOutputBuffer output, boolean reset) {
            try {
                ByteBuffer data = input.data;
                if (data == null || data.remaining() > MAX_FRAME_BYTES) throw new IOException("音频帧大小异常");
                byte[] compressed = new byte[data.remaining()];
                data.get(compressed);
                byte[] pcm = NativeSpatial.decode(handle, compressed, reset);
                ByteBuffer decoded = output.init(input.timeUs, pcm.length);
                decoded.put(pcm);
                decoded.flip();
                output.shouldBeSkipped = pcm.length == 0;
                return null;
            } catch (Exception error) {
                return new SpatialException(error);
            }
        }

        @Override
        public void release() {
            super.release();
            if (handle != 0) {
                NativeSpatial.close(handle);
                handle = 0;
            }
        }
    }
}
