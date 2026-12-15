package com.massvoid.massbim

import android.app.Application
import com.massvoid.massbim.data.local.MassVoidDatabase
import com.massvoid.massbim.data.preferences.MassVoidPreferencesRepository
import com.massvoid.massbim.data.repository.StorageAuditRepository

class MassVoidApp : Application() {

    val preferencesRepository: MassVoidPreferencesRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        MassVoidPreferencesRepository(applicationContext)
    }

    val database: MassVoidDatabase by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        MassVoidDatabase.getInstance(applicationContext)
    }

    val storageAuditRepository: StorageAuditRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        StorageAuditRepository(
            context = applicationContext,
            cleanupHistoryDao = database.cleanupHistoryDao(),
        )
    }

    override fun onCreate() {
        super.onCreate()
        // Sengaja kosong dari I/O berat agar Cold Start secepat mungkin.
    }
}
