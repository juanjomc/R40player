package com.juanjomc.r40player

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import coil.ImageLoader
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel


class MainActivity : ComponentActivity() {

    private lateinit var btnPlayPause: ImageButton
    private lateinit var imgAvatar: ImageView
    private lateinit var txtTitle: TextView
    private lateinit var txtSubtitle: TextView
    private var isPlaying = false

    private lateinit var swipeRefresh: SwipeRefreshLayout

    private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        swipeRefresh = findViewById(R.id.swipeRefresh)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        imgAvatar = findViewById(R.id.imgAvatar)
        txtTitle = findViewById(R.id.txtTitle)
        txtSubtitle = findViewById(R.id.txtSubtitle)

        // Listener de pull-to-refresh
        swipeRefresh.setOnRefreshListener {
            // lanzar la actualización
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

        btnPlayPause = findViewById(R.id.btnPlayPause)
        imgAvatar = findViewById(R.id.imgAvatar)           // ahora declarado correctamente
        txtTitle = findViewById(R.id.txtTitle)
        txtSubtitle = findViewById(R.id.txtSubtitle)

        // Estado inicial
        txtSubtitle.text = getString(R.string.emitiendo_en_directo)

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

        // ejemplo: cargar usando el serverTitle actual
        val prefs = getSharedPreferences("radio", MODE_PRIVATE)
        val serverTitle = prefs.getString("servertitle", "") ?: ""

        // lanzar carga del avatar (intenta avatar personalizado, si falla intenta default remoto y luego drawable local)
        loadAvatarForServer(serverTitle)

        // Actualiza subtítulo desde SharedPreferences si había valor
        updateSubtitle()
    }

    private suspend fun performRefresh() {
        try {
            // keep spinner on
            swipeRefresh.isRefreshing = true

            // 1) pedir JSON y guardar título (suspend)
            val fetchedTitle = fetchAndSaveServerTitle()

            // 2) actualizar texto en pantalla según resultado
            if (!fetchedTitle.isNullOrBlank()) {
                txtSubtitle.text = getString(R.string.emitiendo_en_directo_con, fetchedTitle)
            } else {
                txtSubtitle.text = getString(R.string.emitiendo_en_directo)
            }

            // 3) intentar cargar avatar (suspend)
            loadAvatarForServerSuspend(fetchedTitle ?: "")

        } catch (e: Exception) {
            e.printStackTrace()
            // en caso de fallo, dejar un fallback visible
            txtSubtitle.text = getString(R.string.emitiendo_en_directo)
        } finally {
            // quitar spinner siempre al final
            swipeRefresh.isRefreshing = false
        }
    }

    // Hace la petición HTTP, devuelve el servertitle o null, y guarda en prefs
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
                    // Guardar en prefs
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

    // Versión suspend para cargar avatar usando tryLoadImage (que ya es suspend)
    private suspend fun loadAvatarForServerSuspend(serverTitle: String) {
        val baseUrl = "https://r40amigos.es/wp-content/uploads/avatares_dj/"
        val fileName = serverTitleToFileName(serverTitle)
        val avatarUrl = "$baseUrl$fileName"
        val defaultUrl = "${baseUrl}default.png"

        // intentar personalizado -> default remoto -> drawable local
        val loadedCustom = tryLoadImage(avatarUrl)
        if (!loadedCustom) {
            val loadedDefault = tryLoadImage(defaultUrl)
            if (!loadedDefault) {
                // fallback local
                withContext(Dispatchers.Main) {
                    imgAvatar.setImageResource(R.drawable.avatar_default) // pon aquí tu drawable local
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        activityScope.cancel() // limpiar coroutines
    }

    private fun loadAvatarForServer(serverTitle: String) {
        val baseUrl = "https://r40amigos.es/wp-content/uploads/avatares_dj/"

        val fileName = serverTitleToFileName(serverTitle)
        val avatarUrl = "$baseUrl$fileName"
        val defaultUrl = "${baseUrl}default.png"

        lifecycleScope.launch {
            // Intentar avatar personalizado; si falla, intentar default remoto; si falla, usar drawable local
            val loaded = tryLoadImage(avatarUrl)
            if (!loaded) {
                val loadedDefault = tryLoadImage(defaultUrl)
                if (!loadedDefault) {
                    // fallback final: drawable local (asegúrate de tener res/drawable/default.png)
                    imgAvatar.setImageResource(R.drawable.avatar_default)
                }
            }
        }
    }

    private fun serverTitleToFileName(title: String): String {
        if (title.isBlank()) return "avatar_default.png"
        var s = Normalizer.normalize(title, Normalizer.Form.NFD)
            .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
        s = s.lowercase(Locale.getDefault())
        s = s.replace("[^a-z0-9]".toRegex(), "_")
        s = s.replace("_+".toRegex(), "_").trim('_')
        if (s.isBlank()) return "avatar_default.png"
        return "$s.png"
    }

    private suspend fun tryLoadImage(url: String): Boolean {
        return try {
            // Ejecutar la petición en hilo IO
            val result = withContext(Dispatchers.IO) {
                val loader = ImageLoader(this@MainActivity)
                val request = ImageRequest.Builder(this@MainActivity)
                    .data(url)
                    .placeholder(R.drawable.avatar_default) // drawable local como placeholder
                    .error(R.drawable.avatar_default)       // drawable local si error
                    .size(Size.ORIGINAL)
                    .build()
                loader.execute(request)
            }

            // Actualizar UI en hilo principal según resultado
            return when (result) {
                is SuccessResult -> {
                    withContext(Dispatchers.Main) {
                        imgAvatar.setImageDrawable(result.drawable)
                    }
                    true
                }
                is ErrorResult -> {
                    false
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private fun loadServerTitle() {
        val jsonUrl = BuildConfig.JSON_URL
        if (jsonUrl.isBlank()) {
            Toast.makeText(this, "JSON_URL no configurada", Toast.LENGTH_LONG).show()
            txtSubtitle.text = getString(R.string.emitiendo_en_directo)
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

                val obj = JSONObject(jsonText)
                val serverTitle = obj.optString("servertitle", "").trim()

                if (serverTitle.isNotEmpty()) {
                    txtSubtitle.text = getString(R.string.emitiendo_en_directo_con, serverTitle)
                    // guardar para uso posterior
                    val prefs = getSharedPreferences("radio", MODE_PRIVATE)
                    prefs.edit { putString("servertitle", serverTitle) }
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

    private fun updateSubtitle() {
        val prefs = getSharedPreferences("radio", MODE_PRIVATE)
        val serverTitle = prefs.getString("servertitle", "")

        if (serverTitle.isNullOrEmpty()) {
            txtSubtitle.text = getString(R.string.emitiendo_en_directo)
        } else {
            txtSubtitle.text = getString(R.string.emitiendo_en_directo_con, serverTitle)
        }
    }
}
