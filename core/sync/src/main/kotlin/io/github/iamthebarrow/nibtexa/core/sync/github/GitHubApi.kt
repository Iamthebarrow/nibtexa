package io.github.iamthebarrow.nibtexa.core.sync.github

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.URLEncoder
import java.util.Base64

/**
 * The parts of GitHub's REST API the app uses (ADR-0009). Nothing is cloned: folders are listed as they are opened, and a save sends only
 * the files it changes. Every method blocks, so call it off the main thread.
 */
class GitHubApi(private val config: GitHubConfig, private val session: GitHubSession, private val http: Http) {

    @Volatile
    private var canceled = false

    /** Stops what is running. This object can't be used again. */
    fun cancel() {
        canceled = true
        http.cancel()
    }

    /** The account's name. */
    fun login(): String = get("/user").json()?.text("login") ?: throw unexpected()

    /** The repositories the app was allowed to use and the person may write to, by name. */
    fun repositories(): List<Repo> = pages("/user/installations", "installations")
        .filter { it["suspended_at"].let { at -> at == null || at is JsonNull } }
        .mapNotNull { it.number("id") }
        .flatMap { id -> pages("/user/installations/$id/repositories", "repositories") }
        .filter { it.flag("archived") != true && it.child("permissions")?.flag("push") != false }
        .mapNotNull { r ->
            val name = r.text("full_name")?.takeIf(NAME::matches) ?: return@mapNotNull null
            Repo(name, r.flag("private") ?: false, r.text("default_branch") ?: "main")
        }
        .distinctBy { it.fullName }.sortedBy { it.fullName.lowercase() }

    /** The names of the repository's branches. Empty if nothing was ever committed. */
    fun branches(repo: String): List<String> = pages("${path(repo)}/branches", null).mapNotNull { it.text("name") }

    /** The branch as it is now, or null if the repository is empty. */
    fun snapshot(repo: String, branch: String): Snapshot? {
        val ref = call("GET", "${path(repo)}/git/ref/heads/${segments(branch)}")
        if (ref.code == CONFLICT) return null
        val commit = ok(ref).json()?.child("object")?.text("sha") ?: throw unexpected()
        val tree = get("${path(repo)}/git/commits/$commit").json()?.child("tree")?.text("sha") ?: throw unexpected()
        return Snapshot(repo, commit, tree)
    }

    /** A branch at one commit. Folders are fetched when first asked for. */
    inner class Snapshot internal constructor(private val repo: String, val commit: String, internal val tree: String) {
        private val folders = mutableMapOf<String, Map<String, TreeEntry>>()

        private fun list(sha: String) = folders.getOrPut(sha) {
            get("${path(repo)}/git/trees/$sha").json()?.objects("tree").orEmpty().mapNotNull { e ->
                val name = e.text("path") ?: return@mapNotNull null
                name to TreeEntry(e.text("type").orEmpty(), e.text("sha").orEmpty(), e.text("mode").orEmpty())
            }.toMap()
        }

        /** What is at [path] (parts between slashes), or null. A file where a folder should be is [GitHubError.Blocked]. */
        internal fun at(path: String): TreeEntry? {
            var here = TreeEntry("tree", tree, "")
            val parts = path.split('/').filter { it.isNotEmpty() }
            for ((i, part) in parts.withIndex()) {
                if (here.type != "tree") throw GitHubException(GitHubError.Blocked(parts.take(i).joinToString("/")))
                here = list(here.sha)[part] ?: return null
            }
            return here
        }

        /** What is in [folder] ("" for the top), folders first. Empty if it isn't there. */
        fun entries(folder: String): List<RepoEntry> {
            val here = at(folder)?.takeIf { it.type == "tree" } ?: return emptyList()
            return list(here.sha).map { (name, e) -> RepoEntry(name, e.type == "tree") }
                .sortedWith(compareByDescending<RepoEntry> { it.folder }.thenBy { it.name.lowercase() })
        }
    }

    internal class TreeEntry(val type: String, val sha: String, val mode: String) {
        /** An ordinary file, not a link or another repository. */
        val file: Boolean get() = type == "blob" && mode != "120000"
    }

    /** Uploads [bytes] and returns their id. Nothing shows in the repository until a commit uses them. */
    internal fun upload(repo: String, bytes: ByteArray): String = post(
        "${path(repo)}/git/blobs",
        buildJsonObject { put("content", Base64.getEncoder().encodeToString(bytes)); put("encoding", "base64") },
    ).text("sha") ?: throw unexpected()

    /** A commit of [changes] (path to blob id, or null to delete) on top of [on], not yet on any branch. Returns its id and web address. */
    internal fun commit(repo: String, on: Snapshot, changes: Map<String, String?>, message: String): Pair<String, String?> {
        val tree = post("${path(repo)}/git/trees", buildJsonObject {
            put("base_tree", on.tree)
            put("tree", buildJsonArray {
                for ((file, sha) in changes) add(buildJsonObject {
                    put("path", file)
                    put("mode", on.at(file)?.mode?.takeIf { it.isNotEmpty() } ?: "100644")
                    put("type", "blob")
                    put("sha", sha?.let(::JsonPrimitive) ?: JsonNull)
                })
            })
        }).text("sha") ?: throw unexpected()
        // Without an author, GitHub signs it as whoever is signed in.
        val commit = post("${path(repo)}/git/commits", buildJsonObject {
            put("message", message)
            put("tree", tree)
            put("parents", buildJsonArray { add(JsonPrimitive(on.commit)) })
        })
        return (commit.text("sha") ?: throw unexpected()) to webUrl(commit.text("html_url"))
    }

