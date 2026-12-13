package com.labsomapps.pps

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class GalatApi(pesan: String) : Exception(pesan)

/** Memanggil API Apps Script Labsoma (format sama dengan aplikasi web). */
object ApiKlien {
    fun panggil(apiUrl: String, aksi: String, token: String, params: JSONArray = JSONArray()): Any? {
        val badan = JSONObject()
            .put("action", aksi)
            .put("params", params)
            .put("token", token)
            .put("perangkat", "Aplikasi Android")
            .toString()

        var url = URL(apiUrl)
        var conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            instanceFollowRedirects = false
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("Content-Type", "text/plain;charset=utf-8")
        }
        conn.outputStream.use { it.write(badan.toByteArray(Charsets.UTF_8)) }
        var kode = conn.responseCode

        // Apps Script menjawab POST dengan pengalihan (302) ke alamat hasil yang harus dibuka dengan GET
        var lompat = 0
        while (kode in 300..399 && lompat < 5) {
            val lokasi = conn.getHeaderField("Location") ?: break
            conn.disconnect()
            url = URL(url, lokasi)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 60_000
            }
            kode = conn.responseCode
            lompat++
        }

        val aliran = if (kode in 200..299) conn.inputStream else conn.errorStream
        val teks = aliran?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        conn.disconnect()

        val json = try {
            JSONObject(teks)
        } catch (e: Exception) {
            throw IOException("Jawaban server tidak valid (HTTP $kode)")
        }
        if (!json.optBoolean("success", false)) throw GalatApi(json.optString("error", "Gagal memproses permintaan"))
        return json.opt("data")
    }
}
