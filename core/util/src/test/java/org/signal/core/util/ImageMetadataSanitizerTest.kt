package org.signal.core.util

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.Deflater

class ImageMetadataSanitizerTest {

  @Test
  fun `JPEG ICC_PROFILE APP2 segment is removed`() {
    val jpeg = buildJpegWithIcc()
    assertTrue(ImageMetadataSanitizer.jpegContainsIccProfile(jpeg))

    val sanitized = ImageMetadataSanitizer.stripOsIdentifyingMetadata(jpeg, "image/jpeg")
    assertFalse(ImageMetadataSanitizer.jpegContainsIccProfile(sanitized))
    assertTrue(sanitized[0] == 0xFF.toByte() && sanitized[1] == 0xD8.toByte())
    assertTrue(sanitized.decodeToString().contains("scan-payload"))
  }

  @Test
  fun `PNG iCCP chunk is removed`() {
    val png = buildPngWithIccp()
    assertTrue(ImageMetadataSanitizer.pngContainsIccp(png))

    val sanitized = ImageMetadataSanitizer.stripOsIdentifyingMetadata(png, "image/png")
    assertFalse(ImageMetadataSanitizer.pngContainsIccp(sanitized))
    assertTrue(sanitized.copyOfRange(0, 8).contentEquals(PNG_SIGNATURE))
  }

  @Test
  fun `clean JPEG is unchanged`() {
    val jpeg = buildJpegWithoutIcc()
    val sanitized = ImageMetadataSanitizer.stripOsIdentifyingMetadata(jpeg, "image/jpeg")
    assertArrayEquals(jpeg, sanitized)
    assertArrayEquals(jpeg, ImageMetadataSanitizer.stripPrivacyMetadata(jpeg, "image/jpeg"))
  }

  @Test
  fun `JPEG EXIF GPS and comment are removed and orientation is kept`() {
    val jpeg = buildJpegWithExifGpsAndIcc()
    val privacy = ImageMetadataSanitizer.stripPrivacyMetadata(jpeg, "image/jpeg")

    assertFalse(privacy.decodeToString().contains("GPSLatitude"))
    assertFalse(privacy.decodeToString().contains("comment-secret"))
    assertTrue(privacy.decodeToString().contains("scan-payload"))
    assertTrue(ImageMetadataSanitizer.jpegContainsIccProfile(privacy))
    assertTrue(containsOrientation(privacy, 6))

    val both = ImageMetadataSanitizer.stripOsIdentifyingMetadata(privacy, "image/jpeg")
    assertFalse(ImageMetadataSanitizer.jpegContainsIccProfile(both))
    assertTrue(both.decodeToString().contains("scan-payload"))
    assertFalse(both.decodeToString().contains("GPSLatitude"))
  }

  @Test
  fun `PNG text metadata is removed and ICC strip still removes iCCP`() {
    val png = buildPngWithTextAndIccp()
    val privacy = ImageMetadataSanitizer.stripPrivacyMetadata(png, "image/png")
    assertFalse(privacy.decodeToString().contains("GPSLatitude"))
    assertTrue(ImageMetadataSanitizer.pngContainsIccp(privacy))

    val both = ImageMetadataSanitizer.stripOsIdentifyingMetadata(privacy, "image/png")
    assertFalse(ImageMetadataSanitizer.pngContainsIccp(both))
    assertTrue(both.decodeToString().contains("IDAT") || both.size > PNG_SIGNATURE.size)
  }

  @Test
  fun `WebP EXIF chunk is removed`() {
    val webp = buildWebpWithExif()
    assertTrue(webp.decodeToString().contains("GPSLatitude"))
    val privacy = ImageMetadataSanitizer.stripPrivacyMetadata(webp, "image/webp")
    assertFalse(privacy.decodeToString().contains("GPSLatitude"))
    assertTrue(privacy.decodeToString().contains("image-bytes"))
    assertTrue(privacy.size >= 21)
    assertEquals(0, privacy[20].toInt() and 0x08)
  }

  @Test
  fun `GIF comment is removed and the image block stays`() {
    val gif = buildGifWithComment()
    val privacy = ImageMetadataSanitizer.stripPrivacyMetadata(gif, "image/gif")
    assertFalse(privacy.decodeToString().contains("GPSLatitude"))
    assertTrue(privacy.any { it == 0x2C.toByte() })
    assertEquals(0x3B.toByte(), privacy.last())
  }

  companion object {
    private val PNG_SIGNATURE = byteArrayOf(
      0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )

    private fun buildJpegWithIcc(): ByteArray {
      val out = ByteArrayOutputStream()
      out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte())) // SOI

      val iccPayload = "ICC_PROFILE".toByteArray() + byteArrayOf(0x00, 0x01, 0x01) + "Google Inc.".toByteArray()
      writeJpegSegment(out, 0xE2, iccPayload)

      writeJpegSegment(out, 0xE0, "JFIF".toByteArray() + byteArrayOf(0, 1, 1, 0, 0, 1, 0, 1, 0, 0))

