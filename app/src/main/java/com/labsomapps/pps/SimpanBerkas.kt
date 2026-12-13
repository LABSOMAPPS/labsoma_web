package com.labsomapps.pps

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException

/** Menyimpan berkas unduhan dari Labsoma ke folder Download/Labsoma. */
object SimpanBerkas {
    fun namaAman(nama: String): String {
        val bersih = nama.replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "_").trim().trim('.')
        return bersih.ifBlank { "berkas_labsoma" }.take(120)
    }

    fun tebakMime(nama: String): String {
        val ext = nama.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    fun simpan(c: Context, data: ByteArray, namaAsli: String, mimeAsli: String): Uri {
        val nama = namaAman(namaAsli)
        val mime = mimeAsli.ifBlank { tebakMime(nama) }.substringBefore(';')
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val nilai = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, nama)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Labsoma")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val res = c.contentResolver
            val uri = res.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, nilai)
                ?: throw IOException("Tidak bisa membuat berkas di folder Download")
            res.openOutputStream(uri)?.use { it.write(data) } ?: throw IOException("Tidak bisa menulis berkas")
            nilai.clear()
            nilai.put(MediaStore.Downloads.IS_PENDING, 0)
            res.update(uri, nilai, null, null)
            uri
        } else {
            @Suppress("DEPRECATION")
            val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Labsoma")
            if (!folder.exists() && !folder.mkdirs()) throw IOException("Tidak bisa membuat folder Download/Labsoma")
            var berkas = File(folder, nama)
            var i = 1
            val dasar = nama.substringBeforeLast('.', nama)
            val ext = nama.substringAfterLast('.', "")
            while (berkas.exists()) {
                berkas = File(folder, if (ext.isEmpty()) "$dasar ($i)" else "$dasar ($i).$ext")
                i++
            }
            berkas.writeBytes(data)
            FileProvider.getUriForFile(c, c.packageName + ".berkas", berkas)
        }
    }
}
