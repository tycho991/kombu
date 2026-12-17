package io.github.tycho991.kombu.tags

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import java.io.File
import java.security.MessageDigest

/** Pixels per module of the shared image, so that a printed code stays sharp. */
private const val SCALE = 16

/** The height of the name below the code, in modules. */
private const val NAME_MODULES = 6

/** The text size of the name, in modules. */
private const val TEXT_MODULES = 3f

/** PNG is lossless; the quality is ignored but must be given. */
private const val PNG_QUALITY = 100

/** The bytes of the link's hash in the file name: enough to tell the tags of a household apart. */
private const val KEY_BYTES = 8

/** The folder in the cache that the file provider shares (res/xml/tag_paths.xml). */
private const val FOLDER = "tags"

/**
 * The QR code of [link] with [name] below it, as the image that is shared for printing (spec chore-tags, "QR code of
 * a tag"): only the code and the name, black on white.
 */
fun qrImage(link: String, name: String): Bitmap {
    // The sheet offers the image only for a link that fits a code (design D4 of tag-scan-keeps-screens).
    val modules = checkNotNull(QrCodes.modules(link)) { "The link is too long for a QR code" }
    val side = QrCodes.side(modules, SCALE)
    val bitmap = createBitmap(side, side + NAME_MODULES * SCALE)
    bitmap.eraseColor(Color.WHITE)
    bitmap.setPixels(QrCodes.pixels(modules, SCALE), 0, side, 0, 0, side, side)
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = TEXT_MODULES * SCALE
        textAlign = Paint.Align.CENTER
    }
    val shown = TextUtils.ellipsize(name, paint, (side - 2 * QrCodes.QUIET * SCALE).toFloat(), TextUtils.TruncateAt.END)
    Canvas(bitmap).drawText(shown.toString(), side / 2f, side + TEXT_MODULES * SCALE, paint)
    return bitmap
}

/**
 * Writes [image], the code of [link], as a PNG to the cache and returns its address for other apps. Each link gets a
 * file of its own, so that an app that reads a shared image later never gets the code of another tag. Runs off the
 * main thread; throws an [java.io.IOException] when the file cannot be written.
 */
fun storeForSharing(context: Context, link: String, image: Bitmap): Uri {
    val folder = File(context.cacheDir, FOLDER).apply { mkdirs() }
    val file = File(folder, "kombu-tag-${fileKey(link)}.png")
    file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
    return FileProvider.getUriForFile(context, "${context.packageName}.tags", file)
}

/** A short key of [link] that is safe in a file name. */
internal fun fileKey(link: String): String = MessageDigest.getInstance("SHA-256")
    .digest(link.toByteArray(Charsets.UTF_8))
    .take(KEY_BYTES)
    .joinToString("") { "%02x".format(it) }

/** The share sheet for the PNG at [uri]: the image only, with no text (spec chore-tags, "QR code of a tag"). */
fun shareImage(uri: Uri): Intent {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return Intent.createChooser(send, null)
}
