package com.music.hellomusic.data.listentogether

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/** Camera luma and gallery RGB both pass through the same local, QR-only reader. */
internal object PartyQrDecoder {
    private val hints = mapOf(DecodeHintType.TRY_HARDER to true)

    fun read(source: LuminanceSource): String? = try {
        QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), hints).text
    } catch (_: ReaderException) {
        null // No complete QR in this frame.
    }
}
