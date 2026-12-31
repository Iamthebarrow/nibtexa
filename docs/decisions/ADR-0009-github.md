# ADR-0009: Saving to GitHub

- **Status:** Accepted. Replaces the screens and the sign-in of [ADR-0006](ADR-0006-git-sync.md)
- **Date:** 2026-12-30

## Context

Git sync (ADR-0006) worked with any Git server, but asked for a URL, a username, an access token, an author and a branch, and spoke of commits, pushes and rebases. What people want is to put a booklet in a folder of a repository, and to do it again with one button. The maintainer decided that signing in to GitHub should be the only way.

## Decision

1. **Signing in is GitHub's device flow, through a GitHub App.** The app shows a short code, and the person types it on GitHub's own page. The app never sees a password, and needs no client secret, so nothing secret is in the APK. A GitHub App, unlike an OAuth app, reaches only the repositories the person chooses, with permission for their contents alone.
2. **Saving uses GitHub's REST API, not a clone.** JGit has to download a repository's whole history before it can add a file, which is slow and large on a tablet. The API lists one folder at a time, and a save sends only the files that changed, in one commit. It needs no new dependency.
3. **One place for each booklet:** a repository, a branch, a folder, a name and the formats (PDF, LaTeX, Markdown). It is remembered, so the next save is one button.

### The rules for a save

- Only the booklet's own files are changed or deleted. Nothing of the app's own, such as a record file, is added to the repository.
- The app remembers Git's id for each file it wrote. A file with another id was changed by someone else, and a file it never wrote was there before. Either is asked about, and nothing is saved until the person chooses **Keep both**, **Use mine** or **Use GitHub's**.
- An answer goes only for the versions that were seen. If a file changes again, the app asks again.
- The branch is never forced. If it moved on meanwhile, the save is worked out again on top of it.
- A page file is deleted with its page only if nobody changed it.
- What is about to be saved is noted before the branch moves, so a save whose answer got lost isn't taken for someone else's change.
- A format that is no longer chosen, or an earlier place, leaves its files on GitHub.

### What is stored

The sign-in is encrypted with a key in the Android Keystore, as ADR-0006's token was. It lasts 8 hours and is renewed for up to 6 months. Places are in a small file. Both are in no-backup storage and are never in a backup. Signing in removes the token, settings and working copy that Git sync left on the device. Nothing in a repository is moved or deleted.

## Consequences

- Other Git hosts are no longer offered. A booklet can still be exported and added to any repository by hand.
- The editable notebook (`source/booklet.json`) is no longer sent. Backups hold it.
- Two booklets saved as Markdown in the same folder share its `images/` folder.
- Every format comes out the same each time, so saving a booklet that hasn't changed makes no commit.
- Each build needs a registered GitHub App: see [Releasing](../development/RELEASING.md#the-github-app).
- `GitSync` and JGit stay in `:core:sync`, tested but not used by the app.

## Tests

`FakeGitHub` stands in for GitHub in the unit tests (`GitHubTest`) and on the device (`GitHubScreenTest`): the sign-in and its errors, renewing, folders, conflicts, someone saving at the same moment, lost answers and an empty repository.

**Not verified:** the real GitHub, which needs the registered app. The behaviour of the stand-in follows GitHub's documentation, read on 2026-12-30.
