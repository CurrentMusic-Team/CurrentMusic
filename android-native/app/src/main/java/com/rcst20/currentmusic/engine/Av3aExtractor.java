package com.rcst20.currentmusic.engine;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.extractor.*;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** Indexed compressed AV3A packets; decoding and seek pre-roll stay inside Media3's player. */
@UnstableApi
public final class Av3aExtractor implements Extractor {
    private static final byte[] MAGIC = new byte[] {'C','M','A','V','3','A','0','1'};
    private ExtractorOutput output;
    private TrackOutput audio;
    private long[] positions, times;
    private int[] sizes;
    private int index;
    private boolean initialized;
    @Override public boolean sniff(ExtractorInput input) throws IOException {
        byte[] bytes = new byte[8];
        try { return input.peekFully(bytes, 0, 8, true) && Arrays.equals(bytes, MAGIC); }
        catch (java.io.EOFException e) { return false; }
    }
    @Override public void init(ExtractorOutput output) { this.output = output; }
    @Override public int read(ExtractorInput input, PositionHolder seek) throws IOException {
        if (!initialized) {
            byte[] head = new byte[24]; input.readFully(head, 0, head.length);
            ByteBuffer header = ByteBuffer.wrap(head).order(ByteOrder.BIG_ENDIAN);
            byte[] magic = new byte[8]; header.get(magic);
            if (!Arrays.equals(magic, MAGIC)) throw new IOException("无效臻音索引");
            int rate = header.getInt(), count = header.getInt(); final long duration = header.getLong();
            if (count < 1 || count > 100000 || rate < 8000 || rate > 192000 || duration < 0) throw new IOException("臻音索引超出边界");
            positions = new long[count]; times = new long[count]; sizes = new int[count];
            byte[] table = new byte[count * 20]; input.readFully(table, 0, table.length);
            ByteBuffer entries = ByteBuffer.wrap(table).order(ByteOrder.BIG_ENDIAN);
            long previous = 24L + table.length;
            for (int i = 0; i < count; i++) {
                positions[i] = entries.getLong(); times[i] = entries.getLong(); sizes[i] = entries.getInt();
                if (positions[i] != previous || times[i] < 0 || sizes[i] < 1 || sizes[i] > 1024 * 1024
                    || (i > 0 && times[i] < times[i-1])) throw new IOException("臻音样本索引无效");
                previous += sizes[i];
            }
            audio = output.track(0, C.TRACK_TYPE_AUDIO);
            audio.format(new Format.Builder().setSampleMimeType(NativeSpatial.AV3A_MIME)
                .setSampleRate(rate).setChannelCount(2).setMaxInputSize(1024 * 1024).build());
            output.endTracks();
            output.seekMap(new SeekMap() {
                @Override public boolean isSeekable() { return true; }
                @Override public long getDurationUs() { return duration; }
                @Override public SeekPoints getSeekPoints(long timeUs) {
                    int match = Arrays.binarySearch(times, timeUs);
                    int target = match < 0 ? Math.max(0, -match - 2) : match;
                    // Warm neural/filter history; Media3 discards PCM before the requested position.
                    target = Math.max(0, target - 8);
                    return new SeekPoints(new SeekPoint(times[target], positions[target]));
                }
            });
            index = 0; initialized = true;
        }
        if (index >= sizes.length) return RESULT_END_OF_INPUT;
        if (input.getPosition() != positions[index]) { seek.position = positions[index]; return RESULT_SEEK; }
        int remaining = sizes[index];
        while (remaining > 0) remaining -= audio.sampleData(input, remaining, false);
        audio.sampleMetadata(times[index], C.BUFFER_FLAG_KEY_FRAME, sizes[index], 0, null);
        index++; return RESULT_CONTINUE;
    }
    @Override public void seek(long position, long timeUs) {
        if (positions == null || position == 0) { initialized = false; index = 0; return; }
        int match = Arrays.binarySearch(positions, position);
        index = match >= 0 ? match : Math.max(0, -match - 2);
    }
    @Override public void release() {}
}
