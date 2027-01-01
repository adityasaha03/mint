package dev.mint.mobile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import kotlinx.coroutines.delay
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Extended Mint design tokens aligned with docs/design/Mint-Palette.png
 * for both Light and Dark themes.
 */
@Immutable
data class MintPalette(
    val dark: Boolean,
    val canvas: Color,
    val surface: Color,
    val raised: Color,
    val inset: Color,
    val text: Color,
    val secondary: Color,
    val divider: Color,
    val outline: Color,
    val primary: Color,
    val pressed: Color,
    val onPrimary: Color,
    val selected: Color,
    val onSelected: Color,
    val income: Color,
    val expense: Color,
    val transfer: Color,
    val pending: Color,
    val savings: Color,
    val error: Color,
    val onError: Color
)

val MintLightPalette = MintPalette(
    dark = false,
    canvas = Color(0xffF5F8F7),
    surface = Color(0xffFFFFFF),
    raised = Color(0xffFFFFFF),
    inset = Color(0xffEDF3F0),
    text = Color(0xff142823),
    secondary = Color(0xff50645D),
    divider = Color(0xffDCE6E1),
    outline = Color(0xff72867D),
    primary = Color(0xff006B50),
    pressed = Color(0xff00533E),
    onPrimary = Color(0xffFFFFFF),
    selected = Color(0xffD5F6E8),
    onSelected = Color(0xff00543F),
    income = Color(0xff176B38),
    expense = Color(0xffB33045),
    transfer = Color(0xff2859AD),
    pending = Color(0xff865100),
    savings = Color(0xff6944AE),
    error = Color(0xffA51D2D),
    onError = Color(0xffFFFFFF)
)

val MintDarkPalette = MintPalette(
    dark = true,
    canvas = Color(0xff101716),
    surface = Color(0xff182220),
    raised = Color(0xff21302D),
    inset = Color(0xff14201D),
    text = Color(0xffF0F7F4),
    secondary = Color(0xffB2C5BE),
    divider = Color(0xff31433E),
    outline = Color(0xff78958B),
    primary = Color(0xff65E6B9),
    pressed = Color(0xff47CCA0),
    onPrimary = Color(0xff073528),
    selected = Color(0xff153E32),
    onSelected = Color(0xffA0F4D6),
    income = Color(0xff91DF92),
    expense = Color(0xffFF94A3),
    transfer = Color(0xff94BFFF),
    pending = Color(0xffFFC36D),
    savings = Color(0xffC7ACFF),
    error = Color(0xffFFA8A9),
    onError = Color(0xff3B1016)
)

val LocalMintPalette = staticCompositionLocalOf { MintLightPalette }
val mint @Composable get() = LocalMintPalette.current

// ---------------------------------------------------------------------------
// Bespoke minimalist stroke vector icons (zero external icon-pack dependency)
// ---------------------------------------------------------------------------

enum class MintGlyph {
    TRANSACTIONS,
    STATISTICS,
    ACCOUNTS,
    MORE,
    PLUS,
    SEARCH,
    CHEVRON_LEFT,
    CHEVRON_RIGHT,
    CHEVRON_DOWN,
    BACK,
    CLOSE,
    CHECK,
    EYE,
    EYE_OFF,
    CALENDAR,
    CLOCK,
    LOCK,
    BOOKMARK,
    BOOKMARK_FILLED,
    SLIDERS,
    EXPORT,
    WALLET,
    BANK,
    CARD,
    PHONE,
    LAPTOP,
    SMS,
    REPEAT,
    TAG,
    SHIELD,
    SELECT,
    SWAP,
    BELL,
    SPARK
}

@Composable
fun MintIcon(
    glyph: MintGlyph,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color = LocalContentColor.current,
    contentDescription: String? = null
) {
    val sem = if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
    Canvas(modifier.size(size).then(sem)) {
        val w = this.size.width
        val h = this.size.height
        val strokeWidth = (w * 0.088f).coerceAtLeast(1.5.dp.toPx())
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawMintGlyph(glyph, tint, w, h, stroke, strokeWidth)
    }
}

