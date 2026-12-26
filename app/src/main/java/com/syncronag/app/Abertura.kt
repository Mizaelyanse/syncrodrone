package com.syncronag.app

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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

    const val PRIMEIRA_MS = 3_000L // primeira vez: logo + "Criado por SYNCRONAG"
    const val RAPIDA_MS = 900L // aberturas seguintes: só a logo no fundo branco
}

/**
 * Fundo branco com a logo SYNCRONAG. Na primeira vez, com "Criado por SYNCRONAG" embaixo;
 * nas outras, só a logo, rápida.
 */
@Composable
fun AberturaApp(primeiraVez: Boolean, terminou: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(if (primeiraVez) Abertura.PRIMEIRA_MS else Abertura.RAPIDA_MS)
        terminou()
    }
    Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.logo), contentDescription = "SYNCRONAG", modifier = Modifier.size(if (primeiraVez) 160.dp else 120.dp))
            if (primeiraVez) {
                Spacer(Modifier.height(18.dp))
                Text("Criado por", color = Color(0xFF5F6368), fontSize = 14.sp)
                Text("SYNCRONAG", color = Color(0xFF29251F), fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
            }
        }
    }
}
