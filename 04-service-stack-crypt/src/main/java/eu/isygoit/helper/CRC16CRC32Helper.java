package eu.isygoit.helper;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Objects;
import java.util.Optional;
import java.util.zip.CRC32;

import lombok.extern.slf4j.Slf4j;

/**
 * Calculates CRC-16-CCITT and CRC-32 checksums in one pass over an input stream.
 */
@Slf4j
public final class CRC16CRC32Helper {

    public static final int POLYNOMIAL = 0x1021;
    public static final int INITIAL_VALUE = 0x0000;
    private static final int[] CRC16_TABLE = createCrc16Table();
    private static final int BUFFER_SIZE = 8192;

    private CRC16CRC32Helper() {
    }

    /**
     * Reads the stream to its end without closing it.
     *
     * @param input input content
     * @return both checksums and the number of bytes read
     * @throws IOException if the stream cannot be read
     */
    public static Checksums calculate(InputStream input) throws IOException {
        return calculate(input, true, true);
    }

    static long calculateCrc16(byte[] bytes) {
        return calculate(bytes, true, false).crc16();
    }

    static long calculateCrc32(byte[] bytes) {
        return calculate(bytes, false, true).crc32();
    }

    private static Checksums calculate(InputStream input, boolean includeCrc16,
                                       boolean includeCrc32) throws IOException {
        Objects.requireNonNull(input, "input");
        long startTime = System.nanoTime();
        log.debug("Starting checksum calculation: crc16={}, crc32={}", includeCrc16, includeCrc32);

        int crc16 = INITIAL_VALUE;
        CRC32 crc32 = new CRC32();
        long size = 0;
        byte[] buffer = new byte[BUFFER_SIZE];

        int bytesRead;
        while ((bytesRead = input.read(buffer)) != -1) {
            if (includeCrc32) {
                crc32.update(buffer, 0, bytesRead);
            }
            size += bytesRead;

            if (includeCrc16) {
                for (int index = 0; index < bytesRead; index++) {
                    int tableIndex = ((crc16 >>> 8) ^ (buffer[index] & 0xff)) & 0xff;
                    crc16 = ((crc16 << 8) ^ CRC16_TABLE[tableIndex]) & 0xffff;
                }
            }
        }

        Checksums checksums = new Checksums(size, crc16, includeCrc32 ? crc32.getValue() : 0);
        log.debug("Checksum calculation complete: size={}, crc16={}, crc32={}, durationMs={}",
                size, includeCrc16 ? CRC16Helper.toHex(crc16) : "skipped",
                includeCrc32 ? CRC32Helper.toHex(checksums.crc32()) : "skipped",
                (System.nanoTime() - startTime) / 1_000_000);
        return checksums;
    }

    public static Checksums calculate(byte[] bytes) {
        return calculate(bytes, true, true);
    }

    private static Checksums calculate(byte[] bytes, boolean includeCrc16, boolean includeCrc32) {
        Objects.requireNonNull(bytes, "bytes");
        try {
            return calculate(new ByteArrayInputStream(bytes), includeCrc16, includeCrc32);
        } catch (IOException e) {
            throw new IllegalStateException("Byte array stream unexpectedly failed", e);
        }
    }

    public static Optional<Checksums> calculate(File file) {
        return calculate(file, true, true);
    }

    static Optional<Checksums> calculate(File file, boolean includeCrc16, boolean includeCrc32) {
        if (file == null || !file.isFile() || !Files.isReadable(file.toPath())) {
            log.debug("Checksum calculation skipped for unavailable file: {}", file);
            return Optional.empty();
        }
        log.debug("Calculating checksums for file: {}, crc16={}, crc32={}",
                file.getAbsolutePath(), includeCrc16, includeCrc32);
        try (InputStream input = Files.newInputStream(file.toPath())) {
            return Optional.of(calculate(input, includeCrc16, includeCrc32));
        } catch (IOException e) {
            log.debug("Checksum calculation failed for file: {}", file.getAbsolutePath(), e);
            return Optional.empty();
        }
    }

    private static int[] createCrc16Table() {
        int[] table = new int[256];
        for (int index = 0; index < table.length; index++) {
            int value = index << 8;
            for (int bit = 0; bit < 8; bit++) {
                value = (value & 0x8000) != 0
                        ? (value << 1) ^ POLYNOMIAL
                        : value << 1;
            }
            table[index] = value & 0xffff;
        }
        return table;
    }

    public record Checksums(long size, long crc16, long crc32) {
    }
}