private fun DrawScope.drawMintGlyph(
    glyph: MintGlyph,
    tint: Color,
    w: Float,
    h: Float,
    stroke: Stroke,
    sw: Float
) {
    when (glyph) {
        MintGlyph.TRANSACTIONS -> {
            val y1 = h * 0.28f; val y2 = h * 0.50f; val y3 = h * 0.72f
            drawCircle(tint, sw * 0.75f, Offset(w * 0.20f, y1))
            drawLine(tint, Offset(w * 0.36f, y1), Offset(w * 0.84f, y1), sw, StrokeCap.Round)
            drawCircle(tint, sw * 0.75f, Offset(w * 0.20f, y2))
            drawLine(tint, Offset(w * 0.36f, y2), Offset(w * 0.84f, y2), sw, StrokeCap.Round)
            drawCircle(tint, sw * 0.75f, Offset(w * 0.20f, y3))
            drawLine(tint, Offset(w * 0.36f, y3), Offset(w * 0.68f, y3), sw, StrokeCap.Round)
        }
        MintGlyph.STATISTICS -> {
            val base = h * 0.82f
            drawLine(tint, Offset(w * 0.16f, base), Offset(w * 0.84f, base), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.28f, base), Offset(w * 0.28f, h * 0.52f), sw * 1.4f, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.50f, base), Offset(w * 0.50f, h * 0.24f), sw * 1.4f, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.72f, base), Offset(w * 0.72f, h * 0.40f), sw * 1.4f, StrokeCap.Round)
        }
        MintGlyph.ACCOUNTS, MintGlyph.WALLET -> {
            drawRoundRect(tint, Offset(w * 0.14f, h * 0.24f), Size(w * 0.72f, h * 0.52f), CornerRadius(w * 0.14f), style = stroke)
            drawRoundRect(tint, Offset(w * 0.56f, h * 0.42f), Size(w * 0.30f, h * 0.16f), CornerRadius(w * 0.06f), style = stroke)
            drawCircle(tint, sw * 0.65f, Offset(w * 0.66f, h * 0.50f))
        }
        MintGlyph.MORE -> {
            val r = w * 0.13f
            val p1 = w * 0.22f; val p2 = w * 0.56f; val s = w * 0.24f
            drawRoundRect(tint, Offset(p1, p1), Size(s, s), CornerRadius(r * 0.6f), style = stroke)
            drawRoundRect(tint, Offset(p2, p1), Size(s, s), CornerRadius(r * 0.6f), style = stroke)
            drawRoundRect(tint, Offset(p1, p2), Size(s, s), CornerRadius(r * 0.6f), style = stroke)
            drawRoundRect(tint, Offset(p2, p2), Size(s, s), CornerRadius(r * 0.6f), style = stroke)
        }
        MintGlyph.PLUS -> {
            drawLine(tint, Offset(w * 0.50f, h * 0.22f), Offset(w * 0.50f, h * 0.78f), sw * 1.15f, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.22f, h * 0.50f), Offset(w * 0.78f, h * 0.50f), sw * 1.15f, StrokeCap.Round)
        }
        MintGlyph.SEARCH -> {
            val r = w * 0.27f
            val c = Offset(w * 0.45f, h * 0.45f)
            drawCircle(tint, r, c, style = stroke)
            drawLine(tint, Offset(w * 0.65f, h * 0.65f), Offset(w * 0.84f, h * 0.84f), sw, StrokeCap.Round)
        }
        MintGlyph.CHEVRON_LEFT -> {
            val p = Path().apply {
                moveTo(w * 0.62f, h * 0.22f)
                lineTo(w * 0.34f, h * 0.50f)
                lineTo(w * 0.62f, h * 0.78f)
            }
            drawPath(p, tint, style = stroke)
        }
        MintGlyph.CHEVRON_RIGHT -> {
            val p = Path().apply {
                moveTo(w * 0.38f, h * 0.22f)
                lineTo(w * 0.66f, h * 0.50f)
                lineTo(w * 0.38f, h * 0.78f)
            }
            drawPath(p, tint, style = stroke)
        }
        MintGlyph.CHEVRON_DOWN -> {
            val p = Path().apply {
                moveTo(w * 0.24f, h * 0.38f)
                lineTo(w * 0.50f, h * 0.64f)
                lineTo(w * 0.76f, h * 0.38f)
            }
            drawPath(p, tint, style = stroke)
        }
        MintGlyph.BACK -> {
            drawLine(tint, Offset(w * 0.78f, h * 0.50f), Offset(w * 0.24f, h * 0.50f), sw, StrokeCap.Round)
            val p = Path().apply {
                moveTo(w * 0.46f, h * 0.26f)
                lineTo(w * 0.22f, h * 0.50f)
                lineTo(w * 0.46f, h * 0.74f)
            }
            drawPath(p, tint, style = stroke)
        }
        MintGlyph.CLOSE -> {
            drawLine(tint, Offset(w * 0.26f, h * 0.26f), Offset(w * 0.74f, h * 0.74f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.74f, h * 0.26f), Offset(w * 0.26f, h * 0.74f), sw, StrokeCap.Round)
        }
        MintGlyph.CHECK -> {
            val p = Path().apply {
                moveTo(w * 0.22f, h * 0.52f)
                lineTo(w * 0.42f, h * 0.72f)
                lineTo(w * 0.80f, h * 0.30f)
            }
            drawPath(p, tint, style = stroke)
        }
        MintGlyph.EYE -> {
            val p = Path().apply {
                moveTo(w * 0.12f, h * 0.50f)
                quadraticTo(w * 0.50f, h * 0.16f, w * 0.88f, h * 0.50f)
                quadraticTo(w * 0.50f, h * 0.84f, w * 0.12f, h * 0.50f)
            }
            drawPath(p, tint, style = stroke)
            drawCircle(tint, w * 0.13f, Offset(w * 0.50f, h * 0.50f), style = stroke)
        }
        MintGlyph.EYE_OFF -> {
            val p = Path().apply {
                moveTo(w * 0.12f, h * 0.50f)
                quadraticTo(w * 0.50f, h * 0.18f, w * 0.88f, h * 0.50f)
                quadraticTo(w * 0.50f, h * 0.82f, w * 0.12f, h * 0.50f)
            }
            drawPath(p, tint, style = stroke)
            drawLine(tint, Offset(w * 0.20f, h * 0.80f), Offset(w * 0.80f, h * 0.20f), sw, StrokeCap.Round)
        }
        MintGlyph.CALENDAR -> {
            drawRoundRect(tint, Offset(w * 0.16f, h * 0.24f), Size(w * 0.68f, h * 0.60f), CornerRadius(w * 0.12f), style = stroke)
            drawLine(tint, Offset(w * 0.16f, h * 0.44f), Offset(w * 0.84f, h * 0.44f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.34f, h * 0.16f), Offset(w * 0.34f, h * 0.30f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.66f, h * 0.16f), Offset(w * 0.66f, h * 0.30f), sw, StrokeCap.Round)
        }
        MintGlyph.CLOCK -> {
            drawCircle(tint, w * 0.35f, Offset(w * 0.50f, h * 0.50f), style = stroke)
            drawLine(tint, Offset(w * 0.50f, h * 0.30f), Offset(w * 0.50f, h * 0.52f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.50f, h * 0.52f), Offset(w * 0.66f, h * 0.60f), sw, StrokeCap.Round)
        }
        MintGlyph.LOCK -> {
            drawRoundRect(tint, Offset(w * 0.20f, h * 0.44f), Size(w * 0.60f, h * 0.42f), CornerRadius(w * 0.12f), style = stroke)
            val arc = Path().apply {
                moveTo(w * 0.32f, h * 0.44f)
                lineTo(w * 0.32f, h * 0.32f)
                cubicTo(w * 0.32f, h * 0.14f, w * 0.68f, h * 0.14f, w * 0.68f, h * 0.32f)
                lineTo(w * 0.68f, h * 0.44f)
            }
            drawPath(arc, tint, style = stroke)
            drawCircle(tint, sw * 0.7f, Offset(w * 0.50f, h * 0.65f))
        }
        MintGlyph.BOOKMARK, MintGlyph.BOOKMARK_FILLED -> {
            val p = Path().apply {
                moveTo(w * 0.26f, h * 0.18f)
                lineTo(w * 0.74f, h * 0.18f)
                lineTo(w * 0.74f, h * 0.82f)
                lineTo(w * 0.50f, h * 0.64f)
                lineTo(w * 0.26f, h * 0.82f)
                close()
            }
            if (glyph == MintGlyph.BOOKMARK_FILLED) drawPath(p, tint) else drawPath(p, tint, style = stroke)
        }
        MintGlyph.SLIDERS -> {
            drawLine(tint, Offset(w * 0.16f, h * 0.30f), Offset(w * 0.84f, h * 0.30f), sw, StrokeCap.Round)
            drawCircle(tint, sw * 1.4f, Offset(w * 0.36f, h * 0.30f))
            drawLine(tint, Offset(w * 0.16f, h * 0.54f), Offset(w * 0.84f, h * 0.54f), sw, StrokeCap.Round)
            drawCircle(tint, sw * 1.4f, Offset(w * 0.66f, h * 0.54f))
            drawLine(tint, Offset(w * 0.16f, h * 0.78f), Offset(w * 0.84f, h * 0.78f), sw, StrokeCap.Round)
            drawCircle(tint, sw * 1.4f, Offset(w * 0.44f, h * 0.78f))
        }
        MintGlyph.EXPORT -> {
            drawLine(tint, Offset(w * 0.50f, h * 0.64f), Offset(w * 0.50f, h * 0.18f), sw, StrokeCap.Round)
            val arrow = Path().apply {
                moveTo(w * 0.32f, h * 0.36f)
                lineTo(w * 0.50f, h * 0.18f)
                lineTo(w * 0.68f, h * 0.36f)
            }
            drawPath(arrow, tint, style = stroke)
            val tray = Path().apply {
                moveTo(w * 0.20f, h * 0.58f)
                lineTo(w * 0.20f, h * 0.82f)
                lineTo(w * 0.80f, h * 0.82f)
                lineTo(w * 0.80f, h * 0.58f)
            }
            drawPath(tray, tint, style = stroke)
        }
        MintGlyph.BANK -> {
            val roof = Path().apply {
                moveTo(w * 0.14f, h * 0.36f)
                lineTo(w * 0.50f, h * 0.16f)
                lineTo(w * 0.86f, h * 0.36f)
                close()
            }
            drawPath(roof, tint, style = stroke)
            drawLine(tint, Offset(w * 0.26f, h * 0.38f), Offset(w * 0.26f, h * 0.74f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.50f, h * 0.38f), Offset(w * 0.50f, h * 0.74f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.74f, h * 0.38f), Offset(w * 0.74f, h * 0.74f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.14f, h * 0.80f), Offset(w * 0.86f, h * 0.80f), sw, StrokeCap.Round)
        }
        MintGlyph.CARD -> {
            drawRoundRect(tint, Offset(w * 0.14f, h * 0.24f), Size(w * 0.72f, h * 0.52f), CornerRadius(w * 0.12f), style = stroke)
            drawLine(tint, Offset(w * 0.14f, h * 0.42f), Offset(w * 0.86f, h * 0.42f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.26f, h * 0.62f), Offset(w * 0.48f, h * 0.62f), sw, StrokeCap.Round)
        }
        MintGlyph.PHONE -> {
            drawRoundRect(tint, Offset(w * 0.28f, h * 0.14f), Size(w * 0.44f, h * 0.72f), CornerRadius(w * 0.10f), style = stroke)
            drawLine(tint, Offset(w * 0.44f, h * 0.74f), Offset(w * 0.56f, h * 0.74f), sw, StrokeCap.Round)
        }
        MintGlyph.LAPTOP -> {
            drawRoundRect(tint, Offset(w * 0.20f, h * 0.22f), Size(w * 0.60f, h * 0.44f), CornerRadius(w * 0.08f), style = stroke)
            drawLine(tint, Offset(w * 0.12f, h * 0.76f), Offset(w * 0.88f, h * 0.76f), sw, StrokeCap.Round)
        }
        MintGlyph.SMS -> {
            val p = Path().apply {
                moveTo(w * 0.18f, h * 0.22f)
                lineTo(w * 0.82f, h * 0.22f)
                lineTo(w * 0.82f, h * 0.68f)
                lineTo(w * 0.42f, h * 0.68f)
                lineTo(w * 0.24f, h * 0.82f)
                lineTo(w * 0.24f, h * 0.68f)
                lineTo(w * 0.18f, h * 0.68f)
                close()
            }
            drawPath(p, tint, style = stroke)
            drawLine(tint, Offset(w * 0.34f, h * 0.40f), Offset(w * 0.66f, h * 0.40f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.34f, h * 0.52f), Offset(w * 0.56f, h * 0.52f), sw, StrokeCap.Round)
        }
        MintGlyph.REPEAT -> {
            drawLine(tint, Offset(w * 0.24f, h * 0.34f), Offset(w * 0.76f, h * 0.34f), sw, StrokeCap.Round)
            val a1 = Path().apply {
                moveTo(w * 0.62f, h * 0.22f); lineTo(w * 0.76f, h * 0.34f); lineTo(w * 0.62f, h * 0.46f)
            }
            drawPath(a1, tint, style = stroke)
            drawLine(tint, Offset(w * 0.76f, h * 0.66f), Offset(w * 0.24f, h * 0.66f), sw, StrokeCap.Round)
            val a2 = Path().apply {
                moveTo(w * 0.38f, h * 0.54f); lineTo(w * 0.24f, h * 0.66f); lineTo(w * 0.38f, h * 0.78f)
            }
            drawPath(a2, tint, style = stroke)
        }
        MintGlyph.TAG -> {
            val p = Path().apply {
                moveTo(w * 0.18f, h * 0.50f)
                lineTo(w * 0.50f, h * 0.18f)
                lineTo(w * 0.82f, h * 0.18f)
                lineTo(w * 0.82f, h * 0.50f)
                lineTo(w * 0.50f, h * 0.82f)
                close()
            }
            drawPath(p, tint, style = stroke)
            drawCircle(tint, sw * 0.7f, Offset(w * 0.68f, h * 0.32f))
        }
        MintGlyph.SHIELD -> {
            val p = Path().apply {
                moveTo(w * 0.50f, h * 0.14f)
                lineTo(w * 0.82f, h * 0.26f)
                lineTo(w * 0.82f, h * 0.52f)
                quadraticTo(w * 0.82f, h * 0.76f, w * 0.50f, h * 0.86f)
                quadraticTo(w * 0.18f, h * 0.76f, w * 0.18f, h * 0.52f)
                lineTo(w * 0.18f, h * 0.26f)
                close()
            }
            drawPath(p, tint, style = stroke)
        }
        MintGlyph.SELECT -> {
            drawRoundRect(tint, Offset(w * 0.18f, h * 0.18f), Size(w * 0.64f, h * 0.64f), CornerRadius(w * 0.14f), style = stroke)
            val p = Path().apply {
                moveTo(w * 0.34f, h * 0.52f)
                lineTo(w * 0.46f, h * 0.64f)
                lineTo(w * 0.68f, h * 0.38f)
            }
            drawPath(p, tint, style = stroke)
        }
        MintGlyph.SWAP -> {
            drawLine(tint, Offset(w * 0.24f, h * 0.36f), Offset(w * 0.76f, h * 0.36f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.64f, h * 0.24f), Offset(w * 0.76f, h * 0.36f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.76f, h * 0.64f), Offset(w * 0.24f, h * 0.64f), sw, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.36f, h * 0.76f), Offset(w * 0.24f, h * 0.64f), sw, StrokeCap.Round)
        }
        MintGlyph.BELL -> {
            val p = Path().apply {
                moveTo(w * 0.22f, h * 0.68f)
                lineTo(w * 0.78f, h * 0.68f)
                lineTo(w * 0.72f, h * 0.58f)
                lineTo(w * 0.72f, h * 0.44f)
                cubicTo(w * 0.72f, h * 0.20f, w * 0.28f, h * 0.20f, w * 0.28f, h * 0.44f)
                lineTo(w * 0.28f, h * 0.58f)
                close()
            }
            drawPath(p, tint, style = stroke)
            drawLine(tint, Offset(w * 0.42f, h * 0.80f), Offset(w * 0.58f, h * 0.80f), sw, StrokeCap.Round)
        }
        MintGlyph.SPARK -> {
            val p = Path().apply {
                moveTo(w * 0.50f, h * 0.14f)
                quadraticTo(w * 0.52f, h * 0.48f, w * 0.86f, h * 0.50f)
                quadraticTo(w * 0.52f, h * 0.52f, w * 0.50f, h * 0.86f)
                quadraticTo(w * 0.48f, h * 0.52f, w * 0.14f, h * 0.50f)
                quadraticTo(w * 0.48f, h * 0.48f, w * 0.50f, h * 0.14f)
                close()
            }
            drawPath(p, tint, style = stroke)
        }
    }
}

