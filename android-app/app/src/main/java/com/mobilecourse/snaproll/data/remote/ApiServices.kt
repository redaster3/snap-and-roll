package com.mobilecourse.snaproll.data.remote

import com.google.gson.annotations.SerializedName
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

// ---------- DTOs ----------
data class RegisterRequestDto(
    val email: String,
    @SerializedName("display_name") val displayName: String,
    val password: String
)

data class LoginRequestDto(
    val email: String,
    val password: String
)

data class GuestRequestDto(
    @SerializedName("display_name") val displayName: String
)

data class UserDto(
    val id: String,
    val email: String,
    @SerializedName("display_name") val displayName: String
)

data class TokenResponseDto(
    @SerializedName("access_token") val accessToken: String,
    val user: UserDto
)

data class MazeCreateDto(
    val title: String,
    val difficulty: String,
    @SerializedName("grid_rows") val gridRows: Int,
    @SerializedName("grid_cols") val gridCols: Int,
    val grid: List<List<Int>>,
    @SerializedName("start_r") val startR: Int,
    @SerializedName("start_c") val startC: Int,
    @SerializedName("goal_r") val goalR: Int,
    @SerializedName("goal_c") val goalC: Int,
    val latitude: Double?,
    val longitude: Double?,
    @SerializedName("weather_condition") val weatherCondition: String,
    @SerializedName("source_mode") val sourceMode: String,
    @SerializedName("raw_bytes") val rawBytes: Int,
    @SerializedName("forwarded_bytes") val forwardedBytes: Int
)

data class MazeUpdateDto(
    val title: String,
    val difficulty: String
)

data class MazeDto(
    val id: String,
    @SerializedName("creator_id") val creatorId: String,
    @SerializedName("creator_name") val creatorName: String,
    val title: String,
    val difficulty: String,
    @SerializedName("grid_rows") val gridRows: Int,
    @SerializedName("grid_cols") val gridCols: Int,
    val grid: List<List<Int>>,
    @SerializedName("start_r") val startR: Int,
    @SerializedName("start_c") val startC: Int,
    @SerializedName("goal_r") val goalR: Int,
    @SerializedName("goal_c") val goalC: Int,
    val latitude: Double?,
    val longitude: Double?,
    @SerializedName("distance_km") val distanceKm: Double?,
    @SerializedName("weather_condition") val weatherCondition: String,
    @SerializedName("source_mode") val sourceMode: String,
    @SerializedName("raw_bytes") val rawBytes: Int,
    @SerializedName("forwarded_bytes") val forwardedBytes: Int
)

data class GhostFrameDto(
    @SerializedName("t_ms") val tMs: Long,
    val x: Float,
    val y: Float
)

data class RunCreateDto(
    @SerializedName("duration_ms") val durationMs: Int,
    val collisions: Int,
    @SerializedName("weather_modifier") val weatherModifier: String,
    @SerializedName("ghost_frames") val ghostFrames: List<GhostFrameDto>
)

data class RunDto(
    val id: String,
    @SerializedName("maze_id") val mazeId: String,
    @SerializedName("player_name") val playerName: String,
    @SerializedName("duration_ms") val durationMs: Int,
    val collisions: Int,
    @SerializedName("weather_modifier") val weatherModifier: String,
    @SerializedName("ghost_frames") val ghostFrames: List<GhostFrameDto>
)

data class ExtractionResponseDto(
    @SerializedName("grid_rows") val gridRows: Int,
    @SerializedName("grid_cols") val gridCols: Int,
    val grid: List<List<Int>>,
    @SerializedName("start_r") val startR: Int,
    @SerializedName("start_c") val startC: Int,
    @SerializedName("goal_r") val goalR: Int,
    @SerializedName("goal_c") val goalC: Int,
    val solvable: Boolean,
    @SerializedName("carved_path") val carvedPath: Boolean,
    val deskewed: Boolean,
    val tier: String,
    @SerializedName("preprocessing_ms") val preprocessingMs: Float,
    @SerializedName("inference_ms") val inferenceMs: Float,
    @SerializedName("total_server_ms") val totalServerMs: Float,
    @SerializedName("raw_bytes") val rawBytes: Int,
    @SerializedName("forwarded_bytes") val forwardedBytes: Int,
    @SerializedName("wall_ratio") val wallRatio: Float
)

