package com.massbim.massvoid

import android.app.Application
import com.massbim.core.common.crash.CrashRecoveryManager
import com.massbim.massvoid.data.local.MassVoidDatabase
import com.massbim.massvoid.data.preferences.MassVoidPreferencesRepository
import com.massbim.massvoid.data.repository.StorageAuditRepository
import com.massbim.massvoid.data.repository.WhitelistRepository
import com.massbim.massvoid.domain.appcontrol.AppControlAnalyzer
import com.massbim.massvoid.domain.cachecleaner.BatchCacheCleanCoordinator
import com.massbim.massvoid.domain.cachecleaner.CacheStatsReader
import com.massbim.massvoid.domain.scanner.SpaceScanCoordinator
import com.massbim.massvoid.domain.squeezer.MediaSqueezerEngine
import com.massbim.massvoid.domain.trash.HybridTrashEngine
import com.massbim.massvoid.domain.update.AppUpdateCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MassVoidApp : Application() {

    private val startupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    internal var initialShortcutSyncJob: Job? = null
        private set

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

    val mediaSqueezerEngine: MediaSqueezerEngine by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        MediaSqueezerEngine(
            appContext = applicationContext,
            voidTrashDao = database.voidTrashDao(),
            cleanupHistoryDao = database.cleanupHistoryDao(),
            preferencesRepository = preferencesRepository,
        )
    }

    val appControlAnalyzer: AppControlAnalyzer by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        AppControlAnalyzer(
            context = applicationContext,
        )
    }

    val cacheStatsReader: CacheStatsReader by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        CacheStatsReader(
            context = applicationContext,
        )
    }

    val batchCacheCleanCoordinator: BatchCacheCleanCoordinator by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        BatchCacheCleanCoordinator(
            appContext = applicationContext,
            cacheStatsReader = cacheStatsReader,
            cleanupHistoryDao = database.cleanupHistoryDao(),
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
        initialShortcutSyncJob = startupScope.launch {
            val _ = com.massbim.massvoid.shortcuts.MassVoidShortcutRouter.syncDynamicShortcuts(this@MassVoidApp)
        }
    }
}