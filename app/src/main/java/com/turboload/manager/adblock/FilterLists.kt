package com.turboload.manager.adblock

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.turboload.manager.R
import com.turboload.manager.TurboLoadApp
import com.turboload.manager.i18n.Lang
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ListMeta(
    val id: String, val name: String, val url: String?, val kind: Kind, val builtin: Boolean,
    val enabled: Boolean = true, val version: String = "", val updated: Long = 0, val rules: Int = 0,
    val error: String? = null, val etag: String = "",
)

private val DEFAULTS = listOf(
    ListMeta("easylist", "EasyList", "https://easylist.to/easylist/easylist.txt", Kind.AD, true),
    ListMeta("easyprivacy", "EasyPrivacy", "https://easylist.to/easylist/easyprivacy.txt", Kind.TRACKER, true),
    ListMeta("adguarddns", "AdGuard DNS filter", "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt", Kind.AD, true),
    ListMeta("peterlowe", "Peter Lowe's Ad and tracking server list", "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=adblockplus&showintro=0&mimetype=plaintext", Kind.AD, true),
    ListMeta("urlhaus", "URLhaus malware domains", "https://urlhaus.abuse.ch/downloads/hostfile/", Kind.MALWARE, true),
)

private const val MAX_BYTES = 40L * 1024 * 1024

/** Daftar filter di filesDir/adblock/<id>.txt; metadata di SharedPreferences (tidak menyentuh database Room). */
class FilterLists(private val ctx: Context) {
    private val sp = ctx.getSharedPreferences("turboload_filterlists", Context.MODE_PRIVATE)
    private val dir = File(ctx.filesDir, "adblock").apply { mkdirs() }
    private val client = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    val lists = MutableStateFlow(load())
    val updating = MutableStateFlow<Set<String>>(emptySet())

    private fun str(@StringRes id: Int) = Lang.ctx(ctx).getString(id)

    fun file(id: String) = File(dir, "$id.txt")

    private fun load(): List<ListMeta> {
        val saved = runCatching {
            JSONArray(sp.getString("lists", "[]")).let { a ->
                (0 until a.length()).map { a.getJSONObject(it) }.map { j ->
                    ListMeta(
                        j.getString("id"), j.getString("name"), j.optString("url").ifBlank { null },
                        runCatching { Kind.valueOf(j.optString("kind")) }.getOrDefault(Kind.AD), j.optBoolean("builtin"),
                        j.optBoolean("enabled", true), j.optString("version"), j.optLong("updated"), j.optInt("rules"),
                        j.optString("error").ifBlank { null }, j.optString("etag"),
                    )
                }
            }
        }.getOrDefault(emptyList())
        return saved + DEFAULTS.filter { d -> saved.none { it.id == d.id } }
    }

    private fun persist(l: List<ListMeta>) {
        val a = JSONArray()
        l.forEach {
            a.put(JSONObject().put("id", it.id).put("name", it.name).put("url", it.url ?: "").put("kind", it.kind.name)
                .put("builtin", it.builtin).put("enabled", it.enabled).put("version", it.version).put("updated", it.updated)
                .put("rules", it.rules).put("error", it.error ?: "").put("etag", it.etag))
        }
        sp.edit().putString("lists", a.toString()).apply()
    }

    private fun patch(id: String, f: (ListMeta) -> ListMeta) {
        lists.update { l -> l.map { if (it.id == id) f(it) else it }.also(::persist) }
    }

    fun setEnabled(id: String, on: Boolean) = patch(id) { it.copy(enabled = on) }

    fun setCounts(c: Map<String, Int>) = lists.update { l -> l.map { m -> c[m.id]?.let { m.copy(rules = it) } ?: m }.also(::persist) }

    /** Daftar bawaan tidak bisa dihapus (hanya dinonaktifkan). */
    fun remove(id: String) {
        val m = lists.value.firstOrNull { it.id == id } ?: return
        if (m.builtin) return
        file(id).delete()
        lists.update { l -> l.filter { it.id != id }.also(::persist) }
    }

    /** @return id daftar baru, atau null jika URL bukan https. */
    fun addUrl(name: String, url: String): String? {
        val u = url.trim()
        if (!u.startsWith("https://", true) || u.length < 12) return null
        val id = "c${System.currentTimeMillis()}"
        lists.update { l -> (l + ListMeta(id, name.trim().ifBlank { u.substringAfter("://").substringBefore('/') }, u, Kind.AD, false)).also(::persist) }
        return id
    }

