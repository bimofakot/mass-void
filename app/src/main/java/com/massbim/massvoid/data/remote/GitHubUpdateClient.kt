package com.massbim.massvoid.data.remote

import com.massbim.massvoid.BuildConfig
import com.massbim.massvoid.core.util.FileSafeguards
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.coroutines.coroutineContext

@Serializable
data class GitHubAssetDto(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val size: Long = 0L,
)

@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("published_at") val publishedAt: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubAssetDto> = emptyList(),
)

data class ReleaseUpdateInfo(
    val versionTag: String,
    val releaseTitle: String,
    val changelog: String,
    val publishedAt: String,
    val apkName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val sha256SumsUrl: String,
)

sealed interface GitHubReleaseCheckResult {
    data class Fetched(
        val release: ReleaseUpdateInfo,
        val rawJson: String,
        val etag: String?,
    ) : GitHubReleaseCheckResult

    data class NotModified(
        val release: ReleaseUpdateInfo,
        val etag: String?,
    ) : GitHubReleaseCheckResult

    data class IncompleteRelease(
        val message: String,
    ) : GitHubReleaseCheckResult

    data class NetworkError(
        val message: String,
    ) : GitHubReleaseCheckResult
}

/**
 * Klien GitHub Releases berbasis HttpURLConnection standar dengan dukungan ETag (If-None-Match)
 * dan parsing JSON via kotlinx.serialization.
 */
object GitHubUpdateClient {

    private const val LATEST_RELEASE_URL = "https://api.github.com/repos/bimofakot/mass-void/releases/latest"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val DOWNLOAD_READ_TIMEOUT_MS = 30_000

    private val jsonParser = Json {
        ignoreUnknownKeys = true
    }

    suspend fun checkLatestRelease(
        cachedEtag: String?,
        cachedReleaseJson: String?,
    ): GitHubReleaseCheckResult = withContext(Dispatchers.IO) {
        val firstAttempt = executeLatestReleaseRequest(
            etagToSend = cachedEtag,
            cachedReleaseJson = cachedReleaseJson,
        )

        // Jika server mengembalikan 304 tetapi cache JSON lokal ternyata hilang/rusak, ambil ulang tanpa ETag
        if (firstAttempt is RetryWithoutEtag) {
            return@withContext when (val fresh = executeLatestReleaseRequest(etagToSend = null, cachedReleaseJson = null)) {
                is DirectResult -> fresh.result
                is RetryWithoutEtag -> GitHubReleaseCheckResult.NetworkError("Data rilis cache tidak lengkap.")
            }
        }

        when (firstAttempt) {
            is DirectResult -> firstAttempt.result
            is RetryWithoutEtag -> GitHubReleaseCheckResult.NetworkError("Data rilis cache tidak lengkap.")
        }
    }

    private sealed interface InternalRequestOutcome
    private data class DirectResult(val result: GitHubReleaseCheckResult) : InternalRequestOutcome
    private data object RetryWithoutEtag : InternalRequestOutcome

