package io.github.chalicechore.moduletemplate.net

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import io.github.chalicechore.moduletemplate.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.ensureActive

/** Topic that marks a repo as one of the author's LSPosed modules (see GITHUB_RELEASE.md). */
const val MODULE_TOPIC = "lsposed-module"

/** The repo owner from `module.repo`, e.g. "ChaliceChore". */
val RepoOwner: String = BuildConfig.REPO.substringBefore('/')

/**
 * @property apk the release's APK file, or null if it has none.
 * @property notes the release text (Markdown), shown in the update dialog.
 */
data class LatestRelease(
    val version: String,
    val url: String,
    val apk: ReleaseApk? = null,
    val notes: String = "",
)

/** @property sha256 lowercase hex checksum GitHub lists for the file, if any. */
data class ReleaseApk(
    val name: String,
    val url: String,
    val size: Long,
    val sha256: String?,
)

data class ModuleRepo(
    val name: String,
    val fullName: String,
    val description: String,
    val stars: Int,
    val url: String,
    val iconUrl: String,
)

/**
 * Small unauthenticated GitHub API client (60 requests an hour per IP). Callers cache results,
 * so normal use stays far below that.
 */
object GitHub {
    private const val API = "https://api.github.com"
    private const val TIMEOUT_MS = 10_000

    /** The repo's latest release, with any leading "v" removed from the tag. */
    suspend fun latestRelease(repo: String = BuildConfig.UPDATE_REPO): LatestRelease =
        withContext(Dispatchers.IO) {
            val json = JSONObject(get("$API/repos/$repo/releases/latest"))
            LatestRelease(
                version = json.getString("tag_name").removePrefix("v"),
                url = json.getString("html_url"),
                apk = releaseApk(json.optJSONArray("assets")),
                notes = json.optString("body").takeUnless { it == "null" }.orEmpty(),
            )
        }

    /** The release's APK: the only .apk file, or the first one without "debug" in its name. */
    private fun releaseApk(assets: JSONArray?): ReleaseApk? {
        val apks =
            (0 until (assets?.length() ?: 0))
                .map { assets!!.getJSONObject(it) }
                .filter { it.getString("name").endsWith(".apk", ignoreCase = true) }
        val asset = apks.firstOrNull { !it.getString("name").contains("debug", ignoreCase = true) } ?: apks.firstOrNull()
        return asset?.let {
            ReleaseApk(
                name = it.getString("name"),
                url = it.getString("browser_download_url"),
                size = it.optLong("size"),
                sha256 =
                    it
                        .optString("digest")
                        .takeIf { d -> d.startsWith("sha256:") }
                        ?.removePrefix("sha256:")
                        ?.lowercase(),
            )
        }
    }

    /**
     * Downloads [url] into [target], reporting progress from 0 to 1, and returns the file's
     * SHA-256 (lowercase hex). Runs until done or the coroutine is cancelled.
     */
    suspend fun download(
        url: String,
        target: File,
        size: Long,
        onProgress: (Float) -> Unit,
    ): String =
        withContext(Dispatchers.IO) {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("User-Agent", "${BuildConfig.APPLICATION_ID}/${BuildConfig.VERSION_NAME}")
            try {
                if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode} for $url")
                val total = connection.contentLengthLong.takeIf { it > 0 } ?: size
                val digest = MessageDigest.getInstance("SHA-256")
                target.parentFile?.mkdirs()
                connection.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            done += read
                            if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            } finally {
                connection.disconnect()
            }
        }

    /** The owner's public, active, non-fork repos tagged [MODULE_TOPIC], except this module. */
    suspend fun moduleRepos(owner: String = RepoOwner): List<ModuleRepo> =
        withContext(Dispatchers.IO) { parseModuleRepos(get("$API/users/$owner/repos?per_page=100")) }

    fun parseModuleRepos(json: String): List<ModuleRepo> {
        val array = JSONArray(json)
        return (0 until array.length())
            .map(array::getJSONObject)
            .filter { repo ->
                !repo.optBoolean("fork") &&
                    !repo.optBoolean("archived") &&
                    !repo.optBoolean("private") &&
                    repo.optJSONArray("topics")?.let { t ->
                        (0 until t.length()).any { t.getString(it) == MODULE_TOPIC }
                    } == true &&
                    !repo.getString("full_name").equals(BuildConfig.REPO, ignoreCase = true)
            }.map { repo ->
                val fullName = repo.getString("full_name")
                val branch = repo.optString("default_branch", "main")
                ModuleRepo(
                    name = repo.getString("name"),
                    fullName = fullName,
                    description = repo.optString("description").takeUnless { it == "null" }.orEmpty(),
                    stars = repo.optInt("stargazers_count"),
                    url = repo.getString("html_url"),
                    iconUrl = "https://raw.githubusercontent.com/$fullName/$branch/icon.png",
                )
            }.sortedByDescending { it.stars }
    }

    /** Downloads a repo's icon.png into the cache folder; null if it has none. */
    suspend fun icon(
        context: Context,
        repo: ModuleRepo,
    ): Bitmap? =
        withContext(Dispatchers.IO) {
            val file = File(context.cacheDir, "module_icons/${repo.fullName.replace('/', '_')}.png")
            if (!file.exists()) {
                runCatching {
                    file.parentFile?.mkdirs()
                    open(repo.iconUrl).inputStream.use { input -> file.outputStream().use(input::copyTo) }
                }.onFailure { file.delete() }
            }
            if (file.exists()) BitmapFactory.decodeFile(file.path) else null
        }

    private fun get(url: String): String = open(url).inputStream.bufferedReader().use { it.readText() }

    private fun open(url: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "${BuildConfig.APPLICATION_ID}/${BuildConfig.VERSION_NAME}")
        val code = connection.responseCode
        if (code !in 200..299) {
            connection.disconnect()
            throw IOException("HTTP $code for $url")
        }
        return connection
    }
}

/** Compares dotted version numbers ("1.10.0" > "1.9.2"); anything non-numeric counts as 0. */
fun isNewerVersion(
    candidate: String,
    current: String,
): Boolean {
    fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
    val a = parts(candidate)
    val b = parts(current)
    for (i in 0 until maxOf(a.size, b.size)) {
        val diff = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
        if (diff != 0) return diff > 0
    }
    return false
}
