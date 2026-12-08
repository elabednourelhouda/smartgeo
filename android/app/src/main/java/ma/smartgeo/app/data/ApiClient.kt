package ma.smartgeo.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

// Talks to the SmartGeo Spring Boot server.
// Default address "localhost" works thanks to the adb tunnel (cable): run once after each plug-in
//   adb -d reverse tcp:8080 tcp:8080
// Without cable: start a Cloudflare tunnel on the PC and type its https address on the login screen
// ("Adresse du serveur"). The address is remembered on the phone.
object ApiClient {

    const val DEFAULT_SERVER = "http://localhost:8080"
    private const val PREFS = "smartgeo_server"
    private const val KEY_URL = "url"
    private val LOCAL_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2")

    /** Server address used for every call, e.g. "https://xxxx.trycloudflare.com". */
    @Volatile
    var baseUrl: String = DEFAULT_SERVER
        private set

    /** Reads the address saved on the phone (call once when the app starts). */
    fun loadServer(context: Context) {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_URL, null)
        baseUrl = saved ?: DEFAULT_SERVER
    }

    /** Uses and remembers a new address (already cleaned by [cleanServer]). */
    fun saveServer(context: Context, url: String) {
        baseUrl = url
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_URL, url).apply()
    }

    /**
     * What the user typed → "scheme://host[:port]", or null if it is not an address.
     * Empty = default (cable). No scheme = https (http only for localhost / 10.0.2.2).
     */
    fun cleanServer(input: String): String? {
        val text = input.trim()
        if (text.isEmpty()) return DEFAULT_SERVER
        val withScheme = if (text.startsWith("http://") || text.startsWith("https://")) text else "https://$text"
        val uri = try {
            URI.create(withScheme)
        } catch (e: IllegalArgumentException) {
            return null
        }
        val host = uri.host
        if (host.isNullOrBlank() || host.contains(' ')) return null
        val scheme = if (!text.contains("://") && host in LOCAL_HOSTS) "http" else uri.scheme
        val port = if (uri.port == -1) "" else ":${uri.port}"
        return "$scheme://$host$port"
    }

    /** Short label for the screen: "localhost:8080 (câble)" or the host name. */
    fun serverLabel(): String {
        val uri = URI.create(baseUrl)
        if (uri.host !in LOCAL_HOSTS) return uri.host
        val port = if (uri.port == -1) "" else ":${uri.port}"
        return "${uri.host}$port (câble)"
    }

    /** JWT token received at login, sent with every call ("Authorization: Bearer ..."). */
    @Volatile
    var token: String? = null

    /** The server answered with an error (code = 400, 401, 403...). */
    class ApiException(val code: Int, message: String) : IOException(message)

    /** A file to upload (name + content). */
    class FilePart(val name: String, val bytes: ByteArray)

    suspend fun get(path: String): String = send("GET", path, null)

    /** Downloads a file (e.g. a voice message) with the login token. */
    suspend fun getBytes(path: String): ByteArray = withContext(Dispatchers.IO) {
        val connection = open("GET", path)
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw ApiException(code, "Fichier indisponible (erreur $code).")
            connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    suspend fun postJson(path: String, body: JSONObject): String = send("POST", path, body.toString())

    suspend fun putJson(path: String, body: JSONObject?): String = send("PUT", path, body?.toString())

    /** Form with text fields + an optional file (used for messages). */
    suspend fun postMultipart(path: String, fields: Map<String, String>, file: FilePart?): String =
        withContext(Dispatchers.IO) {
            val boundary = "----SmartGeo" + System.currentTimeMillis()
            val connection = open("POST", path).apply {
                doOutput = true
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }
            try {
                connection.outputStream.use { out ->
                    fun line(text: String) = out.write((text + "\r\n").toByteArray(Charsets.UTF_8))
                    fields.forEach { (name, value) ->
                        line("--$boundary")
                        line("Content-Disposition: form-data; name=\"$name\"")
                        line("")
                        line(value)
                    }
                    if (file != null) {
                        line("--$boundary")
                        line("Content-Disposition: form-data; name=\"file\"; filename=\"${file.name.replace("\"", "_")}\"")
                        line("Content-Type: application/octet-stream")
                        line("")
                        out.write(file.bytes)
                        line("")
                    }
                    line("--$boundary--")
                }
                readResponse(connection)
            } finally {
                connection.disconnect()
            }
        }

    // ===== Inside =====

    private suspend fun send(method: String, path: String, jsonBody: String?): String =
        withContext(Dispatchers.IO) {
            val connection = open(method, path)
            try {
                if (jsonBody != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    connection.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
                }
                readResponse(connection)
            } finally {
                connection.disconnect()
            }
        }

    private fun open(method: String, path: String): HttpURLConnection =
        (URI.create(baseUrl + path).toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/json")
            token?.let { setRequestProperty("Authorization", "Bearer $it") }
        }

    private fun readResponse(connection: HttpURLConnection): String {
        val code = connection.responseCode
        val ok = code in 200..299
        val stream = if (ok) connection.inputStream else connection.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        if (!ok) throw ApiException(code, errorText(code, text))
        return text
    }

    /** Server error → French message: { "message": "..." }, plain text, or a generic message. */
    private fun errorText(code: Int, body: String): String {
        if (code == 401) return "Session expirée : reconnectez-vous."
        val fromJson = try {
            JSONObject(body).optString("message")
        } catch (e: JSONException) {
            ""
        }
        return when {
            fromJson.isNotBlank() -> fromJson
            body.isNotBlank() && body.length < 200 -> body
            else -> "Erreur $code"
        }
    }
}