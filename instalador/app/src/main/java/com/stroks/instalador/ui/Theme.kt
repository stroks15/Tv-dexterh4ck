@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.stroks.instalador.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme

/** Paleta oscura, legible a 3 metros. */
val BackgroundDark = Color(0xFF0B0B0F)
val SurfaceDark = Color(0xFF1A1A22)
val SurfaceMuted = Color(0xFF26262F)
val TextPrimary = Color(0xFFF5F5F5)
val TextSecondary = Color(0xFFB0B0BC)
val FocusYellow = Color(0xFFFFC107)
val AccentGreen = Color(0xFF4CAF50)
val AccentOrange = Color(0xFFFF9800)
val AccentRed = Color(0xFFF44336)

private val TvDarkColors = darkColorScheme(
    primary = FocusYellow,
    secondary = AccentGreen,
    background = BackgroundDark,
    surface = SurfaceDark,
    onBackground = TextPrimary,
    onSurface = TextPrimary
)

private val TvTypography = androidx.tv.material3.Typography(
    headlineLarge = TextStyle(
        fontSize = 36.sp, fontWeight = FontWeight.Bold, color = TextPrimary
    ),
    headlineMedium = TextStyle(
        fontSize = 28.sp, fontWeight = FontWeight.Bold, color = TextPrimary
    ),
    titleLarge = TextStyle(
        fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextPrimary
    ),
    titleMedium = TextStyle(
        fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary
    ),
    bodyLarge = TextStyle(
        fontSize = 20.sp, fontWeight = FontWeight.Normal, color = TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 20.sp, fontWeight = FontWeight.Normal, color = TextSecondary
    ),
    labelLarge = TextStyle(
        fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary
    )
)

@Composable
fun InstaladorTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TvDarkColors,
        typography = TvTypography,
        content = {
            Box(
                modifier = Modifier.background(BackgroundDark)
            ) { content() }
        }
    )
}

/**
 * Botón para TV: foco visible con borde amarillo de 4dp y escala 1.05,
 * navegable con D-pad. El Button de tv-material ya es enfocable; no se
 * añade Modifier.focusable encima para no crear doble parada de foco.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (isFocused) 1.05f else 1f, label = "tvButtonScale")
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier
            .scale(scale)
            .then(
                if (isFocused) {
                    Modifier.border(
                        BorderStroke(4.dp, FocusYellow),
                        RoundedCornerShape(12.dp)
                    )
                } else Modifier
            ),
        colors = ButtonDefaults.colors(
            containerColor = if (isFocused) FocusYellow else SurfaceMuted,
            contentColor = if (isFocused) Color.Black else TextPrimary,
            disabledContainerColor = SurfaceMuted,
            disabledContentColor = TextSecondary
        )
    ) {
        Text(
            text = text,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

/**
 * Barra de progreso propia (no depende de la firma de
 * LinearProgressIndicator de tv-material, que varía entre versiones):
 * progress 0f..1f, o null para indeterminada.
 */
@Composable
fun TvProgressBar(
    progress: Float?,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(12.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(SurfaceMuted)
    ) {
        if (progress != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .height(12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(FocusYellow)
            )
        } else {
            // Indeterminada animada: un segmento que recorre la barra,
            // para que no parezca congelada mientras carga/descarga.
            val transition = rememberInfiniteTransition(label = "tvProgressIndeterminate")
            val offsetFraction by transition.animateFloat(
                initialValue = -0.35f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1200, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "tvProgressOffset"
            )
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .offset(x = maxWidth * offsetFraction)
                        .fillMaxWidth(0.35f)
                        .height(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(FocusYellow)
                )
            }
        }
    }
}

/** Modificador de foco compartido para tarjetas/filas: borde + escala. */
@Composable
fun Modifier.tvFocusable(
    isFocused: Boolean
): Modifier {
    val scale by animateFloatAsState(if (isFocused) 1.05f else 1f, label = "tvFocusScale")
    return this
        .scale(scale)
        .then(
            if (isFocused) {
                Modifier.border(
                    BorderStroke(4.dp, FocusYellow),
                    RoundedCornerShape(16.dp)
                )
            } else Modifier
        )
}