    suspend fun import(uri: Uri, name: String): Boolean = withContext(Dispatchers.IO) {
        val id = "i${System.currentTimeMillis()}"
        val tmp = File(dir, "$id.tmp")
        try {
            var size = 0L
            ctx.contentResolver.openInputStream(uri)!!.use { inp ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) { val n = inp.read(buf); if (n < 0) break; size += n; if (size > MAX_BYTES) throw IOException("too large"); out.write(buf, 0, n) }
                }
            }
            val head = tmp.bufferedReader().use { r -> val c = CharArray(4096); String(c, 0, maxOf(r.read(c), 0)) }
            if (size == 0L || head.contains("<html", true)) { tmp.delete(); return@withContext false }
            tmp.renameTo(file(id))
            lists.update { l -> (l + ListMeta(id, name.ifBlank { str(R.string.adblock_imported_list) }, null, Kind.AD, false, version = versionOf(head, null), updated = System.currentTimeMillis())).also(::persist) }
            true
        } catch (e: Exception) { tmp.delete(); false }
    }

    private fun versionOf(head: String, lastModified: String?): String =
        Regex("!\\s*Version:\\s*(\\S+)", RegexOption.IGNORE_CASE).find(head)?.groupValues?.get(1)
            ?: Regex("(?:Last modified|Last updated|Updated):\\s*([^\\r\\n]+)", RegexOption.IGNORE_CASE).find(head)?.groupValues?.get(1)?.trim()?.take(40)
            ?: lastModified.orEmpty()

    /** @return true jika isi daftar berubah. Kegagalan hanya dicatat di meta; berkas lama tetap dipakai. */
    suspend fun update(id: String): Boolean = withContext(Dispatchers.IO) {
        val m = lists.value.firstOrNull { it.id == id } ?: return@withContext false
        val url = m.url ?: return@withContext false
        updating.update { it + id }
        try {
            val b = Request.Builder().url(url).header("User-Agent", "TurboLoad-AdBlock")
            if (m.etag.isNotEmpty() && file(id).exists()) b.header("If-None-Match", m.etag)
            client.newCall(b.build()).execute().use { r ->
                if (r.code == 304) { patch(id) { it.copy(updated = System.currentTimeMillis(), error = null) }; return@withContext false }
                if (!r.isSuccessful) { patch(id) { it.copy(error = "HTTP ${r.code}") }; return@withContext false }
                val tmp = File(dir, "$id.tmp")
                var size = 0L
                val head = StringBuilder()
                r.body!!.byteStream().use { inp ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = inp.read(buf)
                            if (n < 0) break
                            size += n
                            if (size > MAX_BYTES) throw IOException(str(R.string.adblock_err_too_large))
                            if (head.length < 4096) head.append(String(buf, 0, minOf(n, 4096)))
                            out.write(buf, 0, n)
                        }
                    }
                }
                if (size == 0L || head.contains("<html", true) || head.contains("<!doctype", true)) {
                    tmp.delete(); patch(id) { it.copy(error = str(R.string.adblock_err_not_list)) }; return@withContext false
                }
                tmp.renameTo(file(id))
                patch(id) { it.copy(updated = System.currentTimeMillis(), error = null, etag = r.header("ETag").orEmpty(), version = versionOf(head.toString(), r.header("Last-Modified"))) }
                true
            }
        } catch (e: IOException) {
            patch(id) { it.copy(error = e.message?.take(80) ?: str(R.string.adblock_err_network)) }; false
        } finally {
            updating.update { it - id }
        }
    }

    /** @return jumlah daftar yang isinya berubah. */
    suspend fun updateAll(onlyMissing: Boolean = false): Int {
        var n = 0
        lists.value.filter { it.enabled && it.url != null && (!onlyMissing || !file(it.id).exists()) }.forEach { if (update(it.id)) n++ }
        return n
    }
}

class FilterUpdateWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val ab = (applicationContext as TurboLoadApp).container.adblock
        if (ab.prefs.value.autoUpdate) ab.updateAllNow()
        return Result.success()
    }
}
