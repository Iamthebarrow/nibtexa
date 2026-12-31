package io.github.iamthebarrow.nibtexa.core.sync.github

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** Signing in, looking around and saving, against [FakeGitHub]. */
class GitHubTest {

    /** Java's newer client, as the older one can't send PATCH on a computer. */
    private class TestHttp : Http {
        private val client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()
        override fun send(method: String, url: String, headers: Map<String, String>, body: ByteArray?): HttpAnswer {
            val publisher = body?.let { HttpRequest.BodyPublishers.ofByteArray(it) } ?: HttpRequest.BodyPublishers.noBody()
            val request = HttpRequest.newBuilder(URI(url)).method(method, publisher).timeout(Duration.ofSeconds(10))
            headers.forEach(request::header)
            val answer = client.send(request.build(), HttpResponse.BodyHandlers.ofString())
            return HttpAnswer(answer.statusCode(), answer.body(), answer.headers().map().mapValues { it.value.joinToString(",") })
        }
        override fun cancel() = Unit
    }

    private class Box : TokenBox {
        var held: GitHubTokens? = null
        override fun load() = held
        override fun save(tokens: GitHubTokens) { held = tokens }
        override fun clear() { held = null }
    }

    private val github = FakeGitHub()
    private val http = TestHttp()
    private var time = 1_000_000L
    private val signIn = GitHubSignIn(github.config, http) { time }
    private val box = Box()
    private val session = GitHubSession(box, signIn) { time }
    private val api = GitHubApi(github.config, session, http)
    private val saver = GitHubSaver(api)
    private val place = SavePlace("ada/notes", "main", "week 1", "Limits", setOf(SaveFormat.PDF, SaveFormat.LATEX))

    @After
    fun close() = github.close()

    private fun signedIn() = session.signedIn((signIn.check(signIn.start()) as GitHubSignIn.Answer.Done).tokens)

    private fun repo(vararg files: Pair<String, String>, branch: String = "main") = github.add(FakeGitHub.FakeRepo("ada/notes", branch), files.toMap()).also { signedIn() }

    private fun files(vararg files: Pair<String, String>) = files.associate { (path, text) -> path to text.toByteArray() }

    private fun error(block: () -> Unit): GitHubError {
        try {
            block()
        } catch (e: GitHubException) {
            return e.error
        }
        fail("Expected an error")
        throw AssertionError()
    }

    private fun saved(result: SaveResult) = result as SaveResult.Saved

    // ---- Signing in ----------------------------------------------------------------------

    @Test
    fun `signs in once the code is typed`() {
        github.signInErrors += listOf("authorization_pending", "slow_down", "authorization_pending")
        github.interval = 9
        val code = signIn.start()
        assertEquals("ABCD-1234", code.userCode)
        assertEquals("${github.url}/login/device", code.url)
        assertEquals(GitHubSignIn.Answer.Waiting(3), signIn.check(code, 3))
        assertEquals(GitHubSignIn.Answer.Waiting(9), signIn.check(code, 3))
        assertEquals(GitHubSignIn.Answer.Waiting(9), signIn.check(code, 9))
        val tokens = (signIn.check(code) as GitHubSignIn.Answer.Done).tokens
        assertEquals(time + 28_800_000, tokens.accessUntil)
        session.signedIn(tokens)
        assertEquals("tester", api.login())
    }

    @Test
    fun `a code that ran out or was refused says so`() {
        val code = signIn.start()
        github.signInErrors += listOf("expired_token", "access_denied", "device_flow_disabled")
        assertEquals(GitHubSignIn.Answer.Expired, signIn.check(code))
        assertEquals(GitHubSignIn.Answer.Denied, signIn.check(code))
        assertEquals(GitHubError.Refused("About device_flow_disabled"), error { signIn.check(code) })
    }

    @Test
    fun `only GitHub's own page is opened`() {
        val elsewhere = object : Http {
            override fun send(method: String, url: String, headers: Map<String, String>, body: ByteArray?) =
                HttpAnswer(200, """{"device_code":"d","user_code":"U","verification_uri":"https://github.com.example.org/x"}""")
            override fun cancel() = Unit
        }
        assertEquals("https://github.com/login/device", GitHubSignIn(GitHubConfig("id", "app"), elsewhere).start().url)
    }

    @Test
    fun `a sign-in that is about to end is renewed first`() {
        repo("a.md" to "a")
        val old = box.held!!
        time += 28_800_000 - 60_000
        api.login()
        assertFalse(box.held!!.access == old.access)
        assertFalse(box.held!!.refresh == old.refresh)
    }

