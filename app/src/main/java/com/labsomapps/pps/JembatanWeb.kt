package com.labsomapps.pps

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import android.webkit.JavascriptInterface
import android.widget.Toast
import androidx.core.content.ContextCompat

/**
 * Jembatan yang dipanggil halaman web Labsoma sebagai window.LabsomaAndroid.
 * (Halaman web memanggil fungsi-fungsi ini hanya bila dibuka di dalam aplikasi.)
 */
class JembatanWeb(private val aktivitas: MainActivity) {
    private val c = aktivitas.applicationContext

    @JavascriptInterface
    fun setSesi(token: String?, apiUrl: String?) {
        val t = token.orEmpty()
        val a = apiUrl.orEmpty()
        if (t.isEmpty() || !a.startsWith("https://script.google.com/")) return
        val lama = Penyimpanan.token(c)
        Penyimpanan.simpanSesi(c, t, a)
        Penjadwal.jadwalkan(c)
        if (lama != t) Penjadwal.sekarang(c)
    }

    @JavascriptInterface
    fun hapusSesi() {
        Penyimpanan.hapusSesi(c)
        Penjadwal.batalkan(c)
    }

    @JavascriptInterface
    fun setPengguna(nama: String?, peran: String?) {
        Penyimpanan.simpanPengguna(c, nama.orEmpty(), peran.orEmpty())
    }

    @JavascriptInterface
    fun setTema(tema: String?) {
        aktivitas.runOnUiThread { aktivitas.aturTema(tema == "light") }
    }

    @JavascriptInterface
    fun simpanBerkas(base64: String?, nama: String?, mime: String?) {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(c, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            aktivitas.runOnUiThread {
                aktivitas.mintaIzinPenyimpanan()
                Toast.makeText(c, "Izinkan penyimpanan, lalu ketuk unduh sekali lagi.", Toast.LENGTH_LONG).show()
            }
            return
        }
        try {
            val data = Base64.decode(base64.orEmpty(), Base64.DEFAULT)
            val namaBerkas = SimpanBerkas.namaAman(nama.orEmpty())
            val jenis = mime.orEmpty().ifBlank { SimpanBerkas.tebakMime(namaBerkas) }
            val uri = SimpanBerkas.simpan(c, data, namaBerkas, jenis)
            Notifikasi.berkasTersimpan(c, namaBerkas, uri, jenis.substringBefore(';'))
            aktivitas.runOnUiThread {
                Toast.makeText(c, "Tersimpan di Download/Labsoma: $namaBerkas", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            aktivitas.runOnUiThread {
                Toast.makeText(c, "Gagal menyimpan berkas: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    @JavascriptInterface
    fun cetakHtml(html: String?, judul: String?) {
        aktivitas.runOnUiThread { aktivitas.cetak(html.orEmpty(), judul.orEmpty()) }
    }

    @JavascriptInterface
    fun bukaTautan(url: String?) {
        aktivitas.runOnUiThread { aktivitas.bukaDiLuar(url.orEmpty()) }
    }
}
