package com.labsomapps.pps

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/** Data kecil yang disimpan di HP: sesi Labsoma, keadaan terakhir (untuk membandingkan), notifikasi yang sudah dikirim. */
object Penyimpanan {
    private fun prefs(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences("labsoma", Context.MODE_PRIVATE)

    fun token(c: Context): String = prefs(c).getString("token", "") ?: ""
    fun apiUrl(c: Context): String = prefs(c).getString("apiUrl", "") ?: ""
    fun peran(c: Context): String = prefs(c).getString("peran", "") ?: ""

    fun simpanSesi(c: Context, token: String, apiUrl: String) {
        prefs(c).edit().putString("token", token).putString("apiUrl", apiUrl).apply()
    }

    fun simpanPengguna(c: Context, nama: String, peran: String) {
        val p = prefs(c)
        val e = p.edit().putString("nama", nama).putString("peran", peran)
        // akun berganti: mulai dari awal agar tidak muncul notifikasi milik akun lain
        if ((p.getString("nama", "") ?: "") != nama) e.remove("keadaan").remove("terkirim")
        e.apply()
    }

    fun hapusSesi(c: Context) {
        prefs(c).edit().remove("token").remove("keadaan").remove("terkirim").remove("nama").remove("peran").apply()
    }

    fun keadaan(c: Context): JSONObject? =
        prefs(c).getString("keadaan", null)?.let { runCatching { JSONObject(it) }.getOrNull() }

    fun simpanKeadaan(c: Context, data: JSONObject) {
        prefs(c).edit().putString("keadaan", data.toString()).apply()
    }

    /** kunci notifikasi yang sudah dikirim -> tanggal (agar tidak terkirim dua kali) */
    fun terkirim(c: Context): JSONObject =
        prefs(c).getString("terkirim", null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()

    fun simpanTerkirim(c: Context, data: JSONObject) {
        prefs(c).edit().putString("terkirim", data.toString()).apply()
    }
}
