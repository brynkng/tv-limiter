package dev.tvlimiter.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.widget.ImageView
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import dev.tvlimiter.R

/** QR codes for links a TV can't open itself: the donation page and TubeGuard sign-in. */
internal object Qr {
    /** A square code [size] pixels across, dark on light so phone cameras read it. */
    fun bitmap(context: Context, text: String, size: Int): Bitmap {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 0))
        val dark = context.color(R.color.bg)
        val light = context.color(R.color.text)
        val pixels = IntArray(size * size) { i -> if (matrix[i % size, i / size]) dark else light }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }

    /** The code on a light rounded card, about [sizeDp] across plus its padding, as the donate screen shows it. */
    fun view(context: Context, text: String, sizeDp: Int = 280): ImageView {
        val size = context.dp(sizeDp)
        return ImageView(context).apply {
            setImageDrawable(BitmapDrawable(context.resources, bitmap(context, text, size)).apply { setFilterBitmap(false) })
            background = context.rounded(R.color.text, radiusDp = 16)
            setPadding(context.dp(12), context.dp(12), context.dp(12), context.dp(12))
        }
    }

    /** Layout size for [view]: the code plus its padding. */
    fun outerSize(context: Context, sizeDp: Int = 280): Int = context.dp(sizeDp) + context.dp(24)
}
