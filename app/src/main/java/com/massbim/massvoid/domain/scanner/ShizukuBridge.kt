package com.massbim.massvoid.domain.scanner

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import rikka.shizuku.Shizuku
import java.io.File

enum class ShizukuConnectionState {
    NOT_INSTALLED,
    NOT_RUNNING,
    NEEDS_PERMISSION,
    READY,
}

enum class ShizukuConnectOutcome {
    ALREADY_READY,
    PERMISSION_REQUESTED,
    LAUNCHED_APP,
    NOT_RUNNING,
    NOT_INSTALLED,
}

data class ShizukuStatusSnapshot(
    val isAppInstalled: Boolean,
    val isBinderAlive: Boolean,
    val isPermissionGranted: Boolean,
) {
    val isReadyForPrivilegedScan: Boolean
        get() = isBinderAlive && isPermissionGranted

    val connectionState: ShizukuConnectionState
        get() = when {
            isReadyForPrivilegedScan -> ShizukuConnectionState.READY
            isBinderAlive -> ShizukuConnectionState.NEEDS_PERMISSION
            isAppInstalled -> ShizukuConnectionState.NOT_RUNNING
            else -> ShizukuConnectionState.NOT_INSTALLED
        }
}

/**
 * Pembungkus aman untuk Shizuku 13.1.5 yang bersifat 100% opsional.
 * Tidak pernah crash apabila aplikasi Shizuku tidak terpasang, layanan binder belum aktif,
 * atau API melempar IllegalStateException / SecurityException.
 */
object ShizukuBridge {

    const val SHIZUKU_PACKAGE_NAME: String = "moe.shizuku.privileged.api"
    const val REQUEST_CODE_SHIZUKU_PERMISSION: Int = 5001

    private inline fun <T> runShizukuSafely(default: T, block: () -> T): T {
        return try {
            block()
        } catch (_: IllegalStateException) {
            default
        } catch (_: SecurityException) {
            default
        } catch (_: UnsupportedOperationException) {
            default
        }
    }

