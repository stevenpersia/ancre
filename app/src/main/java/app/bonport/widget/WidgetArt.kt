package app.bonport.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.layout.ContentScale
import androidx.glance.layout.height
import androidx.glance.layout.width
import app.bonport.R
import kotlin.math.ceil
import kotlin.math.max

/**
 * Ce que Glance ne sait pas dessiner seul : la police de l'app (Space Grotesk)
 * et l'anneau de batterie autour de l'initiale. On les dessine en petites images.
 */
internal object Art {
    private var medium: Typeface? = null
    private var bold: Typeface? = null

    private fun font(ctx: Context, isBold: Boolean): Typeface {
        val cached = if (isBold) bold else medium
        if (cached != null) return cached
        val tf = runCatching {
            ResourcesCompat.getFont(ctx, if (isBold) R.font.space_grotesk_bold else R.font.space_grotesk_medium)
        }.getOrNull() ?: Typeface.create("sans-serif-medium", Typeface.NORMAL)
        if (isBold) bold = tf else medium = tf
        return tf
    }

    private fun density(ctx: Context) = ctx.resources.displayMetrics.density
    private fun fontScale(ctx: Context) = ctx.resources.configuration.fontScale.coerceIn(0.85f, 1.3f)

    /** Un texte en Space Grotesk, coupé avec « … » s'il ne tient pas dans [maxWidthDp]. */
    fun text(
        ctx: Context, text: String, sizeSp: Float, color: Int, maxWidthDp: Float,
        maxLines: Int = 1, isBold: Boolean = false, alignCenter: Boolean = false,
    ): Bitmap {
        val d = density(ctx)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = font(ctx, isBold)
            textSize = sizeSp * d * fontScale(ctx)
            this.color = color
        }
        val maxPx = max(1, (maxWidthDp * d).toInt())
        val natural = ceil(paint.measureText(text)).toInt()
        val width = minOf(natural, maxPx).coerceAtLeast(1)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(if (alignCenter) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .setLineSpacing(0f, 0.95f)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        var w = 1
        for (i in 0 until layout.lineCount) w = max(w, ceil(layout.getLineWidth(i)).toInt())
        val bmp = Bitmap.createBitmap(if (alignCenter) width else w, max(1, layout.height), Bitmap.Config.ARGB_8888)
        layout.draw(Canvas(bmp))
        return bmp
    }

    /** Fond de l'initiale. */
    sealed interface Fill {
        data class Solid(val color: Int) : Fill
        data object Orange : Fill
    }

    /**
     * L'initiale dans un rond, entourée d'un anneau qui montre la batterie
     * (l'anneau fait le tour complet à 100 %).
     */
    fun ring(
        ctx: Context, sizeDp: Float, percent: Int?, ringColor: Int, trackColor: Int,
        fill: Fill, letter: String, letterColor: Int,
    ): Bitmap {
        val d = density(ctx)
        val px = (sizeDp * d).toInt()
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val stroke = 2.4f * d
        val half = stroke / 2 + 0.5f * d
        val oval = RectF(half, half, px - half, px - half)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND }
        p.color = trackColor
        c.drawOval(oval, p)
        if (percent != null && percent > 0) {
            p.color = ringColor
            c.drawArc(oval, -90f, 360f * percent.coerceAtMost(100) / 100f, false, p)
        }
        val inset = 4.5f * d
        val inner = RectF(inset, inset, px - inset, px - inset)
        val f = Paint(Paint.ANTI_ALIAS_FLAG)
        when (fill) {
            is Fill.Solid -> f.color = fill.color
            Fill.Orange -> f.shader = LinearGradient(
                inner.left, inner.top, inner.right, inner.bottom,
                intArrayOf(0xFFFF8A2B.toInt(), 0xFFFF5E00.toInt(), 0xFFF04800.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
            )
        }
        c.drawOval(inner, f)
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = font(ctx, false)
            textSize = inner.height() * 0.46f
            color = letterColor
            textAlign = Paint.Align.CENTER
        }
        val y = inner.centerY() - (t.descent() + t.ascent()) / 2
        c.drawText(letter, inner.centerX(), y, t)
        return bmp
    }
}

/** Affiche une image dessinée par [Art], à sa taille réelle. */
@Composable
internal fun ArtImage(bmp: Bitmap, description: String?, modifier: GlanceModifier = GlanceModifier) {
    val d = LocalContext.current.resources.displayMetrics.density
    Image(
        ImageProvider(bmp), description,
        modifier.width((bmp.width / d).dp).height((bmp.height / d).dp),
        contentScale = ContentScale.Fit,
    )
}

/** Une icône par lieu, devinée d'après son nom. */
internal object PlaceIcon {
    private enum class Kind { HOME, SCHOOL, WORK, OTHER }

    private fun kind(name: String?): Kind {
        val n = name?.lowercase()?.let { java.text.Normalizer.normalize(it, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "") } ?: return Kind.OTHER
        return when {
            listOf("maison", "chez", "home", "appart", "domicile").any { it in n } -> Kind.HOME
            listOf("ecole", "college", "lycee", "creche", "fac", "universite", "nounou", "garderie", "school").any { it in n } -> Kind.SCHOOL
            listOf("travail", "bureau", "boulot", "taf", "job", "work", "usine", "magasin").any { it in n } -> Kind.WORK
            else -> Kind.OTHER
        }
    }

    fun icon(name: String?): Int = when (kind(name)) {
        Kind.HOME -> R.drawable.wi_home
        Kind.SCHOOL -> R.drawable.wi_school
        Kind.WORK -> R.drawable.wi_work
        Kind.OTHER -> R.drawable.wi_pin
    }

    fun mark(name: String?): Int = when (kind(name)) {
        Kind.HOME -> R.drawable.wm_home
        Kind.SCHOOL -> R.drawable.wm_school
        Kind.WORK -> R.drawable.wm_work
        Kind.OTHER -> R.drawable.wm_pin
    }
}
