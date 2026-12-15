package de.mm20.launcher2.data.store.fetcher

import de.mm20.launcher2.store.fetcher.SourceFetcher
import de.mm20.launcher2.store.model.AppSource
import de.mm20.launcher2.store.model.ReleaseArtifact
import io.ktor.client.HttpClient
import org.json.JSONArray

/** Codeberg, Forgejo and Gitea servers: their releases API has the same shape as GitHub's. */
class GiteaFetcher(private val httpClient: HttpClient = HttpClient()) : SourceFetcher<AppSource.Gitea> {

    override suspend fun fetchLatestRelease(source: AppSource.Gitea): ReleaseArtifact? =
        runCatching { fetch(source) }.getOrNull()

    suspend fun fetch(source: AppSource.Gitea): ReleaseArtifact {
        val answer = httpClient.getText(
            "https://${source.host}/api/v1/repos/${source.owner}/${source.repo}/releases?limit=15",
            accept = "application/json",
        )
        when {
            answer.code == 404 -> throw StoreFetchException("${source.owner}/${source.repo} was not found on ${source.host}")
            !answer.ok -> throw StoreFetchException("${source.host} answered ${answer.code}")
        }
        val releases = JSONArray(answer.body)
        if (releases.length() == 0) throw StoreFetchException("${source.repo} has no releases")
        selectReleaseArtifact(releases, source.includePrereleases, source.assetNameRegex)?.let { return it }
        throw StoreFetchException("No APK found in the latest releases of ${source.owner}/${source.repo}")
    }
}
