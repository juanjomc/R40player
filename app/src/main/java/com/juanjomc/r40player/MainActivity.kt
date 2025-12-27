package com.juanjomc.r40player

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.animation.AnimationUtils

import android.widget.FrameLayout

import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

import androidx.lifecycle.lifecycleScope
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult

import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import kotlinx.coroutines.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer


class MainActivity : ComponentActivity() {

    private lateinit var btnPlayPause: ImageButton
    private lateinit var imgAvatar: ImageView
    private lateinit var txtTitle: TextView
    private lateinit var txtSubtitle: TextView

    private lateinit var txtInfo: TextView

    private var isPlaying = false

    private lateinit var swipeRefresh: SwipeRefreshLayout

    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // Job único para cargar avatar y evitar pisadas
    private var avatarJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        enableEdgeToEdge()

        swipeRefresh = findViewById(R.id.swipeRefresh)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        imgAvatar = findViewById(R.id.imgAvatar)
        txtTitle = findViewById(R.id.txtTitle)
        txtSubtitle = findViewById(R.id.txtSubtitle)
        txtInfo = findViewById(R.id.txtInfo)


        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.swipeRefresh)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        // --- AQUÍ PEGAS EL CÓDIGO DE LOS EFECTOS ---

        // Buscamos el título por su ID del XML
        val txtTitle = findViewById<TextView>(R.id.txtTitle)

        // OPCIÓN A: Si usaste el efecto "Marquee" (movimiento lateral)
        txtTitle.isSelected = true

        // OPCIÓN B: Si quieres el efecto de "Neón/Pulso"
        val pulseAnimation = AnimationUtils.loadAnimation(this, R.anim.neon_pulse)
        txtTitle.startAnimation(pulseAnimation)

        // Crear AdView programáticamente
        val adContainer = findViewById<FrameLayout>(R.id.adContainer)

        MobileAds.initialize(this) {}

        val adView = AdView(this).apply {
            setAdSize(AdSize.BANNER)
            adUnitId = BuildConfig.ADMOB
        }

        adContainer.addView(adView)

        val adRequest = AdRequest.Builder().build()
        adView.loadAd(adRequest)

        // Listener de pull-to-refresh
        swipeRefresh.setOnRefreshListener {
            activityScope.launch {
                performRefresh()
            }
        }


        // --- PROGRAMAR TAREA CADA 30 MINUTOS ---
        val workRequest = PeriodicWorkRequestBuilder<JsonWorker>(
            30, java.util.concurrent.TimeUnit.MINUTES
        ).build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "jsonUpdater",
            ExistingPeriodicWorkPolicy.UPDATE,
            workRequest
        )

        // Estado inicial
        txtSubtitle.text = getString(R.string.emitiendo_en_directo)

        // Cargar servertitle y avatar correctamente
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
    }

    private suspend fun performRefresh() {
        try {
            swipeRefresh.isRefreshing = true
            val fetchedTitle = fetchAndSaveServerTitle()
            if (!fetchedTitle.isNullOrBlank()) {
                txtSubtitle.text = getString(R.string.emitiendo_en_directo_con, fetchedTitle)
            } else {
                txtSubtitle.text = getString(R.string.emitiendo_en_directo)
            }

            // Cargar avatar solo con serverTitle válido
            loadAvatarSafe(fetchedTitle ?: "")

        } catch (e: Exception) {
            e.printStackTrace()
            txtSubtitle.text = getString(R.string.emitiendo_en_directo)
        } finally {
            swipeRefresh.isRefreshing = false
        }
    }

    private suspend fun fetchAndSaveServerTitle(): String? {
        return withContext(Dispatchers.IO) {
            try {
                val jsonUrl = BuildConfig.JSON_URL
                if (jsonUrl.isBlank()) return@withContext null

                val url = URL(jsonUrl)
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    requestMethod = "GET"
                }
                try {
                    if (conn.responseCode != HttpURLConnection.HTTP_OK) return@withContext null
                    val jsonText = conn.inputStream.bufferedReader().use { it.readText() }
                    val obj = JSONObject(jsonText)
                    val serverTitle = obj.optString("servertitle", "").trim()
                    val prefs = applicationContext.getSharedPreferences("radio", MODE_PRIVATE)
                    prefs.edit { putString("servertitle", serverTitle) }
                    return@withContext serverTitle.ifBlank { null }
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                return@withContext null
            }
        }
    }

    private fun loadAvatarSafe(serverTitle: String) {
        avatarJob?.cancel()
        avatarJob = lifecycleScope.launch {
            loadAvatarForServerSuspend(serverTitle)
        }
    }

    private suspend fun loadAvatarForServerSuspend(serverTitle: String) {
        val baseUrl = "https://r40amigos.es/wp-content/uploads/avatares_dj/"
        val fileName = serverTitleToFileName(serverTitle)
        val avatarUrl = "$baseUrl$fileName"
        val defaultUrl = "${baseUrl}default.png"

        val loadedCustom = tryLoadImage(avatarUrl)
        if (!loadedCustom) {
            val loadedDefault = tryLoadImage(defaultUrl)
            if (!loadedDefault) {
                withContext(Dispatchers.Main) {
                    imgAvatar.setImageResource(R.drawable.avatar_default)
                }
            }
        }
    }

    private fun serverTitleToFileName(title: String): String {
        if (title.isBlank()) return "avatar_default.png"
        val s = Normalizer.normalize(title, Normalizer.Form.NFD)
            .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
            .trim()
            .replace(" ", "") // opcional, quitar espacios
        if (s.isBlank()) return "avatar_default.png"
        return "$s.png" // respetar mayúsculas
    }


    private suspend fun tryLoadImage(url: String): Boolean {
        //Log.d("AVATAR", "Intentando cargar imagen: $url")
        return try {
            val result = withContext(Dispatchers.IO) {
                val loader = ImageLoader(this@MainActivity)

                val width = if (imgAvatar.width > 0) imgAvatar.width else 90
                val height = if (imgAvatar.height > 0) imgAvatar.height else 90

                val request = ImageRequest.Builder(this@MainActivity)
                    .data(url)
                    .placeholder(R.drawable.avatar_default)
                    .error(R.drawable.avatar_default)
                    .size(width, height)
                    .allowHardware(true)
                    .crossfade(true)
                    .crossfade(500)

                    //.size(Size.ORIGINAL)
                    //.allowHardware(false)
                    .build()
                loader.execute(request)
            }

            if (result is SuccessResult) {
                withContext(Dispatchers.Main) {
                    //Log.d("AVATAR", "SET IMAGE EN PANTALLA -> $url")
                    imgAvatar.visibility = ImageView.VISIBLE
                    imgAvatar.alpha = 1f
                    imgAvatar.setImageDrawable(result.drawable)
                }
                true
            } else false
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private fun loadServerTitle() {
        lifecycleScope.launch {
            try {
                val serverTitle = fetchAndSaveServerTitle()
                if (!serverTitle.isNullOrBlank()) {
                    txtSubtitle.text = getString(R.string.emitiendo_en_directo_con, serverTitle)
                    loadAvatarSafe(serverTitle) // <-- cargar avatar solo aquí
                } else {
                    txtSubtitle.text = getString(R.string.emitiendo_en_directo)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                txtSubtitle.text = getString(R.string.emitiendo_en_directo)
                Toast.makeText(this@MainActivity, "No se pudo obtener información de la emisora", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        activityScope.cancel()
        avatarJob?.cancel()
    }
}
