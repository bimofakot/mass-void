package com.massvoid.massbim

import android.app.Application
import com.massbim.core.common.crash.CrashRecoveryManager
import com.massvoid.massbim.data.local.MassVoidDatabase
import com.massvoid.massbim.data.preferences.MassVoidPreferencesRepository
import com.massvoid.massbim.data.repository.StorageAuditRepository
import com.massvoid.massbim.data.repository.WhitelistRepository
import com.massvoid.massbim.domain.scanner.SpaceScanCoordinator
import com.massvoid.massbim.domain.trash.HybridTrashEngine
import com.massvoid.massbim.domain.update.AppUpdateCoordinator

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
            fileHashCacheDao = database.fileHashCacheDao(),
        )
    }

    val hybridTrashEngine: HybridTrashEngine by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        HybridTrashEngine(
            appContext = applicationContext,
            voidTrashDao = database.voidTrashDao(),
            cleanupHistoryDao = database.cleanupHistoryDao(),
            preferencesRepository = preferencesRepository,
        )
    }

    val appUpdateCoordinator: AppUpdateCoordinator by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        AppUpdateCoordinator(
            appContext = applicationContext,
            preferencesRepository = preferencesRepository,
        )
    }

    override fun onCreate() {
        super.onCreate()
        CrashRecoveryManager.install(
            context = this,
            appName = "MassVoid",
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
        )
    }
}