    private fun executeLatestReleaseRequest(
        etagToSend: String?,
        cachedReleaseJson: String?,
    ): InternalRequestOutcome {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(LATEST_RELEASE_URL)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "MassVoid-Android/${BuildConfig.VERSION_NAME}")
                if (!etagToSend.isNullOrBlank()) {
                    setRequestProperty("If-None-Match", etagToSend)
                }
            }

            val statusCode = connection.responseCode
            when (statusCode) {
                HttpURLConnection.HTTP_NOT_MODIFIED -> {
                    if (cachedReleaseJson.isNullOrBlank()) {
                        RetryWithoutEtag
                    } else {
                        val parsed = parseReleaseJson(cachedReleaseJson)
                        if (parsed == null) {
                            RetryWithoutEtag
                        } else {
                            DirectResult(
                                GitHubReleaseCheckResult.NotModified(
                                    release = parsed,
                                    etag = etagToSend,
                                ),
                            )
                        }
                    }
                }

                HttpURLConnection.HTTP_OK -> {
                    val responseBody = connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use {
                        it.readText()
                    }
                    val responseEtag = connection.getHeaderField("ETag")?.takeIf { it.isNotBlank() }
                    val parsed = parseReleaseJson(responseBody)
                    if (parsed == null) {
                        DirectResult(
                            GitHubReleaseCheckResult.IncompleteRelease(
                                "Rilis GitHub belum menyertakan aset APK (MassVoid-v*.apk) atau SHA256SUMS.txt.",
                            ),
                        )
                    } else {
                        DirectResult(
                            GitHubReleaseCheckResult.Fetched(
                                release = parsed,
                                rawJson = responseBody,
                                etag = responseEtag,
                            ),
                        )
                    }
                }

                else -> {
                    DirectResult(
                        GitHubReleaseCheckResult.NetworkError("GitHub API merespons kode HTTP $statusCode."),
                    )
                }
            }
        } catch (io: IOException) {
            DirectResult(
                GitHubReleaseCheckResult.NetworkError(
                    io.localizedMessage ?: "Tidak dapat terhubung ke GitHub.",
                ),
            )
        } catch (throwable: Throwable) {
            DirectResult(
                GitHubReleaseCheckResult.NetworkError(
                    throwable.localizedMessage ?: "Gagal memeriksa pembaruan.",
                ),
            )
        } finally {
            connection?.disconnect()
        }
    }

    internal fun parseReleaseJson(rawJson: String): ReleaseUpdateInfo? {
        val dto = runCatching {
            jsonParser.decodeFromString<GitHubReleaseDto>(rawJson)
        }.getOrNull() ?: return null

        if (dto.draft || dto.tagName.isBlank()) return null

        val apkAsset = dto.assets.firstOrNull { asset ->
            val lower = asset.name.trim().lowercase(Locale.ROOT)
            lower.startsWith("massvoid-v") && lower.endsWith(".apk") && asset.browserDownloadUrl.startsWith("https://")
        } ?: return null

        val sumsAsset = dto.assets.firstOrNull { asset ->
            asset.name.trim().equals("SHA256SUMS.txt", ignoreCase = true) &&
                asset.browserDownloadUrl.startsWith("https://")
        } ?: return null

        return ReleaseUpdateInfo(
            versionTag = dto.tagName.trim(),
            releaseTitle = dto.name.ifBlank { dto.tagName }.trim(),
            changelog = dto.body.trim(),
            publishedAt = dto.publishedAt.trim(),
            apkName = apkAsset.name.trim(),
            apkDownloadUrl = apkAsset.browserDownloadUrl.trim(),
            apkSizeBytes = apkAsset.size.coerceAtLeast(0L),
            sha256SumsUrl = sumsAsset.browserDownloadUrl.trim(),
        )
    }

    suspend fun downloadText(urlString: String): Result<String> = withContext(Dispatchers.IO) {
        if (!urlString.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("URL harus memakai HTTPS."))
        }
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "MassVoid-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                return@withContext Result.failure(IOException("Gagal mengunduh checksum (HTTP $code)."))
            }
            val text = connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            Result.success(text)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (throwable: Throwable) {
            Result.failure(throwable)
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun downloadApkWithProgress(
        urlString: String,
        destinationFile: File,
        expectedTotalBytes: Long,
        onProgressPercent: suspend (Int) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!urlString.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("URL unduhan APK harus HTTPS."))
        }
        val parentDir = destinationFile.parentFile
        if (parentDir != null && !FileSafeguards.ensureDirectoryExists(parentDir)) {
            return@withContext Result.failure(IOException("Gagal menyiapkan folder cache unduhan."))
        }
        if (destinationFile.exists()) {
            val _ = FileSafeguards.safeDelete(destinationFile)
        }

        var connection: HttpURLConnection? = null
        try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = DOWNLOAD_READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "MassVoid-Android/${BuildConfig.VERSION_NAME}")
            }

            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                return@withContext Result.failure(IOException("Gagal mengunduh APK (HTTP $code)."))
            }

            val contentLength = connection.contentLengthLong.takeIf { it > 0L } ?: expectedTotalBytes
            var downloadedBytes = 0L
            var lastReportedPercent = -1

            onProgressPercent(0)

            connection.inputStream.use { input ->
                destinationFile.outputStream().use { output ->
                    val buffer = ByteArray(16_384)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read

                        if (contentLength > 0L) {
                            val percent = ((downloadedBytes * 100L) / contentLength).toInt().coerceIn(0, 100)
                            if (percent != lastReportedPercent) {
                                lastReportedPercent = percent
                                onProgressPercent(percent)
                            }
                        }
                    }
                    output.flush()
                }
            }

            onProgressPercent(100)
            Result.success(destinationFile)
        } catch (cancel: CancellationException) {
            val _ = FileSafeguards.safeDelete(destinationFile)
            throw cancel
        } catch (throwable: Throwable) {
            val _ = FileSafeguards.safeDelete(destinationFile)
            Result.failure(throwable)
        } finally {
            connection?.disconnect()
        }
    }
}
