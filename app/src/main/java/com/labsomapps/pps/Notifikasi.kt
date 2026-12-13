package com.labsomapps.pps

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

object Notifikasi {
    const val KANAL_TUGAS = "tugas"
    const val KANAL_PENGUMUMAN = "pengumuman"
    const val KANAL_AGENDA = "agenda"
    const val KANAL_UNDUHAN = "unduhan"
    const val EKSTRA_BUKA = "buka"

    fun siapkanKanal(c: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        val kanal = listOf(
            NotificationChannel(KANAL_TUGAS, c.getString(R.string.kanal_tugas), NotificationManager.IMPORTANCE_HIGH)
                .apply { description = c.getString(R.string.kanal_tugas_ket) },
            NotificationChannel(KANAL_PENGUMUMAN, c.getString(R.string.kanal_pengumuman), NotificationManager.IMPORTANCE_HIGH)
                .apply { description = c.getString(R.string.kanal_pengumuman_ket) },
            NotificationChannel(KANAL_AGENDA, c.getString(R.string.kanal_agenda), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = c.getString(R.string.kanal_agenda_ket) },
            NotificationChannel(KANAL_UNDUHAN, c.getString(R.string.kanal_unduhan), NotificationManager.IMPORTANCE_LOW)
                .apply { description = c.getString(R.string.kanal_unduhan_ket) }
        )
        nm.createNotificationChannels(kanal)
    }

    fun bolehKirim(c: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(c).areNotificationsEnabled()
    }

    private fun bukaAplikasi(c: Context, halaman: String, kode: Int): PendingIntent {
        val i = Intent(c, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EKSTRA_BUKA, halaman)
        }
        return PendingIntent.getActivity(c, kode, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Kirim satu notifikasi. baris (opsional) = daftar ringkas untuk gaya "kotak masuk". */
    fun kirim(
        c: Context, kanal: String, id: Int, judul: String, isi: String,
        halaman: String, baris: List<String> = emptyList()
    ) {
        if (!bolehKirim(c)) return
        val b = NotificationCompat.Builder(c, kanal)
            .setSmallIcon(R.drawable.ic_notifikasi)
            .setColor(ContextCompat.getColor(c, R.color.labsoma_teal))
            .setContentTitle(judul)
            .setContentText(isi)
            .setAutoCancel(true)
            .setContentIntent(bukaAplikasi(c, halaman, id))
            .setPriority(if (kanal == KANAL_AGENDA) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH)
        if (baris.size > 1) {
            val gaya = NotificationCompat.InboxStyle().setBigContentTitle(judul)
            baris.take(6).forEach { gaya.addLine(it) }
            if (baris.size > 6) gaya.setSummaryText("+${baris.size - 6} lainnya")
            b.setStyle(gaya)
        } else {
            b.setStyle(NotificationCompat.BigTextStyle().bigText(isi))
        }
        try {
            NotificationManagerCompat.from(c).notify(id, b.build())
        } catch (e: SecurityException) { /* izin notifikasi dicabut */ }
    }

    /** Notifikasi "berkas tersimpan" — diketuk untuk membuka berkasnya. */
    fun berkasTersimpan(c: Context, nama: String, uri: Uri, mime: String) {
        if (!bolehKirim(c)) return
        val buka = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pi = PendingIntent.getActivity(c, nama.hashCode(), Intent.createChooser(buka, "Buka dengan").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(c, KANAL_UNDUHAN)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Berkas tersimpan")
            .setContentText("$nama · folder Download")
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        try { NotificationManagerCompat.from(c).notify(nama.hashCode(), n) } catch (e: SecurityException) { }
    }
}
