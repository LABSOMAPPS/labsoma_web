package com.labsomapps.pps

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Berjalan di latar belakang: mengambil ringkasan dari server Labsoma (getRingkasNotifikasi),
 * membandingkannya dengan keadaan sebelumnya, lalu mengirim notifikasi:
 *  - tugas baru untuk saya / tugas saya dibuka kembali (revisi)
 *  - tugas anggota selesai (Admin & Korektor)
 *  - pengingat tenggat (besok & hari ini)
 *  - pengumuman baru
 *  - agenda hari ini, agenda 1 jam lagi, agenda besok (sore hari), rapat hari ini
 */
class NotifikasiWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    companion object { private val kunci = Mutex() }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        kunci.withLock {
            val c = applicationContext
            val token = Penyimpanan.token(c)
            val api = Penyimpanan.apiUrl(c)
            if (token.isEmpty() || api.isEmpty()) return@withLock Result.success()

            val data = try {
                ApiKlien.panggil(api, "getRingkasNotifikasi", token) as? JSONObject
                    ?: return@withLock Result.success()
            } catch (e: GalatApi) {
                // sesi habis / dicabut: berhenti sampai pengguna masuk lagi
                if ((e.message ?: "").contains("SESI", ignoreCase = true)) {
                    Penyimpanan.hapusSesi(c)
                    Penjadwal.batalkan(c)
                }
                return@withLock Result.success()
            } catch (e: Exception) {
                return@withLock Result.retry()
            }

            val lama = Penyimpanan.keadaan(c)
            val terkirim = Penyimpanan.terkirim(c)
            Pembanding(c, lama, data, terkirim).jalankan()
            bersihkan(terkirim, data.optString("hari"))
            Penyimpanan.simpanKeadaan(c, data)
            Penyimpanan.simpanTerkirim(c, terkirim)
            Result.success()
        }
    }

    /** buang catatan notifikasi lebih dari 3 hari */
    private fun bersihkan(terkirim: JSONObject, hari: String) {
        if (hari.length < 10) return
        val batas = Tanggal.tambahHari(hari, -3)
        val buang = mutableListOf<String>()
        terkirim.keys().forEach { k -> if (terkirim.optString(k) < batas) buang.add(k) }
        buang.forEach { terkirim.remove(it) }
    }
}

