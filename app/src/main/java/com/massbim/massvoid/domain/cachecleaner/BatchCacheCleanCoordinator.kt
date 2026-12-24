package com.massbim.massvoid.domain.cachecleaner

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import com.massbim.massvoid.data.local.dao.CleanupHistoryDao
import com.massbim.massvoid.data.local.entity.CleanupHistoryEntity
import com.massbim.massvoid.domain.scanner.ShizukuBridge
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class BatchServiceSignal {
    CLEAR_CACHE_CLICKED,
    ALREADY_CLEARED,
}

fun interface ShizukuCacheTrimRunner {
    suspend fun trimAppCaches(packages: List<String>): Boolean
}

class AndroidShizukuCacheTrimRunner(
    private val primaryStorageRootProvider: () -> String? = {
        runCatching { Environment.getExternalStorageDirectory()?.absolutePath }.getOrNull()
    },
) : ShizukuCacheTrimRunner {
    override suspend fun trimAppCaches(packages: List<String>): Boolean = withContext(Dispatchers.IO) {
        if (!ShizukuBridge.isPermissionGranted()) return@withContext false

        val rootPath = primaryStorageRootProvider()
            ?.trimEnd('/')
            ?.let { ShizukuBridge.sanitizeAbsolutePath(it) }
            ?: return@withContext false

        // Hapus isi folder cache eksternal hanya untuk paket yang dipilih pengguna
        // TANPA pernah menjalankan `pm clear` maupun `pm trim-caches` global agar efeknya jujur & terukur.
        val sanitized = packages.filter { ShizukuBridge.isValidPackageName(it) }
        if (sanitized.isEmpty()) return@withContext false

        var allChunksSucceeded = true
        sanitized.chunked(25).forEach { chunk ->
            val pathsArg = chunk.joinToString(" ") { pkg ->
                ShizukuBridge.singleQuoteShellArg("$rootPath/Android/data/$pkg/cache")
            }
            val cmd = "for d in $pathsArg; do [ -d \"\$d\" ] && find \"\$d\" -mindepth 1 -delete 2>/dev/null || true; done"
            val result = ShizukuBridge.executeShellCommand(
                command = cmd,
                collectOutput = false,
            )
            if (result == null || !result.isSuccess) {
                allChunksSucceeded = false
            }
        }
        allChunksSucceeded
    }
}

/**
 * Koordinator state untuk pembersihan cache mode Batch (AccessibilityService 15s auto-stop)
 * dan eksekusi Shizuku opsional, lengkap dengan verifikasi ukuran cache asli pasca-aksi.
 */
