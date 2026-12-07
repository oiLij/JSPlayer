package com.brouken.player;

import androidx.media3.common.C;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorInput;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.PositionHolder;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.SeekPoint;
import androidx.media3.extractor.TrackOutput;

import java.io.IOException;

public class FallbackSeekableMatroskaExtractor implements Extractor {

    private static final int SCAN_CHUNK_SIZE = 65536;
    private static final long MAX_CLUSTER_SCAN_BYTES = 16L * 1024L * 1024L;

    private final Extractor delegate;
    private long contentLength = C.LENGTH_UNSET;
    private long lastInputPos = 0L;
    private boolean usingFallbackSeekMap = false;
    private boolean pendingClusterSync = false;
    private long pendingSeekTimeUs = 0L;

    public FallbackSeekableMatroskaExtractor(Extractor delegate) {
        this.delegate = delegate;
    }

    @Override
    public boolean sniff(ExtractorInput input) throws IOException {
        return delegate.sniff(input);
    }

    @Override
    public void init(ExtractorOutput output) {
        delegate.init(new ExtractorOutput() {
            @Override
            public TrackOutput track(int id, int type) {
                return output.track(id, type);
            }

            @Override
            public void endTracks() {
                output.endTracks();
            }

            @Override
            public void seekMap(SeekMap seekMap) {
                if (!seekMap.isSeekable()
                        && seekMap.getDurationUs() != C.TIME_UNSET
                        && seekMap.getDurationUs() > 0
                        && contentLength != C.LENGTH_UNSET
                        && contentLength > 0) {
                    usingFallbackSeekMap = true;
                    final long durationUs = seekMap.getDurationUs();
                    final long totalLen = contentLength;
                    final long dataStart = Math.min(Math.max(0L, lastInputPos), totalLen - 1);
                    output.seekMap(new SeekMap() {
                        @Override
                        public boolean isSeekable() {
                            return true;
                        }

                        @Override
                        public long getDurationUs() {
                            return durationUs;
                        }

                        @Override
                        public SeekPoints getSeekPoints(long timeUs) {
                            long clamped = Math.max(0L, Math.min(timeUs, durationUs));
                            if (clamped == 0L) {
                                return new SeekPoints(new SeekPoint(0L, dataStart));
                            }
                            long pos = dataStart + (long) (((double) clamped / (double) durationUs) * (totalLen - dataStart));
                            pos = Math.max(dataStart, Math.min(pos, totalLen - 1));
                            return new SeekPoints(new SeekPoint(clamped, pos));
                        }
                    });
                } else {
                    usingFallbackSeekMap = false;
                    output.seekMap(seekMap);
                }
            }
        });
    }

    @Override
    public int read(ExtractorInput input, PositionHolder seekPosition) throws IOException {
        if (contentLength == C.LENGTH_UNSET && input.getLength() != C.LENGTH_UNSET) {
            contentLength = input.getLength();
        }
        lastInputPos = input.getPosition();

        if (pendingClusterSync) {
            long clusterPos = findNextClusterPosition(input);
            pendingClusterSync = false;
            if (clusterPos >= 0) {
                delegate.seek(clusterPos, pendingSeekTimeUs);
                seekPosition.position = clusterPos;
                return RESULT_SEEK;
            } else {
                delegate.seek(0L, 0L);
                seekPosition.position = 0L;
                return RESULT_SEEK;
            }
        }
        return delegate.read(input, seekPosition);
    }

    @Override
    public void seek(long position, long timeUs) {
        if (usingFallbackSeekMap && position > 0) {
            pendingClusterSync = true;
            pendingSeekTimeUs = timeUs;
        } else {
            pendingClusterSync = false;
        }
        delegate.seek(position, timeUs);
    }

    @Override
    public void release() {
        delegate.release();
    }

    private long findNextClusterPosition(ExtractorInput input) throws IOException {
        byte[] buf = new byte[SCAN_CHUNK_SIZE + 4];
        int carry = 0;
        long scanned = 0L;

        while (scanned < MAX_CLUSTER_SCAN_BYTES) {
            long chunkStartPos = input.getPosition() - carry;
            int read = input.read(buf, carry, SCAN_CHUNK_SIZE);
            if (read == C.RESULT_END_OF_INPUT || read <= 0) {
                return -1L;
            }
            int total = carry + read;
            for (int i = 0; i <= total - 5; i++) {
                if ((buf[i] & 0xFF) == 0x1F
                        && (buf[i + 1] & 0xFF) == 0x43
                        && (buf[i + 2] & 0xFF) == 0xB6
                        && (buf[i + 3] & 0xFF) == 0x75
                        && (buf[i + 4] & 0xFF) != 0x00) {
                    return chunkStartPos + i;
                }
            }
            carry = Math.min(4, total);
            System.arraycopy(buf, total - carry, buf, 0, carry);
            scanned += read;
        }
        return -1L;
    }
}
