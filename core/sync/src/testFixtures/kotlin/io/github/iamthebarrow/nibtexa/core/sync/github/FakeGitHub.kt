package io.github.iamthebarrow.nibtexa.core.sync.github

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.Closeable
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Base64
import kotlin.concurrent.thread

/**
 * A stand-in for GitHub on this machine: signing in with a code, and the part of the REST API the app uses, with the same answers and
 * the same refusals. It runs in the unit tests and inside the device tests, so neither needs an account or a network.
 */
class FakeGitHub : Closeable {

    class FakeRepo(val name: String, val branch: String = "main", val private: Boolean = true, val archived: Boolean = false, val canPush: Boolean = true) {
        /** Branch name to commit id. */
        val refs = linkedMapOf<String, String>()
        internal val commits = mutableMapOf<String, Commit>()
        internal val blobs = mutableMapOf<String, ByteArray>()

        /** Every tree as its files, by full path. */
        internal val trees = mutableMapOf<String, Map<String, String>>()
        internal val folders = mutableMapOf<String, Map<String, String>>()
    }

    internal class Commit(val tree: String, val parent: String?, val message: String)

    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val url = "http://127.0.0.1:${server.localPort}"
    val config = GitHubConfig(clientId = "test-client", slug = "test-app", web = url, api = url)

    val repos = linkedMapOf<String, FakeRepo>()

