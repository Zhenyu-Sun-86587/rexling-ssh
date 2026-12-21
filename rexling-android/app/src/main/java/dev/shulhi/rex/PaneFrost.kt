package dev.shulhi.rex

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeSourceRetention
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.glass.GlassOptics
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.hazeGlass

/** Refract the terminal backdrop while keeping foreground controls crisp. */
@Composable internal fun Modifier.paneFrost(
    haze: HazeState, shape: Shape, active: Boolean = false, darkSurface: Boolean = false,
    edge: Boolean = true, tint: Color? = null, opacity: Float? = null, blur: Dp = 20.dp,
    performanceMode: HazePerformanceMode = HazePerformanceMode.Default,
    darkOutline: Boolean = true,
    edgeLighting: Boolean = true,
): Modifier {
    val scheme = MaterialTheme.colorScheme
    val surface = if (darkSurface) Color(0xff171a20) else scheme.surface
    val resolvedTint = tint ?: if (active) scheme.primaryContainer else surface
    val tintOpacity = opacity ?: if (darkSurface || tint != null) .60f else if (active) .46f else .32f
    val rounded = shape != RectangleShape
    val style = remember(surface, resolvedTint, tintOpacity, shape, blur, darkOutline, edgeLighting) {
        GlassStyle.regular.then {
            backgroundColor(surface)
            tint(resolvedTint.copy(alpha = tintOpacity))
            fallbackColor(resolvedTint.copy(alpha = .92f))
            shape(shape as? RoundedCornerShape ?: RoundedCornerShape(0.dp))
            optics(GlassOptics.regular.copy(
                blurRadius = OpticalSizeValue.Fixed(blur),
                refractionDisplacement = when {
                    !edgeLighting -> 0.dp
                    rounded -> 26.dp
                    else -> 8.dp
                },
            ))
            if (!edgeLighting) specularIntensity(0f)
            else if (rounded) specularIntensity(.52f)
            rimHighlight(0f, 0.dp, 0f)
            if (!darkOutline) {
                edgeOutline(Color.Transparent, 0.dp)
                edgeShadow(Color.Transparent)
            }
        }
    }
    val edgeColor = scheme.onSurface.copy(alpha = .10f)
    val outline = when {
        edgeLighting && shape is RoundedCornerShape -> {
            val dark = surface.luminance() < .45f
            val rim = remember(dark, edge, edgeColor) {
                Brush.linearGradient(
                    0f to Color.White.copy(alpha = if (dark) .28f else .52f),
                    .22f to Color.White.copy(alpha = if (dark) .09f else .17f),
                    .50f to (if (edge) edgeColor else Color.Transparent),
                    .77f to (if (edge) edgeColor else Color.Transparent),
                    1f to (if (dark) Color.White.copy(alpha = .14f) else edgeColor.copy(alpha = .19f)),
                )
            }
            Modifier.border(.75.dp, rim, shape)
        }
        edge -> Modifier.border(.5.dp, edgeColor, shape)
        else -> Modifier
    }
    // Captured sources align the glass with the terminal across popup and drawer windows.
    val input = HazeInput.Sources(haze, retention = HazeSourceRetention.ClearWhenUnavailable)
    return clip(shape).hazeGlass(input, style, performanceMode = performanceMode)
        .then(outline)
}

@Composable internal fun Modifier.controlPillFrost(
    haze: HazeState?,
    shape: Shape,
    opacity: Float? = null,
    blur: Dp = 13.dp,
    edgeLighting: Boolean = true,
): Modifier {
    val surface = MaterialTheme.colorScheme.surface
    val tintOpacity = opacity ?: if (surface.luminance() < .45f) .66f else .50f
    return if (haze != null) {
        paneFrost(haze, shape, edge = false, opacity = tintOpacity, blur = blur, darkOutline = false,
            edgeLighting = edgeLighting)
    } else {
        background(surface.copy(alpha = tintOpacity), shape)
    }
}

@Composable internal fun Modifier.paneCaptionFrost(
    haze: HazeState,
    shape: Shape,
    edgeLighting: Boolean = true,
    edge: Boolean = edgeLighting,
): Modifier {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .45f
    return paneFrost(haze, shape, edge = edge, opacity = .68f.takeIf { dark },
        darkOutline = edgeLighting, edgeLighting = edgeLighting)
}

@Composable internal fun Modifier.paneSelectionFrost(
    haze: HazeState,
    shape: Shape,
    edgeLighting: Boolean = true,
): Modifier =
    if (MaterialTheme.colorScheme.surface.luminance() < .45f) {
        controlPillFrost(haze, shape, edgeLighting = edgeLighting)
    } else {
        paneCaptionFrost(haze, shape, edgeLighting = edgeLighting)
    }

internal const val DrawerFrostOpacity = .70f

internal fun collapsedChromeTint(surface: Color): Color =
    if (surface.luminance() < .45f) lerp(surface, Color.White, .10f) else surface

@Composable internal fun Modifier.collapsedChromeFrost(haze: HazeState, surface: Color): Modifier =
    chromeBlur(haze, collapsedChromeTint(surface),
        opacity = if (surface.luminance() < .45f) .55f else .40f, radius = 8.dp)

@Composable internal fun Modifier.chromeBlur(haze: HazeState, tint: Color, opacity: Float, radius: Dp = 20.dp): Modifier {
    val style = remember(tint, opacity, radius) {
        val desaturate = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
        HazeBlurStyle {
            backgroundColor(tint)
            blurRadius(radius)
            noiseFactor(0f)
            colorEffects(listOf(HazeColorEffect.colorFilter(desaturate), HazeColorEffect.tint(tint.copy(alpha = opacity))))
            fallbackColorEffect(HazeColorEffect.tint(tint.copy(alpha = .92f)))
        }
    }
    return clip(RectangleShape).hazeBlur(HazeInput.Sources(haze, retention = HazeSourceRetention.ClearWhenUnavailable), style)
}

internal fun drawerGlassTint(surface: Color): Color =
    if (surface.luminance() < .45f) lerp(surface, Color.Black, .15f) else surface

/** Stronger frosted surfaces share the workspace backdrop across dialog and popup windows. */
@Composable internal fun Modifier.drawerFrost(hazeState: HazeState?, shape: Shape, tagged: Boolean = true): Modifier {
    val localHaze = remember { HazeState() }
    val tint = drawerGlassTint(MaterialTheme.colorScheme.surface)
    return then(if (tagged) Modifier.testTag("Frosted overlay") else Modifier)
        .paneFrost(hazeState ?: localHaze, shape, edge = false, tint = tint, opacity = DrawerFrostOpacity, blur = 24.dp)
}

/** Retain the captured backdrop through sheet/menu exit animations. */
@Composable internal fun rememberBackdropCapture(visible: Boolean): Boolean {
    var capture by androidx.compose.runtime.remember {androidx.compose.runtime.mutableStateOf(visible)}
    androidx.compose.runtime.LaunchedEffect(visible) {
        if(!visible) kotlinx.coroutines.delay(220)
        capture=visible
    }
    return visible || capture
}
