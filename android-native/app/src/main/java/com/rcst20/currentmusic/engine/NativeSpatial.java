package com.rcst20.currentmusic.engine;

import java.io.IOException;

/** JNI boundary. Called only by the decoder thread or the bounded preparation job. */
public final class NativeSpatial {
    public static final boolean AVAILABLE;
    public static final String AV3A_MIME = "audio/x-opencm-av3a";
    static {
        boolean loaded;
        try { System.loadLibrary("opencm_spatial"); loaded = true; }
        catch (LinkageError e) { loaded = false; }
        AVAILABLE = loaded;
    }
    private NativeSpatial() {}
    public static native void initializeAssets(byte[] hyper, byte[] fd, byte[] mcr, byte[] hoa) throws IOException;
    public static native long open(int kind) throws IOException;
    public static native byte[] decode(long handle, byte[] input, boolean reset) throws IOException;
    public static native void close(long handle);
    public static native void packAv3a(String source, String destination) throws IOException;
}