    /** Method and path of every request so far. */
    val requests: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())

    /** What the next questions about the code are answered with, before the sign-in goes through. */
    val signInErrors = ArrayDeque<String>()

    /** False: the code is never typed. */
    @Volatile
    var approved = true

    /** Seconds the app is told to wait between questions. */
    @Volatile
    var interval = 1

    /** Seconds a sign-in lasts. */
    @Volatile
    var lasts = 28_800

    @Volatile
    var refreshError: String? = null

    /** Run once, just before a branch is moved: someone else saving at the same moment. */
    @Volatile
    var beforeAdvance: (() -> Unit)? = null

    /** Answers with this code and message instead, for paths that contain the key. */
    val failures = mutableMapOf<String, Pair<Int, String>>()

    @Volatile
    private var access = "access-0"

    @Volatile
    private var refresh = "refresh-0"
    private var issued = 0

    init {
        thread(isDaemon = true, name = "FakeGitHub") {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (_: Exception) { break }
                thread(isDaemon = true) { runCatching { socket.use(::serve) } }
            }
        }
    }

    override fun close() = server.close()

    /** Ends the sign-in, as someone who removes the app on GitHub does. */
    fun revoke() {
        access = "revoked-${++issued}"
    }

    fun add(repo: FakeRepo, files: Map<String, String> = emptyMap()): FakeRepo {
        repos[repo.name] = repo
        if (files.isNotEmpty()) write(repo, files)
        return repo
    }

    /** Commits [files] (null deletes) as someone else would. */
    @Synchronized
    fun write(repo: FakeRepo, files: Map<String, String?>, branch: String = repo.branch, message: String = "elsewhere") {
        val now = repo.refs[branch]?.let { repo.trees.getValue(repo.commits.getValue(it).tree) }.orEmpty().toMutableMap()
        for ((path, text) in files) if (text == null) now -= path else now[path] = blob(repo, text.toByteArray())
        repo.refs[branch] = commit(repo, tree(repo, now), repo.refs[branch], message)
    }

    /** The files on [branch], by path. */
    @Synchronized
    fun files(repo: FakeRepo, branch: String = repo.branch): Map<String, ByteArray> =
        repo.refs[branch]?.let { repo.trees.getValue(repo.commits.getValue(it).tree).mapValues { (_, sha) -> repo.blobs.getValue(sha) } }.orEmpty()

    fun text(repo: FakeRepo, path: String, branch: String = repo.branch): String? = files(repo, branch)[path]?.toString(Charsets.UTF_8)

    /** The messages on [branch], newest first. */
    @Synchronized
    fun log(repo: FakeRepo, branch: String = repo.branch): List<String> =
        generateSequence(repo.refs[branch]) { repo.commits.getValue(it).parent }.map { repo.commits.getValue(it).message }.toList()

    // ---- Git ----------------------------------------------------------------------------

    private fun hash(kind: String, bytes: ByteArray) = MessageDigest.getInstance("SHA-1").run {
        update("$kind ${bytes.size}\u0000".toByteArray())
        digest(bytes)
    }.joinToString("") { "%02x".format(it) }

    private fun blob(repo: FakeRepo, bytes: ByteArray) = hash("blob", bytes).also { repo.blobs[it] = bytes }

    private fun tree(repo: FakeRepo, files: Map<String, String>): String {
        val sha = hash("tree", files.toSortedMap().toString().toByteArray())
        repo.trees[sha] = files
        repo.folders[sha] = files
        return sha
    }

    private fun commit(repo: FakeRepo, tree: String, parent: String?, message: String): String =
        hash("commit", "$tree $parent $message ${repo.commits.size}".toByteArray()).also { repo.commits[it] = Commit(tree, parent, message) }

    // ---- Requests -----------------------------------------------------------------------

    private class Refusal(val code: Int, message: String) : Exception(message)

    private fun serve(socket: Socket) {
        val input = socket.getInputStream().buffered()
        val (method, target) = input.line().split(' ')
        val headers = generateSequence { input.line().ifEmpty { null } }.associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        val body = ByteArray(headers["content-length"]?.toInt() ?: 0)
        var read = 0
        while (read < body.size) read += input.read(body, read, body.size - read).also { check(it > 0) }
        val path = target.substringBefore('?')
        requests += "$method $path"
        val (code, answer) = try {
            failures.entries.firstOrNull { it.key in path }?.let { throw Refusal(it.value.first, it.value.second) }
            answer(method, path, target.substringAfter('?', ""), headers, body.toString(Charsets.UTF_8))
        } catch (e: Refusal) {
            e.code to obj("message" to e.message)
        } catch (e: Exception) {
            500 to obj("message" to e.toString())
        }
        val bytes = answer.toString().toByteArray()
        socket.getOutputStream().run {
            write("HTTP/1.1 $code X\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
            write(bytes)
            flush()
        }
    }

    private fun InputStream.line(): String {
        val out = java.io.ByteArrayOutputStream()
        while (true) {
            val c = read()
            if (c < 0 || c == '\n'.code) break
            if (c != '\r'.code) out.write(c)
        }
        return out.toString("UTF-8")
    }

    @Synchronized
    private fun answer(method: String, path: String, query: String, headers: Map<String, String>, body: String): Pair<Int, JsonElement> {
        when (path) {
            "/login/device/code" -> return 200 to obj("device_code" to "device", "user_code" to "ABCD-1234", "verification_uri" to "$url/login/device", "expires_in" to 900, "interval" to interval)
            "/login/oauth/access_token" -> return 200 to token(form(body))
        }
        if (headers["authorization"] != "Bearer $access") throw Refusal(401, "Bad credentials")
        val parts = path.split('/').filter { it.isNotEmpty() }.map { URLDecoder.decode(it, "UTF-8") }
        val mine = repos.values.toList()
        when {
            path == "/user" -> return 200 to obj("login" to "tester")
            path == "/user/installations" -> return 200 to obj("total_count" to 1, "installations" to JsonArray(listOf(obj("id" to 7, "suspended_at" to null))))
            path == "/user/installations/7/repositories" -> {
                val page = form(query)["page"]?.toInt() ?: 1
                return 200 to obj("total_count" to mine.size, "repositories" to JsonArray(mine.drop((page - 1) * 100).take(100).map {
                    obj("full_name" to it.name, "private" to it.private, "archived" to it.archived, "default_branch" to it.branch, "permissions" to obj("push" to it.canPush))
                }))
            }
        }
        if (parts.firstOrNull() != "repos") throw Refusal(404, "Not Found")
        val repo = repos["${parts[1]}/${parts[2]}"] ?: throw Refusal(404, "Not Found")
        val rest = parts.drop(3)
        val json = body.takeIf { it.isNotEmpty() }?.let { Json.parseToJsonElement(it).jsonObject }
        fun need(key: String) = json!!.getValue(key).jsonPrimitive.content
        if (rest.first() == "branches") return 200 to JsonArray(repo.refs.keys.map { obj("name" to it) })
        if (method == "PUT" && rest.first() == "contents") {
            if (repo.refs.isNotEmpty()) throw Refusal(422, "\"sha\" wasn't supplied")
            val sha = commit(repo, tree(repo, mapOf(rest.drop(1).joinToString("/") to blob(repo, Base64.getDecoder().decode(need("content"))))), null, need("message"))
            repo.refs[repo.branch] = sha
            return 201 to obj("commit" to obj("sha" to sha, "html_url" to "$url/${repo.name}/commit/$sha"))
        }
        if (repo.refs.isEmpty()) throw Refusal(409, "Git Repository is empty.")
        val what = rest[1]
        val id = rest.drop(2).joinToString("/")
        return when {
            method == "GET" && what == "ref" -> 200 to obj("object" to obj("sha" to (repo.refs[id.removePrefix("heads/")] ?: throw Refusal(404, "Not Found"))))
            method == "GET" && what == "commits" -> 200 to obj("tree" to obj("sha" to repo.commits.getValue(id).tree))
            method == "GET" && what == "trees" -> 200 to obj("tree" to list(repo, id))
            method == "POST" && what == "blobs" -> 201 to obj("sha" to blob(repo, Base64.getDecoder().decode(need("content"))))
            method == "POST" && what == "trees" -> {
                val files = repo.trees.getValue(need("base_tree")).toMutableMap()
                for (e in json!!.getValue("tree").jsonArray.map { it.jsonObject }) {
                    val file = e.getValue("path").jsonPrimitive.content
                    val sha = e.getValue("sha")
                    if (sha is JsonNull) files.remove(file) ?: throw Refusal(422, "GitRPC::BadObjectState")
                    else files[file] = sha.jsonPrimitive.content.also { if (it !in repo.blobs) throw Refusal(422, "tree.sha $it is not a valid blob") }
                }
                201 to obj("sha" to tree(repo, files))
            }
            method == "POST" && what == "commits" -> {
                val sha = commit(repo, need("tree"), json!!.getValue("parents").jsonArray.single().jsonPrimitive.content, need("message"))
                201 to obj("sha" to sha, "html_url" to "$url/${repo.name}/commit/$sha")
            }
            method == "PATCH" && what == "refs" -> {
                val branch = id.removePrefix("heads/")
                beforeAdvance?.also { beforeAdvance = null }?.invoke()
                check(need("force") == "false") { "The app must never force" }
                if (repo.commits.getValue(need("sha")).parent != repo.refs[branch]) throw Refusal(422, "Update is not a fast forward")
                repo.refs[branch] = need("sha")
                200 to obj("object" to obj("sha" to need("sha")))
            }
            else -> throw Refusal(404, "Not Found")
        }
    }

    private fun token(form: Map<String, String>): JsonObject {
        if (form["client_id"] != config.clientId) return obj("error" to "incorrect_client_credentials")
        if (form["grant_type"] == "refresh_token") {
            refreshError?.let { return obj("error" to it) }
            if (form["refresh_token"] != refresh) return obj("error" to "bad_refresh_token")
        } else {
            signInErrors.removeFirstOrNull()?.let { return obj("error" to it, "error_description" to "About $it", "interval" to interval) }
            if (!approved) return obj("error" to "authorization_pending")
        }
        issued++
        access = "access-$issued"
        refresh = "refresh-$issued"
        return obj("access_token" to access, "expires_in" to lasts, "refresh_token" to refresh, "refresh_token_expires_in" to 15_897_600, "token_type" to "bearer")
    }

    /** One level of a tree. A folder's id is a tree of its own. */
    private fun list(repo: FakeRepo, sha: String): JsonArray {
        val files = repo.folders[sha] ?: throw Refusal(404, "Not Found")
        val inside = files.entries.filter { '/' in it.key }.groupBy({ it.key.substringBefore('/') }, { it.key.substringAfter('/') to it.value })
        return JsonArray(
            files.filterKeys { '/' !in it }.map { (name, id) -> obj("path" to name, "type" to "blob", "mode" to "100644", "sha" to id) } +
                inside.map { (name, below) ->
                    val id = hash("tree", below.toMap().toSortedMap().toString().toByteArray()).also { repo.folders[it] = below.toMap() }
                    obj("path" to name, "type" to "tree", "mode" to "040000", "sha" to id)
                },
        )
    }

    private fun form(text: String) = text.split('&').filter { '=' in it }.associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }

    private fun obj(vararg pairs: Pair<String, Any?>) = buildJsonObject {
        for ((key, value) in pairs) put(key, when (value) {
            null -> JsonNull
            is JsonElement -> value
            is Number -> JsonPrimitive(value)
            is Boolean -> JsonPrimitive(value)
            else -> JsonPrimitive(value.toString())
        })
    }
}
