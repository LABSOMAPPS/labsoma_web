package com.labsomapps.pps

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/** Menjadwalkan pemeriksaan notifikasi di latar belakang (±15 menit sekali, saat ada internet). */
object Penjadwal {
    private const val PERIODIK = "labsoma-notifikasi"
    private const val SEKALI = "labsoma-notifikasi-sekarang"

    private fun syarat() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun jadwalkan(c: Context) {
        val req = PeriodicWorkRequestBuilder<NotifikasiWorker>(15, TimeUnit.MINUTES)
            .setConstraints(syarat())
            .build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork(PERIODIK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun sekarang(c: Context) {
        val req = OneTimeWorkRequestBuilder<NotifikasiWorker>().setConstraints(syarat()).build()
        WorkManager.getInstance(c).enqueueUniqueWork(SEKALI, ExistingWorkPolicy.REPLACE, req)
    }

    fun batalkan(c: Context) {
        WorkManager.getInstance(c).cancelUniqueWork(PERIODIK)
        WorkManager.getInstance(c).cancelUniqueWork(SEKALI)
    }
}
