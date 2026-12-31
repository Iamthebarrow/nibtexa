package io.github.iamthebarrow.nibtexa.core.sync.github

import kotlinx.serialization.json.JsonObject
import java.net.URLEncoder

/**
 * Signing in with a short code typed on GitHub (its "device flow"). The app never sees a password, and needs no secret of its own.
 */
class GitHubSignIn(private val config: GitHubConfig, private val http: Http, private val now: () -> Long = System::currentTimeMillis) {

    sealed interface Answer {
        /** Not typed yet: ask again after [waitSeconds]. */
        data class Waiting(val waitSeconds: Int) : Answer
        data class Done(val tokens: GitHubTokens) : Answer

        /** The code ran out, or was already used. */
        data object Expired : Answer

        /** The person chose Cancel on GitHub. */
        data object Denied : Answer
    }

    fun start(): SignInCode {
        val answer = post("/login/device/code", "client_id" to config.clientId)
        val code = answer.text("user_code") ?: throw refused(answer)
        return SignInCode(
            userCode = code,
            // Only GitHub's own page is ever opened, whatever the answer says.
            url = answer.text("verification_uri")?.takeIf { it.startsWith("${config.web}/") } ?: config.codeUrl,
            deviceCode = answer.text("device_code") ?: throw refused(answer),
            intervalSeconds = answer.number("interval")?.toInt() ?: DEFAULT_INTERVAL,
            expiresInSeconds = answer.number("expires_in")?.toInt() ?: DEFAULT_EXPIRY,
        )
    }

    /** Asks once whether [code] has been typed. [waitSeconds] is how long the last wait was. */
    fun check(code: SignInCode, waitSeconds: Int = code.intervalSeconds): Answer {
        val answer = post(TOKEN_PATH, "client_id" to config.clientId, "device_code" to code.deviceCode, "grant_type" to "urn:ietf:params:oauth:grant-type:device_code")
        return when (answer.text("error")) {
            null -> Answer.Done(tokens(answer, "") ?: throw refused(answer))
            "authorization_pending" -> Answer.Waiting(waitSeconds)
            "slow_down" -> Answer.Waiting(answer.number("interval")?.toInt() ?: (waitSeconds + SLOWER))
            "expired_token", "incorrect_device_code", "bad_verification_code" -> Answer.Expired
            "access_denied" -> Answer.Denied
            else -> throw refused(answer)
        }
    }

    /** A new sign-in from [old]'s refresh token, which works once. */
    fun renew(old: GitHubTokens): GitHubTokens {
        val refresh = old.refresh ?: throw GitHubException(GitHubError.SignedOut)
        val answer = post(TOKEN_PATH, "client_id" to config.clientId, "grant_type" to "refresh_token", "refresh_token" to refresh)
        return when (answer.text("error")) {
            null -> tokens(answer, old.login) ?: throw refused(answer)
            // GitHub has several words for a refresh token that is used up, but any of them means signing in again.
            "bad_refresh_token", "expired_token", "invalid_grant", "unauthorized" -> throw GitHubException(GitHubError.SignedOut)
            else -> throw refused(answer)
        }
    }

    private fun tokens(answer: JsonObject, login: String): GitHubTokens? {
        val access = answer.text("access_token") ?: return null
        fun until(key: String) = answer.number(key)?.let { now() + it * 1000 }
        return GitHubTokens(access, until("expires_in"), answer.text("refresh_token"), until("refresh_token_expires_in"), login)
    }

    private fun post(path: String, vararg form: Pair<String, String>): JsonObject {
        val body = form.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
        val headers = mapOf("Accept" to "application/json", "Content-Type" to "application/x-www-form-urlencoded", "User-Agent" to USER_AGENT)
        val answer = http.reaching { send("POST", config.web + path, headers, body.toByteArray()) }
        if (answer.code >= 500) throw GitHubException(GitHubError.Offline)
        if (answer.code == 429) throw GitHubException(GitHubError.TooManyRequests)
        return answer.json() ?: throw GitHubException(GitHubError.Refused("HTTP ${answer.code}"))
    }

    /** GitHub's own description only: the rest of the answer could hold a token. */
    private fun refused(answer: JsonObject) = GitHubException(GitHubError.Refused(answer.text("error_description") ?: answer.text("error") ?: "unexpected answer"))

    private companion object {
        const val TOKEN_PATH = "/login/oauth/access_token"
        const val DEFAULT_INTERVAL = 5
        const val DEFAULT_EXPIRY = 900
        const val SLOWER = 5
    }
}

/** Where the sign-in is kept: encrypted, in the app. */
interface TokenBox {
    fun load(): GitHubTokens?
    fun save(tokens: GitHubTokens)
    fun clear()
}

/** The one sign-in, renewed when it is about to end. Safe from any thread: a refresh token works only once, so only one renewal runs. */
class GitHubSession(private val box: TokenBox, private val signIn: GitHubSignIn, private val now: () -> Long = System::currentTimeMillis) {

    @get:Synchronized
    val tokens: GitHubTokens? get() = box.load()

    @Synchronized
    fun signedIn(tokens: GitHubTokens) = box.save(tokens)

    @Synchronized
    fun signOut() = box.clear()

    /** A token that should work now. */
    @Synchronized
    fun token(): String {
        val tokens = box.load() ?: throw GitHubException(GitHubError.SignedOut)
        val until = tokens.accessUntil
        return if (until != null && until - now() < EARLY_MS) renew(tokens) else tokens.access
    }

    /** A new token after GitHub refused [stale], unless another request already got one. */
    @Synchronized
    fun tokenAfter(stale: String): String {
        val tokens = box.load() ?: throw GitHubException(GitHubError.SignedOut)
        return if (tokens.access != stale) tokens.access else renew(tokens)
    }

    private fun renew(old: GitHubTokens): String = try {
        signIn.renew(old).also(box::save).access
    } catch (e: GitHubException) {
        if (e.error == GitHubError.SignedOut) box.clear()
        throw e
    }

    private companion object {
        const val EARLY_MS = 5 * 60 * 1000L
    }
}