/** Logika pembanding keadaan lama vs baru. */
private class Pembanding(
    private val c: Context,
    private val lama: JSONObject?,
    private val baru: JSONObject,
    private val terkirim: JSONObject
) {
    private val hari = baru.optString("hari")
    private val besok = baru.optString("besok")
    private val peran = baru.optString("peran").uppercase()
    private val pengawas = peran.contains("ADMIN") || peran == "KOREKTOR"
    private val sekarang = Calendar.getInstance()
    private val menitKini = sekarang.get(Calendar.HOUR_OF_DAY) * 60 + sekarang.get(Calendar.MINUTE)
    // pengingat (tenggat/agenda) tidak dikirim tengah malam: 05.30 – 21.00
    private val jamWajar = menitKini in (5 * 60 + 30)..(21 * 60)
    private val halamanTugasSaya = if (peran == "SONIK") "tugasTerkait" else "manajemenTugas"

    fun jalankan() {
        if (lama != null) {          // pertama kali: hanya mencatat keadaan, tidak membanjiri notifikasi lama
            tugasBerubah()
            pengumumanBaru()
        }
        pengingatTenggat()
        agendaDanRapat()
    }

    private fun peta(arr: JSONArray?): LinkedHashMap<String, JSONArray> {
        val m = LinkedHashMap<String, JSONArray>()
        if (arr == null) return m
        for (i in 0 until arr.length()) {
            val r = arr.optJSONArray(i) ?: continue
            m[r.optString(0)] = r
        }
        return m
    }

    private fun sekali(kunci: String): Boolean {
        if (terkirim.has(kunci)) return false
        terkirim.put(kunci, hari)
        return true
    }

    private fun idNotif(dasar: Int, kunci: String) = dasar + (kunci.hashCode() and 0xFFFF)

    // ---------------- TUGAS ----------------
    // baris tugas: [id, status(1=selesai), milikSaya, judul, namaAnggota, tanggalSelesai, jenis]
    private fun tugasBerubah() {
        val dulu = peta(lama?.optJSONArray("tugas"))
        val kini = peta(baru.optJSONArray("tugas"))
        val baruSaya = mutableListOf<JSONArray>()
        val selesaiAnggota = mutableListOf<JSONArray>()
        val dibuka = mutableListOf<JSONArray>()
        kini.forEach { (id, r) ->
            val d = dulu[id]
            val milik = r.optInt(2) == 1
            if (d == null) {
                if (milik && r.optInt(1) == 0) baruSaya.add(r)
            } else if (d.optInt(1) == 0 && r.optInt(1) == 1) {
                if (!milik && pengawas) selesaiAnggota.add(r)
            } else if (d.optInt(1) == 1 && r.optInt(1) == 0 && milik) {
                dibuka.add(r)
            }
        }
        if (baruSaya.isNotEmpty()) {
            val koreksi = baruSaya.all { it.optString(6) == "ujian" }
            val jenis = if (koreksi) "tugas koreksi hasil ujian" else "tugas"
            if (baruSaya.size == 1) {
                val r = baruSaya[0]
                Notifikasi.kirim(c, Notifikasi.KANAL_TUGAS, idNotif(10_000, r.optString(0)),
                    "Tugas baru untuk Anda", r.optString(3) + tenggat(r.optString(5)), halamanTugasSaya)
            } else {
                Notifikasi.kirim(c, Notifikasi.KANAL_TUGAS, idNotif(10_000, "baru-$hari-${baruSaya.size}"),
                    "${baruSaya.size} $jenis baru", "Ketuk untuk melihat daftar tugas Anda.", halamanTugasSaya,
                    baruSaya.map { it.optString(3) + tenggat(it.optString(5)) })
            }
        }
        if (selesaiAnggota.isNotEmpty()) {
            val korektor = peran == "KOREKTOR"
            val judul = if (korektor) "Soal siap dikoreksi" else "Tugas selesai"
            val halaman = if (korektor) "korektor1" else "manajemenTugas"
            if (selesaiAnggota.size == 1) {
                val r = selesaiAnggota[0]
                Notifikasi.kirim(c, Notifikasi.KANAL_TUGAS, idNotif(20_000, r.optString(0)),
                    judul, r.optString(4) + " menyelesaikan " + r.optString(3), halaman)
            } else {
                Notifikasi.kirim(c, Notifikasi.KANAL_TUGAS, idNotif(20_000, "selesai-$hari-${selesaiAnggota.size}-${menitKini}"),
                    "$judul: ${selesaiAnggota.size} tugas", "Ketuk untuk melihat.", halaman,
                    selesaiAnggota.map { it.optString(4) + " · " + it.optString(3) })
            }
        }
        if (dibuka.isNotEmpty()) {
            Notifikasi.kirim(c, Notifikasi.KANAL_TUGAS, idNotif(30_000, "buka-$hari-${dibuka.size}-${menitKini}"),
                if (dibuka.size == 1) "Tugas dibuka kembali" else "${dibuka.size} tugas dibuka kembali",
                if (dibuka.size == 1) dibuka[0].optString(3) + " — perlu diperbaiki/dilengkapi." else "Ketuk untuk melihat.",
                halamanTugasSaya, dibuka.map { it.optString(3) })
        }
    }

    private fun pengingatTenggat() {
        if (!jamWajar) return
        val kini = peta(baru.optJSONArray("tugas"))
        val tBesok = mutableListOf<JSONArray>()
        val tHari = mutableListOf<JSONArray>()
        kini.forEach { (id, r) ->
            if (r.optInt(2) != 1 || r.optInt(1) == 1) return@forEach
            when (r.optString(5)) {
                besok -> if (sekali("tb:$id")) tBesok.add(r)
                hari -> if (sekali("th:$id")) tHari.add(r)
                else -> {}
            }
        }
        if (tHari.isNotEmpty()) Notifikasi.kirim(c, Notifikasi.KANAL_TUGAS, idNotif(40_000, "th-$hari"),
            if (tHari.size == 1) "Tenggat hari ini" else "${tHari.size} tugas bertenggat hari ini",
            if (tHari.size == 1) tHari[0].optString(3) else "Segera selesaikan sebelum hari berganti.",
            halamanTugasSaya, tHari.map { it.optString(3) })
        if (tBesok.isNotEmpty()) Notifikasi.kirim(c, Notifikasi.KANAL_TUGAS, idNotif(41_000, "tb-$hari"),
            if (tBesok.size == 1) "Tenggat besok" else "${tBesok.size} tugas bertenggat besok",
            if (tBesok.size == 1) tBesok[0].optString(3) else "Jangan sampai terlambat.",
            halamanTugasSaya, tBesok.map { it.optString(3) })
    }

    // ---------------- PENGUMUMAN ----------------
    private fun pengumumanBaru() {
        val dulu = peta(lama?.optJSONArray("pengumuman"))
        val baruList = peta(baru.optJSONArray("pengumuman")).filter { (id, _) -> !dulu.containsKey(id) && sekali("pg:$id") }.values.toList()
        if (baruList.isEmpty()) return
        if (baruList.size <= 3) {
            baruList.forEach { r ->
                Notifikasi.kirim(c, Notifikasi.KANAL_PENGUMUMAN, idNotif(50_000, r.optString(0)),
                    "Pengumuman", r.optString(1), "pengumuman")
            }
        } else {
            Notifikasi.kirim(c, Notifikasi.KANAL_PENGUMUMAN, idNotif(50_000, "pg-$hari-${baruList.size}"),
                "${baruList.size} pengumuman baru", "Ketuk untuk membaca.", "pengumuman", baruList.map { it.optString(1) })
        }
    }

    // ---------------- AGENDA & RAPAT ----------------
    // agenda: [id, tanggal, jam, judul, tempat]   rapat: [id, nama]
    private fun agendaDanRapat() {
        if (!jamWajar) return
        val agenda = peta(baru.optJSONArray("agenda")).values.toList()
        val hariIni = agenda.filter { it.optString(1) == hari && sekali("ah:" + it.optString(0)) }
        if (hariIni.isNotEmpty()) Notifikasi.kirim(c, Notifikasi.KANAL_AGENDA, idNotif(60_000, "ah-$hari"),
            if (hariIni.size == 1) "Agenda hari ini" else "${hariIni.size} agenda hari ini",
            if (hariIni.size == 1) ringkasAgenda(hariIni[0]) else "Ketuk untuk melihat.",
            "agenda", hariIni.map { ringkasAgenda(it) })

        // ±1 jam sebelum dimulai
        agenda.filter { it.optString(1) == hari }.forEach { a ->
            val m = menitDari(a.optString(2)) ?: return@forEach
            if (menitKini in (m - 60) until m && sekali("aj:" + a.optString(0))) {
                Notifikasi.kirim(c, Notifikasi.KANAL_AGENDA, idNotif(61_000, a.optString(0)),
                    "Segera dimulai (${a.optString(2)})", ringkasAgenda(a), "agenda")
            }
        }
        // agenda besok: diingatkan mulai pukul 18.00
        if (menitKini >= 18 * 60) {
            val esok = agenda.filter { it.optString(1) == besok && sekali("ab:" + it.optString(0)) }
            if (esok.isNotEmpty()) Notifikasi.kirim(c, Notifikasi.KANAL_AGENDA, idNotif(62_000, "ab-$hari"),
                if (esok.size == 1) "Agenda besok" else "${esok.size} agenda besok",
                if (esok.size == 1) ringkasAgenda(esok[0]) else "Ketuk untuk melihat.", "agenda", esok.map { ringkasAgenda(it) })
        }
        val rapat = peta(baru.optJSONArray("rapat")).values.filter { sekali("rp:" + it.optString(0)) }
        if (rapat.isNotEmpty()) Notifikasi.kirim(c, Notifikasi.KANAL_AGENDA, idNotif(63_000, "rp-$hari"),
            if (rapat.size == 1) "Rapat hari ini" else "${rapat.size} rapat hari ini",
            if (rapat.size == 1) rapat[0].optString(1) else "Ketuk untuk melihat.", "rapat", rapat.map { it.optString(1) })
    }

    private fun ringkasAgenda(a: JSONArray): String =
        listOf(a.optString(2), a.optString(3), a.optString(4)).filter { it.isNotBlank() }.joinToString(" · ")

    private fun menitDari(jam: String): Int? {
        val m = Regex("""^(\d{1,2})[:.](\d{2})""").find(jam.trim()) ?: return null
        return m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()
    }

    private fun tenggat(tgl: String): String = if (tgl.length >= 10) " · tenggat " + Tanggal.ringkas(tgl) else ""
}

/** Tanggal format yyyy-MM-dd. */
object Tanggal {
    private val BULAN = arrayOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")
    fun ringkas(iso: String): String {
        val b = iso.substring(5, 7).toIntOrNull() ?: return iso
        val h = iso.substring(8, 10).toIntOrNull() ?: return iso
        return "$h ${BULAN[(b - 1).coerceIn(0, 11)]}"
    }
    fun tambahHari(iso: String, n: Int): String {
        val cal = Calendar.getInstance()
        cal.set(iso.substring(0, 4).toInt(), iso.substring(5, 7).toInt() - 1, iso.substring(8, 10).toInt(), 12, 0, 0)
        cal.add(Calendar.DAY_OF_MONTH, n)
        return String.format(java.util.Locale.US, "%04d-%02d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
    }
}
