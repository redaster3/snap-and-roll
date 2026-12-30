package com.mobilecourse.snaproll.di

import android.content.Context
import com.mobilecourse.snaproll.data.local.AppDatabase
import com.mobilecourse.snaproll.data.remote.EndpointConfig
import com.mobilecourse.snaproll.data.remote.MultiplayerWebSocketClient
import com.mobilecourse.snaproll.data.repository.AuthRepositoryImpl
import com.mobilecourse.snaproll.data.repository.LocationWeatherRepositoryImpl
import com.mobilecourse.snaproll.data.repository.MazeRepositoryImpl
import com.mobilecourse.snaproll.data.sensor.GpsLocationDataSource
import com.mobilecourse.snaproll.data.sensor.OrientationSensorDataSource
import com.mobilecourse.snaproll.data.util.DeviceResourceMonitor
import com.mobilecourse.snaproll.domain.repository.AuthRepository
import com.mobilecourse.snaproll.domain.repository.LocationWeatherRepository
import com.mobilecourse.snaproll.domain.repository.MazeRepository
import com.mobilecourse.snaproll.domain.repository.MultiplayerRepository
import com.mobilecourse.snaproll.domain.repository.SensorRepository
import com.mobilecourse.snaproll.domain.usecase.ComputeBearingToMazeUseCase
import com.mobilecourse.snaproll.domain.usecase.ExtractMazeFromPhotoUseCase
import com.mobilecourse.snaproll.domain.usecase.ManageMazeCrudUseCase
import com.mobilecourse.snaproll.domain.usecase.SelectOffloadTierUseCase
import com.mobilecourse.snaproll.domain.usecase.StepBallPhysicsUseCase

/** Manual Dependency Injection container following Course Lecture 11 Slide 19. */
class AppContainer(context: Context) {
    private val prefs = context.getSharedPreferences("snaproll_endpoints", Context.MODE_PRIVATE)
    private val database = AppDatabase.getInstance(context)

    val endpointConfig = EndpointConfig(
        edgeBaseUrl = prefs.getString("edge_url", "http://10.0.2.2:8001/") ?: "http://10.0.2.2:8001/",
        cloudBaseUrl = prefs.getString("cloud_url", "http://10.0.2.2:8000/") ?: "http://10.0.2.2:8000/"
    )

    fun updateEndpoints(edgeUrl: String, cloudUrl: String) {
        val normEdge = endpointConfig.normalizedUrl(edgeUrl)
        val normCloud = endpointConfig.normalizedUrl(cloudUrl)
        endpointConfig.edgeBaseUrl = normEdge
        endpointConfig.cloudBaseUrl = normCloud
        prefs.edit()
            .putString("edge_url", normEdge)
            .putString("cloud_url", normCloud)
            .apply()
    }

    val authRepository: AuthRepository = AuthRepositoryImpl(context, endpointConfig)
    val mazeRepository: MazeRepository = MazeRepositoryImpl(database.mazeDao(), endpointConfig, authRepository)
    val sensorRepository: SensorRepository = OrientationSensorDataSource(context)
    val locationWeatherRepository: LocationWeatherRepository =
        LocationWeatherRepositoryImpl(GpsLocationDataSource(context), endpointConfig)
    val multiplayerRepository: MultiplayerRepository = MultiplayerWebSocketClient(endpointConfig)
    val deviceResourceMonitor = DeviceResourceMonitor(context)

    val selectOffloadTierUseCase = SelectOffloadTierUseCase()
    val extractMazeFromPhotoUseCase = ExtractMazeFromPhotoUseCase(mazeRepository, selectOffloadTierUseCase)
    val stepBallPhysicsUseCase = StepBallPhysicsUseCase()
    val computeBearingToMazeUseCase = ComputeBearingToMazeUseCase()
    val manageMazeCrudUseCase = ManageMazeCrudUseCase(mazeRepository)
}