    @Test
    fun `a refused token is renewed once, then the person is signed out`() {
        repo("a.md" to "a")
        github.revoke()
        assertEquals("tester", api.login())
        github.revoke()
        github.refreshError = "bad_refresh_token"
        assertEquals(GitHubError.SignedOut, error { api.login() })
        assertNull(box.held)
    }

    @Test
    fun `trouble while renewing keeps the sign-in`() {
        repo("a.md" to "a")
        time += 28_800_000
        github.failures["/login/oauth"] = 503 to "down"
        assertEquals(GitHubError.Offline, error { api.login() })
        github.failures.clear()
        assertEquals("tester", api.login())
    }

    @Test
    fun `a sign-in reads back, and never prints its tokens`() {
        val tokens = GitHubTokens("ghu_secret", 5, "ghr_secret", 6, "ada")
        assertEquals(tokens, GitHubTokens.decode(tokens.encode()))
        assertNull(GitHubTokens.decode("not one"))
        assertFalse("secret" in tokens.toString())
    }

    // ---- Looking around ------------------------------------------------------------------

    @Test
    fun `lists the repositories that can be saved to, over several pages`() {
        for (i in 1..150) github.add(FakeGitHub.FakeRepo("ada/r%03d".format(i)))
        github.add(FakeGitHub.FakeRepo("ada/old", archived = true))
        github.add(FakeGitHub.FakeRepo("bob/read-only", canPush = false))
        signedIn()
        val names = api.repositories().map { it.fullName }
        assertEquals(150, names.size)
        assertEquals("ada/r001", names.first())
    }

    @Test
    fun `lists folders first, one level at a time`() {
        repo("readme.md" to "r", "Maths/week 1/a.tex" to "a", "Maths/b.tex" to "b", "zoo/c" to "c")
        val now = api.snapshot("ada/notes", "main")!!
        assertEquals(listOf(RepoEntry("Maths", true), RepoEntry("zoo", true), RepoEntry("readme.md", false)), now.entries(""))
        assertEquals(listOf(RepoEntry("week 1", true), RepoEntry("b.tex", false)), now.entries("Maths"))
        assertEquals(listOf(RepoEntry("a.tex", false)), now.entries("Maths/week 1"))
        assertEquals(emptyList<RepoEntry>(), now.entries("nowhere"))
    }

    @Test
    fun `what GitHub refuses is told apart`() {
        repo("a.md" to "a")
        assertEquals(GitHubError.NoAccess, error { api.branches("ada/other") })
        assertEquals(GitHubError.NoAccess, error { api.snapshot("ada/notes", "gone") })
        github.failures["/user"] = 429 to "slow down"
        assertEquals(GitHubError.TooManyRequests, error { api.login() })
        github.failures["/user"] = 502 to "bad gateway"
        assertEquals(GitHubError.Offline, error { api.login() })
        github.close()
        assertEquals(GitHubError.Offline, error { api.branches("ada/notes") })
    }

    @Test
    fun `no answer at all is being offline, and stopping is being stopped`() {
        repo("a.md" to "a")
        val dead = object : Http {
            override fun send(method: String, url: String, headers: Map<String, String>, body: ByteArray?): HttpAnswer = throw IOException("no")
            override fun cancel() = Unit
        }
        val offline = GitHubApi(github.config, session, dead)
        assertEquals(GitHubError.Offline, error { offline.login() })
        offline.cancel()
        assertEquals(GitHubError.Canceled, error { offline.login() })
    }

    // ---- Saving --------------------------------------------------------------------------

    @Test
    fun `the first save adds the files in one commit and leaves the rest alone`() {
        val repo = repo("readme.md" to "hello", "week 1/other.txt" to "theirs")
        val result = saved(saver.save(place, files("week 1/Limits.pdf" to "PDF", "week 1/Limits/main.tex" to "TEX"), "Add Limits"))
        assertEquals(2, result.files)
        assertTrue(result.url!!.startsWith("${github.url}/ada/notes/commit/"))
        assertEquals(setOf("readme.md", "week 1/other.txt", "week 1/Limits.pdf", "week 1/Limits/main.tex"), github.files(repo).keys)
        assertEquals("theirs", github.text(repo, "week 1/other.txt"))
        assertEquals(listOf("Add Limits", "elsewhere"), github.log(repo))
        assertEquals(setOf("week 1/Limits.pdf", "week 1/Limits/main.tex"), result.place.known.keys)
    }

