package io.github.iamthebarrow.nibtexa.github

import android.util.Log
import io.github.iamthebarrow.nibtexa.core.sync.github.GitHubApi
import io.github.iamthebarrow.nibtexa.core.sync.github.GitHubConfig
import io.github.iamthebarrow.nibtexa.core.sync.github.GitHubSession
import io.github.iamthebarrow.nibtexa.core.sync.github.GitHubSignIn
import io.github.iamthebarrow.nibtexa.core.sync.github.GitHubTokens
import io.github.iamthebarrow.nibtexa.core.sync.github.SavePlace
import io.github.iamthebarrow.nibtexa.core.sync.github.TokenBox
import io.github.iamthebarrow.nibtexa.core.sync.github.UrlHttp
import java.io.File
import java.io.IOException

/**
 * NibTeXa's own GitHub App. Both values are public: they only say which app is asking. A build with its own app changes them here,
 * and one without them says that saving to GitHub isn't set up (docs/development/RELEASING.md).
 */
object NibTeXaOnGitHub {
    const val CLIENT_ID = ""
    const val SLUG = ""
}

/** Everything saving to GitHub needs (ADR-0009). Nothing here uses the network until someone asks. */
class GitHubServices(
    val config: GitHubConfig,
    box: TokenBox,
    val places: PlaceStore,
    /** Clears what the older Git sync left behind, once it isn't needed. */
    val forgetOldSync: () -> Unit = {},
) {
    val signIn = GitHubSignIn(config, UrlHttp())
    val session = GitHubSession(box, signIn)

    /** One for each thing that can be stopped. */
    fun api() = GitHubApi(config, session, UrlHttp())
}

/** The sign-in in a [TokenStore], encrypted. */
class SealedTokenBox(private val store: TokenStore) : TokenBox {
    override fun load(): GitHubTokens? = store.load()?.let(GitHubTokens::decode)
    override fun save(tokens: GitHubTokens) = store.save(tokens.encode())
    override fun clear() = store.clear()
}

/**
 * Where each booklet was last saved, in [file]. On this device only and never in a backup, as it is of no use without the sign-in.
 * Call it off the main thread.
 */
class PlaceStore(private val file: File) {
    @Synchronized
    fun of(bookletId: String): SavePlace? = all()[bookletId]

    @Synchronized
    fun save(bookletId: String, place: SavePlace) {
        val tmp = File(file.parentFile, "${file.name}.tmp")
        file.parentFile?.mkdirs()
        tmp.writeText(SavePlace.encode(all() + (bookletId to place)))
        if (!tmp.renameTo(file)) throw IOException("Cannot store the place")
    }

    private fun all(): Map<String, SavePlace> = try {
        if (file.isFile) SavePlace.decode(file.readText()) else emptyMap()
    } catch (e: IOException) {
        Log.w("PlaceStore", "The saved places can't be read", e)
        emptyMap()
    }
}
