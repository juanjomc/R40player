package com.juanjomc.r40player

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import androidx.work.PeriodicWorkRequestBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager


class MainActivity : ComponentActivity() {

    private lateinit var btnPlayPause: ImageButton
    private lateinit var txtTitle: TextView
    private lateinit var txtSubtitle: TextView
    private var isPlaying = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // --- PROGRAMAR TAREA CADA 30 MINUTOS ---
        val workRequest = PeriodicWorkRequestBuilder<JsonWorker>(
            30, java.util.concurrent.TimeUnit.MINUTES
        ).build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "jsonUpdater",
            ExistingPeriodicWorkPolicy.UPDATE,
            workRequest
        )

        btnPlayPause = findViewById(R.id.btnPlayPause)
        txtTitle = findViewById(R.id.txtTitle)
        txtSubtitle = findViewById(R.id.txtSubtitle)

        // Estado inicial
        txtSubtitle.text = "Emitiendo en directo"

        // Cargar el servertitle al iniciar (y actualizar subtitle según resultado)
        loadServerTitle()

        btnPlayPause.setOnClickListener {
            if (!isPlaying) {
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
                val intent = Intent(this, MusicService::class.java).apply {
                    action = MusicService.ACTION_STOP
                }
                startService(intent)
                isPlaying = false
                btnPlayPause.setImageResource(android.R.drawable.ic_media_play)
            }
        }
        updateSubtitle()
    }

    private fun loadServerTitle() {
        val jsonUrl = com.juanjomc.r40player.BuildConfig.JSON_URL
        if (jsonUrl.isBlank()) {
            Toast.makeText(this, "JSON_URL no configurada", Toast.LENGTH_LONG).show()
            txtSubtitle.text = "Emitiendo en directo"
            return
        }

        lifecycleScope.launch {
            try {
                val jsonText = withContext(Dispatchers.IO) {
                    val url = URL(jsonUrl)
                    val conn = (url.openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8000
                        readTimeout = 8000
                        requestMethod = "GET"
                    }

                    try {
                        val code = conn.responseCode
                        if (code != HttpURLConnection.HTTP_OK) {
                            throw Exception("HTTP $code")
                        }
                        conn.inputStream.bufferedReader().use { it.readText() }
                    } finally {
                        conn.disconnect()
                    }
                }

                // Parsear JSON
                val obj = JSONObject(jsonText)
                val serverTitle = obj.optString("servertitle", "").trim()

                // Actualizar UI segun resultado
                if (serverTitle.isNotEmpty()) {
                    //txtTitle.text = serverTitle
                    txtSubtitle.text = "Emitiendo en directo con $serverTitle"
                } else {
                    txtSubtitle.text = "Emitiendo en directo"
                }

            } catch (e: Exception) {
                e.printStackTrace()
                txtSubtitle.text = "Emitiendo en directo"
                Toast.makeText(this@MainActivity, "No se pudo obtener información de la emisora", Toast.LENGTH_SHORT).show()
            }
        }
    }
    private fun updateSubtitle() {
        val prefs = getSharedPreferences("radio", MODE_PRIVATE)
        val serverTitle = prefs.getString("servertitle", "")

        val txtSubtitle = findViewById<TextView>(R.id.txtSubtitle)

        if (serverTitle.isNullOrEmpty()) {
            txtSubtitle.text = "Emitiendo en directo"
        } else {
            txtSubtitle.text = "Emitiendo en directo con $serverTitle"
        }
    }

}
