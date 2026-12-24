package com.turboload.manager.data

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import com.turboload.manager.R
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.min

/** Hasil membaca byte pertama sebuah URL: dipakai dialog konfirmasi dan probe engine. */
data class LinkInfo(val name: String, val size: Long, val mime: String?, val ranges: Boolean, val etag: String?)

data class Live(val downloaded: Long, val total: Long, val speed: Long)

private const val UNKNOWN_END = Long.MAX_VALUE - 1
private const val MIN_SEGMENT = 512L * 1024
private const val MIN_STEAL = 1024L * 1024
private const val MAX_RETRY = 6

private class FatalException(msg: String) : IOException(msg)
private class HttpException(val code: Int) : IOException("HTTP $code")

/** Satu bagian file dari start sampai end; end bisa mengecil saat bagian ini dibelah (dynamic segmentation). */
private class Seg(val start: Long, @Volatile var end: Long, pos0: Long) {
    val pos = AtomicLong(pos0)
    fun remaining(): Long = max(0L, end + 1 - pos.get())
    fun done(): Long = max(0L, min(pos.get(), end + 1) - start)
}

/** Pembatas kecepatan global (token bucket); 0 = tanpa batas. */
class SpeedLimiter(private val bytesPerSec: () -> Long) {
    private var allowance = 0.0
    private var last = System.nanoTime()

    @Synchronized
    fun reserve(n: Int): Long {
        val limit = bytesPerSec()
        if (limit <= 0) return 0
        val now = System.nanoTime()
        allowance = min(limit.toDouble(), allowance + (now - last) / 1e9 * limit)
        last = now
        allowance -= n
        return if (allowance < 0) ((-allowance) / limit * 1000).toLong() else 0
    }
}