    fun isShizukuAppInstalled(context: Context): Boolean {
        return try {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(SHIZUKU_PACKAGE_NAME, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(SHIZUKU_PACKAGE_NAME, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalStateException) {
            false
        }
    }

    fun isBinderAlive(): Boolean = runShizukuSafely(default = false) {
        Shizuku.pingBinder()
    }

    fun isPermissionGranted(): Boolean = runShizukuSafely(default = false) {
        Shizuku.pingBinder() &&
            !Shizuku.isPreV11() &&
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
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
        return runShizukuSafely(default = false) {
            if (Shizuku.isPreV11()) {
                false
            } else {
                Shizuku.requestPermission(requestCode)
                true
            }
        }
    }

    fun addPermissionResultListener(listener: Shizuku.OnRequestPermissionResultListener) {
        runShizukuSafely(default = Unit) {
            Shizuku.addRequestPermissionResultListener(listener)
        }
    }

    fun removePermissionResultListener(listener: Shizuku.OnRequestPermissionResultListener) {
        runShizukuSafely(default = Unit) {
            Shizuku.removeRequestPermissionResultListener(listener)
        }
    }

    fun createLaunchShizukuIntent(context: Context): Intent? {
        return runShizukuSafely(default = null) {
            context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE_NAME)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun openShizukuApp(context: Context): Boolean {
        val intent = createLaunchShizukuIntent(context) ?: return false
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalStateException) {
            false
        }
    }

    fun initiateConnection(context: Context): ShizukuConnectOutcome {
        val status = inspectStatus(context)
        return when (status.connectionState) {
            ShizukuConnectionState.READY -> ShizukuConnectOutcome.ALREADY_READY
            ShizukuConnectionState.NEEDS_PERMISSION -> {
                if (requestPermissionIfReady()) {
                    ShizukuConnectOutcome.PERMISSION_REQUESTED
                } else {
                    ShizukuConnectOutcome.NOT_RUNNING
                }
            }
            ShizukuConnectionState.NOT_RUNNING -> {
                if (openShizukuApp(context)) {
                    ShizukuConnectOutcome.LAUNCHED_APP
                } else {
                    ShizukuConnectOutcome.NOT_RUNNING
                }
            }
            ShizukuConnectionState.NOT_INSTALLED -> ShizukuConnectOutcome.NOT_INSTALLED
        }
    }

    private const val DEFAULT_COMMAND_TIMEOUT_SECONDS: Long = 15L
    private val SAFE_PACKAGE_REGEX = Regex("^[A-Za-z0-9_.]+$")

    data class ShizukuCommandResult(
        val exitCode: Int,
        val outputLines: List<String>,
        val timedOut: Boolean,
    ) {
        val isSuccess: Boolean
            get() = !timedOut && exitCode == 0
    }

    internal fun sanitizeAbsolutePath(rawPath: String): String? {
        if (rawPath.isBlank()) return null
        if (!rawPath.startsWith("/")) return null
        if (rawPath.any { it == '\u0000' || it == '\n' || it == '\r' }) return null
        return rawPath
    }

    internal fun singleQuoteShellArg(value: String): String {
        return "'" + value.replace("'", "'\"'\"'") + "'"
    }

    internal fun isValidPackageName(packageName: String): Boolean {
        return packageName.matches(SAFE_PACKAGE_REGEX)
    }

    internal fun awaitProcessResult(
        process: Process,
        timeoutSeconds: Long = DEFAULT_COMMAND_TIMEOUT_SECONDS,
        collectOutput: Boolean = true,
    ): ShizukuCommandResult {
        val outputLines = ArrayList<String>()
        val readerThread = if (collectOutput) {
            Thread {
                val _ = runCatching {
                    process.inputStream.bufferedReader().useLines { lines ->
                        for (line in lines) {
                            outputLines.add(line)
                        }
                    }
                }
            }.apply {
                isDaemon = true
                start()
            }
        } else {
            null
        }

        val finished = runCatching {
            process.waitFor(timeoutSeconds, java.util.concurrent.TimeUnit.SECONDS)
        }.getOrDefault(false)

        if (!finished) {
            val _ = runCatching { process.destroy() }
            val _ = runCatching {
                if (process.isAlive) process.destroyForcibly()
            }
            readerThread?.interrupt()
            return ShizukuCommandResult(
                exitCode = -1,
                outputLines = emptyList(),
                timedOut = true,
            )
        }

        val _ = runCatching { readerThread?.join(1_000L) }
        val exitCode = runCatching { process.exitValue() }.getOrDefault(-1)
        return ShizukuCommandResult(
            exitCode = exitCode,
            outputLines = outputLines,
            timedOut = false,
        )
    }

    fun executeShellCommand(
        command: String,
        timeoutSeconds: Long = DEFAULT_COMMAND_TIMEOUT_SECONDS,
        collectOutput: Boolean = true,
    ): ShizukuCommandResult? {
        if (!isPermissionGranted() || command.isBlank()) return null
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
                arrayOf("sh", "-c", command),
                null,
                null,
            ) as? Process
        }.getOrNull() ?: return null

        return awaitProcessResult(
            process = process,
            timeoutSeconds = timeoutSeconds,
            collectOutput = collectOutput,
        )
    }

    /**
     * Mencoba mendaftar direktori terbatas (Android/data atau Android/obb) secara aman
     * bila Shizuku aktif & diizinkan, menggunakan argumen shell ter-quote ketat dan timeout.
     */
    fun listRestrictedSubdirectoriesViaShizuku(parentDir: File): List<Pair<String, Long>>? {
        if (!isPermissionGranted()) return null
        val safePath = sanitizeAbsolutePath(parentDir.absolutePath) ?: return null
        val quotedPath = singleQuoteShellArg(safePath)

        val command = "for d in $quotedPath/*/; do [ -d \"\$d\" ] && du -sk -- \"\$d\" 2>/dev/null; done; true"
        val result = executeShellCommand(command = command, collectOutput = true) ?: return null
        if (!result.isSuccess) return null

        val entries = ArrayList<Pair<String, Long>>()
        for (line in result.outputLines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val parts = trimmed.split(Regex("\\s+"), limit = 2)
            if (parts.size == 2) {
                val kb = parts[0].toLongOrNull() ?: 0L
                val dirPath = parts[1].trimEnd('/')
                if (dirPath.isNotEmpty()) {
                    entries.add(dirPath to (kb * 1024L))
                }
            }
        }
        return entries
    }
}
