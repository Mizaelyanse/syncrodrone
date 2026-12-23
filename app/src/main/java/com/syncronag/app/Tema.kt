package com.syncronag.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Paleta da marca: azul da logo + cinzas neutros (nada dos lilases padrão do Material)
private val Azul = Color(0xFF1877F2)
private val AzulEscuroTexto = Color(0xFF0B3D91)

private val Claro = lightColorScheme(
    primary = Azul,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE9FD),
    onPrimaryContainer = Color(0xFF002A5C),
    secondary = Color(0xFF4A5568),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE9FD), // chips e abas selecionados: azul claro
    onSecondaryContainer = AzulEscuroTexto,
    tertiary = Color(0xFF1B7F3B),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE6F4EA),
    onTertiaryContainer = Color(0xFF0B3D1E),
    background = Color(0xFFF7F9FC),
    onBackground = Color(0xFF111418),
    surface = Color(0xFFF7F9FC),
    onSurface = Color(0xFF111418),
    surfaceVariant = Color(0xFFEDF1F6),
    onSurfaceVariant = Color(0xFF4A5260),
    surfaceTint = Azul,
    outline = Color(0xFF8A93A3),
    outlineVariant = Color(0xFFD9DEE6),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE3E7ED),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF3F5F9),
    surfaceContainer = Color(0xFFEEF1F6),
    surfaceContainerHigh = Color(0xFFE9EDF3),
    surfaceContainerHighest = Color(0xFFE3E8EF),
    error = Color(0xFFC62828),
)

private val Escuro = darkColorScheme(
    primary = Azul, // mesmo azul do modo claro (botões iguais nos dois modos)
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0B3D91),
    onPrimaryContainer = Color(0xFFDCE9FD),
    secondary = Color(0xFFB8C2D1),
    onSecondary = Color(0xFF1A202A),
    secondaryContainer = Color(0xFF22324A),
    onSecondaryContainer = Color(0xFFDCE9FD),
    tertiary = Color(0xFF6CCB8B),
    tertiaryContainer = Color(0xFF15391F),
    onTertiaryContainer = Color(0xFFC8EED4),
    background = Color(0xFF111418),
    onBackground = Color(0xFFE6E9EE),
    surface = Color(0xFF111418),
    onSurface = Color(0xFFE6E9EE),
    surfaceVariant = Color(0xFF242A33),
    onSurfaceVariant = Color(0xFFAEB6C3),
    surfaceTint = Azul,
    outline = Color(0xFF6E7787),
    outlineVariant = Color(0xFF323A46),
    surfaceBright = Color(0xFF2A3039),
    surfaceDim = Color(0xFF111418),
    surfaceContainerLowest = Color(0xFF0C0F12),
    surfaceContainerLow = Color(0xFF171B21),
    surfaceContainer = Color(0xFF1B2027),
    surfaceContainerHigh = Color(0xFF20262E),
    surfaceContainerHighest = Color(0xFF262D36),
    error = Color(0xFFEF6B6B),
)

@Composable
fun TemaSyncronag(conteudo: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Escuro else Claro,
        content = conteudo,
    )
}
