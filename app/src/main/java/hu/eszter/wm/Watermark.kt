package hu.eszter.wm

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object Watermark {

    /** A vízjel fix színe: #F5F2E9 */
    const val COLOR_RGB = 0xF5F2E9

    /** Mappa a Galériában: Képek / WM */
    val OUTPUT_DIR: String = Environment.DIRECTORY_PICTURES + "/WM"

    /** Ennél nagyobb képeket (megapixel) arányosan kicsinyít, hogy ne fogyjon el a memória. */
    private const val MAX_PIXELS = 50_000_000L

    // ---------------------------------------------------------------- betöltés

    fun decode(cr: ContentResolver, uri: Uri, maxSide: Int? = null): Bitmap {
        val source = ImageDecoder.createSource(cr, uri)
        val bmp = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = true
            val w = info.size.width
            val h = info.size.height
            var scale = 1.0
            if (maxSide != null) scale = min(1.0, maxSide.toDouble() / max(w, h))
            val pixels = w.toLong() * h
            if (pixels * scale * scale > MAX_PIXELS) scale = sqrt(MAX_PIXELS.toDouble() / pixels)
            if (scale < 1.0) {
                decoder.setTargetSize(
                    max(1, (w * scale).roundToInt()),
                    max(1, (h * scale).roundToInt())
                )
            }
        }
        return if (bmp.config == Bitmap.Config.ARGB_8888 && bmp.isMutable) bmp
        else bmp.copy(Bitmap.Config.ARGB_8888, true)
    }

    // ---------------------------------------------------------------- logó

    /**
     * A logót egyszínűre (#F5F2E9) festi, és levágja a körülötte lévő üres részt.
     * - Átlátszó hátterű logó (PNG): az alakja marad, csak a színe változik.
     * - Nem átlátszó logó (pl. JPG fehér háttéren): a háttértől eltérő részekből
     *   lesz a vízjel, a háttér eltűnik.
     */
    fun tintLogo(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)

        val transparentCount = px.count { (it ushr 24) < 250 }
        val hasTransparency = transparentCount > px.size / 100

        // Háttér fényessége a négy sarokból (csak nem átlátszó logónál kell)
        val bgLum = if (hasTransparency) 0.0 else {
            val corners = intArrayOf(px[0], px[w - 1], px[(h - 1) * w], px[h * w - 1])
            corners.map { lum(it) }.average()
        }
        val range = max(bgLum, 255.0 - bgLum).coerceAtLeast(1.0)

        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val c = px[row + x]
                var a = if (hasTransparency) {
                    c ushr 24
                } else {
                    (abs(lum(c) - bgLum) / range * 255.0).roundToInt().coerceIn(0, 255)
                }
                if (a < 12) a = 0
                px[row + x] = (a shl 24) or COLOR_RGB
                if (a > 0) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        val full = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        if (maxX < 0) return full
        return Bitmap.createBitmap(full, minX, minY, maxX - minX + 1, maxY - minY + 1)
    }

    private fun lum(c: Int): Double {
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        return 0.299 * r + 0.587 * g + 0.114 * b
    }

    // ---------------------------------------------------------------- rárajzolás

    /**
     * A logót a kép közepére rajzolja, áttetszően.
     * [percent] = a logó szélessége a kép szélességének hány százaléka.
     * [opacity] = mennyire látszik a logó (10–100%).
     */
    fun stamp(base: Bitmap, logo: Bitmap, percent: Int, opacity: Int) {
        val margin = min(base.width, base.height) * 0.03f
        var lw = base.width * percent / 100f
        var lh = lw * logo.height / logo.width

        val maxW = base.width - 2 * margin
        val maxH = base.height - 2 * margin
        if (lw > maxW) { lw = maxW; lh = lw * logo.height / logo.width }
        if (lh > maxH) { lh = maxH; lw = lh * logo.width / logo.height }

        val left = (base.width - lw) / 2f
        val top = (base.height - lh) / 2f

        val scaled = downscaleForTarget(logo, lw.roundToInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (opacity.coerceIn(0, 100) * 255 / 100)
        }
        Canvas(base).drawBitmap(scaled, null, RectF(left, top, left + lw, top + lh), paint)
        if (scaled !== logo) scaled.recycle()
    }

    /** Fokozatos felezés, hogy erős kicsinyítésnél se legyen recés a logó széle. */
    private fun downscaleForTarget(logo: Bitmap, targetW: Int): Bitmap {
        var cur = logo
        while (cur.width / 2 >= targetW && cur.width > 2) {
            val next = Bitmap.createScaledBitmap(cur, cur.width / 2, max(1, cur.height / 2), true)
            if (cur !== logo) cur.recycle()
            cur = next
        }
        return cur
    }

    // ---------------------------------------------------------------- mentés

    /** Feldolgoz egy képet és elmenti a Galériába. Visszaadja az új fájl nevét. */
    fun processAndSave(context: Context, src: Uri, logo: Bitmap, percent: Int, opacity: Int): String {
        val cr = context.contentResolver

        var displayName = "kep.jpg"
        var srcMime: String? = null
        try {
            cr.query(
                src,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.let { displayName = it }
                    srcMime = c.getString(1)
                }
            }
        } catch (_: Exception) { }
        if (srcMime == null) srcMime = cr.getType(src)

        var dateTaken: Long? = null
        try {
            cr.query(src, arrayOf(MediaStore.Images.Media.DATE_TAKEN), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) dateTaken = c.getLong(0)
            }
        } catch (_: Exception) { }

        val asPng = srcMime == "image/png" || srcMime == "image/webp" || srcMime == "image/gif"
        val baseName = displayName.substringBeforeLast('.', displayName)
        val outName = "${baseName}_WM." + if (asPng) "png" else "jpg"
        val outMime = if (asPng) "image/png" else "image/jpeg"

        val bmp = decode(cr, src)
        try {
            stamp(bmp, logo, percent, opacity)

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, outName)
                put(MediaStore.MediaColumns.MIME_TYPE, outMime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, OUTPUT_DIR)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
                dateTaken?.let { put(MediaStore.Images.Media.DATE_TAKEN, it) }
            }
            val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val out = cr.insert(collection, values) ?: error("Nem sikerült létrehozni a fájlt")

            try {
                cr.openOutputStream(out)?.use { os ->
                    val ok = if (asPng) bmp.compress(Bitmap.CompressFormat.PNG, 100, os)
                    else bmp.compress(Bitmap.CompressFormat.JPEG, 95, os)
                    if (!ok) error("Nem sikerült menteni")
                } ?: error("Nem sikerült megnyitni a fájlt")

                if (!asPng) copyExif(cr, src, out)

                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                cr.update(out, values, null, null)
            } catch (e: Exception) {
                cr.delete(out, null, null)
                throw e
            }
        } finally {
            bmp.recycle()
        }
        return outName
    }

    /** Átmásolja a fontosabb adatokat (dátum, gép), hogy a Galériában jó helyen legyen a kép. */
    private fun copyExif(cr: ContentResolver, src: Uri, dst: Uri) {
        try {
            val srcExif = cr.openInputStream(src)?.use { ExifInterface(it) } ?: return
            cr.openFileDescriptor(dst, "rw")?.use { pfd ->
                val dstExif = ExifInterface(pfd.fileDescriptor)
                val tags = listOf(
                    ExifInterface.TAG_DATETIME,
                    ExifInterface.TAG_DATETIME_ORIGINAL,
                    ExifInterface.TAG_DATETIME_DIGITIZED,
                    ExifInterface.TAG_OFFSET_TIME,
                    ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
                    ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
                    ExifInterface.TAG_MAKE,
                    ExifInterface.TAG_MODEL,
                    ExifInterface.TAG_ARTIST,
                    ExifInterface.TAG_COPYRIGHT
                )
                var changed = false
                for (t in tags) {
                    srcExif.getAttribute(t)?.let { dstExif.setAttribute(t, it); changed = true }
                }
                // A kép már helyesen el van forgatva
                dstExif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
                if (changed) dstExif.saveAttributes()
            }
        } catch (_: Exception) {
            // EXIF nélkül is jó a kép
        }
    }
}
