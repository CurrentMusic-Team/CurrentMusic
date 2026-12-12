package com.rcst20.currentmusic.engine;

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
import java.nio.ByteBuffer;

/** Extension renderer: platform JOC remains first choice, software handles unsupported outputs. */
@UnstableApi
public final class SpatialAudioRenderer extends DecoderAudioRenderer<SpatialAudioRenderer.SpatialDecoder> {
    private final android.content.Context context;
    public SpatialAudioRenderer(android.content.Context context, Handler handler, AudioRendererEventListener listener, AudioSink sink) {
        super(handler, listener, sink);
        this.context = context.getApplicationContext();
    }
    @Override public String getName() { return "OpenCM spatial PCM"; }
    @Override protected int supportsFormatInternal(Format format) {
        boolean supported = NativeSpatial.AV3A_MIME.equals(format.sampleMimeType)
            || MimeTypes.AUDIO_E_AC3_JOC.equals(format.sampleMimeType)
            || MimeTypes.AUDIO_E_AC3.equals(format.sampleMimeType);
        if (!NativeSpatial.AVAILABLE || !supported) return C.FORMAT_UNSUPPORTED_TYPE;
        if (format.cryptoType != C.CRYPTO_TYPE_NONE) return C.FORMAT_UNSUPPORTED_DRM;
        return sinkSupportsFormat(Util.getPcmFormat(C.ENCODING_PCM_16BIT, 2,
            format.sampleRate > 0 ? format.sampleRate : 48000)) ? C.FORMAT_HANDLED : C.FORMAT_UNSUPPORTED_SUBTYPE;
    }
    @Override protected SpatialDecoder createDecoder(Format format, CryptoConfig cryptoConfig) throws SpatialException {
        return new SpatialDecoder(format, context);
    }
    @Override protected Format getOutputFormat(SpatialDecoder decoder) {
        return Util.getPcmFormat(C.ENCODING_PCM_16BIT, 2, decoder.sampleRate);
    }
    static final class SpatialException extends DecoderException {
        SpatialException(Throwable cause) { super("空间音频解码失败", cause); }
    }
    static final class SpatialDecoder extends SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, SpatialException> {
        final int sampleRate;
        private long handle;
        SpatialDecoder(Format format, android.content.Context context) throws SpatialException {
            super(new DecoderInputBuffer[8], new SimpleDecoderOutputBuffer[8]);
            sampleRate = format.sampleRate > 0 ? format.sampleRate : 48000;
            try {
                int kind = NativeSpatial.AV3A_MIME.equals(format.sampleMimeType) ? 1 : 2;
                if (kind == 2) NativeSpatial.ensureHrtf(context);
                handle = NativeSpatial.open(kind);
            }
            catch (Exception e) { release(); throw new SpatialException(e); }
            setInitialInputBufferSize(Math.max(65536, Math.min(1024 * 1024, format.maxInputSize)));
        }
        @Override public String getName() { return "OpenCM spatial decoder"; }
        @Override protected DecoderInputBuffer createInputBuffer() {
            return new DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT);
        }
        @Override protected SimpleDecoderOutputBuffer createOutputBuffer() {
            return new SimpleDecoderOutputBuffer(this::releaseOutputBuffer);
        }
        @Override protected SpatialException createUnexpectedDecodeException(Throwable error) { return new SpatialException(error); }
        @Override protected SpatialException decode(DecoderInputBuffer input, SimpleDecoderOutputBuffer output, boolean reset) {
            try {
                ByteBuffer data = input.data;
                if (data == null || data.remaining() > 1024 * 1024) throw new java.io.IOException("音频帧大小异常");
                byte[] compressed = new byte[data.remaining()]; data.get(compressed);
                byte[] pcm = NativeSpatial.decode(handle, compressed, reset);
                ByteBuffer decoded = output.init(input.timeUs, pcm.length);
                decoded.put(pcm); decoded.flip();
                output.shouldBeSkipped = pcm.length == 0;
                return null;
            } catch (Exception e) { return new SpatialException(e); }
        }
        @Override public void release() {
            super.release();
            if (handle != 0) { NativeSpatial.close(handle); handle = 0; }
        }
    }
}
