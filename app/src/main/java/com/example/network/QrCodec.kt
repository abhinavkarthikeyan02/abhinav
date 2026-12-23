package com.example.network

import android.graphics.Bitmap
import android.graphics.Color
import com.example.data.model.AppResult
import com.example.data.model.NexusQrPayload
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.json.JSONObject

/**
 * 100% on-device QR encoding & decoding powered by pure-Java ZXing core.
 * No Google Play Services, no ML Kit downloads, no internet required.
 */
object QrCodec {
    private const val PAYLOAD_VERSION = 1

    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true,
            ),
        )
    }

    fun encodePayload(payload: NexusQrPayload): String {
        return JSONObject().apply {
            put("v", PAYLOAD_VERSION)
            put("m", payload.mode.name)
            put("max", payload.maxStudents)
            put("s", payload.ssid)
            put("p", payload.password)
            put("h", payload.host)
            put("port", payload.port)
            put("t", payload.token)
            put("title", payload.testTitle)
        }.toString()
    }

    fun decodePayload(rawJson: String, allowLoopback: Boolean = false): AppResult<NexusQrPayload> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return AppResult.Error("QR payload is empty.")
        }
        return try {
            val obj = JSONObject(trimmed)
            val version = obj.optInt("v", 0)
            if (version != PAYLOAD_VERSION) {
                return AppResult.Error("Unsupported Nexus QR format (v$version).")
            }
            val mode = com.example.data.model.HostingMode.fromName(obj.optString("m", "HOTSPOT"))
            val maxStudents = obj.optInt("max", NexusQrPayload.DEFAULT_MAX_STUDENTS).coerceIn(1, 200)
            val ssid = obj.optString("s", "").trim()
            val password = obj.optString("p", "")
            val host = obj.optString("h", "").trim()
            val port = obj.optInt("port", -1)
            val token = obj.optString("t", "").trim()
            val title = obj.optString("title", "Hosted Test").trim()

            if (mode == com.example.data.model.HostingMode.HOTSPOT && ssid.isEmpty()) {
                return AppResult.Error("QR code is missing the hotspot SSID.")
            }
            if (!NetworkUtils.isPrivateLanIp(host, allowLoopback = allowLoopback)) {
                return AppResult.Error("QR host address '$host' is not a valid private local network IP.")
            }
            if (port !in 1024..65535) {
                return AppResult.Error("QR code contains an invalid server port.")
            }
            if (token.length < 6) {
                return AppResult.Error("QR code is missing a valid test session token.")
            }
            AppResult.Success(
                NexusQrPayload(
                    version = version,
                    ssid = ssid,
                    password = password,
                    host = host,
                    port = port,
                    token = token,
                    testTitle = title.ifBlank { "Hosted Test" },
                    mode = mode,
                    maxStudents = maxStudents,
                ),
            )
        } catch (_: Exception) {
            AppResult.Error("This QR code is not a valid Nexus exam session.")
        }
    }

    fun generateQrBitmap(content: String, sizePx: Int = 640): Bitmap {
        val safeSize = sizePx.coerceIn(192, 1280)
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, safeSize, safeSize, hints)
        val pixels = IntArray(safeSize * safeSize)
        for (y in 0 until safeSize) {
            val rowOffset = y * safeSize
            for (x in 0 until safeSize) {
                pixels[rowOffset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, safeSize, 0, 0, safeSize, safeSize)
        }
    }

    /**
     * Decodes a QR code directly from CameraX Y-plane grayscale luminance bytes.
     */
    fun decodeYuvFrame(
        yPlaneBytes: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
    ): String? {
        if (width <= 0 || height <= 0 || yPlaneBytes.isEmpty()) return null
        val normalizedBytes = if (rowStride == width) {
            yPlaneBytes
        } else {
            ByteArray(width * height).also { out ->
                for (row in 0 until height) {
                    val srcOffset = row * rowStride
                    val copyLen = minOf(width, yPlaneBytes.size - srcOffset)
                    if (copyLen > 0) {
                        System.arraycopy(yPlaneBytes, srcOffset, out, row * width, copyLen)
                    }
                }
            }
        }
        val source = PlanarYUVLuminanceSource(
            normalizedBytes,
            width,
            height,
            0,
            0,
            width,
            height,
            false,
        )
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        return try {
            reader.decodeWithState(bitmap).text
        } catch (_: NotFoundException) {
            null
        } catch (_: Exception) {
            null
        } finally {
            reader.reset()
        }
    }
}
