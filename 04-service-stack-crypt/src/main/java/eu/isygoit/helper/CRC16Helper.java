package eu.isygoit.helper;

import java.io.File;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Utility class for calculating CRC-16 checksums.
 * Uses the standard CRC-16-CCITT algorithm (polynomial: 0x1021).
 */
public final class CRC16Helper {

    private CRC16Helper() {
    }

    /**
     * Computes the CRC-16 checksum of a byte array.
     *
     * @param bytes The input byte array.
     * @return The computed CRC-16 checksum.
     */
    public static long calculate(byte[] bytes) {
        return CRC16CRC32Helper.calculateCrc16(bytes);
    }

    /**
     * Computes the CRC-16 checksum of a file.
     * Returns an empty result if the file cannot be read.
     *
     * @param inputFile The file to process.
     * @return Optional containing the CRC-16 checksum, or empty if an error occurs.
     */
    public static Optional<Long> calculate(File inputFile) {
        return CRC16CRC32Helper.calculate(inputFile, true, false)
                .map(CRC16CRC32Helper.Checksums::crc16);
    }

    /**
     * Converts the CRC-16 checksum to a hexadecimal string.
     *
     * @param crc The computed CRC-16 checksum.
     * @return The hexadecimal representation of the checksum.
     */
    public static String toHex(long crc) {
        return HexFormat.of().toHexDigits(crc);
    }

    /**
     * Computes CRC-16 checksum and returns an object containing both decimal and hexadecimal values.
     *
     * @param bytes The byte array to compute.
     * @return A CRC16Result object containing both integer and hex representation.
     */
    public static CRC16Result compute(byte[] bytes) {
        var crc = calculate(bytes);
        return new CRC16Result(crc, toHex(crc));
    }

    /**
     * Represents a CRC-16 result containing both decimal and hexadecimal values.
     *
     * @param crc The CRC-16 checksum as an integer.
     * @param hex The CRC-16 checksum as a hexadecimal string.
     */
    public record CRC16Result(long crc, String hex) {
    }
}