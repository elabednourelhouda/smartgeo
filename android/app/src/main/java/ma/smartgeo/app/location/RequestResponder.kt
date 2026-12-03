package ma.smartgeo.app.location

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ma.smartgeo.app.data.ApiClient
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

// Answers the admin's position requests, following the user's choices:
// - sharing paused            → REFUSED (a request never bypasses the user's choice)
// - sharing active + auto ON  → sends the current position → TRANSMITTED
// - sharing active + auto OFF → stays DELIVERED (expires after 2 min on the server)
object RequestResponder {

    private val lock = Mutex()

    /**
     * @param sharingActive true if the user is sharing (not paused)
     * @param autoAnswer    the "Répondre automatiquement aux demandes" setting
     * @param position      the last GPS position (body for POST /api/positions), or null
     */
    suspend fun answerPending(sharingActive: Boolean, autoAnswer: Boolean, position: JSONObject?) = lock.withLock {
        val requests = try {
            JSONArray(ApiClient.get("/api/location-requests"))
        } catch (e: IOException) {
            return@withLock   // offline: try again next time
        } catch (e: JSONException) {
            return@withLock
        }

        for (i in 0 until requests.length()) {
            val request = requests.getJSONObject(i)
            val status = request.getString("status")
            if (status != "PENDING" && status != "DELIVERED") continue
            val id = request.getLong("id")

            try {
                if (status == "PENDING") setStatus(id, "DELIVERED", null)   // "Reçue par le téléphone"
                when {
                    !sharingActive -> setStatus(id, "REFUSED", null)
                    autoAnswer -> {
                        // Send the current position, then link it to the request
                        val positionId = position?.let {
                            JSONObject(ApiClient.postJson("/api/positions", it)).getLong("id")
                        }
                        // positionId null = the server uses the last position it has
                        setStatus(id, "TRANSMITTED", positionId)
                    }
                    else -> {
                        // automatic answer turned off: the request stays "Reçue" and expires
                    }
                }
            } catch (e: IOException) {
                // network problem or request already answered: try again next time
            } catch (e: JSONException) {
                // unexpected answer: try again next time
            }
        }
    }

    // PUT /api/location-requests/{id}/status
    private suspend fun setStatus(id: Long, status: String, positionId: Long?) {
        val body = JSONObject().put("status", status)
        if (positionId != null) body.put("positionId", positionId)
        ApiClient.putJson("/api/location-requests/$id/status", body)
    }
}