fun accountGlyph(kind: dev.mint.ledger.Kind): MintGlyph = when (kind) {
    dev.mint.ledger.Kind.CASH -> MintGlyph.WALLET
    dev.mint.ledger.Kind.WALLET -> MintGlyph.PHONE
    dev.mint.ledger.Kind.BANK, dev.mint.ledger.Kind.SAVINGS -> MintGlyph.BANK
    dev.mint.ledger.Kind.CARD -> MintGlyph.CARD
    dev.mint.ledger.Kind.DEBT -> MintGlyph.REPEAT
}

// ---------------------------------------------------------------------------
// Core Mint Custom UI Primitives (Replacing Default Android Material 3 Chrome)
// ---------------------------------------------------------------------------

@Composable
fun MintDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(mint.divider))
}

@Composable
fun MintSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        color = mint.secondary,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        modifier = modifier.padding(top = 6.dp, bottom = 2.dp).semantics { heading() }
    )
}

@Composable
fun MintProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = mint.primary,
    trackColor: Color = mint.inset,
    height: Dp = 6.dp
) {
    val fraction = progress.coerceIn(0f, 1f)
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(999.dp))
            .background(trackColor)
    ) {
        if (fraction > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(999.dp))
                    .background(color)
            )
        }
    }
}

@Composable
fun MintBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = mint.selected,
    contentColor: Color = mint.onSelected
) {
    Box(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(containerColor)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = contentColor,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.SemiBold,
            style = amountStyle,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun MintIconTile(
    glyph: MintGlyph,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 19.dp,
    containerColor: Color = mint.inset,
    tint: Color = mint.primary
) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(13.dp))
            .background(containerColor)
            .border(1.dp, mint.divider.copy(alpha = 0.7f), RoundedCornerShape(13.dp)),
        contentAlignment = Alignment.Center
    ) {
        MintIcon(glyph, size = iconSize, tint = tint)
    }
}

