package io.github.iamthebarrow.nibtexa.core.sync.github

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The GitHub App people sign in to. Neither value is a secret: signing in with a code needs no client secret, and there is none.
 * [web] and [api] are changed only by tests.
 *
 * @property slug the app's name in its address, `github.com/apps/<slug>`.
 */
class GitHubConfig(val clientId: String, val slug: String, val web: String = "https://github.com", val api: String = "https://api.github.com") {
    /** False in a build made without a registered app: signing in can't work there. */
    val ready: Boolean get() = clientId.isNotBlank() && slug.isNotBlank()

    /** Where someone chooses which repositories the app may use. */
    val installUrl: String get() = "$web/apps/$slug/installations/new"

    /** Where the code is entered. */
    val codeUrl: String get() = "$web/login/device"
}

/** Why something with GitHub didn't work. Nothing here ever holds a token. */
sealed interface GitHubError {
    /** Not signed in, or GitHub no longer accepts the sign-in. */
    data object SignedOut : GitHubError

    /** GitHub couldn't be reached, or had a problem of its own. */
    data object Offline : GitHubError

    /** The repository or branch isn't there, or the app isn't allowed to use it. GitHub doesn't say which. */
    data object NoAccess : GitHubError

    data object TooManyRequests : GitHubError

    /** A folder has the file's name, or a file has the folder's. */
    data class Blocked(val path: String) : GitHubError

    /** Others kept changing the branch while this tried to save. */
    data object Busy : GitHubError

    data object Canceled : GitHubError

    /** GitHub said no, in its own words: a protected branch, for example. */
    data class Refused(val detail: String) : GitHubError
}

class GitHubException(val error: GitHubError, cause: Throwable? = null) : Exception(error.toString(), cause)

/** A repository the app may write to. */
data class Repo(val fullName: String, val private: Boolean, val defaultBranch: String)

/** A file or folder in a repository. */
data class RepoEntry(val name: String, val folder: Boolean)

/** What someone types at [url] to sign in. */
data class SignInCode(val userCode: String, val url: String, val deviceCode: String, val intervalSeconds: Int, val expiresInSeconds: Int)

/** A sign-in. Times are in epoch milliseconds, and null for one that doesn't end. */
@Serializable
data class GitHubTokens(val access: String, val accessUntil: Long? = null, val refresh: String? = null, val refreshUntil: Long? = null, val login: String = "") {
    override fun toString() = "GitHubTokens($login, ***)"

    fun encode(): String = JSON.encodeToString(serializer(), this)

    companion object {
        private val JSON = Json { ignoreUnknownKeys = true }

        /** Null if [text] isn't one. */
        fun decode(text: String): GitHubTokens? = runCatching { JSON.decodeFromString(serializer(), text) }.getOrNull()
    }
}
