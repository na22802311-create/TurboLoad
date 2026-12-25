package com.turboload.manager.data

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.system.ErrnoException
import android.system.Os
import android.os.StatFs
import androidx.documentfile.provider.DocumentFile
import com.turboload.manager.R
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** Penulis posisi-acak ke berkas sementara; satu per koneksi, jadi tiap koneksi punya offset sendiri. */
class PartWriter(private val ch: FileChannel) : Closeable {
    fun seek(p: Long) { ch.position(p) }
    fun write(b: ByteArray, n: Int) { val bb = ByteBuffer.wrap(b, 0, n); while (bb.hasRemaining()) ch.write(bb) }
    override fun close() = ch.close() // menutup juga stream/descriptor induknya
}

/**
 * Berkas sementara (.part) dan metadata (.json) satu unduhan. Bila [tree] (folder pilihan pengguna, URI SAF) terisi, keduanya
 * hidup di subfolder ".turboload" di dalamnya dan berkas akhir cukup dipindah/diganti namanya; bila kosong, di folder kerja
 * aplikasi seperti sebelumnya. [tree] dicatat per unduhan saat dibuat, jadi mengganti folder tidak memengaruhi unduhan lama.
 */
class Part(private val ctx: Context, private val tree: String, private val id: Long) {
    private val partName = "$id.part"
    private val metaName = "$id.json"
    private val cr = ctx.contentResolver
    private val saf = tree.isNotBlank()
    private val local get() = File(Storage.workDir(ctx), partName)
    private fun s(res: Int) = com.turboload.manager.i18n.Lang.ctx(ctx).getString(res)

    private val root: DocumentFile get() =
        DocumentFile.fromTreeUri(ctx, Uri.parse(tree))?.takeIf { it.canWrite() } ?: throw IOException(s(R.string.svc_err_folder))

    private fun tmpDir(create: Boolean): DocumentFile? {
        val r = root
        r.findFile(TMP)?.takeIf { it.isDirectory }?.let { return it }
        return if (create) r.createDirectory(TMP) else null
    }

    // Beberapa provider menambah ".bin" pada nama bertipe octet-stream, jadi cari kedua bentuknya.
    private fun find(): DocumentFile? = tmpDir(false)?.let { it.findFile(partName) ?: it.findFile("$partName.bin") }

    private fun doc(): DocumentFile = find()
        ?: (tmpDir(true) ?: throw IOException(s(R.string.svc_err_create))).createFile("application/octet-stream", partName)
        ?: throw IOException(s(R.string.svc_err_create))

    fun exists() = if (saf) find() != null else local.exists()
    fun length(): Long = if (saf) find()?.length() ?: 0 else local.length()

    /** Membuat berkas bila belum ada (tidak membuat duplikat) dan mengatur panjangnya tepat [len]. */
    fun ensureSize(len: Long) {
        if (!saf) { RandomAccessFile(local, "rw").use { it.setLength(len) }; return }
        val pfd = cr.openFileDescriptor(doc().uri, "rw") ?: throw IOException(s(R.string.svc_err_open))
        pfd.use { try { Os.ftruncate(it.fileDescriptor, len) } catch (e: ErrnoException) { throw IOException(e.message) } }
    }

    /** Ruang kosong volume penyimpanan; Long.MAX_VALUE bila tidak bisa diketahui. */
    fun freeBytes(): Long = runCatching {
        val n = if (!saf) StatFs(Storage.workDir(ctx).path).availableBytes else {
            val pfd = cr.openFileDescriptor(doc().uri, "r") ?: return Long.MAX_VALUE
            pfd.use { val st = Os.fstatvfs(it.fileDescriptor); st.f_bavail * st.f_frsize }
        }
        if (n > 0) n else Long.MAX_VALUE
    }.getOrDefault(Long.MAX_VALUE)

    fun openWriter(): PartWriter =
        if (!saf) PartWriter(RandomAccessFile(local, "rw").channel)
        else PartWriter(ParcelFileDescriptor.AutoCloseOutputStream(
            cr.openFileDescriptor(doc().uri, "rw") ?: throw IOException(s(R.string.svc_err_open)),
        ).channel)