    @Test
    fun `saving again replaces the app's own files, removes those that are gone and sends nothing else`() {
        val repo = repo("readme.md" to "hello")
        val first = saved(saver.save(place, files("week 1/Limits/main.tex" to "1", "week 1/Limits/p1.tex" to "p", "week 1/Limits/p2.tex" to "q"), "one"))
        github.requests.clear()
        val second = saved(saver.save(first.place, files("week 1/Limits/main.tex" to "2", "week 1/Limits/p1.tex" to "p"), "two"))
        assertEquals(1, github.requests.count { it.endsWith("/git/blobs") })
        assertEquals("2", github.text(repo, "week 1/Limits/main.tex"))
        assertNull(github.text(repo, "week 1/Limits/p2.tex"))
        assertEquals(SaveResult.UpToDate(second.place), saver.save(second.place, files("week 1/Limits/main.tex" to "2", "week 1/Limits/p1.tex" to "p"), "three"))
        assertEquals(3, github.log(repo).size)
    }

    @Test
    fun `a file changed on GitHub is asked about, and nothing is saved until then`() {
        val repo = repo("readme.md" to "hello")
        val first = saved(saver.save(place, files("week 1/Limits.pdf" to "1", "week 1/Limits/main.tex" to "1"), "one"))
        github.write(repo, mapOf("week 1/Limits/main.tex" to "edited"))
        val result = saver.save(first.place, files("week 1/Limits.pdf" to "2", "week 1/Limits/main.tex" to "2"), "two") as SaveResult.Conflicts
        assertEquals(setOf("week 1/Limits/main.tex"), result.files.keys)
        assertEquals("1", github.text(repo, "week 1/Limits.pdf"))
        assertEquals(3, github.log(repo).size)
    }

    @Test
    fun `a file that was there before the first save is asked about too`() {
        repo("week 1/Limits.pdf" to "someone's")
        assertTrue(saver.save(place, files("week 1/Limits.pdf" to "mine"), "one") is SaveResult.Conflicts)
    }

    private fun conflict(choice: ConflictChoice): Triple<FakeGitHub.FakeRepo, SavePlace, SaveResult> {
        val repo = repo("readme.md" to "hello")
        val first = saved(saver.save(place, files("week 1/Limits.pdf" to "1", "week 1/Limits/main.tex" to "1"), "one"))
        github.write(repo, mapOf("week 1/Limits.pdf" to "edited"))
        val mine = files("week 1/Limits.pdf" to "2", "week 1/Limits/main.tex" to "2")
        val asked = saver.save(first.place, mine, "two") as SaveResult.Conflicts
        val result = saver.save(first.place, mine, "two", choice, asked.files)
        return Triple(repo, saved(result).place, result)
    }

    @Test
    fun `use mine replaces theirs, which stays in the history`() {
        val (repo, after) = conflict(ConflictChoice.USE_MINE)
        assertEquals("2", github.text(repo, "week 1/Limits.pdf"))
        assertEquals(listOf("two", "elsewhere", "one", "elsewhere"), github.log(repo))
        saved(saver.save(after, files("week 1/Limits.pdf" to "3", "week 1/Limits/main.tex" to "2"), "three"))
    }

    @Test
    fun `use GitHub's leaves that file, saves the others and asks again next time`() {
        val (repo, after) = conflict(ConflictChoice.USE_THEIRS)
        assertEquals("edited", github.text(repo, "week 1/Limits.pdf"))
        assertEquals("2", github.text(repo, "week 1/Limits/main.tex"))
        assertTrue(saver.save(after, files("week 1/Limits.pdf" to "3", "week 1/Limits/main.tex" to "2"), "three") is SaveResult.Conflicts)
    }

    @Test
    fun `keep both saves beside theirs, now and from then on`() {
        val (repo, after) = conflict(ConflictChoice.KEEP_BOTH)
        assertEquals("edited", github.text(repo, "week 1/Limits.pdf"))
        assertEquals("2", github.text(repo, "week 1/Limits.nibtexa.pdf"))
        github.write(repo, mapOf("week 1/Limits.pdf" to "edited again"))
        saved(saver.save(after, files("week 1/Limits.pdf" to "3", "week 1/Limits/main.tex" to "2"), "three"))
        assertEquals("edited again", github.text(repo, "week 1/Limits.pdf"))
        assertEquals("3", github.text(repo, "week 1/Limits.nibtexa.pdf"))
    }

