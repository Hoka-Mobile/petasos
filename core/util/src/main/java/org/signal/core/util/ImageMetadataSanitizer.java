/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.core.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Locale;

/**
 * Removes embedded ICC color profiles (and related PNG chromaticity chunks) from
 * image bytes before they leave the device. Vendor ICC profiles commonly embed
 * OS / manufacturer identifiers (e.g. "Google Inc.", display-P3 device tags)
 * even after EXIF has been stripped by re-encoding.
 */
public final class ImageMetadataSanitizer {

  private static final byte[] JPEG_SOI = new byte[] { (byte) 0xFF, (byte) 0xD8 };
  private static final byte[] PNG_SIGNATURE = new byte[] {
      (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
  };
  private static final byte[] ICC_PROFILE_ASCII = "ICC_PROFILE".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

  private ImageMetadataSanitizer() {}

  /**
   * Returns sanitized image bytes, or the original array when the container is
   * unrecognized / already clean. Never returns null when [input] is non-null.
   */
  public static @NonNull byte[] stripOsIdentifyingMetadata(@NonNull byte[] input, @Nullable String mimeType) {
    if (input.length < 4) {
      return input;
    }

    String normalized = mimeType != null ? mimeType.toLowerCase(Locale.US) : guessMime(input);

    if (isJpeg(normalized, input)) {
      return stripJpegIcc(input);
    }
    if (isPng(normalized, input)) {
      return stripPngIdentifyingChunks(input);
    }
    if (isWebp(normalized, input)) {
      return stripWebpIccp(input);
    }

    return input;
  }

  private static @Nullable String guessMime(@NonNull byte[] input) {
    if (startsWith(input, JPEG_SOI)) {
      return "image/jpeg";
    }
    if (startsWith(input, PNG_SIGNATURE)) {
      return "image/png";
    }
    if (input.length >= 12 &&
        input[0] == 'R' && input[1] == 'I' && input[2] == 'F' && input[3] == 'F' &&
        input[8] == 'W' && input[9] == 'E' && input[10] == 'B' && input[11] == 'P') {
      return "image/webp";
    }
    return null;
  }

  private static boolean isJpeg(@Nullable String mime, @NonNull byte[] input) {
    return (mime != null && (mime.equals("image/jpeg") || mime.equals("image/jpg"))) || startsWith(input, JPEG_SOI);
  }

  private static boolean isPng(@Nullable String mime, @NonNull byte[] input) {
    return (mime != null && mime.equals("image/png")) || startsWith(input, PNG_SIGNATURE);
  }

  private static boolean isWebp(@Nullable String mime, @NonNull byte[] input) {
    return mime != null && mime.equals("image/webp");
  }

  /**
   * Drops JPEG APP2 segments whose payload starts with "ICC_PROFILE".
   */
  static @NonNull byte[] stripJpegIcc(@NonNull byte[] jpeg) {
    if (!startsWith(jpeg, JPEG_SOI)) {
      return jpeg;
    }

    ByteArrayOutputStream out = new ByteArrayOutputStream(jpeg.length);
    out.write(jpeg, 0, 2);

    int i = 2;
    while (i + 3 < jpeg.length) {
      if ((jpeg[i] & 0xFF) != 0xFF) {
        // Entropy-coded scan: copy the remainder verbatim.
        out.write(jpeg, i, jpeg.length - i);
        return out.toByteArray();
      }

      int marker = jpeg[i + 1] & 0xFF;
      if (marker == 0xD9) { // EOI
        out.write(jpeg, i, jpeg.length - i);
        return out.toByteArray();
      }
      if (marker == 0xDA) { // SOS — image data follows
        out.write(jpeg, i, jpeg.length - i);
        return out.toByteArray();
      }
      if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD9)) {
        out.write(jpeg, i, 2);
        i += 2;
        continue;
      }

      if (i + 3 >= jpeg.length) {
        break;
      }

      int segmentLength = ((jpeg[i + 2] & 0xFF) << 8) | (jpeg[i + 3] & 0xFF);
      if (segmentLength < 2 || i + 2 + segmentLength > jpeg.length) {
        out.write(jpeg, i, jpeg.length - i);
        return out.toByteArray();
      }

      boolean isIcc = marker == 0xE2 &&
                      segmentLength >= 2 + ICC_PROFILE_ASCII.length &&
                      regionEquals(jpeg, i + 4, ICC_PROFILE_ASCII);

      if (!isIcc) {
        out.write(jpeg, i, 2 + segmentLength);
      }

      i += 2 + segmentLength;
    }

