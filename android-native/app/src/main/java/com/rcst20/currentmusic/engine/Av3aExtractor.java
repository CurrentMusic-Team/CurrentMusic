package com.rcst20.currentmusic.engine;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorInput;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.PositionHolder;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.SeekPoint;
import androidx.media3.extractor.SeekPoints;
import androidx.media3.extractor.TrackOutput;

import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Reads the indexed AV3A packet container written by {@code NativeSpatial.packAv3a}: an 8-byte magic,
 * sample rate, packet count and duration, a fixed table of offsets/timestamps/sizes, then the packets.
 * Seeking and pre-roll stay inside Media3; decoding never happens here.
 */
@UnstableApi
public final class Av3aExtractor implements Extractor {
    private static final byte[] MAGIC = {'C', 'M', 'A', 'V', '3', 'A', '0', '1'};
    private static final int HEADER_BYTES = 24;
    private static final int ENTRY_BYTES = 20;
    private static final int MAX_PACKETS = 100_000;
    private static final int MAX_PACKET_BYTES = 1024 * 1024;
    private static final int PREROLL_PACKETS = 8;

    private ExtractorOutput output;
    private TrackOutput audio;
    private long[] positions;
    private long[] times;
    private int[] sizes;
    private int index;
    private boolean initialized;

    @Override
    public boolean sniff(ExtractorInput input) throws IOException {
        byte[] bytes = new byte[MAGIC.length];
        try {
            return input.peekFully(bytes, 0, MAGIC.length, true) && Arrays.equals(bytes, MAGIC);
        } catch (EOFException e) {
            return false;
        }
    }

    @Override
    public void init(ExtractorOutput output) {
        this.output = output;
    }

    @Override
    public int read(ExtractorInput input, PositionHolder seekPosition) throws IOException {
        if (!initialized) {
            readHeader(input);
            initialized = true;
        }
        if (index >= sizes.length) return RESULT_END_OF_INPUT;
        if (input.getPosition() != positions[index]) {
            seekPosition.position = positions[index];
            return RESULT_SEEK;
        }
        int remaining = sizes[index];
        while (remaining > 0) remaining -= audio.sampleData(input, remaining, false);
        audio.sampleMetadata(times[index], C.BUFFER_FLAG_KEY_FRAME, sizes[index], 0, null);
        index++;
        return RESULT_CONTINUE;
    }

    private void readHeader(ExtractorInput input) throws IOException {
        byte[] head = new byte[HEADER_BYTES];
        input.readFully(head, 0, head.length);
        ByteBuffer header = ByteBuffer.wrap(head).order(ByteOrder.BIG_ENDIAN);
        byte[] magic = new byte[MAGIC.length];
        header.get(magic);
        if (!Arrays.equals(magic, MAGIC)) throw new IOException("无效臻音索引");
        int sampleRate = header.getInt();
        int count = header.getInt();
        long durationUs = header.getLong();
        if (count < 1 || count > MAX_PACKETS || sampleRate < 8_000 || sampleRate > 192_000 || durationUs < 0) {
            throw new IOException("臻音索引超出边界");
        }
        byte[] table = new byte[count * ENTRY_BYTES];
        input.readFully(table, 0, table.length);
        ByteBuffer entries = ByteBuffer.wrap(table).order(ByteOrder.BIG_ENDIAN);
        positions = new long[count];
        times = new long[count];
        sizes = new int[count];
        long expected = (long) HEADER_BYTES + table.length;
        for (int i = 0; i < count; i++) {
            positions[i] = entries.getLong();
            times[i] = entries.getLong();
            sizes[i] = entries.getInt();
            if (positions[i] != expected || times[i] < 0 || sizes[i] < 1 || sizes[i] > MAX_PACKET_BYTES
                    || (i > 0 && times[i] < times[i - 1])) {
                throw new IOException("臻音样本索引无效");
            }
            expected += sizes[i];
        }
        audio = output.track(0, C.TRACK_TYPE_AUDIO);
        audio.format(new Format.Builder()
                .setSampleMimeType(NativeSpatial.AV3A_MIME)
                .setSampleRate(sampleRate)
                .setChannelCount(2)
                .setMaxInputSize(MAX_PACKET_BYTES)
                .build());
        output.endTracks();
        final long duration = durationUs;
        output.seekMap(new SeekMap() {
            @Override
            public boolean isSeekable() {
                return true;
            }

            @Override
            public long getDurationUs() {
                return duration;
            }

            @Override
            public SeekPoints getSeekPoints(long timeUs) {
                int match = Arrays.binarySearch(times, timeUs);
                int target = match < 0 ? Math.max(0, -match - 2) : match;
                // Warm the decoder history; Media3 discards the PCM that precedes the requested position.
                target = Math.max(0, target - PREROLL_PACKETS);
                return new SeekPoints(new SeekPoint(times[target], positions[target]));
            }
        });
        index = 0;
    }

    @Override
    public void seek(long position, long timeUs) {
        if (positions == null || position == 0) {
            initialized = false;
            index = 0;
            return;
        }
        int match = Arrays.binarySearch(positions, position);
        index = match >= 0 ? match : Math.max(0, -match - 2);
    }

    @Override
    public void release() {
        // Nothing buffered outside the index arrays.
    }
}