class DownloadEngine(
    private val ctx: Context,
    private val dao: DownloadDao,
    private val settings: AppSettings,
) {
    private fun s(id: Int, vararg a: Any) = com.turboload.manager.i18n.Lang.ctx(ctx).getString(id, *a)

    // HTTP/1.1 dipaksa: HTTP/2 memultipleks semua "koneksi" ke satu TCP sehingga akselerasi tidak terasa.
    private val client = OkHttpClient.Builder()
        .protocols(listOf(Protocol.HTTP_1_1))
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true).followSslRedirects(true)
        .build()
    private val limiter = SpeedLimiter { settings.state.value.speedLimitKbps * 1024L }
    private val _live = MutableStateFlow<Map<Long, Live>>(emptyMap())
    val live: StateFlow<Map<Long, Live>> = _live

    private fun request(d: DownloadEntity, extra: Request.Builder.() -> Unit = {}): Request {
        val b = Request.Builder().url(d.url)
            .header("User-Agent", d.userAgent.ifBlank { settings.state.value.userAgent })
            .header("Accept-Encoding", "identity")
        d.headers.lines().forEach { l ->
            val i = l.indexOf(':')
            if (i > 0) runCatching { b.header(l.substring(0, i).trim(), l.substring(i + 1).trim()) }
        }
        if (d.cookie.isNotBlank()) b.header("Cookie", d.cookie)
        if (d.authUser.isNotBlank()) b.header("Authorization", Credentials.basic(d.authUser, Crypto.decrypt(d.authPassEnc)))
        b.extra()
        return b.build()
    }

    suspend fun run(id: Long) = withContext(Dispatchers.IO) {
        var d = dao.get(id) ?: return@withContext
        val part = File(Storage.workDir(ctx), "$id.part")
        val segs = mutableListOf<Seg>()
        var finished = false
        try {
            if (!d.probed) d = probe(d)
            val ranges = d.resumable && d.totalBytes > 0
            loadSegments(d, part, ranges, segs)
            downloadAll(d, ranges, part, segs)
            finish(d, part, segs)
            finished = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            dao.setStatus(id, Status.FAILED, e.message ?: e.javaClass.simpleName)
        } finally {
            withContext(NonCancellable) {
                if (!finished && segs.isNotEmpty()) persist(id, segs)
                _live.update { it - id }
            }
        }
    }

    /** Meminta byte pertama untuk membaca nama, ukuran, MIME dan dukungan Range. Melempar HttpException jika server menolak. */
    suspend fun peek(d: DownloadEntity): LinkInfo = withContext(Dispatchers.IO) {
        client.newCall(request(d) { header("Range", "bytes=0-0") }).execute().use { r ->
            if (r.code >= 400 && r.code != 416) throw HttpException(r.code)
            var total = -1L
            var ranges = false
            when (r.code) {
                206 -> {
                    total = r.header("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: -1
                    ranges = total > 0
                }
                416 -> total = r.header("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: 0
                else -> total = r.header("Content-Length")?.toLongOrNull() ?: -1
            }
            val mime = r.header("Content-Type")?.substringBefore(';')?.trim()
            val name = Names.sanitize(
                Names.withExtension(
                    Names.fromDisposition(r.header("Content-Disposition")) ?: Names.fromUrl(r.request.url.toString()), mime
                )
            )
            LinkInfo(name, total, mime, ranges, r.header("ETag"))
        }
    }

    private suspend fun probe(d: DownloadEntity): DownloadEntity {
        val i = peek(d)
        val name = if (d.nameLocked) d.fileName else i.name
        val n = d.copy(
            totalBytes = i.size, resumable = i.ranges, fileName = name, mimeType = i.mime, etag = i.etag,
            category = com.turboload.manager.domain.Category.of(name, i.mime).name, probed = true,
        )
        dao.update(n)
        return n
    }

    private suspend fun loadSegments(d: DownloadEntity, part: File, ranges: Boolean, segs: MutableList<Seg>) {
        val saved = dao.segments(d.id)
        if (ranges && saved.isNotEmpty() && part.exists() && part.length() == d.totalBytes) {
            saved.forEach { segs += Seg(it.start, it.end, it.pos) }
            return
        }
        dao.deleteSegments(d.id)
        RandomAccessFile(part, "rw").use { it.setLength(if (ranges) d.totalBytes else 0) }
        if (!ranges) {
            segs += Seg(0, if (d.totalBytes >= 0) d.totalBytes - 1 else UNKNOWN_END, 0)
            return
        }
        val n = min(d.connections.toLong(), max(1L, d.totalBytes / MIN_SEGMENT)).toInt()
        val chunk = d.totalBytes / n
        for (i in 0 until n) {
            val s = i * chunk
            val e = if (i == n - 1) d.totalBytes - 1 else s + chunk - 1
            segs += Seg(s, e, s)
        }
    }

    private suspend fun downloadAll(d: DownloadEntity, ranges: Boolean, part: File, segs: MutableList<Seg>) =
        coroutineScope {
            val ticker = launch { tick(d, segs) }
            try {
                val initial = synchronized(segs) { segs.filter { it.remaining() > 0 } }
                initial.map { s ->
                    launch {
                        var cur: Seg? = s
                        while (cur != null) {
                            fetch(d, cur, part, ranges)
                            cur = if (ranges) steal(segs) else null
                        }
                    }
                }.joinAll()
            } finally {
                ticker.cancel()
            }
        }

    /** Pekerja yang selesai lebih awal membelah bagian terbesar yang tersisa. */
    private fun steal(segs: MutableList<Seg>): Seg? = synchronized(segs) {
        val donor = segs.maxByOrNull { it.remaining() } ?: return null
        val rem = donor.remaining()
        if (rem < 2 * MIN_STEAL) return null
        val mid = donor.pos.get() + rem / 2
        val fresh = Seg(mid, donor.end, mid)
        donor.end = mid - 1
        segs += fresh
        fresh
    }

    private suspend fun tick(d: DownloadEntity, segs: List<Seg>) {
        var last = synchronized(segs) { segs.sumOf { it.done() } }
        var lastT = System.nanoTime()
        var smooth = 0.0
        var n = 0
        while (true) {
            delay(500)
            val done = synchronized(segs) { segs.sumOf { it.done() } }
            val t = System.nanoTime()
            val inst = (done - last) * 1e9 / (t - lastT)
            smooth = if (smooth == 0.0) inst else smooth * 0.6 + inst * 0.4
            last = done; lastT = t
            _live.update { it + (d.id to Live(done, if (d.totalBytes > 0) d.totalBytes else -1, smooth.toLong())) }
            if (++n % 4 == 0) persist(d.id, segs)
        }
    }

    private suspend fun persist(id: Long, segs: List<Seg>) {
        val (snap, done) = synchronized(segs) {
            segs.map { SegmentEntity(downloadId = id, start = it.start, end = it.end, pos = it.pos.get()) } to
                segs.sumOf { it.done() }
        }
        dao.replaceSegments(id, snap)
        dao.progress(id, done)
    }

    private suspend fun fetch(d: DownloadEntity, seg: Seg, part: File, ranges: Boolean) {
        var attempt = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            if (!ranges && attempt > 0) seg.pos.set(0) // tanpa Range, ulang dari awal
            if (seg.remaining() <= 0) return
            val call = client.newCall(request(d) {
                if (ranges) header("Range", "bytes=${seg.pos.get()}-${if (seg.end >= UNKNOWN_END) "" else seg.end.toString()}")
            })
            val reg = currentCoroutineContext()[Job]!!.invokeOnCompletion { if (it != null) call.cancel() }
            try {
                call.execute().use { resp ->
                    if (!resp.isSuccessful) throw HttpException(resp.code)
                    if (ranges && resp.code != 206) throw IOException(s(R.string.svc_err_range_ignored))
                    val tag = resp.header("ETag")
                    if (ranges && d.etag != null && tag != null && tag != d.etag)
                        throw FatalException(s(R.string.svc_err_changed))
                    val src = (resp.body ?: throw IOException(s(R.string.svc_err_empty_body))).byteStream()
                    RandomAccessFile(part, "rw").use { raf ->
                        raf.seek(seg.pos.get())
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val want = min(buf.size.toLong(), seg.end - seg.pos.get() + 1).toInt()
                            if (want <= 0) break
                            val n = src.read(buf, 0, want)
                            if (n < 0) {
                                if (seg.end >= UNKNOWN_END) seg.end = seg.pos.get() - 1
                                break
                            }
                            val wait = limiter.reserve(n)
                            if (wait > 0) delay(wait)
                            raf.write(buf, 0, n)
                            seg.pos.addAndGet(n.toLong())
                        }
                    }
                }
                if (seg.remaining() > 0) throw IOException(s(R.string.svc_err_conn_lost))
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                val clientError = e is HttpException && e.code in 400..499 && e.code != 408 && e.code != 429
                if (e is FatalException || clientError) throw e
                if (!settings.state.value.autoRetry || ++attempt > MAX_RETRY) throw e
                delay(min(30_000L, 1000L shl attempt))
            } finally {
                reg.dispose()
            }
        }
    }

    private suspend fun finish(d: DownloadEntity, part: File, segs: List<Seg>) {
        val done = segs.sumOf { it.done() }
        val total = if (d.totalBytes >= 0) d.totalBytes else done
        if (done != total) throw IOException(s(R.string.svc_err_size_incomplete, done, total))
        if (part.length() != total) {
            if (d.totalBytes < 0) RandomAccessFile(part, "rw").use { it.setLength(total) }
            else throw IOException(s(R.string.svc_err_size_mismatch))
        }
        if (d.sha256.isNotBlank() && !sha256(part).equals(d.sha256.trim(), ignoreCase = true)) {
            part.delete()
            dao.deleteSegments(d.id)
            throw FatalException(s(R.string.svc_err_checksum))
        }
        // Dari sini tidak boleh dibatalkan: menyalin berkas besar ke folder tujuan butuh waktu, dan bila Jeda/jaringan putus
        // memotongnya sesudah .part terhapus tetapi sebelum status Selesai tercatat, unduhan akan mulai dari nol.
        withContext(NonCancellable) {
            val ext = d.fileName.substringAfterLast('.', "").lowercase()
            val name = if (!d.nameLocked && (ext.isEmpty() || ext == "bin")) {
                Names.sniffExt(part)?.let { d.fileName.removeSuffix(".bin") + "." + it } ?: d.fileName
            } else d.fileName
            val path = Storage.finalize(ctx, part, name, d.mimeType, settings.state.value.saveTreeUri)
            val cur = dao.get(d.id) ?: return@withContext
            dao.update(
                cur.copy(
                    status = Status.COMPLETED, downloadedBytes = total, totalBytes = total, fileName = name,
                    filePath = path, completedAt = System.currentTimeMillis(), error = null,
                )
            )
            part.delete()
            dao.deleteSegments(d.id)
        }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i ->
            val b = ByteArray(256 * 1024)
            while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
