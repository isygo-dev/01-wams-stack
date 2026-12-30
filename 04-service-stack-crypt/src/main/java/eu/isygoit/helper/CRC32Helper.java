package eu.isygoit.helper;

import java.io.File;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Utility class for calculating CRC-32 checksums.
 * Uses Java's built-in CRC32 implementation.
 */
public final class CRC32Helper {

    private CRC32Helper() {
    }

    /**
     * Computes the CRC-32 checksum of a byte array.
     *
     * @param bytes The input byte array.
     * @return The computed CRC-32 checksum.
     */
    public static long calculate(byte[] bytes) {
        return CRC16CRC32Helper.calculateCrc32(bytes);
    }

    /**
     * Computes the CRC-32 checksum of a file.
     * Uses a stream to efficiently read large files.
     *
     * @param inputFile The file to process.
     * @return Optional containing the CRC-32 checksum, or empty if an error occurs.
     */
    public static Optional<Long> calculate(File inputFile) {
        return CRC16CRC32Helper.calculate(inputFile, false, true)
                .map(CRC16CRC32Helper.Checksums::crc32);
    }

    /**
     * Converts the CRC-32 checksum to a hexadecimal string.
     *
     * @param crc The computed CRC-32 checksum.
     * @return The hexadecimal representation of the checksum.
     */
    public static String toHex(long crc) {
        return HexFormat.of().toHexDigits(crc);
    }

    /**
     * Computes CRC-32 checksum and returns an object containing both decimal and hexadecimal values.
     *
     * @param bytes The byte array to compute.
     * @return A CRC32Result object containing both integer and hex representation.
     */
    public static CRC32Result compute(byte[] bytes) {
        var crc = calculate(bytes);
        return new CRC32Result(crc, toHex(crc));
    }

    /**
     * Represents a CRC-32 result containing both decimal and hexadecimal values.
     *
     * @param crc The CRC-32 checksum as a long integer.
     * @param hex The CRC-32 checksum as a hexadecimal string.
     */
    public record CRC32Result(long crc, String hex) {
    }
}