class BatchCacheCleanCoordinator(
    private val cacheStatsReader: CacheStatsReader,
    private val cleanupHistoryDao: CleanupHistoryDao,
    private val launchAppDetails: (String) -> Boolean,
    private val navigateBackInAccessibility: () -> Unit = {},
    private val shizukuTrimRunner: ShizukuCacheTrimRunner = AndroidShizukuCacheTrimRunner(),
    private val perAppTimeoutMs: Long = BatchCleanSessionState.PER_APP_TIMEOUT_MS,
    private val settleDelayAfterClickMs: Long = 800L,
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() },
) {

    constructor(
        appContext: Context,
        cacheStatsReader: CacheStatsReader,
        cleanupHistoryDao: CleanupHistoryDao,
        nowMsProvider: () -> Long = { System.currentTimeMillis() },
    ) : this(
        cacheStatsReader = cacheStatsReader,
        cleanupHistoryDao = cleanupHistoryDao,
        launchAppDetails = { pkg ->
            com.massbim.massvoid.domain.appcontrol.UsageAccessHelper.openAppDetailsSettings(
                appContext,
                pkg,
            )
        },
        shizukuTrimRunner = AndroidShizukuCacheTrimRunner(),
        nowMsProvider = nowMsProvider,
    )

    private val _sessionState = MutableStateFlow(BatchCleanSessionState())
    val sessionState: StateFlow<BatchCleanSessionState> = _sessionState.asStateFlow()

    @Volatile
    private var activeTargetPackage: String? = null

    @Volatile
    private var pendingSignal: CompletableDeferred<BatchServiceSignal>? = null

    @Volatile
    private var cancellationRequested: Boolean = false

    @Volatile
    private var storageRowClickedForCurrentPackage: Boolean = false

    private var accessibilityBackAction: (() -> Unit)? = null
    private var accessibilityDisableAction: (() -> Unit)? = null

    fun registerAccessibilityBackHandler(handler: (() -> Unit)?) {
        accessibilityBackAction = handler
    }

    fun registerAccessibilityDisableHandler(handler: (() -> Unit)?) {
        accessibilityDisableAction = handler
    }

    fun requestAutoDisableAccessibility(): Boolean {
        val action = accessibilityDisableAction ?: return false
        action.invoke()
        return true
    }

    fun isBatchSessionActive(): Boolean =
        _sessionState.value.isRunning && !cancellationRequested && activeTargetPackage != null

    fun currentTargetPackage(): String? = activeTargetPackage

    fun hasClickedStorageForCurrentTarget(packageName: String): Boolean =
        activeTargetPackage == packageName && storageRowClickedForCurrentPackage

    fun notifyStorageRowClicked(packageName: String) {
        if (activeTargetPackage != packageName) return
        storageRowClickedForCurrentPackage = true
        _sessionState.value = _sessionState.value.copy(
            currentStepLabel = "Membuka menu Penyimpanan…",
        )
    }

    fun notifyClearCacheClicked(packageName: String) {
        if (activeTargetPackage != packageName) return
        _sessionState.value = _sessionState.value.copy(
            currentStepLabel = "Menekan Hapus Cache…",
        )
        pendingSignal?.complete(BatchServiceSignal.CLEAR_CACHE_CLICKED)
    }

    fun notifyAlreadyCleared(packageName: String) {
        if (activeTargetPackage != packageName) return
        pendingSignal?.complete(BatchServiceSignal.ALREADY_CLEARED)
    }

    fun stopBatch(reason: String = "Dihentikan oleh pengguna.") {
        cancellationRequested = true
        activeTargetPackage = null
        storageRowClickedForCurrentPackage = false
        pendingSignal?.cancel()
        pendingSignal = null
        val current = _sessionState.value
        if (current.isRunning) {
            _sessionState.value = current.copy(
                isRunning = false,
                currentPackageName = null,
                currentAppLabel = null,
                currentStepLabel = reason,
                abortReason = reason,
            )
        }
    }

    suspend fun runAccessibilityBatch(
        targets: List<AppCacheRecord>,
    ): CacheCleanSessionSummary = kotlinx.coroutines.coroutineScope {
        val startedAt = nowMsProvider()
        cancellationRequested = false
        activeTargetPackage = null
        storageRowClickedForCurrentPackage = false

        if (targets.isEmpty()) {
            val emptySummary = CacheCleanSessionSummary(
                mode = CacheCleanerMode.ACCESSIBILITY_BATCH,
                processedCount = 0,
                clearedCount = 0,
                timedOutCount = 0,
                reclaimedBytes = 0L,
                executedAtMs = startedAt,
            )
            _sessionState.value = BatchCleanSessionState(isRunning = false)
            return@coroutineScope emptySummary
        }

        val results = ArrayList<BatchQueueItemResult>(targets.size)
        var totalReclaimed = 0L
        var consecutiveTimeouts = 0
        var abortReason: String? = null
        val maxSeconds = (perAppTimeoutMs / 1000L).toInt().coerceAtLeast(1)

        _sessionState.value = BatchCleanSessionState(
            isRunning = true,
            mode = CacheCleanerMode.ACCESSIBILITY_BATCH,
            totalCount = targets.size,
            completedCount = 0,
            currentPackageName = targets.first().packageName,
            currentAppLabel = targets.first().appLabel,
            currentStepLabel = "Menyiapkan antrean otomatis…",
            remainingSecondsForCurrentApp = maxSeconds,
            totalReclaimedBytes = 0L,
            results = emptyList(),
        )

        for ((index, target) in targets.withIndex()) {
            if (cancellationRequested || !isActive) {
                abortReason = abortReason ?: "Batch dihentikan oleh pengguna."
                break
            }

            val initialCache = cacheStatsReader.measureAppCacheBytes(target.packageName) ?: target.cacheBytes
            val signal = CompletableDeferred<BatchServiceSignal>()
            activeTargetPackage = target.packageName
            storageRowClickedForCurrentPackage = false
            pendingSignal = signal

            _sessionState.value = _sessionState.value.copy(
                isRunning = true,
                completedCount = index,
                currentPackageName = target.packageName,
                currentAppLabel = target.appLabel,
                currentStepLabel = "Membuka Info Aplikasi (${target.appLabel})…",
                remainingSecondsForCurrentApp = maxSeconds,
            )

            val launched = launchAppDetails(target.packageName)
            if (!launched) {
                results.add(
                    BatchQueueItemResult(
                        packageName = target.packageName,
                        appLabel = target.appLabel,
                        initialCacheBytes = initialCache,
                        finalCacheBytes = initialCache,
                        reclaimedBytes = 0L,
                        status = BatchCleanItemStatus.NOT_FOUND,
                    ),
                )
                activeTargetPackage = null
                pendingSignal = null
                continue
            }

            val countdownJob: Job = launch {
                var remaining = maxSeconds
                while (isActive && remaining > 0 && activeTargetPackage == target.packageName) {
                    _sessionState.value = _sessionState.value.copy(
                        remainingSecondsForCurrentApp = remaining,
                    )
                    delay(1_000L)
                    remaining--
                }
            }

            val waitOutcome = withTimeoutOrNull(perAppTimeoutMs) {
                signal.await()
            }

            val hadClickedStorage = storageRowClickedForCurrentPackage
            countdownJob.cancel()
            activeTargetPackage = null
            pendingSignal = null
            storageRowClickedForCurrentPackage = false

            if (cancellationRequested) {
                results.add(
                    BatchQueueItemResult(
                        packageName = target.packageName,
                        appLabel = target.appLabel,
                        initialCacheBytes = initialCache,
                        finalCacheBytes = initialCache,
                        reclaimedBytes = 0L,
                        status = BatchCleanItemStatus.CANCELLED,
                    ),
                )
                abortReason = abortReason ?: "Batch dihentikan oleh pengguna."
                break
            }

            val backCount = if (hadClickedStorage) 2 else 1
            val itemStatus: BatchCleanItemStatus
            if (waitOutcome == null) {
                // Watchdog 15 detik tercapai: auto-stop menunggu jendela ini.
                consecutiveTimeouts++
                itemStatus = BatchCleanItemStatus.TIMED_OUT
                performAccessibilityBack(backCount)
            } else if (waitOutcome == BatchServiceSignal.ALREADY_CLEARED) {
                consecutiveTimeouts = 0
                performAccessibilityBack(backCount)
                itemStatus = BatchCleanItemStatus.ALREADY_CLEAR
            } else {
                consecutiveTimeouts = 0
                if (settleDelayAfterClickMs > 0L) {
                    delay(settleDelayAfterClickMs)
                }
                performAccessibilityBack(backCount)
                itemStatus = BatchCleanItemStatus.CLEARED
            }

            val afterCache = cacheStatsReader.measureAppCacheBytes(target.packageName) ?: initialCache
            val reclaimed = (initialCache - afterCache).coerceAtLeast(0L)
            totalReclaimed += reclaimed

            results.add(
                BatchQueueItemResult(
                    packageName = target.packageName,
                    appLabel = target.appLabel,
                    initialCacheBytes = initialCache,
                    finalCacheBytes = afterCache,
                    reclaimedBytes = reclaimed,
                    status = itemStatus,
                ),
            )

            _sessionState.value = _sessionState.value.copy(
                completedCount = index + 1,
                totalReclaimedBytes = totalReclaimed,
                results = results.toList(),
            )

            // Jika macet 2 aplikasi berturut-turut pada ROM/dialog tidak dikenal,
            // auto-stop seluruh sesi batch agar tidak terjebak mengetuk UI sistem.
            if (consecutiveTimeouts >= 2 && index < targets.lastIndex) {
                abortReason = "Auto-stop 15 detik aktif karena layar setelan OEM tidak merespons berturut-turut."
                break
            }
        }

        activeTargetPackage = null
        pendingSignal = null
        storageRowClickedForCurrentPackage = false

        val clearedCount = results.count { it.status == BatchCleanItemStatus.CLEARED }
        val timedOutCount = results.count { it.status == BatchCleanItemStatus.TIMED_OUT }
        val finishedAt = nowMsProvider()

        if (totalReclaimed > 0L && clearedCount > 0) {
            val _ = cleanupHistoryDao.insert(
                CleanupHistoryEntity(
                    sessionTimestampMs = finishedAt,
                    category = "APP_CACHE_CLEANER",
                    itemsDeletedCount = clearedCount,
                    reclaimedBytes = totalReclaimed,
                    trashMode = CacheCleanerMode.ACCESSIBILITY_BATCH.name,
                    durationMs = (finishedAt - startedAt).coerceAtLeast(1L),
                ),
            )
        }

        _sessionState.value = _sessionState.value.copy(
            isRunning = false,
            completedCount = results.size,
            currentPackageName = null,
            currentAppLabel = null,
            currentStepLabel = abortReason ?: "Batch selesai",
            remainingSecondsForCurrentApp = 0,
            totalReclaimedBytes = totalReclaimed,
            results = results.toList(),
            abortReason = abortReason,
        )

        // Nonaktifkan layanan Aksesibilitas otomatis setelah sesi selesai agar tidak mengganggu
        // aplikasi perbankan/e-wallet yang memeriksa layanan Aksesibilitas aktif.
        if (settleDelayAfterClickMs > 0L) {
            delay(DISABLE_SELF_SETTLE_DELAY_MS)
        }
        val _ = requestAutoDisableAccessibility()

        CacheCleanSessionSummary(
            mode = CacheCleanerMode.ACCESSIBILITY_BATCH,
            processedCount = results.size,
            clearedCount = clearedCount,
            timedOutCount = timedOutCount,
            reclaimedBytes = totalReclaimed,
            executedAtMs = finishedAt,
        )
    }

    suspend fun runShizukuBatch(
        targets: List<AppCacheRecord>,
    ): CacheCleanSessionSummary {
        val startedAt = nowMsProvider()
        if (targets.isEmpty()) {
            return CacheCleanSessionSummary(
                mode = CacheCleanerMode.SHIZUKU_BATCH,
                processedCount = 0,
                clearedCount = 0,
                timedOutCount = 0,
                reclaimedBytes = 0L,
                executedAtMs = startedAt,
            )
        }

        _sessionState.value = BatchCleanSessionState(
            isRunning = true,
            mode = CacheCleanerMode.SHIZUKU_BATCH,
            totalCount = targets.size,
            completedCount = 0,
            currentPackageName = targets.first().packageName,
            currentAppLabel = targets.first().appLabel,
            currentStepLabel = "Menjalankan trim cache via Shizuku…",
            remainingSecondsForCurrentApp = 0,
            totalReclaimedBytes = 0L,
            results = emptyList(),
        )

        val beforeMap = HashMap<String, Long>(targets.size)
        for (target in targets) {
            beforeMap[target.packageName] =
                cacheStatsReader.measureAppCacheBytes(target.packageName) ?: target.cacheBytes
        }

        val commandRan = shizukuTrimRunner.trimAppCaches(targets.map { it.packageName })

        val results = ArrayList<BatchQueueItemResult>(targets.size)
        var totalReclaimed = 0L
        var clearedCount = 0

        for (target in targets) {
            val before = beforeMap[target.packageName] ?: target.cacheBytes
            val after = cacheStatsReader.measureAppCacheBytes(target.packageName) ?: before
            val reclaimed = (before - after).coerceAtLeast(0L)
            totalReclaimed += reclaimed
            val status = when {
                !commandRan -> BatchCleanItemStatus.SKIPPED
                reclaimed > 0L || after == 0L -> {
                    clearedCount++
                    BatchCleanItemStatus.CLEARED
                }
                else -> BatchCleanItemStatus.SKIPPED
            }
            results.add(
                BatchQueueItemResult(
                    packageName = target.packageName,
                    appLabel = target.appLabel,
                    initialCacheBytes = before,
                    finalCacheBytes = after,
                    reclaimedBytes = reclaimed,
                    status = status,
                ),
            )
        }

        val finishedAt = nowMsProvider()
        if (totalReclaimed > 0L) {
            val _ = cleanupHistoryDao.insert(
                CleanupHistoryEntity(
                    sessionTimestampMs = finishedAt,
                    category = "APP_CACHE_CLEANER",
                    itemsDeletedCount = clearedCount.coerceAtLeast(1),
                    reclaimedBytes = totalReclaimed,
                    trashMode = CacheCleanerMode.SHIZUKU_BATCH.name,
                    durationMs = (finishedAt - startedAt).coerceAtLeast(1L),
                ),
            )
        }

        _sessionState.value = BatchCleanSessionState(
            isRunning = false,
            mode = CacheCleanerMode.SHIZUKU_BATCH,
            totalCount = targets.size,
            completedCount = results.size,
            currentPackageName = null,
            currentAppLabel = null,
            currentStepLabel = if (commandRan) "Sesi Shizuku selesai" else "Shizuku belum siap atau izin ditolak",
            remainingSecondsForCurrentApp = 0,
            totalReclaimedBytes = totalReclaimed,
            results = results,
            abortReason = if (commandRan) null else "Layanan atau izin Shizuku tidak tersedia.",
        )

        return CacheCleanSessionSummary(
            mode = CacheCleanerMode.SHIZUKU_BATCH,
            processedCount = results.size,
            clearedCount = clearedCount,
            timedOutCount = 0,
            reclaimedBytes = totalReclaimed,
            executedAtMs = finishedAt,
        )
    }

    suspend fun recordGuidedVerifiedSavings(
        clearedPackagesCount: Int,
        reclaimedBytes: Long,
        durationMs: Long,
    ) {
        if (reclaimedBytes <= 0L || clearedPackagesCount <= 0) return
        val _ = cleanupHistoryDao.insert(
            CleanupHistoryEntity(
                sessionTimestampMs = nowMsProvider(),
                category = "APP_CACHE_CLEANER",
                itemsDeletedCount = clearedPackagesCount,
                reclaimedBytes = reclaimedBytes,
                trashMode = CacheCleanerMode.UNIVERSAL_GUIDED.name,
                durationMs = durationMs.coerceAtLeast(1L),
            ),
        )
    }

    private suspend fun performAccessibilityBack(count: Int = 1) {
        val pressCount = count.coerceAtLeast(1)
        repeat(pressCount) { index ->
            if (index > 0 && settleDelayAfterClickMs > 0L) {
                delay(BACK_PRESS_GAP_MS)
            }
            accessibilityBackAction?.invoke() ?: navigateBackInAccessibility()
        }
    }

    companion object {
        private const val BACK_PRESS_GAP_MS: Long = 220L
        private const val DISABLE_SELF_SETTLE_DELAY_MS: Long = 250L

        fun openAccessibilitySettings(context: Context): Boolean {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }

        fun openSelfAppDetails(context: Context): Boolean {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }
    }
}
