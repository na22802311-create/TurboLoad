package com.turboload.manager.update

import android.content.Context
import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/** Mengunduh APK dari aset release resmi ke folder privat aplikasi (filesDir/updates). */
class ApkDownloader(private val ctx: Context, private val client: OkHttpClient) {
    fun dir(): File = File(ctx.filesDir, "updates").apply { mkdirs() }

    fun clear() { dir().listFiles()?.forEach { it.delete() } }

    suspend fun download(info: UpdateInfo, onProgress: (Long, Long) -> Unit): File = withContext(Dispatchers.IO) {
        val url = info.apkUrl ?: throw UpdateException(UpdateError.NO_APK, "This release has no APK file.")
        val d = dir()
        // Hanya sisa unduhan update lama yang dihapus; aplikasi yang terpasang tidak tersentuh.
        clear()
        if (info.apkSize > 0 && StatFs(d.path).availableBytes < info.apkSize + 20L * 1024 * 1024)
            throw UpdateException(UpdateError.STORAGE, "Not enough storage space for the update.")
        val dest = File(d, "TurboLoad-${info.tag}.apk")
        val part = File(d, dest.name + ".part")
        try {
            client.newCall(Request.Builder().url(url).header("User-Agent", "TurboLoad").build()).execute().use { r ->
                if (!r.isSuccessful) throw UpdateException(UpdateError.DOWNLOAD, "Download failed (HTTP ${r.code}).")
                val body = r.body!!
                val total = body.contentLength().takeIf { it > 0 } ?: info.apkSize
                var done = 0L
                var lastTick = 0L
                part.outputStream().use { out ->
                    body.byteStream().use { inp ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = inp.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            ensureActive()
                            val now = System.nanoTime()
                            if (now - lastTick > 200_000_000L) { lastTick = now; onProgress(done, total) }
                        }
                    }
                }
                onProgress(done, total)
            }
            if (!part.renameTo(dest)) throw UpdateException(UpdateError.STORAGE, "Could not save the update file.")
            dest
        } catch (e: IOException) {
            part.delete()
            throw if (e.message?.contains("ENOSPC") == true) UpdateException(UpdateError.STORAGE, "Storage is full.")
            else UpdateException(UpdateError.DOWNLOAD, "Download failed. Check your connection and try again.")
        } catch (e: Exception) {
            part.delete()
            throw e
        }
    }
}
