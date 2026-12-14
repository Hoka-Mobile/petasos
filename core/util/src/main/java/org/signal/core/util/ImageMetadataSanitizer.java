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
 * Removes identifying metadata from image bytes before they leave the device
 * or are stored in a chat capture.
 *
 * <p>{@link #stripPrivacyMetadata} drops EXIF (including location), XMP, IPTC,
 * comments, text chunks, and GIF comments. A JPEG orientation value other than
 * normal is rewritten as a one-tag EXIF segment so the picture is not turned.
 *
 * <p>{@link #stripOsIdentifyingMetadata} drops ICC color profiles and the PNG
 * chromaticity chunks that travel with them. Vendor profiles commonly embed
 * OS / manufacturer identifiers (for example "Google Inc.") even after a re-encode.
 */
public final class ImageMetadataSanitizer {

  private static final byte[] JPEG_SOI = new byte[] { (byte) 0xFF, (byte) 0xD8 };
  private static final byte[] PNG_SIGNATURE = new byte[] {
      (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
  };
  private static final byte[] ICC_PROFILE_ASCII = "ICC_PROFILE".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
  private static final byte[] EXIF_HEADER = new byte[] { 'E', 'x', 'i', 'f', 0, 0 };
  private static final byte[] JFIF_HEADER = new byte[] { 'J', 'F', 'I', 'F', 0 };
  private static final byte[] XMP_GIF_ID = "XMP DataXMP".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
  /** VP8X flags: XMP bit 2, EXIF bit 3, ICC bit 5. See the WebP container spec. */
  private static final int WEBP_FLAG_XMP = 0x04;
  private static final int WEBP_FLAG_EXIF = 0x08;
  private static final int WEBP_FLAG_ICC = 0x20;

  private ImageMetadataSanitizer() {}

  /**
   * Drops EXIF, XMP, IPTC, comments, and similar metadata. Does not remove ICC
   * profiles; use {@link #stripOsIdentifyingMetadata} for those.
   */
  public static @NonNull byte[] stripPrivacyMetadata(@NonNull byte[] input, @Nullable String mimeType) {
    if (input.length < 4) {
      return input;
    }

    String normalized = mimeType != null ? mimeType.toLowerCase(Locale.US) : guessMime(input);

    if (isJpeg(normalized, input)) {
      return stripJpegPrivacy(input);
    }
    if (isPng(normalized, input)) {
      return stripPngChunks(input, false, true);
    }
    if (isWebp(normalized, input)) {
      return stripWebpChunks(input, false, true);
    }
    if (isGif(normalized, input)) {
      return stripGifMetadata(input);
    }

    return input;
  }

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
    if (input.length >= 6 &&
        input[0] == 'G' && input[1] == 'I' && input[2] == 'F' && input[3] == '8') {
      return "image/gif";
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
    return (mime != null && mime.equals("image/webp")) ||
           (input.length >= 12 &&
            input[0] == 'R' && input[1] == 'I' && input[2] == 'F' && input[3] == 'F' &&
            input[8] == 'W' && input[9] == 'E' && input[10] == 'B' && input[11] == 'P');
  }

  private static boolean isGif(@Nullable String mime, @NonNull byte[] input) {
    return (mime != null && mime.equals("image/gif")) ||
           (input.length >= 6 && input[0] == 'G' && input[1] == 'I' && input[2] == 'F' && input[3] == '8');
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
    return stripPngChunks(png, true, false);
  }

  static @NonNull byte[] stripPngChunks(@NonNull byte[] png, boolean dropIcc, boolean dropPrivacy) {
    if (!startsWith(png, PNG_SIGNATURE)) {
      return png;
    }

    ByteArrayOutputStream out = new ByteArrayOutputStream(png.length);
    out.write(png, 0, PNG_SIGNATURE.length);

    int i = PNG_SIGNATURE.length;
    boolean dropped = false;
    while (i + 8 <= png.length) {
      int length = readIntBe(png, i);
      if (length < 0 || i + 12 + length > png.length) {
        out.write(png, i, png.length - i);
        return dropped ? out.toByteArray() : png;
      }

      String type = new String(png, i + 4, 4, java.nio.charset.StandardCharsets.US_ASCII);
      int chunkTotal = 12 + length;
      boolean drop = (dropIcc && (type.equals("iCCP") || type.equals("cHRM") || type.equals("sRGB") || type.equals("gAMA"))) ||
                     (dropPrivacy && (type.equals("eXIf") || type.equals("tEXt") || type.equals("zTXt") || type.equals("iTXt") || type.equals("tIME")));

      if (drop) {
        dropped = true;
      } else {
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
    return dropped ? out.toByteArray() : png;
  }

  /**
   * Removes the optional WebP "ICCP" chunk when present in an extended VP8X bitstream.
   */
  static @NonNull byte[] stripWebpIccp(@NonNull byte[] webp) {
    return stripWebpChunks(webp, true, false);
  }

  static @NonNull byte[] stripWebpChunks(@NonNull byte[] webp, boolean dropIcc, boolean dropPrivacy) {
    if (webp.length < 16 ||
        webp[0] != 'R' || webp[1] != 'I' || webp[2] != 'F' || webp[3] != 'F' ||
        webp[8] != 'W' || webp[9] != 'E' || webp[10] != 'B' || webp[11] != 'P') {
      return webp;
    }

    // FourCC at offset 12. Simple VP8 / VP8L has no chunk directory.
    if (webp[12] != 'V' || webp[13] != 'P' || webp[14] != '8' || webp[15] != 'X') {
      return webp;
    }

    int i = 12;
    ByteArrayOutputStream payload = new ByteArrayOutputStream(webp.length - 12);
    boolean droppedIcc = false;
    boolean droppedExif = false;
    boolean droppedXmp = false;

    while (i + 8 <= webp.length) {
      String type = new String(webp, i, 4, java.nio.charset.StandardCharsets.US_ASCII);
      int size = readIntLe(webp, i + 4);
      if (size < 0 || i + 8 + size > webp.length) {
        payload.write(webp, i, webp.length - i);
        break;
      }

      int padded = size + (size & 1);
      if (i + 8 + padded > webp.length) {
        payload.write(webp, i, webp.length - i);
        break;
      }

      boolean drop = (dropIcc && "ICCP".equals(type)) ||
                     (dropPrivacy && ("EXIF".equals(type) || "XMP ".equals(type)));
      if (drop) {
        if ("ICCP".equals(type)) {
          droppedIcc = true;
        } else if ("EXIF".equals(type)) {
          droppedExif = true;
        } else {
          droppedXmp = true;
        }
      } else {
        payload.write(webp, i, 8 + padded);
      }
      i += 8 + padded;
    }

    if (!droppedIcc && !droppedExif && !droppedXmp) {
      return webp;
    }

    byte[] body = payload.toByteArray();
    ByteArrayOutputStream out = new ByteArrayOutputStream(12 + body.length);
    int riffSize = 4 + body.length; // 'WEBP' + chunks
    out.write(new byte[] { 'R', 'I', 'F', 'F' }, 0, 4);
    writeIntLe(out, riffSize);
    out.write(new byte[] { 'W', 'E', 'B', 'P' }, 0, 4);
    out.write(body, 0, body.length);

    byte[] result = out.toByteArray();
    if (result.length >= 21 &&
        result[12] == 'V' && result[13] == 'P' && result[14] == '8' && result[15] == 'X') {
      int clear = 0;
      if (droppedIcc) {
        clear |= WEBP_FLAG_ICC;
      }
      if (droppedExif) {
        clear |= WEBP_FLAG_EXIF;
      }
      if (droppedXmp) {
        clear |= WEBP_FLAG_XMP;
      }
      result[20] = (byte) (result[20] & ~clear);
    }
    return result;
  }

  /**
   * Drops JPEG EXIF, XMP, IPTC, and comments. Keeps a one-tag orientation EXIF
   * when the source orientation is not "normal", so viewers do not rotate the pixels.
   * ICC APP2 segments are left for {@link #stripJpegIcc}.
   */
  static @NonNull byte[] stripJpegPrivacy(@NonNull byte[] jpeg) {
    if (!startsWith(jpeg, JPEG_SOI)) {
      return jpeg;
    }

    int orientation = findJpegOrientation(jpeg);
    ByteArrayOutputStream out = new ByteArrayOutputStream(jpeg.length);
    out.write(jpeg, 0, 2);
    boolean changed = false;
    boolean wroteOrientation = false;

    int i = 2;
    while (i + 3 < jpeg.length) {
      if ((jpeg[i] & 0xFF) != 0xFF) {
        writeOrientationIfNeeded(out, orientation, wroteOrientation);
        out.write(jpeg, i, jpeg.length - i);
        return changed || (orientation >= 2 && orientation <= 8) ? out.toByteArray() : jpeg;
      }

      int marker = jpeg[i + 1] & 0xFF;
      if (marker == 0xD9 || marker == 0xDA) {
        wroteOrientation = writeOrientationIfNeeded(out, orientation, wroteOrientation);
        out.write(jpeg, i, jpeg.length - i);
        return changed || wroteOrientation ? out.toByteArray() : jpeg;
      }
      if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
        out.write(jpeg, i, 2);
        i += 2;
        continue;
      }
      if (marker == 0x00) {
        out.write(jpeg, i, jpeg.length - i);
        return changed ? out.toByteArray() : jpeg;
      }

      if (i + 3 >= jpeg.length) {
        break;
      }

      int segmentLength = ((jpeg[i + 2] & 0xFF) << 8) | (jpeg[i + 3] & 0xFF);
      if (segmentLength < 2 || i + 2 + segmentLength > jpeg.length) {
        out.write(jpeg, i, jpeg.length - i);
        return changed ? out.toByteArray() : jpeg;
      }

      if (isPrivacyJpegMarker(marker)) {
        changed = true;
        i += 2 + segmentLength;
        continue;
      }

      if (marker == 0xE0) {
        byte[] payload = Arrays.copyOfRange(jpeg, i + 4, i + 2 + segmentLength);
        byte[] trimmed = jfifWithoutThumbnail(payload);
        if (trimmed == null) {
          changed = true;
        } else if (trimmed != payload) {
          changed = true;
          writeJpegSegment(out, 0xE0, trimmed);
        } else {
          out.write(jpeg, i, 2 + segmentLength);
        }
      } else {
        out.write(jpeg, i, 2 + segmentLength);
      }
      i += 2 + segmentLength;
    }

    if (i < jpeg.length) {
      out.write(jpeg, i, jpeg.length - i);
    }
    wroteOrientation = writeOrientationIfNeeded(out, orientation, wroteOrientation);
    return changed || wroteOrientation ? out.toByteArray() : jpeg;
  }

  private static boolean writeOrientationIfNeeded(@NonNull ByteArrayOutputStream out, int orientation, boolean alreadyWrote) {
    if (alreadyWrote || orientation < 2 || orientation > 8) {
      return alreadyWrote;
    }
    byte[] payload = new byte[] {
        'E', 'x', 'i', 'f', 0, 0,
        'I', 'I', 0x2A, 0x00,
        0x08, 0x00, 0x00, 0x00,
        0x01, 0x00,
        0x12, 0x01,
        0x03, 0x00,
        0x01, 0x00, 0x00, 0x00,
        (byte) orientation, 0x00, 0x00, 0x00,
        0x00, 0x00, 0x00, 0x00
    };
    writeJpegSegment(out, 0xE1, payload);
    return true;
  }

  private static void writeJpegSegment(@NonNull ByteArrayOutputStream out, int marker, @NonNull byte[] payload) {
    int length = payload.length + 2;
    out.write(0xFF);
    out.write(marker);
    out.write((length >> 8) & 0xFF);
    out.write(length & 0xFF);
    out.write(payload, 0, payload.length);
  }

  /** APP1 EXIF/XMP, APP13 IPTC, COM, and other APPn except JFIF, ICC, and Adobe. */
  private static boolean isPrivacyJpegMarker(int marker) {
    if (marker == 0xFE || marker == 0xE1 || marker == 0xED || marker == 0xEF) {
      return true;
    }
    return marker >= 0xE3 && marker <= 0xEC;
  }

  private static int findJpegOrientation(@NonNull byte[] jpeg) {
    int i = 2;
    while (i + 3 < jpeg.length) {
      if ((jpeg[i] & 0xFF) != 0xFF) {
        return 1;
      }
      int marker = jpeg[i + 1] & 0xFF;
      if (marker == 0xDA || marker == 0xD9 || marker == 0x00) {
        return 1;
      }
      if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
        i += 2;
        continue;
      }
      int segmentLength = ((jpeg[i + 2] & 0xFF) << 8) | (jpeg[i + 3] & 0xFF);
      if (segmentLength < 2 || i + 2 + segmentLength > jpeg.length) {
        return 1;
      }
      if (marker == 0xE1) {
        int orientation = readExifOrientation(jpeg, i + 4, segmentLength - 2);
        if (orientation >= 2 && orientation <= 8) {
          return orientation;
        }
      }
      i += 2 + segmentLength;
    }
    return 1;
  }

  private static int readExifOrientation(@NonNull byte[] data, int offset, int length) {
    if (length < 16 || offset < 0 || offset + length > data.length) {
      return 1;
    }
    if (!regionEquals(data, offset, EXIF_HEADER)) {
      return 1;
    }
    int tiff = offset + EXIF_HEADER.length;
    int end = offset + length;
    if (tiff + 8 > end) {
      return 1;
    }
    boolean le;
    if (data[tiff] == 'I' && data[tiff + 1] == 'I') {
      le = true;
    } else if (data[tiff] == 'M' && data[tiff + 1] == 'M') {
      le = false;
    } else {
      return 1;
    }
    if (read16(data, tiff + 2, le) != 42) {
      return 1;
    }
    int ifdOffset = read32(data, tiff + 4, le);
    if (ifdOffset < 8) {
      return 1;
    }
    int ifd = tiff + ifdOffset;
    if (ifd + 2 > end) {
      return 1;
    }
    int count = read16(data, ifd, le);
    if (count < 0 || count > 64 || ifd + 2L + (long) count * 12L > end) {
      return 1;
    }
    for (int entry = 0; entry < count; entry++) {
      int at = ifd + 2 + entry * 12;
      if (read16(data, at, le) != 0x0112) {
        continue;
      }
      int type = read16(data, at + 2, le);
      int n = read32(data, at + 4, le);
      if (n != 1) {
        return 1;
      }
      int value;
      if (type == 3) {
        value = read16(data, at + 8, le);
      } else if (type == 4) {
        value = read32(data, at + 8, le);
      } else {
        return 1;
      }
      return (value >= 1 && value <= 8) ? value : 1;
    }
    return 1;
  }

  /**
   * Returns the payload unchanged when there is no thumbnail, a 14-byte JFIF
   * header when a thumbnail was removed, or null when this APP0 is not JFIF
   * (for example a JFXX thumbnail extension).
   */
  private static @Nullable byte[] jfifWithoutThumbnail(@NonNull byte[] payload) {
    if (payload.length < 14 || !regionEquals(payload, 0, JFIF_HEADER)) {
      return null;
    }
    int x = payload[12] & 0xFF;
    int y = payload[13] & 0xFF;
    if (x == 0 && y == 0) {
      return payload;
    }
    byte[] trimmed = Arrays.copyOf(payload, 14);
    trimmed[12] = 0;
    trimmed[13] = 0;
    return trimmed;
  }

  /**
   * Drops GIF comment and plain-text extensions, and an XMP application block.
   * Animation and image data stay. A parse failure returns the original bytes.
   */
  static @NonNull byte[] stripGifMetadata(@NonNull byte[] gif) {
    if (gif.length < 13 || gif[0] != 'G' || gif[1] != 'I' || gif[2] != 'F') {
      return gif;
    }
    int packed = gif[10] & 0xFF;
    int i = 13;
    if ((packed & 0x80) != 0) {
      i += (1 << ((packed & 0x07) + 1)) * 3;
    }
    if (i > gif.length) {
      return gif;
    }

    ByteArrayOutputStream out = new ByteArrayOutputStream(gif.length);
    out.write(gif, 0, i);
    boolean changed = false;

    while (i < gif.length) {
      int block = gif[i] & 0xFF;
      if (block == 0x3B) {
        out.write(gif, i, gif.length - i);
        return changed ? out.toByteArray() : gif;
      }
      if (block == 0x2C) {
        int start = i;
        if (i + 10 > gif.length) {
          return gif;
        }
        int imagePacked = gif[i + 9] & 0xFF;
        i += 10;
        if ((imagePacked & 0x80) != 0) {
          i += (1 << ((imagePacked & 0x07) + 1)) * 3;
        }
        if (i >= gif.length) {
          return gif;
        }
        i += 1;
        int end = subBlockEnd(gif, i);
        if (end < 0) {
          return gif;
        }
        out.write(gif, start, end - start);
        i = end;
        continue;
      }
      if (block == 0x21) {
        if (i + 2 > gif.length) {
          return gif;
        }
        int label = gif[i + 1] & 0xFF;
        int end = subBlockEnd(gif, i + 2);
        if (end < 0) {
          return gif;
        }
        boolean drop = label == 0xFE || label == 0x01;
        if (label == 0xFF && isXmpApplication(gif, i + 2, end)) {
          drop = true;
        }
        if (drop) {
          changed = true;
        } else {
          out.write(gif, i, end - i);
        }
        i = end;
        continue;
      }
      return gif;
    }
    return changed ? out.toByteArray() : gif;
  }

  private static int subBlockEnd(@NonNull byte[] data, int i) {
    while (i < data.length) {
      int n = data[i] & 0xFF;
      if (n == 0) {
        return i + 1;
      }
      if (i + 1 + n > data.length) {
        return -1;
      }
      i += 1 + n;
    }
    return -1;
  }

  private static boolean isXmpApplication(@NonNull byte[] gif, int dataStart, int end) {
    if (dataStart >= end) {
      return false;
    }
    int n = gif[dataStart] & 0xFF;
    if (n < XMP_GIF_ID.length || dataStart + 1 + XMP_GIF_ID.length > end) {
      return false;
    }
    return regionEquals(gif, dataStart + 1, XMP_GIF_ID);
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

  private static int read16(@NonNull byte[] data, int offset, boolean littleEndian) {
    int b0 = data[offset] & 0xFF;
    int b1 = data[offset + 1] & 0xFF;
    return littleEndian ? (b0 | (b1 << 8)) : ((b0 << 8) | b1);
  }

  private static int read32(@NonNull byte[] data, int offset, boolean littleEndian) {
    int b0 = data[offset] & 0xFF;
    int b1 = data[offset + 1] & 0xFF;
    int b2 = data[offset + 2] & 0xFF;
    int b3 = data[offset + 3] & 0xFF;
    return littleEndian ? (b0 | (b1 << 8) | (b2 << 16) | (b3 << 24))
                        : ((b0 << 24) | (b1 << 16) | (b2 << 8) | b3);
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
