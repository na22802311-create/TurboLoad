package com.turboload.manager.update

import com.turboload.manager.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** Membaca GitHub Releases repo resmi TurboLoad. Tidak memakai token/credential apa pun. */
class GitHubReleaseRepository(private val client: OkHttpClient) {
    private val api = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases"

    suspend fun latest(): UpdateInfo = parse(JSONObject(get("$api/latest")))

    suspend fun history(): List<UpdateInfo> =
        JSONArray(get("$api?per_page=30")).let { a -> (0 until a.length()).map { parse(a.getJSONObject(it)) } }

    /** Hash SHA-256 yang dipublikasikan di release (berkas .sha256). */
    suspend fun checksum(info: UpdateInfo): String {
        val url = info.sha256Url ?: throw UpdateException(UpdateError.NO_CHECKSUM, R.string.upd_err_no_checksum)
        return parseChecksum(get(url)) ?: throw UpdateException(UpdateError.NO_CHECKSUM, R.string.upd_err_bad_checksum)
    }

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(url).header("Accept", "application/vnd.github+json, */*").header("User-Agent", "TurboLoad").build()
            client.newCall(req).execute().use { r ->
                when {
                    r.code == 404 -> throw UpdateException(UpdateError.NOT_FOUND, R.string.upd_err_not_found)
                    r.code == 403 || r.code == 429 -> throw UpdateException(UpdateError.API, R.string.upd_err_rate_limit)
                    !r.isSuccessful -> throw UpdateException(UpdateError.API, R.string.upd_err_http, r.code)
                }
                r.body!!.string()
            }
        } catch (e: IOException) {
            throw UpdateException(UpdateError.OFFLINE, R.string.upd_err_offline)
        }
    }

    private fun parse(j: JSONObject): UpdateInfo {
        var apk: JSONObject? = null
        var sha: JSONObject? = null
        val assets = j.optJSONArray("assets") ?: JSONArray()
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            val n = a.optString("name")
            if (n.endsWith(".apk", true) && apk == null) apk = a
            if (n.endsWith(".sha256", true) && sha == null) sha = a
        }
        // Hanya aset yang benar-benar berada di release repo resmi.
        fun official(a: JSONObject?) = a?.optString("browser_download_url")?.takeIf { it.startsWith(RELEASE_DOWNLOAD_PREFIX) }
        val tag = j.optString("tag_name")
        return UpdateInfo(
            tag = tag, name = j.optString("name").ifBlank { tag }, notes = j.optString("body"),
            publishedAt = j.optString("published_at"), pageUrl = j.optString("html_url"),
            apkUrl = official(apk), apkName = apk?.optString("name"), apkSize = apk?.optLong("size", -1) ?: -1,
            sha256Url = official(sha),
        )
    }
}
