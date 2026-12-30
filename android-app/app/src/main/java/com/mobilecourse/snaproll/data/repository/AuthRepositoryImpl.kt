package com.mobilecourse.snaproll.data.repository

import android.content.Context
import com.mobilecourse.snaproll.data.remote.EndpointConfig
import com.mobilecourse.snaproll.data.remote.GuestRequestDto
import com.mobilecourse.snaproll.data.remote.LoginRequestDto
import com.mobilecourse.snaproll.data.remote.RegisterRequestDto
import com.mobilecourse.snaproll.domain.model.UserProfile
import com.mobilecourse.snaproll.domain.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

class AuthRepositoryImpl(
    context: Context,
    private val endpointConfig: EndpointConfig
) : AuthRepository {

    private val prefs = context.getSharedPreferences("snaproll_auth", Context.MODE_PRIVATE)
    private val _currentUser = MutableStateFlow(loadSavedUser())
    override val currentUser: StateFlow<UserProfile?> = _currentUser.asStateFlow()

    private fun loadSavedUser(): UserProfile? {
        val token = prefs.getString("token", null) ?: return null
        val id = prefs.getString("id", null) ?: return null
        val email = prefs.getString("email", "") ?: ""
        val name = prefs.getString("display_name", "Racer") ?: "Racer"
        return UserProfile(id, email, name, token)
    }

    private fun saveUser(profile: UserProfile) {
        prefs.edit()
            .putString("id", profile.id)
            .putString("email", profile.email)
            .putString("display_name", profile.displayName)
            .putString("token", profile.token)
            .apply()
        _currentUser.value = profile
    }

    override suspend fun register(email: String, displayName: String, password: String): Result<UserProfile> =
        runCatching {
            val res = endpointConfig.cloudApi().register(
                RegisterRequestDto(email.trim(), displayName.trim(), password)
            )
            UserProfile(res.user.id, res.user.email, res.user.displayName, res.accessToken).also(::saveUser)
        }

    override suspend fun login(email: String, password: String): Result<UserProfile> =
        runCatching {
            val res = endpointConfig.cloudApi().login(LoginRequestDto(email.trim(), password))
            UserProfile(res.user.id, res.user.email, res.user.displayName, res.accessToken).also(::saveUser)
        }

    override suspend fun signInAsGuest(displayName: String): Result<UserProfile> =
        runCatching {
            val res = endpointConfig.cloudApi().guest(GuestRequestDto(displayName))
            UserProfile(res.user.id, res.user.email, res.user.displayName, res.accessToken).also(::saveUser)
        }.recover {
            // Offline guest session so app stays usable without backend connectivity
            val localId = "local-${UUID.randomUUID().toString().take(8)}"
            UserProfile(localId, "$localId@offline.local", displayName, "offline-token").also(::saveUser)
        }

    override fun logout() {
        prefs.edit().clear().apply()
        _currentUser.value = null
    }
}
