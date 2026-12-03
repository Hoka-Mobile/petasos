package org.signal.core.util

import org.junit.Assert.assertArrayEquals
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
