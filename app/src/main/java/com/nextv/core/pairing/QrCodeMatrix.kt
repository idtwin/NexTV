package com.nextv.core.pairing

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * Generates a pure boolean QR matrix using ZXing core without Android Bitmap dependencies.
 */
object QrCodeMatrix {
    fun encode(content: String): List<List<Boolean>> {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 1,
        )
        val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
        return List(bitMatrix.height) { y ->
            List(bitMatrix.width) { x ->
                bitMatrix.get(x, y)
            }
        }
    }
}
