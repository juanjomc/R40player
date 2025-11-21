package com.juanjomc.r40player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import java.io.File
import java.io.FileNotFoundException

class MusicService : Service() {

    companion object {
        const val ACTION_PLAY = "ACTION_PLAY"
        const val ACTION_STOP = "ACTION_STOP"
        private const val CHANNEL_ID = "music_channel"
        private const val NOTIFICATION_ID = 1
    }

    private lateinit var mediaPlayer: MediaPlayer
    private val streamUrl = com.juanjomc.r40player.BuildConfig.STREAM_URL

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        mediaPlayer = MediaPlayer()
        Log.d("MusicService", "STREAM_URL='$streamUrl'")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> startMusic()
            ACTION_STOP -> stopMusic()
        }
        return START_NOT_STICKY
    }

    private fun startMusic() {
        // Important: start foreground ASAP to avoid ForegroundServiceDidNotStartInTimeException
        startForeground(NOTIFICATION_ID, buildNotification())

        var url = streamUrl?.trim().orEmpty()
        if (url.isEmpty()) {
            Log.e("MusicService", "STREAM_URL vacío. Revisa `secret.properties` y reconstruye.")
            // quitar foreground antes de detener el servicio
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        // Si no tiene esquema, asumir http
        if (!url.contains("://")) {
            url = "http://$url"
            Log.d("MusicService", "Se agregó esquema por defecto: $url")
        }

        val uri = Uri.parse(url)

        // Si parece una ruta local, comprobar existencia
        if (uri.scheme == "file" || (uri.scheme == null && File(uri.path ?: url).exists())) {
            val path = uri.path ?: url
            val f = File(path)
            if (!f.exists()) {
                Log.e("MusicService", "Archivo local no encontrado: $path")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
        }

        try {
            mediaPlayer.reset()
            mediaPlayer.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )

            val scheme = uri.scheme?.lowercase()
            if (scheme == "http" || scheme == "https") {
                mediaPlayer.setDataSource(applicationContext, uri)
            } else {
                mediaPlayer.setDataSource(url)
            }

            mediaPlayer.setOnPreparedListener { mp -> mp.start() }
            mediaPlayer.setOnErrorListener { _, what, extra ->
                Log.e("MusicService", "MediaPlayer error what=$what extra=$extra")
                true
            }
            mediaPlayer.prepareAsync()
            // ya estamos en foreground; no es necesario volver a llamar startForeground aquí
        } catch (e: FileNotFoundException) {
            Log.e("MusicService", "Fichero no encontrado al establecer data source: ${e.message}", e)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        } catch (e: Exception) {
            Log.e("MusicService", "No se pudo iniciar el stream: ${e.message}", e)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun stopMusic() {
        if (::mediaPlayer.isInitialized) {
            try {
                if (mediaPlayer.isPlaying) mediaPlayer.stop()
            } catch (ignored: Exception) {}
            try {
                mediaPlayer.reset()
                mediaPlayer.release()
            } catch (ignored: Exception) {}
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Reproductor de música")
            .setContentText("Inicializando/reproduciendo")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Reproductor de música",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        stopMusic()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
