package com.turboload.manager.data

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import com.turboload.manager.R
import java.io.File
import java.io.IOException

object Names {
    fun fromDisposition(cd: String?): String? {
        if (cd == null) return null
        Regex("filename\\*\\s*=\\s*[^']*''([^;]+)", RegexOption.IGNORE_CASE).find(cd)
            ?.let { return Uri.decode(it.groupValues[1].trim().trim('"')) }
        Regex("filename\\s*=\\s*\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(cd)
            ?.let { return it.groupValues[1].trim() }
        return null
    }

    fun fromUrl(url: String): String {
        val seg = url.toHttpUrlOrNull()?.pathSegments?.lastOrNull { it.isNotBlank() }
        return Uri.decode(seg ?: "download")
    }

    /** Ekstensi dari byte awal berkas (magic number); null bila tidak dikenali. */
    fun sniffExt(f: File): String? {
        val b = ByteArray(16)
        return sniff(b, f.inputStream().use { it.read(b) })
    }

    fun sniff(b: ByteArray, n: Int): String? {
        fun at(i: Int, s: String) = n >= i + s.length && s.indices.all { b[i + it] == s[it].code.toByte() }
        return when {
            at(0, "PK\u0003\u0004") -> "zip"
            at(0, "Rar!") -> "rar"
            at(0, "7z\u00BC\u00AF\u0027\u001C") -> "7z"
            at(0, "%PDF") -> "pdf"
            at(4, "ftyp") -> "mp4"
            at(0, "\u001A\u0045\u00DF\u00A3") -> "mkv"
            at(0, "\u001F\u008B") -> "gz"
            at(0, "OggS") -> "ogg"
            at(0, "fLaC") -> "flac"
            at(0, "ID3") -> "mp3"
            at(0, "\u0089PNG") -> "png"
            at(0, "GIF8") -> "gif"
            at(0, "RIFF") && at(8, "WEBP") -> "webp"
            n >= 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte() -> "jpg"
            else -> null
        }
    }

    fun sanitize(n: String): String =
        n.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trim('.').ifBlank { "download" }.take(150)

    fun withExtension(name: String, mime: String?): String {
        // octet-stream berarti "tidak diketahui": jangan menempelkan ".bin"; ekstensi dicari dari isi berkas saat selesai (sniffExt).
        if (name.substringAfterLast('.', "").isNotEmpty() || mime == null || mime == "application/octet-stream") return name
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: return name
        return "$name.$ext"
    }
}

object Storage {
    private fun s(ctx: Context, id: Int) = com.turboload.manager.i18n.Lang.ctx(ctx).getString(id)

    private fun root(ctx: Context): File = ctx.getExternalFilesDir(null) ?: ctx.filesDir
    fun baseDir(ctx: Context): File = File(root(ctx), "TurboLoad").apply { mkdirs() }
    fun workDir(ctx: Context): File = File(root(ctx), ".parts").apply { mkdirs() }

    fun guessMime(name: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"

    /** Membuat dokumen SAF dengan nama persis [name]; sebagian provider menambah ".bin" pada tipe octet-stream, jadi dikembalikan. */
    fun createExact(dir: DocumentFile, name: String): DocumentFile? {
        val f = dir.createFile(guessMime(name), name) ?: return null
        if (f.name != name) f.renameTo(name)
        return dir.findFile(name) ?: f
    }

    fun uniqueName(name: String, exists: (String) -> Boolean): String {
        if (!exists(name)) return name
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        var i = 1
        while (exists("$base ($i)$ext")) i++
        return "$base ($i)$ext"
    }

    /** Memindahkan berkas .part yang sudah diverifikasi ke lokasi akhir; mengembalikan path atau content-uri. */
    fun finalize(ctx: Context, part: File, name: String, mime: String?, treeUri: String): String {
        val safe = Names.sanitize(name)
        if (treeUri.isNotBlank()) {
            val tree = DocumentFile.fromTreeUri(ctx, Uri.parse(treeUri))
            if (tree == null || !tree.canWrite())
                throw IOException(s(ctx, R.string.svc_err_folder))
            val target = Folders.target(tree, Folders.of(safe, mime)) ?: throw IOException(s(ctx, R.string.svc_err_create))
            val unique = uniqueName(safe) { target.findFile(it) != null }
            val doc = createExact(target, unique)
                ?: throw IOException(s(ctx, R.string.svc_err_create))
            try {
                val out = ctx.contentResolver.openOutputStream(doc.uri, "w")
                    ?: throw IOException(s(ctx, R.string.svc_err_open))
                out.use { o -> part.inputStream().use { it.copyTo(o, 256 * 1024) } }
            } catch (e: Exception) {
                doc.delete() // jangan tinggalkan berkas setengah jadi di folder tujuan
                throw e
            }
            return doc.uri.toString() // .part dihapus pemanggil, setelah status Selesai tercatat
        }
        val dir = Folders.localDir(baseDir(ctx), Folders.of(safe, mime))
        val dest = File(dir, uniqueName(safe) { File(dir, it).exists() })
        if (!part.renameTo(dest)) {
            part.copyTo(dest)
            part.delete()
        }
        return dest.absolutePath
    }

    private fun isUri(path: String) = path.startsWith("content://")
    private fun doc(ctx: Context, path: String) = DocumentFile.fromSingleUri(ctx, Uri.parse(path))

    fun exists(ctx: Context, path: String) = if (isUri(path)) doc(ctx, path)?.exists() == true else File(path).exists()
    fun size(ctx: Context, path: String): Long = if (isUri(path)) doc(ctx, path)?.length() ?: -1 else File(path).length()
    fun displayName(ctx: Context, path: String): String =
        if (isUri(path)) doc(ctx, path)?.name ?: s(ctx, R.string.svc_file_fallback) else File(path).name

    fun location(path: String): String =
        if (isUri(path)) Uri.decode(path.substringAfter("/document/", path)) else path

    fun uriOf(ctx: Context, path: String): Uri =
        if (isUri(path)) Uri.parse(path) else FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", File(path))

    fun delete(ctx: Context, path: String): Boolean =
        if (isUri(path)) doc(ctx, path)?.delete() == true else File(path).delete()

    fun rename(ctx: Context, path: String, newName: String): String? {
        if (isUri(path)) {
            val d = doc(ctx, path) ?: return null
            return if (d.renameTo(newName)) d.uri.toString() else null
        }
        val src = File(path)
        val dest = File(src.parentFile, newName)
        if (dest.exists()) return null
        return if (src.renameTo(dest)) dest.absolutePath else null
    }

    fun canMove(path: String) = !isUri(path)

    fun move(path: String, folder: File): String? {
        val src = File(path)
        val dest = File(folder, uniqueName(src.name) { File(folder, it).exists() })
        return if (src.renameTo(dest)) dest.absolutePath else null
    }

    fun folders(ctx: Context): List<File> =
        baseDir(ctx).let { b -> listOf(b) + b.walkTopDown().filter { it.isDirectory && it != b }.toList() }

    fun createFolder(ctx: Context, treeUri: String, name: String): Boolean {
        val n = Names.sanitize(name)
        if (treeUri.isNotBlank()) {
            val root = DocumentFile.fromTreeUri(ctx, Uri.parse(treeUri)) ?: return false
            val tree = root.findFile(Folders.ROOT)?.takeIf { it.isDirectory } ?: root.createDirectory(Folders.ROOT) ?: return false
            return tree.findFile(n) != null || tree.createDirectory(n) != null
        }
        return File(baseDir(ctx), n).let { it.exists() || it.mkdirs() }
    }
}
