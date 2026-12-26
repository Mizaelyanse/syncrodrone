package com.syncronag.app

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Abertura que aparece uma única vez, na primeira vez que o app é aberto depois de instalado. */
object Abertura {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("abertura", Context.MODE_PRIVATE)
    fun jaVista(ctx: Context) = prefs(ctx).getBoolean("vista", false)
    fun marcarVista(ctx: Context) = prefs(ctx).edit().putBoolean("vista", true).apply()

    const val PRIMEIRA_MS = 3_000L // primeira vez: logo animada + "Criado por SYNCRONAG"
    const val RAPIDA_MS = 1_000L // aberturas seguintes: só a logo, rápida
}

/**
 * Fundo todo branco. A logo azul entra crescendo e girando de leve; na primeira vez,
 * em seguida aparece "Criado por SYNCRONAG" subindo.
 */
@Composable
fun AberturaApp(primeiraVez: Boolean, terminou: () -> Unit) {
    val escala = remember { Animatable(0.55f) }
    val opaco = remember { Animatable(0f) }
    val giro = remember { Animatable(-12f) }
    val texto = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        launch { opaco.animateTo(1f, tween(450)) }
        launch { giro.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow)) }
        escala.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow))
        if (primeiraVez) texto.animateTo(1f, tween(600, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(Unit) {
        delay(if (primeiraVez) Abertura.PRIMEIRA_MS else Abertura.RAPIDA_MS)
        terminou()
    }
    Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painterResource(R.drawable.logo_azul), contentDescription = "SYNCRONAG",
                modifier = Modifier.size(if (primeiraVez) 150.dp else 120.dp)
                    .graphicsLayer { scaleX = escala.value; scaleY = escala.value; alpha = opaco.value; rotationZ = giro.value },
            )
            if (primeiraVez) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(top = 26.dp).graphicsLayer { alpha = texto.value; translationY = (1f - texto.value) * 40f },
                ) {
                    Text("Criado por", color = Color(0xFF5F6368), fontSize = 14.sp)
                    Text("SYNCRONAG", color = Color(0xFF0A67FF), fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                }
            }
        }
    }
}
