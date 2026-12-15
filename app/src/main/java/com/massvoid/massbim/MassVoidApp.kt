package com.massvoid.massbim

import android.app.Application
import com.massvoid.massbim.data.local.MassVoidDatabase
import com.massvoid.massbim.data.preferences.MassVoidPreferencesRepository
import com.massvoid.massbim.data.repository.StorageAuditRepository
import com.massvoid.massbim.data.repository.WhitelistRepository
import com.massvoid.massbim.domain.scanner.SpaceScanCoordinator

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

    val whitelistRepository: WhitelistRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        WhitelistRepository(
            whitelistDao = database.whitelistDao(),
        )
    }

    val scanCoordinator: SpaceScanCoordinator by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SpaceScanCoordinator(
            appContext = applicationContext,
            whitelistRepository = whitelistRepository,
        )
    }

    override fun onCreate() {
        super.onCreate()
        // Sengaja kosong dari I/O berat agar Cold Start secepat mungkin.
    }
}