data class WeatherDto(
    val condition: String,
    val description: String,
    @SerializedName("temperature_c") val temperatureC: Float,
    @SerializedName("wind_speed_ms") val windSpeedMs: Float,
    val friction: Float,
    @SerializedName("wind_ax") val windAx: Float,
    @SerializedName("wind_ay") val windAy: Float,
    @SerializedName("spotlight_radius") val spotlightRadius: Float,
    val source: String
)

data class HealthDto(
    val status: String,
    val tier: String,
    @SerializedName("bandwidth_reduction_pct") val bandwidthReductionPct: Float? = null,
    @SerializedName("total_frames_processed") val totalFramesProcessed: Int? = null
)

// ---------- Retrofit Interfaces ----------
interface CloudApiService {
    @GET("health")
    suspend fun health(): HealthDto

    @POST("api/v1/auth/register")
    suspend fun register(@Body body: RegisterRequestDto): TokenResponseDto

    @POST("api/v1/auth/login")
    suspend fun login(@Body body: LoginRequestDto): TokenResponseDto

    @POST("api/v1/auth/guest")
    suspend fun guest(@Body body: GuestRequestDto): TokenResponseDto

    @GET("api/v1/mazes")
    suspend fun listMazes(): List<MazeDto>

    @GET("api/v1/mazes/nearby")
    suspend fun nearbyMazes(
        @Query("lat") lat: Double,
        @Query("lon") lon: Double,
        @Query("radius_km") radiusKm: Double = 5000.0
    ): List<MazeDto>

    @POST("api/v1/mazes")
    suspend fun createMaze(
        @Header("Authorization") bearer: String,
        @Body body: MazeCreateDto
    ): MazeDto

    @PUT("api/v1/mazes/{mazeId}")
    suspend fun updateMaze(
        @Header("Authorization") bearer: String,
        @Path("mazeId") mazeId: String,
        @Body body: MazeUpdateDto
    ): MazeDto

    @DELETE("api/v1/mazes/{mazeId}")
    suspend fun deleteMaze(
        @Header("Authorization") bearer: String,
        @Path("mazeId") mazeId: String
    )

    @POST("api/v1/mazes/{mazeId}/runs")
    suspend fun submitRun(
        @Header("Authorization") bearer: String?,
        @Path("mazeId") mazeId: String,
        @Body body: RunCreateDto
    ): RunDto

    @GET("api/v1/mazes/{mazeId}/runs")
    suspend fun getLeaderboard(@Path("mazeId") mazeId: String): List<RunDto>

    @GET("api/v1/weather")
    suspend fun getWeather(@Query("lat") lat: Double, @Query("lon") lon: Double): WeatherDto

    @Multipart
    @POST("api/v1/cloud/extract-maze")
    suspend fun extractMazeCloud(
        @Part file: MultipartBody.Part,
        @Part("grid_size") gridSize: RequestBody
    ): ExtractionResponseDto
}

interface EdgeApiService {
    @GET("health")
    suspend fun health(): HealthDto

    @Multipart
    @POST("api/v1/edge/extract-maze")
    suspend fun extractMazeEdge(
        @Part file: MultipartBody.Part,
        @Part("grid_size") gridSize: RequestBody,
        @Part("forward_to_cloud") forwardToCloud: RequestBody,
        @Part("title") title: RequestBody,
        @Part("latitude") latitude: RequestBody?,
        @Part("longitude") longitude: RequestBody?
    ): ExtractionResponseDto
}
