package io.github.dertechnikerhd.colorsourceremote

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Dieselben Farben wie auf der Hardware-Fernbedienung (Theme.h):
// Bernstein = ausgewählt oder aktiv, Grün = GO, Rot = Blackout oder Fehler.
object Pult {
    val Housing = Color(0xFF15171B)
    val Surface = Color(0xFF20242A)
    val Key = Color(0xFF2F343C)
    val Line = Color(0xFF363C45)
    val LineStrong = Color(0xFF4C5460)
    val Amber = Color(0xFFFFB21A)
    val AmberDim = Color(0xFF43330F)
    val OnAmber = Color(0xFF1A1203)
    val Green = Color(0xFF46CF78)
    val Go = Color(0xFF1B6B3A)
    val Red = Color(0xFFF25546)
    val RedDim = Color(0xFF5E211C)
    val Tungsten = Color(0xFFFFE2B0)   // Kanal ohne Farbangabe
    val Text = Color(0xFFF1F2F4)
    val TextDim = Color(0xFFAAB1BC)
}

private val montserrat = FontFamily(Font(R.font.montserrat))
private fun style(size: Int, line: Int) =
    TextStyle(fontFamily = montserrat, fontSize = size.sp, lineHeight = line.sp, fontFeatureSettings = "tnum")

private val type = Typography(
    headlineMedium = style(26, 32), titleLarge = style(20, 26), titleMedium = style(17, 22),
    bodyLarge = style(16, 22), bodyMedium = style(14, 20), labelLarge = style(15, 20),
    labelMedium = style(12, 16), bodySmall = style(12, 16),
)

@Composable
fun RemoteTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Pult.Amber, onPrimary = Pult.OnAmber, background = Pult.Housing, onBackground = Pult.Text,
        surface = Pult.Surface, onSurface = Pult.Text, onSurfaceVariant = Pult.TextDim,
        outline = Pult.LineStrong, error = Pult.Red,
    ),
    typography = type, content = content,
)

val KeyShape = RoundedCornerShape(6.dp)

/** Einzeiler, der bei großer Systemschrift kleiner wird statt abgeschnitten. */
@Composable
fun FitText(text: String, color: Color, style: TextStyle) = BasicText(
    text, style = style.copy(color = color, textAlign = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis,
    autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize, stepSize = .5.sp),
)

/** Pulttaste: leuchtet, wenn sie aktiv ist. */
@Composable
fun Key(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Pult.Key,
    active: Boolean? = null,
    activeColor: Color = Pult.Amber,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    style: TextStyle = MaterialTheme.typography.labelLarge,
) {
    val lit = active == true
    val lamp = stringResource(if (lit) R.string.on else R.string.off)
    val bg = if (lit) activeColor else color
    Box(
        modifier
            .heightIn(min = height)
            .clip(KeyShape)
            .background(if (enabled) bg else Pult.Surface)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (active != null) stateDescription = lamp }
            .padding(horizontal = 5.dp),
        Alignment.Center,
    ) {
        val ink = when {
            !enabled -> Pult.LineStrong
            lit || bg == Pult.Amber -> Pult.OnAmber
            else -> Pult.Text
        }
        FitText(text, ink, style)
    }
}