    @Test
    fun `keep both never lands on a file that is there`() {
        val repo = repo("week 1/Limits.pdf" to "a", "week 1/Limits.nibtexa.pdf" to "b")
        val asked = saver.save(place, files("week 1/Limits.pdf" to "mine"), "one") as SaveResult.Conflicts
        saver.save(place, files("week 1/Limits.pdf" to "mine"), "one", ConflictChoice.KEEP_BOTH, asked.files)
        assertEquals("b", github.text(repo, "week 1/Limits.nibtexa.pdf"))
        assertEquals("mine", github.text(repo, "week 1/Limits.nibtexa-2.pdf"))
    }

    @Test
    fun `an answer goes only for what was seen`() {
        val repo = repo("week 1/Limits.pdf" to "a")
        val asked = saver.save(place, files("week 1/Limits.pdf" to "mine"), "one") as SaveResult.Conflicts
        github.write(repo, mapOf("week 1/Limits.pdf" to "newer"))
        assertTrue(saver.save(place, files("week 1/Limits.pdf" to "mine"), "one", ConflictChoice.USE_MINE, asked.files) is SaveResult.Conflicts)
        assertEquals("newer", github.text(repo, "week 1/Limits.pdf"))
    }

    @Test
    fun `a page file edited on GitHub isn't deleted with its page`() {
        val repo = repo("readme.md" to "hello")
        val first = saved(saver.save(place, files("week 1/Limits/main.tex" to "1", "week 1/Limits/p.tex" to "p"), "one"))
        github.write(repo, mapOf("week 1/Limits/p.tex" to "edited"))
        saver.save(first.place, files("week 1/Limits/main.tex" to "2"), "two")
        assertEquals("edited", github.text(repo, "week 1/Limits/p.tex"))
    }

    @Test
    fun `someone saving at the same moment loses nothing`() {
        val repo = repo("readme.md" to "hello")
        github.beforeAdvance = { github.write(repo, mapOf("theirs.md" to "t")) }
        saved(saver.save(place, files("week 1/Limits.pdf" to "1"), "one"))
        assertEquals(setOf("readme.md", "theirs.md", "week 1/Limits.pdf"), github.files(repo).keys)
        assertEquals(listOf("one", "elsewhere", "elsewhere"), github.log(repo))
        assertEquals(1, github.requests.count { it.endsWith("/git/blobs") })
    }

    @Test
    fun `someone changing the same file at the same moment is asked about`() {
        val repo = repo("readme.md" to "hello")
        github.beforeAdvance = { github.write(repo, mapOf("week 1/Limits.pdf" to "theirs")) }
        assertTrue(saver.save(place, files("week 1/Limits.pdf" to "1"), "one") is SaveResult.Conflicts)
        assertEquals("theirs", github.text(repo, "week 1/Limits.pdf"))
    }

    @Test
    fun `an empty repository gets its first commit`() {
        val repo = repo()
        assertNull(api.snapshot("ada/notes", "main"))
        assertEquals(emptyList<String>(), api.branches("ada/notes"))
        val result = saved(saver.save(place.copy(folder = ""), files("Limits.pdf" to "P", "Limits/main.tex" to "T"), "one"))
        assertEquals(2, result.files)
        assertEquals(setOf("Limits.pdf", "Limits/main.tex"), result.place.known.keys)
        assertArrayEquals("P".toByteArray(), github.files(repo)["Limits.pdf"])
        assertEquals("T", github.text(repo, "Limits/main.tex"))
    }

    @Test
    fun `an empty repository and a single file is one commit`() {
        val repo = repo()
        assertEquals(1, saved(saver.save(place, files("week 1/Limits.pdf" to "P"), "one")).files)
        assertEquals(listOf("one"), github.log(repo))
    }

    @Test
    fun `a file in the way of a folder, or a folder of a file, stops the save`() {
        repo("week 1" to "a file", "docs/Limits.pdf/x" to "a folder")
        assertEquals(GitHubError.Blocked("week 1"), error { saver.save(place, files("week 1/Limits.pdf" to "1"), "one") })
        assertEquals(GitHubError.Blocked("docs/Limits.pdf"), error { saver.save(place, files("docs/Limits.pdf" to "1"), "one") })
    }

