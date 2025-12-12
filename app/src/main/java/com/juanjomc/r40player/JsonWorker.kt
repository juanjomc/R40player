package com.juanjomc.r40player

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import android.util.Log
import androidx.core.content.edit

class JsonWorker(
    context: Context,
    workerParams: WorkerParameters
) : Worker(context, workerParams) {

    override fun doWork(): Result {
        return try {
            val url = BuildConfig.JSON_URL
            val client = OkHttpClient()
            val request = Request.Builder().url(url).build()

            val response = client.newCall(request).execute()
            val json = JSONObject(response.body?.string() ?: "")

            val serverTitle = json.optString("servertitle", "")

            Log.d("R40_JSON", "serverTitle: $serverTitle")

            // Guardar en SharedPreferences para que MainActivity lo lea
            val prefs = applicationContext.getSharedPreferences("radio", Context.MODE_PRIVATE)
            prefs.edit { putString("servertitle", serverTitle) }

            Result.success()
        } catch (e: Exception) {
            Log.e("R40_JSON", "ERROR JSON: ${e.message}")
            Result.retry()
        }
    }
}
