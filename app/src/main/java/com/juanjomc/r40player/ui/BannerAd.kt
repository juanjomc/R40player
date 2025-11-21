package com.juanjomc.r40player.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView

@Composable
fun BannerAd() {
    val context = LocalContext.current
    AndroidView(factory = {
        AdView(context).apply {
            adUnitId = "ca-app-pub-8881468354499379/7061952582" // ID de banner de prueba
            setAdSize(AdSize.BANNER)
            loadAd(AdRequest.Builder().build())
        }
    })
}