package io.github.iamthebarrow.nibtexa.core.sync.github

import io.github.iamthebarrow.nibtexa.core.sync.copyPath
import java.security.MessageDigest

/** What to do with files that were changed on GitHub. */
enum class ConflictChoice {
    /** Theirs stays, and the app's goes beside it, now and from then on. */
    KEEP_BOTH,

    /** The app's replaces theirs, which stays in the repository's history. */
    USE_MINE,

    /** Theirs stays, and the app's isn't saved this time. */
    USE_THEIRS,
}

sealed interface SaveResult {
    /** @property url the commit on GitHub. */
    data class Saved(val place: SavePlace, val files: Int, val url: String?) : SaveResult

    /** GitHub already has exactly this. */
    data class UpToDate(val place: SavePlace) : SaveResult

    /** Nothing was saved: these files were changed by someone else (path to what is there now). Ask, then save again with the answer. */
    data class Conflicts(val files: Map<String, String>) : SaveResult
}

/**
 * Saves a booklet's files to their place in one commit. The rules:
 * - only the booklet's own files are ever changed or deleted;
 * - a file someone else made or changed is never replaced without asking;
 * - the branch is never forced: if it moved on, the save is worked out again on top.
 */
class GitHubSaver(private val api: GitHubApi) {

    /**
     * @param files every file of the export, by its path in the repository.
     * @param choice the answer to [SaveResult.Conflicts], which goes for [asked] only. A file that has changed again since is asked about again.
     * @param remember keeps the place just before the branch moves, so that a save whose answer gets lost is known next time.
     */
    fun save(place: SavePlace, files: Map<String, ByteArray>, message: String, choice: ConflictChoice? = null, asked: Map<String, String> = emptyMap(), remember: (SavePlace) -> Unit = {}): SaveResult {
        require(files.isNotEmpty()) { "Nothing to save" }
        require(RepoNames.isValid(place.name) && RepoNames.isFolder(place.folder)) { "Not a valid place" }
        val uploaded = mutableSetOf<String>()
        var here = place
        var first: SaveResult.Saved? = null
        repeat(MAX_TRIES) {
            val on = api.snapshot(here.repo, here.branch)
            if (on == null) {
                val (path, bytes) = files.entries.first()
                val url = api.createFirst(here.repo, path, bytes, message)
                here = here.copy(known = here.known + (path to blobId(bytes)))
                first = SaveResult.Saved(here, 1, url)
                return@repeat
            }
            val plan = plan(on, here, files, choice, asked)
            if (plan.conflicts.isNotEmpty()) return SaveResult.Conflicts(plan.conflicts)
            if (plan.changes.isEmpty()) return first?.copy(place = plan.place) ?: SaveResult.UpToDate(plan.place)
            for (bytes in plan.changes.values.filterNotNull()) {
                val id = blobId(bytes)
                if (id !in uploaded) {
                    val stored = api.upload(here.repo, bytes)
                    if (stored != id) throw GitHubException(GitHubError.Refused("a file arrived changed"))
                    uploaded += id
                }
            }
            val (commit, url) = api.commit(here.repo, on, plan.changes.mapValues { (_, bytes) -> bytes?.let(::blobId) }, message)
            remember(plan.before)
            if (api.advance(here.repo, here.branch, commit)) return SaveResult.Saved(plan.place, plan.changes.size + (first?.files ?: 0), url)
        }
        throw GitHubException(GitHubError.Busy)
    }

    private class Plan(val changes: Map<String, ByteArray?>, val conflicts: Map<String, String>, val place: SavePlace, val before: SavePlace)

    private fun plan(on: GitHubApi.Snapshot, place: SavePlace, files: Map<String, ByteArray>, choice: ConflictChoice?, asked: Map<String, String>): Plan {
        val changes = sortedMapOf<String, ByteArray?>()
        val conflicts = sortedMapOf<String, String>()
        // What is there now, for the files the app wrote last, whether it heard back or not.
        val before = place.known.toMutableMap()
        for ((path, sha) in place.sent) if (on.at(path)?.sha == sha) before[path] = sha
        val known = before.toMutableMap()
        val copies = place.copies.toMutableMap()
        val kept = mutableSetOf<String>()

        fun write(path: String, bytes: ByteArray) {
            changes[path] = bytes
            known[path] = blobId(bytes)
        }

        for ((wanted, bytes) in files) {
            val path = copies[wanted] ?: wanted
            kept += path
            val there = on.at(path)
            when {
                there == null -> write(path, bytes)
                !there.file -> throw GitHubException(GitHubError.Blocked(path))
                // Exactly what the app would write, so it counts as the app's: a save whose answer got lost is found again here.
                // Pictures are left out, as another booklet in the same folder may be using them.
                there.sha == blobId(bytes) -> if (path in known || !shared(place, path)) known[path] = there.sha
                there.sha == known[path] -> write(path, bytes)
                choice == null || asked[path] != there.sha -> conflicts[path] = there.sha
                choice == ConflictChoice.USE_MINE -> write(path, bytes)
                choice == ConflictChoice.KEEP_BOTH -> {
                    val copy = freeCopy(on, wanted, files.keys + copies.values)
                    copies[wanted] = copy
                    known -= path
                    kept += copy
                    write(copy, bytes)
                }
            }
        }
        // Files the app wrote for this booklet that it no longer has, such as a deleted page's.
        for (path in before.keys - kept) {
            if (on.at(path)?.sha == before[path]) changes[path] = null
            known -= path
        }
        return Plan(changes, conflicts, place.copy(known = known, sent = emptyMap(), copies = copies), place.copy(known = before, sent = known, copies = copies))
    }

    private fun shared(place: SavePlace, path: String) = path.startsWith(place.path(SaveFormat.SHARED))

    private fun freeCopy(on: GitHubApi.Snapshot, path: String, taken: Set<String>): String {
        val first = copyPath(path)
        val dot = first.lastIndexOf('.').takeIf { it > first.lastIndexOf('/') } ?: first.length
        return generateSequence(1) { it + 1 }.map { if (it == 1) first else first.substring(0, dot) + "-$it" + first.substring(dot) }
            .first { it !in taken && on.at(it) == null }
    }

    companion object {
        private const val MAX_TRIES = 5

        /** Git's own id for a file with this content, which is how GitHub's version is compared without downloading it. */
        fun blobId(bytes: ByteArray): String = MessageDigest.getInstance("SHA-1").run {
            update("blob ${bytes.size}\u0000".toByteArray())
            digest(bytes)
        }.joinToString("") { "%02x".format(it) }
    }
}
