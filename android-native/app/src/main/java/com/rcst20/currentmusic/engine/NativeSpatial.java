package com.rcst20.currentmusic.engine;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * JNI boundary of the bundled spatial decoder. Decoding runs on the renderer thread; asset
 * preparation runs on a bounded background job. No network or credentials live on this side.
 */
public final class NativeSpatial {
    public static final String AV3A_MIME = "audio/x-opencm-av3a";
    public static final int KIND_AV3A = 1;
    public static final int KIND_JOC = 2;
    public static final boolean AVAILABLE;

    private static final String HRTF_ASSET = "spatial/sadie-ii-d1-ku100.bin";
    private static final int MAX_HRTF_BYTES = 20 * 1024 * 1024;
    private static boolean hrtfReady;

    static {
        boolean loaded;
        try {
            System.loadLibrary("opencm_spatial");
            loaded = true;
        } catch (LinkageError | SecurityException error) {
            loaded = false;
        }
        AVAILABLE = loaded;
    }

    private NativeSpatial() {
    }

    /** Restores the packaged HRTF distribution once; later calls are no-ops. */
    static synchronized void ensureHrtf(Context context) throws IOException {
        if (hrtfReady) return;
        byte[] packed;
        try (InputStream input = context.getAssets().open(HRTF_ASSET)) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[65536];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (bytes.size() + count > MAX_HRTF_BYTES) throw new IOException("双耳资源大小异常");
                bytes.write(buffer, 0, count);
            }
            packed = bytes.toByteArray();
        }
        initializeHrtf(packed);
        hrtfReady = true;
    }

    private static native void initializeHrtf(byte[] packed) throws IOException;

    public static native void initializeAssets(byte[] hyper, byte[] fd, byte[] mcr, byte[] hoa) throws IOException;

    // Only the music playback service owns the software renderer.
    static volatile boolean stereo;
    static volatile boolean softwareJoc;

    public static native long open(int kind, boolean stereo) throws IOException;

    public static native byte[] decode(long handle, byte[] input, boolean reset) throws IOException;

    public static native void close(long handle);

    public static native void packAv3a(String source, String destination) throws IOException;
}
