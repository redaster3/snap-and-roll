package com.mobilecourse.snaproll.data.sensor

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.Manifest
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.mobilecourse.snaproll.domain.model.GpsLocation
import kotlinx.coroutines.tasks.await

class GpsLocationDataSource(private val context: Context) {
    private val fusedClient = LocationServices.getFusedLocationProviderClient(context)

    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentLocation(): GpsLocation {
        val hasFine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasFine && !hasCoarse) {
            return DEFAULT_LOCATION
        }

        return runCatching {
            val current = fusedClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null).await()
                ?: fusedClient.lastLocation.await()
            if (current != null) {
                GpsLocation(current.latitude, current.longitude, isMockFallback = false)
            } else {
                DEFAULT_LOCATION
            }
        }.getOrDefault(DEFAULT_LOCATION)
    }

    companion object {
        val DEFAULT_LOCATION = GpsLocation(45.4781, 9.2275, isMockFallback = true)
    }
}