    /** Moves [branch] on to [commit]. False if the branch has moved since; it is never forced. */
    internal fun advance(repo: String, branch: String, commit: String): Boolean {
        val answer = call("PATCH", "${path(repo)}/git/refs/heads/${segments(branch)}", buildJsonObject { put("sha", commit); put("force", false) })
        if (answer.code == UNPROCESSABLE && FAST_FORWARD.containsMatchIn(message(answer))) return false
        ok(answer)
        return true
    }

    /** The first file of an empty repository, which has to go in this way. Returns the commit's web address. */
    internal fun createFirst(repo: String, file: String, bytes: ByteArray, message: String): String? {
        val answer = call("PUT", "${path(repo)}/contents/${segments(file)}", buildJsonObject {
            put("message", message)
            put("content", Base64.getEncoder().encodeToString(bytes))
        })
        return webUrl(ok(answer).json()?.child("commit")?.text("html_url"))
    }

    // ---- Requests -----------------------------------------------------------------------

    private fun webUrl(url: String?) = url?.takeIf { it.startsWith("${config.web}/") }

    private fun path(repo: String): String {
        require(NAME.matches(repo)) { "Not a repository name" }
        return "/repos/$repo"
    }

    private fun segments(path: String) = path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    private fun get(path: String) = ok(call("GET", path))
    private fun post(path: String, body: JsonObject) = ok(call("POST", path, body)).json() ?: throw unexpected()

    /** Every object in a list that comes in pages, in the answer itself or under [key]. */
    private fun pages(path: String, key: String?): List<JsonObject> = buildList {
        for (page in 1..MAX_PAGES) {
            val answer = call("GET", "$path?per_page=$PER_PAGE&page=$page")
            if (answer.code == CONFLICT) return@buildList
            val element: JsonElement? = ok(answer).element()
            val items = if (key == null) (element as? JsonArray).orEmpty().filterIsInstance<JsonObject>() else (element as? JsonObject)?.objects(key).orEmpty()
            addAll(items)
            if (items.size < PER_PAGE) return@buildList
        }
    }

    private fun call(method: String, path: String, body: JsonObject? = null): HttpAnswer {
        val token = checked { session.token() }
        val answer = send(method, path, body, token)
        if (answer.code != UNAUTHORIZED) return answer
        val again = send(method, path, body, checked { session.tokenAfter(token) })
        if (again.code == UNAUTHORIZED) throw GitHubException(GitHubError.SignedOut)
        return again
    }

    private fun send(method: String, path: String, body: JsonObject?, token: String): HttpAnswer {
        val headers = buildMap {
            put("Accept", "application/vnd.github+json")
            put("Authorization", "Bearer $token")
            put("X-GitHub-Api-Version", API_VERSION)
            put("User-Agent", USER_AGENT)
            if (body != null) put("Content-Type", "application/json; charset=utf-8")
        }
        return checked { http.reaching { send(method, config.api + path, headers, body?.toString()?.toByteArray()) } }
    }

    private inline fun <T> checked(block: () -> T): T {
        if (canceled) throw GitHubException(GitHubError.Canceled)
        return try {
            block()
        } catch (e: GitHubException) {
            throw if (canceled) GitHubException(GitHubError.Canceled, e) else e
        }
    }

    /** [answer], if it is one. */
    private fun ok(answer: HttpAnswer): HttpAnswer = when {
        answer.code in 200..299 -> answer
        answer.code == 429 || answer.code == 403 && (answer.headers["x-ratelimit-remaining"] == "0" || "retry-after" in answer.headers) ->
            throw GitHubException(GitHubError.TooManyRequests)
        // A renamed repository answers with where it went: choosing it again is safer than following.
        answer.code in 300..399 || answer.code == 404 || answer.code == 410 -> throw GitHubException(GitHubError.NoAccess)
        answer.code == 403 && message(answer).contains("not accessible", ignoreCase = true) -> throw GitHubException(GitHubError.NoAccess)
        answer.code >= 500 -> throw GitHubException(GitHubError.Offline)
        else -> throw GitHubException(GitHubError.Refused(message(answer).ifEmpty { "HTTP ${answer.code}" }))
    }

    private fun message(answer: HttpAnswer) = answer.json()?.text("message").orEmpty()
    private fun unexpected() = GitHubException(GitHubError.Refused("unexpected answer"))

    private companion object {
        /** `owner/name`, as GitHub allows them. */
        val NAME = Regex("[A-Za-z0-9-]+/(?!\\.{1,2}$)[A-Za-z0-9._-]+")
        val FAST_FORWARD = Regex("fast[ -]forward", RegexOption.IGNORE_CASE)

        /** The version of the API this was written against, so that GitHub's later changes don't reach the app. */
        const val API_VERSION = "2026-03-10"
        const val PER_PAGE = 100
        const val MAX_PAGES = 20
        const val UNAUTHORIZED = 401
        const val CONFLICT = 409
        const val UNPROCESSABLE = 422
    }
}
