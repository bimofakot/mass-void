package com.massbim.massvoid.domain.scanner

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import rikka.shizuku.Shizuku
import java.io.File

data class ShizukuStatusSnapshot(
    val isAppInstalled: Boolean,
    val isBinderAlive: Boolean,
    val isPermissionGranted: Boolean,
) {
    val isReadyForPrivilegedScan: Boolean
        get() = isBinderAlive && isPermissionGranted
}

/**
 * Pembungkus aman untuk Shizuku 13.1.5 yang bersifat 100% opsional.
 * Tidak pernah crash apabila aplikasi Shizuku tidak terpasang atau layanan binder belum aktif.
 */
object ShizukuBridge {

    const val SHIZUKU_PACKAGE_NAME: String = "moe.shizuku.privileged.api"
    const val REQUEST_CODE_SHIZUKU_PERMISSION: Int = 5001

    fun isShizukuAppInstalled(context: Context): Boolean {
        return runCatching {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(SHIZUKU_PACKAGE_NAME, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(SHIZUKU_PACKAGE_NAME, 0)
            }
            true
        }.getOrDefault(false)
    }

    fun isBinderAlive(): Boolean {
        return runCatching { Shizuku.pingBinder() }.getOrDefault(false)
    }

    fun isPermissionGranted(): Boolean {
        return runCatching {
            Shizuku.pingBinder() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun inspectStatus(context: Context): ShizukuStatusSnapshot {
        val binderAlive = isBinderAlive()
        val appInstalled = isShizukuAppInstalled(context) || binderAlive
        val permissionGranted = if (binderAlive) isPermissionGranted() else false
        return ShizukuStatusSnapshot(
            isAppInstalled = appInstalled,
            isBinderAlive = binderAlive,
            isPermissionGranted = permissionGranted,
        )
    }

    fun requestPermissionIfReady(
        requestCode: Int = REQUEST_CODE_SHIZUKU_PERMISSION,
    ): Boolean {
        if (!isBinderAlive()) return false
        if (isPermissionGranted()) return true
        return runCatching {
            Shizuku.requestPermission(requestCode)
            true
        }.getOrDefault(false)
    }

    fun addPermissionResultListener(listener: Shizuku.OnRequestPermissionResultListener) {
        runCatching {
            Shizuku.addRequestPermissionResultListener(listener)
        }.getOrNull()
    }

    fun removePermissionResultListener(listener: Shizuku.OnRequestPermissionResultListener) {
        runCatching {
            Shizuku.removeRequestPermissionResultListener(listener)
        }.getOrNull()
    }

    fun createLaunchShizukuIntent(context: Context): Intent? {
        return runCatching {
            context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE_NAME)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }.getOrNull()
    }

    /**
     * Mencoba mendaftar direktori terbatas (Android/data atau Android/obb) secara aman
     * bila Shizuku aktif & diizinkan, menggunakan akses file langsung terlebih dahulu
     * dan fallback proses Shizuku jika sistem memblokir Scoped Storage Android 11+.
     */
    fun listRestrictedSubdirectoriesViaShizuku(parentDir: File): List<Pair<String, Long>>? {
        if (!isPermissionGranted()) return null
        val path = parentDir.absolutePath
        if (path.isBlank()) return null

        // Gunakan refleksi aman ke Shizuku.newProcess jika tersedia pada daemon Shizuku
        val process = runCatching {
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java,
            )
            method.isAccessible = true
            method.invoke(
                null,
                arrayOf("sh", "-c", "for d in \"$path\"/*/; do [ -d \"\$d\" ] && du -sk \"\$d\" 2>/dev/null; done"),
                null,
                null,
            ) as? Process
        }.getOrNull() ?: return null

        return runCatching {
            val results = ArrayList<Pair<String, Long>>()
            process.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    val trimmed = line.trim()
                    if (trimmed.isEmpty()) continue
                    val parts = trimmed.split(Regex("\\s+"), limit = 2)
                    if (parts.size == 2) {
                        val kb = parts[0].toLongOrNull() ?: 0L
                        val dirPath = parts[1].trimEnd('/')
                        if (dirPath.isNotEmpty()) {
                            results.add(dirPath to (kb * 1024L))
                        }
                    }
                }
            }
            process.waitFor()
            results
        }.getOrNull()
    }
}