    @Test
    fun `a protected branch is told in GitHub's words`() {
        val repo = repo("a" to "a")
        github.failures["/git/refs/"] = 422 to "Changes must be made through a pull request."
        assertEquals(GitHubError.Refused("Changes must be made through a pull request."), error { saver.save(place, files("week 1/Limits.pdf" to "1"), "one") })
        assertEquals(1, github.log(repo).size)
    }

    @Test
    fun `a save whose answer got lost isn't a conflict later`() {
        val repo = repo("a" to "a")
        saver.save(place, files("week 1/Limits.pdf" to "1"), "one")
        val again = saver.save(place, files("week 1/Limits.pdf" to "1"), "one") as SaveResult.UpToDate
        saved(saver.save(again.place, files("week 1/Limits.pdf" to "2"), "two"))
        assertEquals("2", github.text(repo, "week 1/Limits.pdf"))
    }

    @Test
    fun `a save whose answer got lost is known, even if the next export differs`() {
        val repo = repo("a" to "a")
        var kept = saved(saver.save(place, files("week 1/Limits.pdf" to "1", "week 1/Limits/p.tex" to "p"), "one")).place
        // It arrived, but the app never heard.
        saver.save(kept, files("week 1/Limits.pdf" to "2", "week 1/Limits/p.tex" to "q"), "two") { kept = it }
        // Then one that never arrived.
        github.failures["/git/refs/"] = 503 to "down"
        assertEquals(GitHubError.Offline, error { saver.save(kept, files("week 1/Limits.pdf" to "3", "week 1/Limits/p.tex" to "q"), "three") { kept = it } })
        github.failures.clear()
        val last = saved(saver.save(kept, files("week 1/Limits.pdf" to "4"), "four"))
        assertEquals("4", github.text(repo, "week 1/Limits.pdf"))
        assertNull(github.text(repo, "week 1/Limits/p.tex"))
        assertEquals(emptyMap<String, String>(), last.place.sent)
        assertEquals(listOf("four", "two", "one", "elsewhere"), github.log(repo))
    }

    // ---- Places --------------------------------------------------------------------------

    @Test
    fun `places read back, and what is known goes when the place changes`() {
        val known = place.copy(known = mapOf("week 1/Limits.pdf" to "a", "week 1/Limits/main.tex" to "b"), savedAt = 4)
        assertEquals(mapOf("id" to known), SavePlace.decode(SavePlace.encode(mapOf("id" to known))))
        assertEquals(emptyMap<String, SavePlace>(), SavePlace.decode("{broken"))
        assertEquals(known, place.after(known))
        assertEquals(mapOf("week 1/Limits.pdf" to "a"), place.copy(formats = setOf(SaveFormat.PDF)).after(known).known)
        assertEquals(emptyMap<String, String>(), place.copy(name = "Other").after(known).known)
        assertEquals(emptyMap<String, String>(), place.copy(branch = "draft").after(known).known)
    }

    @Test
    fun `a format no longer chosen stays on GitHub`() {
        val repo = repo("a" to "a")
        val first = saved(saver.save(place, files("week 1/Limits.pdf" to "1", "week 1/Limits/main.tex" to "1"), "one"))
        saver.save(place.copy(formats = setOf(SaveFormat.PDF)).after(first.place), files("week 1/Limits.pdf" to "2"), "two")
        assertEquals("1", github.text(repo, "week 1/Limits/main.tex"))
    }

    @Test
    fun `each format has its place`() {
        assertEquals("Limits.pdf", SaveFormat.PDF.place("Limits", "main.pdf"))
        assertEquals("Limits/assets/a.png", SaveFormat.LATEX.place("Limits", "assets/a.png"))
        assertEquals("Limits.md", SaveFormat.MARKDOWN.place("Limits", "main.md"))
        assertEquals("images/a.png", SaveFormat.MARKDOWN.place("Limits", "images/a.png"))
    }

    @Test
    fun `names are safe on every computer`() {
        for (good in listOf("Limits", "Week 1", "Café", "a.b")) assertTrue(good, RepoNames.isValid(good))
        for (bad in listOf("", " a", "a/b", "a\\b", ".git", "..", "a:b", "a.", "a\nb", "a".repeat(101))) assertFalse(bad, RepoNames.isValid(bad))
        assertEquals("What- 1-2", RepoNames.of("What? 1/2"))
        assertNull(RepoNames.of("..."))
        assertTrue(RepoNames.isFolder("Maths/.github"))
        assertFalse(RepoNames.isFolder("a/../b"))
        assertFalse(RepoNames.isFolder("a//b"))
    }
}
