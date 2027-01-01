package de.mm20.launcher2.data.store.fetcher

import de.mm20.launcher2.store.fetcher.SourceFetcher
import de.mm20.launcher2.store.model.AppSource
import de.mm20.launcher2.store.model.ReleaseArtifact
import de.mm20.launcher2.store.model.ReleaseHistoryResult
import io.ktor.client.HttpClient
import org.json.JSONArray

/**
 * Resolves the newest [AppSource.GitHub] release through the GitHub API: the newest release that
 * has an APK for this phone (older releases are looked at when the newest has none, drafts are
 * skipped and pre-releases only count when the app is set to include them).
 * Without a token GitHub allows 60 requests per hour; a token in the Store settings raises that.
 */
class GitHubFetcher(
    private val httpClient: HttpClient = HttpClient(),
    private val token: () -> String = { "" },
) : SourceFetcher<AppSource.GitHub> {

    private val historyFetcher = GitHubHistoryFetcher(httpClient, token)

    suspend fun releaseHistory(source: AppSource.GitHub, forceRefresh: Boolean): ReleaseHistoryResult =
        historyFetcher.load(source, forceRefresh)

    override suspend fun fetchLatestRelease(source: AppSource.GitHub): ReleaseArtifact? =
        runCatching { fetch(source) }.getOrNull()

    suspend fun fetch(source: AppSource.GitHub): ReleaseArtifact {
        val answer = httpClient.getText(
            "https://api.github.com/repos/${source.owner}/${source.repo}/releases?per_page=15",
            accept = "application/vnd.github+json",
            bearer = token(),
        )
        when {
            answer.code == 404 -> throw StoreFetchException("${source.owner}/${source.repo} was not found on GitHub")
            answer.code == 403 || answer.code == 429 ->
                throw StoreFetchException("GitHub's request limit is reached. Add a token in the Store settings or try later")
            !answer.ok -> throw StoreFetchException("GitHub answered ${answer.code}")
        }
        val releases = JSONArray(answer.body)
        if (releases.length() == 0) throw StoreFetchException("${source.repo} has no releases on GitHub")
        selectReleaseArtifact(releases, source.includePrereleases, source.assetNameRegex)?.let { return it }
        throw StoreFetchException("No APK found in the latest releases of ${source.owner}/${source.repo}")
    }
}
