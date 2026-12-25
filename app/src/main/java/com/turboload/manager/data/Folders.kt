package com.turboload.manager.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File

/**
 * Struktur folder unduhan: <folder pilihan>/TurboLoad/<Kategori>. File selesai langsung ditulis ke folder kategorinya
 * (tidak ada pemindahan ulang sesudahnya); file lama pengguna tidak disentuh.
 */
object Folders {
    const val ROOT = "TurboLoad"
    val NAMES = listOf("Compressed", "Documents", "General", "Music", "Others", "Photos", "Programs", "Subtitles", "Torrents", "Videos")

    private val ext: Map<String, String> = mapOf(
        "Compressed" to "zip rar 7z tar gz bz2 xz",
        "Documents" to "pdf doc docx xls xlsx ppt pptx txt epub",
        "Music" to "mp3 flac wav aac m4a ogg opus wma",
        "Photos" to "jpg jpeg png gif webp bmp tiff svg",
        "Programs" to "apk xapk apks exe msi dmg",
        "Subtitles" to "srt ass ssa sub vtt",
        "Torrents" to "torrent",
        "Videos" to "mp4 mkv avi mov wmv flv webm m4v mpeg mpg 3gp",
    ).flatMap { (f, s) -> s.split(' ').map { it to f } }.toMap()

    /** Nama folder untuk berkas; "General" tidak pernah dipilih otomatis (hanya untuk penyimpanan manual). */
    fun of(name: String, mime: String?): String {
        ext[name.substringAfterLast('.', "").lowercase()]?.let { return it }
        return when {
            mime == null -> "Others"
            mime.startsWith("video/") -> "Videos"
            mime.startsWith("audio/") -> "Music"
            mime.startsWith("image/") -> "Photos"
            mime == "application/pdf" -> "Documents"
            else -> "Others"
        }
    }

    // ---- SAF ----
    private fun sub(dir: DocumentFile, n: String) = dir.findFile(n)?.takeIf { it.isDirectory } ?: dir.createDirectory(n)

    /** Membuat TurboLoad dan semua folder kategori bila belum ada (satu kali listing); mengembalikan nama -> folder. */
    fun structure(root: DocumentFile): Map<String, DocumentFile> {
        val tl = sub(root, ROOT) ?: return emptyMap()
        val kids = tl.listFiles().filter { it.isDirectory }.associateBy { it.name ?: "" }.toMutableMap()
        for (n in NAMES) if (n !in kids) tl.createDirectory(n)?.let { kids[n] = it }
        return kids
    }

    fun target(root: DocumentFile, bucket: String): DocumentFile? = structure(root)[bucket]

    // ---- lokal (tanpa folder pilihan) ----
    fun localDir(base: File, bucket: String): File { NAMES.forEach { File(base, it).mkdirs() }; return File(base, bucket) }

    // ---- tampilan ----
    class Entry(val name: String, val path: String, val size: Long, val modified: Long)
    class Info(val name: String, val count: Int, val modified: Long)

    private fun treeRoot(ctx: Context, tree: String) = DocumentFile.fromTreeUri(ctx, Uri.parse(tree))?.takeIf { it.canRead() }

    /** Daftar subfolder TurboLoad, kategori baku lebih dulu. */
    private fun dirs(ctx: Context, tree: String): List<String> {
        val all = if (tree.isBlank()) Storage.baseDir(ctx).listFiles()?.filter { it.isDirectory }?.map { it.name }
        else treeRoot(ctx, tree)?.findFile(ROOT)?.listFiles()?.filter { it.isDirectory }?.mapNotNull { it.name }
        return (all ?: emptyList()).sortedWith(compareBy({ NAMES.indexOf(it).let { i -> if (i < 0) NAMES.size else i } }, { it.lowercase() }))
    }

    /** Berkas (bukan folder) di [folder]; "" = berkas yang langsung di folder TurboLoad (unduhan lama). */
    fun list(ctx: Context, tree: String, folder: String): List<Entry> {
        if (tree.isBlank()) {
            val d = if (folder.isEmpty()) Storage.baseDir(ctx) else File(Storage.baseDir(ctx), folder)
            return d.listFiles()?.filter { it.isFile && !it.name.startsWith(".") }
                ?.map { Entry(it.name, it.absolutePath, it.length(), it.lastModified()) }.orEmpty()
        }
        val tl = treeRoot(ctx, tree)?.findFile(ROOT) ?: return emptyList()
        val d = if (folder.isEmpty()) tl else tl.findFile(folder) ?: return emptyList()
        return d.listFiles().filter { it.isFile }.map { Entry(it.name ?: "", it.uri.toString(), it.length(), it.lastModified()) }
    }

    /** Menyiapkan struktur folder lalu mengembalikan ringkasan tiap folder dan jumlah berkas lama di akar. */
    fun overview(ctx: Context, tree: String): Pair<List<Info>, Int> {
        if (tree.isBlank()) NAMES.forEach { File(Storage.baseDir(ctx), it).mkdirs() }
        else treeRoot(ctx, tree)?.takeIf { it.canWrite() }?.let { structure(it) }
        val infos = dirs(ctx, tree).map { n ->
            val f = list(ctx, tree, n)
            Info(n, f.size, f.maxOfOrNull { it.modified } ?: 0L)
        }
        return infos to list(ctx, tree, "").size
    }
}
