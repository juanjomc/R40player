package com.juanjomc.r40player

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.ImageButton
import androidx.activity.ComponentActivity
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds

class MainActivity : ComponentActivity() {

    private lateinit var btnPlayPause: ImageButton
    private var isPlaying = false   // estado local del botón

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Inicializar SDK de AdMob
        MobileAds.initialize(this) {}

        // Usar layout XML principal
        setContentView(R.layout.activity_main)

        // Cargar banner desde el layout (asegúrate de tener <com.google.android.gms.ads.AdView ... android:id="@+id/adView" />)
        val adView = findViewById<AdView>(R.id.adView)
        adView.loadAd(AdRequest.Builder().build())

        // Inicializar botón y listeners
        btnPlayPause = findViewById(R.id.btnPlayPause)
        btnPlayPause.setOnClickListener {
            if (!isPlaying) {
                // ▶️ Empezar a reproducir
                val intent = Intent(this, MusicService::class.java).apply {
                    action = MusicService.ACTION_PLAY
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(intent)
                } else {
                    startService(intent)
                }

                isPlaying = true
                btnPlayPause.setImageResource(android.R.drawable.ic_media_pause)

            } else {
                // ⏸ Parar reproducción
                val intent = Intent(this, MusicService::class.java).apply {
                    action = MusicService.ACTION_STOP
                }
                startService(intent)

                isPlaying = false
                btnPlayPause.setImageResource(android.R.drawable.ic_media_play)
            }
        }
    }
}