@Composable
fun MintIconAction(
    glyph: MintGlyph,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean = false,
    tint: Color = if (active) mint.onSelected else mint.text
) {
    val bg = if (active) mint.selected else mint.surface
    val border = if (active) mint.primary.copy(alpha = 0.35f) else mint.divider
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        color = bg,
        contentColor = tint,
        border = BorderStroke(1.dp, border),
        modifier = modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
            .semantics { this.contentDescription = contentDescription; role = Role.Button }
    ) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            MintIcon(glyph, size = 19.dp, tint = if (enabled) tint else mint.outline)
        }
    }
}

@Composable
fun MintSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    color: Color = mint.primary,
    trackColor: Color = mint.divider
) {
    val transition = rememberInfiniteTransition(label = "mintSpinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "mintSpinnerAngle"
    )
    Canvas(modifier.size(size)) {
        val strokeWidth = (this.size.minDimension * 0.14f).coerceAtLeast(1.6.dp.toPx())
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        val inset = strokeWidth / 2f
        val arcSize = Size(this.size.width - strokeWidth, this.size.height - strokeWidth)
        val topLeft = Offset(inset, inset)
        drawArc(trackColor, 0f, 360f, false, topLeft, arcSize, style = stroke)
        drawArc(color, angle, 240f, false, topLeft, arcSize, style = stroke)
    }
}

