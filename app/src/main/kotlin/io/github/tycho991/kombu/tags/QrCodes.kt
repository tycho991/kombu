package io.github.tycho991.kombu.tags

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.WriterException
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** The modules of a QR code, [size] by [size], without the quiet zone around it. */
class QrModules internal constructor(val size: Int, private val dark: BooleanArray) {
    /** Whether the module in column [x] and row [y] is dark. */
    operator fun get(x: Int, y: Int): Boolean = dark[y * size + x]
}

/** Draws the links of tags as QR codes with ZXing (design D4 of chores-by-tag). */
object QrCodes {
    /** The quiet zone around the code, in modules, as the QR standard asks for. */
    const val QUIET = 4

    private const val BLACK = 0xFF000000.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()

    /** The modules of the QR code of [link], with error correction level M, or `null` when [link] is too long. */
    fun modules(link: String): QrModules? {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.CHARACTER_SET to Charsets.UTF_8.name(),
            EncodeHintType.MARGIN to 0,
        )
        val matrix = try {
            QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, 0, 0, hints)
        } catch (_: WriterException) {
            return null
        }
        val size = matrix.width
        return QrModules(size, BooleanArray(size * size) { matrix[it % size, it / size] })
    }

    /** The side of the image of [modules] in pixels, with the quiet zone, at [scale] pixels per module. */
    fun side(modules: QrModules, scale: Int): Int = (modules.size + 2 * QUIET) * scale

    /** The ARGB pixels of [modules], row by row, black on white with the quiet zone, at [scale] pixels per module. */
    fun pixels(modules: QrModules, scale: Int): IntArray {
        val side = side(modules, scale)
        return IntArray(side * side) { index ->
            val x = index % side / scale - QUIET
            val y = index / side / scale - QUIET
            val inside = x in 0 until modules.size && y in 0 until modules.size
            if (inside && modules[x, y]) BLACK else WHITE
        }
    }
}