    if (i < jpeg.length) {
      out.write(jpeg, i, jpeg.length - i);
    }
    return out.toByteArray();
  }

  /**
   * Removes PNG iCCP (embedded ICC) plus optional cHRM / sRGB / gAMA chunks that
   * can fingerprint capture pipelines when paired with vendor profiles.
   */
  static @NonNull byte[] stripPngIdentifyingChunks(@NonNull byte[] png) {
    if (!startsWith(png, PNG_SIGNATURE)) {
      return png;
    }

    ByteArrayOutputStream out = new ByteArrayOutputStream(png.length);
    out.write(png, 0, PNG_SIGNATURE.length);

    int i = PNG_SIGNATURE.length;
    while (i + 8 <= png.length) {
      int length = readIntBe(png, i);
      if (length < 0 || i + 12 + length > png.length) {
        out.write(png, i, png.length - i);
        return out.toByteArray();
      }

      String type = new String(png, i + 4, 4, java.nio.charset.StandardCharsets.US_ASCII);
      int chunkTotal = 12 + length;
      boolean drop = type.equals("iCCP") || type.equals("cHRM") || type.equals("sRGB") || type.equals("gAMA");

      if (!drop) {
        out.write(png, i, chunkTotal);
      }

      i += chunkTotal;
      if (type.equals("IEND")) {
        break;
      }
    }

    if (i < png.length) {
      out.write(png, i, png.length - i);
    }
    return out.toByteArray();
  }

  /**
   * Removes the optional WebP "ICCP" chunk when present in an extended VP8X bitstream.
   */
  static @NonNull byte[] stripWebpIccp(@NonNull byte[] webp) {
    if (webp.length < 16 ||
        webp[0] != 'R' || webp[1] != 'I' || webp[2] != 'F' || webp[3] != 'F' ||
        webp[8] != 'W' || webp[9] != 'E' || webp[10] != 'B' || webp[11] != 'P') {
      return webp;
    }

    // FourCC at offset 12
    if (webp[12] != 'V' || webp[13] != 'P' || webp[14] != '8' || webp[15] != 'X') {
      return webp; // Simple lossy/lossless WebP without chunk directory.
    }

    ByteArrayOutputStream out = new ByteArrayOutputStream(webp.length);
    // RIFF header rewritten at the end once payload size is known.
    int i = 12;
    ByteArrayOutputStream payload = new ByteArrayOutputStream(webp.length - 12);
    boolean dropped = false;

    while (i + 8 <= webp.length) {
      String type = new String(webp, i, 4, java.nio.charset.StandardCharsets.US_ASCII);
      int size = readIntLe(webp, i + 4);
      if (size < 0 || i + 8 + size > webp.length) {
        payload.write(webp, i, webp.length - i);
        break;
      }

      int padded = size + (size & 1);
      if ("ICCP".equals(type)) {
        dropped = true;
      } else {
        payload.write(webp, i, 8 + padded);
      }
      i += 8 + padded;
    }

    if (!dropped) {
      return webp;
    }

    byte[] body = payload.toByteArray();
    int riffSize = 4 + body.length; // 'WEBP' + chunks
    out.write(new byte[] { 'R', 'I', 'F', 'F' }, 0, 4);
    writeIntLe(out, riffSize);
    out.write(new byte[] { 'W', 'E', 'B', 'P' }, 0, 4);
    out.write(body, 0, body.length);

    // Clear the ICC flag (bit 2) in VP8X feature flags when present.
    byte[] result = out.toByteArray();
    if (result.length >= 21 &&
        result[12] == 'V' && result[13] == 'P' && result[14] == '8' && result[15] == 'X') {
      result[20] = (byte) (result[20] & ~0x04);
    }
    return result;
  }

  private static boolean startsWith(@NonNull byte[] data, @NonNull byte[] prefix) {
    if (data.length < prefix.length) {
      return false;
    }
    for (int i = 0; i < prefix.length; i++) {
      if (data[i] != prefix[i]) {
        return false;
      }
    }
    return true;
  }

  private static boolean regionEquals(@NonNull byte[] data, int offset, @NonNull byte[] expect) {
    if (offset < 0 || offset + expect.length > data.length) {
      return false;
    }
    for (int i = 0; i < expect.length; i++) {
      if (data[offset + i] != expect[i]) {
        return false;
      }
    }
    return true;
  }

  private static int readIntBe(@NonNull byte[] data, int offset) {
    return ((data[offset] & 0xFF) << 24) |
           ((data[offset + 1] & 0xFF) << 16) |
           ((data[offset + 2] & 0xFF) << 8) |
           (data[offset + 3] & 0xFF);
  }

  private static int readIntLe(@NonNull byte[] data, int offset) {
    return (data[offset] & 0xFF) |
           ((data[offset + 1] & 0xFF) << 8) |
           ((data[offset + 2] & 0xFF) << 16) |
           ((data[offset + 3] & 0xFF) << 24);
  }

  private static void writeIntLe(@NonNull ByteArrayOutputStream out, int value) {
    out.write(value & 0xFF);
    out.write((value >> 8) & 0xFF);
    out.write((value >> 16) & 0xFF);
    out.write((value >> 24) & 0xFF);
  }

  /** Visible for tests: true when JPEG bytes still contain an ICC_PROFILE APP2 marker. */
  public static boolean jpegContainsIccProfile(@NonNull byte[] jpeg) {
    if (!startsWith(jpeg, JPEG_SOI)) {
      return false;
    }
    int i = 2;
    while (i + 3 < jpeg.length) {
      if ((jpeg[i] & 0xFF) != 0xFF) {
        return false;
      }
      int marker = jpeg[i + 1] & 0xFF;
      if (marker == 0xDA || marker == 0xD9) {
        return false;
      }
      if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD9)) {
        i += 2;
        continue;
      }
      int segmentLength = ((jpeg[i + 2] & 0xFF) << 8) | (jpeg[i + 3] & 0xFF);
      if (segmentLength < 2 || i + 2 + segmentLength > jpeg.length) {
        return false;
      }
      if (marker == 0xE2 &&
          segmentLength >= 2 + ICC_PROFILE_ASCII.length &&
          regionEquals(jpeg, i + 4, ICC_PROFILE_ASCII)) {
        return true;
      }
      i += 2 + segmentLength;
    }
    return false;
  }

  /** Visible for tests. */
  public static boolean pngContainsIccp(@NonNull byte[] png) {
    if (!startsWith(png, PNG_SIGNATURE)) {
      return false;
    }
    int i = PNG_SIGNATURE.length;
    while (i + 8 <= png.length) {
      int length = readIntBe(png, i);
      if (length < 0 || i + 12 + length > png.length) {
        return false;
      }
      String type = new String(png, i + 4, 4, java.nio.charset.StandardCharsets.US_ASCII);
      if (type.equals("iCCP")) {
        return true;
      }
      if (type.equals("IEND")) {
        return false;
      }
      i += 12 + length;
    }
    return false;
  }

  /** Copies without sharing the backing array when no change was required. */
  public static @NonNull byte[] copyIfNeeded(@NonNull byte[] original, @NonNull byte[] sanitized) {
    if (Arrays.equals(original, sanitized)) {
      return original;
    }
    return sanitized;
  }
}