/**
 * Delayed, minimal global busy indicator that never flashes on fast local operations (< 280ms)
 * while still giving calm, accessible feedback for longer writes (backups, imports, receipts).
 */
@Composable
fun MintBusyIndicator(
    busy: Boolean,
    modifier: Modifier = Modifier,
    label: String = "Working…"
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(busy) {
        if (busy) {
            delay(280)
            visible = true
        } else {
            visible = false
        }
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(160)),
        exit = fadeOut(tween(120)),
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = mint.surface,
            contentColor = mint.text,
            border = BorderStroke(1.dp, mint.divider),
            shadowElevation = 2.dp,
            modifier = Modifier
                .padding(top = 8.dp)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = label
                }
        ) {
            Row(
                Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MintSpinner(size = 14.dp, color = mint.primary)
                Text(label, color = mint.secondary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

@Composable
fun MintButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    glyph: MintGlyph? = null
) {
    val active = enabled && !loading
    val bg by animateColorAsState(
        if (active) mint.primary else mint.inset,
        animationSpec = tween(150),
        label = "mintBtnBg"
    )
    val fg = if (active) mint.onPrimary else mint.outline
    Surface(
        onClick = onClick,
        enabled = active,
        shape = RoundedCornerShape(26.dp),
        color = bg,
        contentColor = fg,
        border = if (active) null else BorderStroke(1.dp, mint.divider),
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .semantics {
                role = Role.Button
                if (loading) stateDescription = "Loading"
            }
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (loading) {
                MintSpinner(size = 16.dp, color = mint.primary, trackColor = mint.divider)
                Spacer(Modifier.width(8.dp))
            } else if (glyph != null) {
                MintIcon(glyph, size = 18.dp, tint = fg)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun MintTonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    glyph: MintGlyph? = null
) {
    val active = enabled && !loading
    val bg = if (active) mint.selected else mint.inset
    val fg = if (active) mint.onSelected else mint.outline
    Surface(
        onClick = onClick,
        enabled = active,
        shape = RoundedCornerShape(26.dp),
        color = bg,
        contentColor = fg,
        border = BorderStroke(1.dp, if (active) mint.primary.copy(alpha = 0.25f) else mint.divider),
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .semantics {
                role = Role.Button
                if (loading) stateDescription = "Loading"
            }
    ) {
        Row(
            Modifier.padding(horizontal = if (text.isEmpty()) 0.dp else 18.dp, vertical = if (text.isEmpty()) 0.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (loading) {
                MintSpinner(size = 16.dp, color = mint.primary, trackColor = mint.divider)
                if (text.isNotEmpty()) Spacer(Modifier.width(7.dp))
            } else if (glyph != null) {
                MintIcon(glyph, size = 17.dp, tint = fg)
                if (text.isNotEmpty()) Spacer(Modifier.width(7.dp))
            }
            if (text.isNotEmpty()) {
                Text(
                    text = text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun MintOutlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    glyph: MintGlyph? = null
) {
    val fg = when {
        !enabled -> mint.outline
        danger -> mint.error
        else -> mint.text
    }
    val borderColor = when {
        !enabled -> mint.divider
        danger -> mint.error.copy(alpha = 0.45f)
        else -> mint.divider
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(24.dp),
        color = mint.surface,
        contentColor = fg,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .defaultMinSize(minHeight = 46.dp)
            .semantics { role = Role.Button }
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (glyph != null) {
                MintIcon(glyph, size = 16.dp, tint = fg)
                Spacer(Modifier.width(7.dp))
            }
            Text(
                text = text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun MintGhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false
) {
    val fg = when {
        !enabled -> mint.outline
        danger -> mint.error
        else -> mint.primary
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(20.dp),
        color = Color.Transparent,
        contentColor = fg,
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .semantics { role = Role.Button }
    ) {
        Box(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(
                text = text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun MintField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    minLines: Int = 1,
    singleLine: Boolean = minLines == 1,
    placeholder: String = "",
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default
) {
    var revealed by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = label,
            color = mint.secondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(mint.inset)
                .border(1.dp, mint.divider, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = if (singleLine) 13.dp else 12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(placeholder, color = mint.outline, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = singleLine,
                        minLines = minLines,
                        textStyle = TextStyle(
                            color = mint.text,
                            fontSize = 15.sp,
                            lineHeight = 21.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        cursorBrush = SolidColor(mint.primary),
                        visualTransformation = if (password && !revealed) PasswordVisualTransformation() else VisualTransformation.None,
                        keyboardOptions = keyboardOptions,
                        interactionSource = interaction
                    )
                }
                if (password) {
                    Box(
                        Modifier
                            .padding(start = 8.dp)
                            .clip(CircleShape)
                            .clickable { revealed = !revealed }
                            .semantics { contentDescription = if (revealed) "Hide password" else "Show password" }
                            .padding(4.dp)
                    ) {
                        MintIcon(if (revealed) MintGlyph.EYE_OFF else MintGlyph.EYE, size = 18.dp, tint = mint.secondary)
                    }
                }
            }
        }
    }
}

@Composable
fun MintSegmentControl(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    showCheckmark: Boolean = false
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(mint.inset)
            .border(1.dp, mint.divider, RoundedCornerShape(26.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        labels.forEachIndexed { i, title ->
            val chosen = i == selectedIndex
            val bg by animateColorAsState(if (chosen) mint.selected else Color.Transparent, tween(150), label = "segBg")
            val fg by animateColorAsState(if (chosen) mint.onSelected else mint.secondary, tween(150), label = "segFg")
            Box(
                Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(bg)
                    .then(if (chosen) Modifier.border(1.dp, mint.primary.copy(alpha = 0.28f), RoundedCornerShape(22.dp)) else Modifier)
                    .clickable { onSelect(i) }
                    .semantics {
                        selected = chosen
                        role = Role.Tab
                        contentDescription = title
                    }
                    .padding(horizontal = 6.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (showCheckmark && chosen) {
                        MintIcon(MintGlyph.CHECK, size = 14.dp, tint = fg)
                    }
                    Text(
                        text = title,
                        color = fg,
                        fontSize = 13.sp,
                        fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun MintTabBar(
    tabs: List<String>,
    selectedTab: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            tabs.forEach { title ->
                val chosen = title == selectedTab
                Column(
                    Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .clickable { onSelect(title) }
                        .semantics { selected = chosen; role = Role.Tab }
                        .width(IntrinsicSize.Max),
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Text(
                        text = title,
                        color = if (chosen) mint.primary else mint.secondary,
                        fontSize = 14.sp,
                        fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                            .background(if (chosen) mint.primary else Color.Transparent)
                    )
                }
            }
        }
        MintDivider()
    }
}

@Composable
fun MintCheckRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val boxBg by animateColorAsState(if (checked) mint.primary else mint.inset, tween(140), label = "chkBg")
    val boxBorder by animateColorAsState(if (checked) mint.primary else mint.outline, tween(140), label = "chkBdr")
    Row(
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
            .padding(vertical = 8.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(boxBg)
                .border(1.5.dp, boxBorder, RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (checked) MintIcon(MintGlyph.CHECK, size = 14.dp, tint = mint.onPrimary)
        }
        Text(
            text = label,
            color = mint.text,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            modifier = Modifier.padding(start = 12.dp).weight(1f)
        )
    }
}

@Composable
fun MintListRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: String? = null,
    badge: String? = null,
    glyph: MintGlyph? = null,
    showChevron: Boolean = true
) {
    Row(
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (glyph != null) {
            MintIconTile(glyph, size = 34.dp, iconSize = 17.dp)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                color = mint.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = mint.secondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!badge.isNullOrBlank()) {
            MintBadge(badge)
            if (showChevron) Spacer(Modifier.width(6.dp))
        } else if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                color = mint.secondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                style = amountStyle,
                maxLines = 1,
                softWrap = false
            )
            if (showChevron) Spacer(Modifier.width(4.dp))
        }
        if (showChevron) {
            MintIcon(MintGlyph.CHEVRON_RIGHT, size = 16.dp, tint = mint.outline)
        }
    }
}

@Composable
fun MintCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = mint.surface,
        border = BorderStroke(1.dp, mint.divider),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(contentPadding), content = content)
    }
}

/**
 * Custom bottom-anchored Mint Sheet modal constrained strictly to the visible safe area
 * (status bar, display cutout, navigation bar, and active IME keyboard) so sheets never
 * overflow off-screen in portrait, landscape, small phones, or large font scaling.
 */
@Composable
fun MintModalSheet(
    onDismiss: () -> Unit,
    body: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (mint.dark) 0.62f else 0.38f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .safeDrawingPadding()
                .imePadding()
                .padding(top = 12.dp, start = 4.dp, end = 4.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            val maxSheetHeight = (maxHeight - 8.dp).coerceAtLeast(160.dp)
            val sheetScroll = rememberScrollState()
            Surface(
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 12.dp, bottomEnd = 12.dp),
                color = mint.surface,
                contentColor = mint.text,
                border = BorderStroke(1.dp, mint.divider),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .heightIn(max = maxSheetHeight)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 2.dp)
                    ) {
                        Box(
                            Modifier
                                .align(Alignment.Center)
                                .width(38.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(mint.divider)
                        )
                        Box(
                            Modifier
                                .align(Alignment.CenterEnd)
                                .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onDismiss)
                                .semantics {
                                    contentDescription = "Close sheet"
                                    role = Role.Button
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            MintIcon(MintGlyph.CLOSE, size = 18.dp, tint = mint.secondary)
                        }
                    }
                    MintDivider()
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(sheetScroll)
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        content = body
                    )
                }
            }
        }
    }
}

/**
 * Custom Mint Notice Dialog constrained to the visible safe area with scrollable body
 * so long notices, large text, and landscape mode never overflow off-screen.
 */
@Composable
fun MintNoticeDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (mint.dark) 0.62f else 0.38f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .safeDrawingPadding()
                .imePadding()
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            val maxDialogHeight = (maxHeight - 16.dp).coerceAtLeast(160.dp)
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = mint.surface,
                contentColor = mint.text,
                border = BorderStroke(1.dp, mint.divider),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .heightIn(max = maxDialogHeight)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                Column(
                    Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MintIconTile(MintGlyph.BELL, size = 34.dp, iconSize = 17.dp)
                        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = mint.text)
                    }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(message, fontSize = 14.sp, lineHeight = 20.sp, color = mint.secondary)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        MintButton("OK", onClick = onDismiss)
                    }
                }
            }
        }
    }
}