      // SOS + fake entropy
      out.write(byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0x00, 0x02))
      out.write("scan-payload".toByteArray())
      out.write(byteArrayOf(0xFF.toByte(), 0xD9.toByte()))
      return out.toByteArray()
    }

    private fun containsOrientation(jpeg: ByteArray, orientation: Int): Boolean {
      val marker = byteArrayOf(0x12, 0x01, 0x03, 0x00, 0x01, 0x00, 0x00, 0x00, orientation.toByte())
      for (i in 0..jpeg.size - marker.size) {
        if (jpeg.copyOfRange(i, i + marker.size).contentEquals(marker)) {
          return true
        }
      }
      return false
    }

    private fun buildJpegWithExifGpsAndIcc(): ByteArray {
      val out = ByteArrayOutputStream()
      out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
      val exif = byteArrayOf(
        'E'.code.toByte(), 'x'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), 0, 0,
        'I'.code.toByte(), 'I'.code.toByte(), 0x2A, 0,
        8, 0, 0, 0,
        1, 0,
        0x12, 0x01,
        0x03, 0,
        1, 0, 0, 0,
        6, 0, 0, 0,
        0, 0, 0, 0
      ) + "GPSLatitude".toByteArray()
      writeJpegSegment(out, 0xE1, exif)
      writeJpegSegment(out, 0xE2, "ICC_PROFILE".toByteArray() + byteArrayOf(0, 1, 1) + "Google Inc.".toByteArray())
      writeJpegSegment(out, 0xFE, "comment-secret".toByteArray())
      out.write(byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0x00, 0x02))
      out.write("scan-payload".toByteArray())
      out.write(byteArrayOf(0xFF.toByte(), 0xD9.toByte()))
      return out.toByteArray()
    }

    private fun buildJpegWithoutIcc(): ByteArray {
      val out = ByteArrayOutputStream()
      out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
      writeJpegSegment(out, 0xE0, "JFIF".toByteArray() + byteArrayOf(0, 1, 1, 0, 0, 1, 0, 1, 0, 0))
      out.write(byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0x00, 0x02))
      out.write("scan-payload".toByteArray())
      out.write(byteArrayOf(0xFF.toByte(), 0xD9.toByte()))
      return out.toByteArray()
    }

    private fun writeJpegSegment(out: ByteArrayOutputStream, marker: Int, payload: ByteArray) {
      out.write(0xFF)
      out.write(marker)
      val length = payload.size + 2
      out.write((length shr 8) and 0xFF)
      out.write(length and 0xFF)
      out.write(payload)
    }

    private fun buildPngWithIccp(): ByteArray {
      val out = ByteArrayOutputStream()
      out.write(PNG_SIGNATURE)

      // IHDR: 1x1 grayscale
      val ihdr = ByteBuffer.allocate(13).order(ByteOrder.BIG_ENDIAN)
        .putInt(1).putInt(1)
        .put(8).put(0).put(0).put(0).put(0)
        .array()
      writePngChunk(out, "IHDR", ihdr)

      val compressedProfile = deflate("OEM-OS-PROFILE".toByteArray())
      // profile name (null-terminated) + compression method 0 + zlib profile
      val iccp = "Google Inc.".toByteArray() + byteArrayOf(0, 0) + compressedProfile
      writePngChunk(out, "iCCP", iccp)

      val text = "Comment".toByteArray() + byteArrayOf(0) + "GPSLatitude".toByteArray()
      writePngChunk(out, "tEXt", text)

      writePngChunk(out, "IDAT", deflate(byteArrayOf(0x00, 0x00)))
      writePngChunk(out, "IEND", ByteArray(0))
      return out.toByteArray()
    }

    private fun writePngChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
      val typeBytes = type.toByteArray(Charsets.US_ASCII)
      val len = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(data.size).array()
      out.write(len)
      out.write(typeBytes)
      out.write(data)
      val crc = CRC32()
      crc.update(typeBytes)
      crc.update(data)
      out.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(crc.value.toInt()).array())
    }

    private fun buildPngWithTextAndIccp(): ByteArray = buildPngWithIccp()

    private fun buildWebpWithExif(): ByteArray {
      val vp8x = ByteArray(10)
      vp8x[0] = 0x28 // EXIF (0x08) and ICC (0x20)
      val exif = "GPSLatitude".toByteArray()
      val image = "image-bytes".toByteArray()
      val icc = "Google Inc.".toByteArray()
      val body = webpChunk("VP8X", vp8x) + webpChunk("EXIF", exif) + webpChunk("ICCP", icc) + webpChunk("VP8 ", image)
      val out = ByteArrayOutputStream()
      out.write("RIFF".toByteArray())
      out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(4 + body.size).array())
      out.write("WEBP".toByteArray())
      out.write(body)
      return out.toByteArray()
    }

    private fun webpChunk(type: String, data: ByteArray): ByteArray {
      val out = ByteArrayOutputStream()
      out.write(type.toByteArray(Charsets.US_ASCII))
      out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(data.size).array())
      out.write(data)
      if (data.size and 1 == 1) {
        out.write(0)
      }
      return out.toByteArray()
    }

    private fun buildGifWithComment(): ByteArray {
      val out = ByteArrayOutputStream()
      out.write("GIF89a".toByteArray())
      out.write(byteArrayOf(1, 0, 1, 0, 0, 0, 0))
      val comment = "GPSLatitude".toByteArray()
      out.write(0x21)
      out.write(0xFE)
      out.write(comment.size)
      out.write(comment)
      out.write(0)
      out.write(0x2C)
      out.write(byteArrayOf(0, 0, 0, 0, 1, 0, 1, 0, 0))
      out.write(2)
      out.write(1)
      out.write(0)
      out.write(0)
      out.write(0x3B)
      return out.toByteArray()
    }

    private fun deflate(data: ByteArray): ByteArray {
      val deflater = Deflater()
      deflater.setInput(data)
      deflater.finish()
      val buf = ByteArray(256)
      val out = ByteArrayOutputStream()
      while (!deflater.finished()) {
        val n = deflater.deflate(buf)
        out.write(buf, 0, n)
      }
      deflater.end()
      return out.toByteArray()
    }
  }
}
