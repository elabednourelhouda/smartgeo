package ma.smartgeo.app.location

import android.content.Context
import org.json.JSONObject
import java.io.File

// Offline mode: positions that could not be sent (no internet) are kept in a small file
// on the phone, one JSON per line, and sent later in order (with their real time).
class PendingPositions(context: Context) {

    companion object {
        private const val MAX_POSITIONS = 2000   // about 16 h at one position every 30 s
    }

    private val file = File(context.filesDir, "pending-positions.jsonl")

    @Synchronized
    fun add(position: JSONObject) {
        val lines = all().toMutableList()
        lines.add(position.toString())
        // Too many waiting: forget the oldest ones
        write(if (lines.size > MAX_POSITIONS) lines.takeLast(MAX_POSITIONS) else lines)
    }

    @Synchronized
    fun all(): List<String> =
        if (file.exists()) file.readLines().filter { it.isNotBlank() } else emptyList()

    @Synchronized
    fun count(): Int = all().size

    /** Keeps only the positions that are still waiting. */
    @Synchronized
    fun keepOnly(lines: List<String>) = write(lines)

    private fun write(lines: List<String>) {
        if (lines.isEmpty()) {
            file.delete()
        } else {
            file.writeText(lines.joinToString(separator = "\n", postfix = "\n"))
        }
    }
}