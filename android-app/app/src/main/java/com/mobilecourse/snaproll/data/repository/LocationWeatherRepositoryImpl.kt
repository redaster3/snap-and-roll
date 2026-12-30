package com.mobilecourse.snaproll.data.repository

import com.mobilecourse.snaproll.data.remote.EndpointConfig
import com.mobilecourse.snaproll.data.sensor.GpsLocationDataSource
import com.mobilecourse.snaproll.domain.model.GpsLocation
import com.mobilecourse.snaproll.domain.model.WeatherModifier
import com.mobilecourse.snaproll.domain.repository.LocationWeatherRepository

class LocationWeatherRepositoryImpl(
    private val gpsDataSource: GpsLocationDataSource,
    private val endpointConfig: EndpointConfig
) : LocationWeatherRepository {

    override suspend fun getCurrentLocation(): GpsLocation = gpsDataSource.fetchCurrentLocation()

    override suspend fun getWeather(lat: Double, lon: Double): WeatherModifier {
        return runCatching {
            val dto = endpointConfig.cloudApi().getWeather(lat, lon)
            WeatherModifier(
                condition = dto.condition,
                description = dto.description,
                temperatureC = dto.temperatureC,
                windSpeedMs = dto.windSpeedMs,
                friction = dto.friction,
                windAx = dto.windAx,
                windAy = dto.windAy,
                spotlightRadius = dto.spotlightRadius,
                source = dto.source
            )
        }.getOrElse {
            WeatherModifier(
                condition = "CLEAR",
                description = "Offline clear physics",
                temperatureC = 20f,
                windSpeedMs = 1.5f,
                friction = 0.972f,
                source = "offline-fallback"
            )
        }
    }
}
