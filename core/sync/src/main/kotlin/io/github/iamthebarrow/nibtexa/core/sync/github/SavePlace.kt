package io.github.iamthebarrow.nibtexa.core.sync.github

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** What a booklet is saved to GitHub as. */
enum class SaveFormat {
    /** `<name>.pdf`. */
    PDF,

    /** A LaTeX project in a folder of its own, `<name>/`. */
    LATEX,

    /** `<name>.md`, with its pictures in `images/` beside it. */
    MARKDOWN,
    ;

    /** Where the exporter's file [path] goes, inside the chosen folder. */
    fun place(name: String, path: String): String = when (this) {
        PDF -> "$name.pdf"
        LATEX -> "$name/$path"
        MARKDOWN -> if (path == "main.md") "$name.md" else path
    }

    /** Whether [path], inside the chosen folder, is one of this format's files. */
    fun owns(name: String, path: String): Boolean = when (this) {
        PDF -> path == "$name.pdf"
        LATEX -> path.startsWith("$name/")
        MARKDOWN -> path == "$name.md" || path.startsWith(SHARED)
    }

    companion object {
        /** The folder that every Markdown file beside it uses. */
        const val SHARED = "images/"
    }
}

/**
 * Where a booklet is saved on GitHub, and what the app last put there. Kept on the device; not in the repository, so nothing of the
 * app's own is ever added to it.
 *
 * @property known each file the app wrote, and the id of what it wrote: a file with another id was changed by someone else.
 * @property sent the same for a save whose answer never came: it may have arrived or not.
 * @property copies files that are someone else's, and where the app's version goes instead ([ConflictChoice.KEEP_BOTH]).
 */
@Serializable
data class SavePlace(
    val repo: String,
    val branch: String,
    val folder: String = "",
    val name: String,
    val formats: Set<SaveFormat> = setOf(SaveFormat.PDF),
    val known: Map<String, String> = emptyMap(),
    val sent: Map<String, String> = emptyMap(),
    val copies: Map<String, String> = emptyMap(),
    /** When it was last saved, in epoch milliseconds. */
    val savedAt: Long? = null,
) {
    fun path(inFolder: String): String = if (folder.isEmpty()) inFolder else "$folder/$inFolder"

    /**
     * This place with what is known of [old]. Another repository, branch, folder or name starts from nothing. A format no longer
     * chosen is forgotten, so its files stay on GitHub as they are.
     */
    fun after(old: SavePlace?): SavePlace {
        if (old == null || old.repo != repo || old.branch != branch || old.folder != folder || old.name != name) return copy(known = emptyMap(), sent = emptyMap(), copies = emptyMap(), savedAt = null)
        fun kept(path: String) = formats.any { it.owns(name, path.removePrefix(path(""))) }
        val copies = old.copies.filterKeys(::kept)
        fun Map<String, String>.kept() = filterKeys { kept(it) || it in copies.values }
        return copy(known = old.known.kept(), sent = old.sent.kept(), copies = copies, savedAt = old.savedAt)
    }

    companion object {
        private val JSON = Json { ignoreUnknownKeys = true }
        private val PLACES = MapSerializer(String.serializer(), serializer())

        fun encode(places: Map<String, SavePlace>): String = JSON.encodeToString(PLACES, places)

        /** Places by booklet id; empty if [text] can't be read, so the next save asks where to go. */
        fun decode(text: String): Map<String, SavePlace> = runCatching { JSON.decodeFromString(PLACES, text) }.getOrDefault(emptyMap())
    }
}

/** Names that are safe as a file or folder on GitHub, and on every computer it is then downloaded to. */
object RepoNames {
    private val FORBIDDEN = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
    private const val MAX = 100

    fun isValid(name: String): Boolean =
        name.isNotBlank() && name == name.trim() && name.length <= MAX && !FORBIDDEN.containsMatchIn(name) && !name.startsWith(".") && !name.endsWith(".")

    /** [title] as a valid name, or null if nothing usable is left. */
    fun of(title: String): String? = title.replace(FORBIDDEN, "-").trim().trim('.', ' ').take(MAX).trim('.', ' ').takeIf(::isValid)

    /** Whether each part of [folder] could be a name here. Folders already in the repository may be anything. */
    fun isFolder(folder: String): Boolean = folder.isEmpty() || folder.split('/').all { it.isNotEmpty() && it != "." && it != ".." && !it.equals(".git", ignoreCase = true) }
}
