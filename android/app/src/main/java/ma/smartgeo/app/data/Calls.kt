package ma.smartgeo.app.data

import org.json.JSONObject

// Video calls from the admin (server: /api/calls).
// The phone never calls: it receives a WebRTC offer and sends back its answer.

/** A call ringing for this agent: its id + the admin's WebRTC offer (complete SDP). */
data class IncomingCall(val id: Long, val offer: String)

object CallApi {

    /** GET /api/calls/incoming: the call ringing for me, or null (204 = nobody is calling). */
    suspend fun incoming(): IncomingCall? {
        val text = ApiClient.get("/api/calls/incoming")
        if (text.isBlank()) return null
        val json = JSONObject(text)
        return IncomingCall(json.getLong("id"), json.getString("offer"))
    }

    /** GET /api/calls/{id}: RINGING, ACCEPTED, REFUSED, ENDED or MISSED. */
    suspend fun status(id: Long): String =
        JSONObject(ApiClient.get("/api/calls/$id")).getString("status")

    /** PUT /api/calls/{id}/answer: "Accepter" with the phone's WebRTC answer. */
    suspend fun answer(id: Long, sdp: String) {
        ApiClient.putJson("/api/calls/$id/answer", JSONObject().put("answer", sdp))
    }

    /** PUT /api/calls/{id}/refuse */
    suspend fun refuse(id: Long) {
        ApiClient.putJson("/api/calls/$id/refuse", null)
    }

    /** PUT /api/calls/{id}/end: hang up. */
    suspend fun end(id: Long) {
        ApiClient.putJson("/api/calls/$id/end", null)
    }
}
