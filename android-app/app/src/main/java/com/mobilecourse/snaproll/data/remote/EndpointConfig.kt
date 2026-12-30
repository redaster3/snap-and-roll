package com.mobilecourse.snaproll.data.remote

import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Runtime-configurable network endpoints so users can test either on:
 *  - Android Emulator: http://10.0.2.2:8001/ (Edge) and http://10.0.2.2:8000/ (Cloud)
 *  - Physical Phone over Wi-Fi LAN: http://<PC-LAN-IP>:8001/ and http://<PC-LAN-IP>:8000/
 */
class EndpointConfig(
    @Volatile var edgeBaseUrl: String = "http://10.0.2.2:8001/",
    @Volatile var cloudBaseUrl: String = "http://10.0.2.2:8000/"
) {
    private val logging = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BASIC
    }

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .addInterceptor(logging)
        .build()

    fun normalizedUrl(url: String): String {
        val trimmed = url.trim()
        val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "http://$trimmed"
        return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
    }

    fun cloudApi(): CloudApiService = Retrofit.Builder()
        .baseUrl(normalizedUrl(cloudBaseUrl))
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(CloudApiService::class.java)

    fun edgeApi(): EdgeApiService = Retrofit.Builder()
        .baseUrl(normalizedUrl(edgeBaseUrl))
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(EdgeApiService::class.java)

    fun webSocketUrl(mazeId: String, playerId: String, displayName: String): String {
        val base = normalizedUrl(cloudBaseUrl)
            .replace("https://", "wss://")
            .replace("http://", "ws://")
        val safeName = java.net.URLEncoder.encode(displayName, "UTF-8")
        return "${base}ws/rooms/$mazeId?player_id=$playerId&display_name=$safeName"
    }
}
