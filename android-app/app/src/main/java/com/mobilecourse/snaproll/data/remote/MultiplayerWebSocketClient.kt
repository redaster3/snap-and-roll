package com.mobilecourse.snaproll.data.remote

import com.mobilecourse.snaproll.domain.model.OpponentState
import com.mobilecourse.snaproll.domain.repository.MultiplayerRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

class MultiplayerWebSocketClient(
    private val endpointConfig: EndpointConfig
) : MultiplayerRepository {

    private var webSocket: WebSocket? = null
    private val opponents = ConcurrentHashMap<String, OpponentState>()

    override fun joinRoom(
        mazeId: String,
        playerId: String,
        displayName: String
    ): Flow<Map<String, OpponentState>> = callbackFlow {
        opponents.clear()
        val url = endpointConfig.webSocketUrl(mazeId, playerId, displayName)
        val request = Request.Builder().url(url).build()

        val ws = endpointConfig.okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    val obj = JSONObject(text)
                    val type = obj.optString("type")
                    val pid = obj.optString("player_id")
                    if (pid.isBlank() || pid == playerId) return
                    when (type) {
                        "pos" -> {
                            opponents[pid] = OpponentState(
                                playerId = pid,
                                displayName = obj.optString("display_name", "Racer"),
                                x = obj.optDouble("x", 0.0).toFloat(),
                                y = obj.optDouble("y", 0.0).toFloat(),
                                finishedMs = if (obj.has("finished_ms") && !obj.isNull("finished_ms")) {
                                    obj.optInt("finished_ms")
                                } else null
                            )
                            trySend(opponents.toMap())
                        }
                        "player_left" -> {
                            opponents.remove(pid)
                            trySend(opponents.toMap())
                        }
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                // Keep flow open cleanly without crashing if offline
            }
        })
        webSocket = ws

        awaitClose {
            leaveRoom()
        }
    }

    override fun sendPosition(x: Float, y: Float, finishedMs: Int?) {
        val json = JSONObject().apply {
            put("type", "pos")
            put("x", x.toDouble())
            put("y", y.toDouble())
            if (finishedMs != null) put("finished_ms", finishedMs)
        }
        webSocket?.send(json.toString())
    }

    override fun leaveRoom() {
        webSocket?.close(1000, "Leaving race room")
        webSocket = null
        opponents.clear()
    }
}