    fun inputStream(): InputStream =
        if (!saf) local.inputStream() else cr.openInputStream(doc().uri) ?: throw IOException(s(R.string.svc_err_open))

    fun sniffExt(): String? = inputStream().use { i ->
        val b = ByteArray(16)
        Names.sniff(b, i.read(b))
    }

    /** Metadata persiapan (tanpa header/cookie/kredensial) di folder yang sama dengan berkas sementara. */
    fun writeMeta(json: String) {
        if (!saf) { File(Storage.workDir(ctx), metaName).writeText(json); return }
        val dir = tmpDir(true) ?: throw IOException(s(R.string.svc_err_create))
        dir.findFile(metaName)?.delete()
        val f = dir.createFile("application/json", metaName) ?: throw IOException(s(R.string.svc_err_create))
        (cr.openOutputStream(f.uri, "w") ?: throw IOException(s(R.string.svc_err_open))).use { it.write(json.toByteArray()) }
    }

    fun delete() {
        if (!saf) { local.delete(); File(Storage.workDir(ctx), metaName).delete(); return }
        runCatching { tmpDir(false)?.let { d -> d.findFile(partName)?.delete(); d.findFile("$partName.bin")?.delete(); d.findFile(metaName)?.delete() } }
    }

    /** Memindahkan berkas sementara ke lokasi akhir; mengembalikan path atau content-uri. */
    fun finalize(name: String, mime: String?, legacyTree: String): String {
        if (!saf) return Storage.finalize(ctx, local, name, mime, legacyTree)
        val target = Folders.target(root, Folders.of(Names.sanitize(name), mime)) ?: throw IOException(s(R.string.svc_err_create))
        var src = doc()
        val unique = Storage.uniqueName(Names.sanitize(name)) { target.findFile(it) != null }
        // Ganti nama di tempat, lalu pindah ke folder pilihan: instan, tanpa menyalin ulang 1+ GB.
        val renamed = runCatching { DocumentsContract.renameDocument(cr, src.uri, unique) }.getOrNull()
        if (renamed != null) {
            src = DocumentFile.fromSingleUri(ctx, renamed) ?: src
            val moved = runCatching { DocumentsContract.moveDocument(cr, renamed, tmpDir(false)!!.uri, target.uri) }.getOrNull()
            if (moved != null) return moved.toString()
        }
        // Provider tidak mendukung ganti nama/pindah: salin (cara lama), dan bersihkan hasil setengah jadi bila gagal.
        val dest = Storage.createExact(target, unique) ?: throw IOException(s(R.string.svc_err_create))
        try {
            (cr.openOutputStream(dest.uri, "w") ?: throw IOException(s(R.string.svc_err_open))).use { o ->
                (cr.openInputStream(src.uri) ?: throw IOException(s(R.string.svc_err_open))).use { it.copyTo(o, 256 * 1024) }
            }
        } catch (e: Exception) {
            dest.delete()
            runCatching { DocumentsContract.renameDocument(cr, src.uri, partName) } // kembalikan nama agar bisa dilanjutkan
            throw e
        }
        src.delete()
        return dest.uri.toString()
    }

    companion object {
        const val TMP = ".turboload"
        private val NAME = Regex("""(\d+)\.(part|json)(\.bin)?""")

        /** Menghapus sisa .part/.json yang unduhannya sudah tidak ada di database; hanya menyentuh nama milik TurboLoad. */
        suspend fun sweep(ctx: Context, tree: String, exists: suspend (Long) -> Boolean) {
            val names = runCatching {
                if (tree.isBlank()) Storage.workDir(ctx).listFiles()?.map { it.name to { it.delete() } }
                else DocumentFile.fromTreeUri(ctx, Uri.parse(tree))?.findFile(TMP)?.listFiles()?.map { (it.name ?: "") to { it.delete() } }
            }.getOrNull() ?: return
            for ((n, del) in names) {
                val id = NAME.matchEntire(n)?.groupValues?.get(1)?.toLongOrNull() ?: continue
                if (!exists(id)) runCatching { del() }
            }
        }
    }
}
