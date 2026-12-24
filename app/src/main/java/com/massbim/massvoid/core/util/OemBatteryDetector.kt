package com.massbim.massvoid.core.util

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import java.util.Locale

enum class OemRomFamily(val displayBrand: String) {
    XIAOMI_HYPEROS("Xiaomi / HyperOS / MIUI"),
    SAMSUNG_ONEUI("Samsung / One UI"),
    OPPO_COLOROS("Oppo / Realme / ColorOS"),
    VIVO_FUNTOUCH("Vivo / iQOO / FuntouchOS"),
    AOSP_OTHER("Android Standar"),
}

data class OemBatteryAdvice(
    val oemFamily: OemRomFamily,
    val title: String,
    val description: String,
    val isPowerSaveActive: Boolean,
)

object OemBatteryDetector {

    fun detectOemFamily(
        manufacturer: String = Build.MANUFACTURER,
        brand: String = Build.BRAND,
        display: String = Build.DISPLAY,
    ): OemRomFamily {
        val combined = "$manufacturer $brand $display".lowercase(Locale.ROOT)
        return when {
            combined.contains("xiaomi") ||
                combined.contains("redmi") ||
                combined.contains("poco") ||
                combined.contains("hyperos") ||
                combined.contains("miui") -> OemRomFamily.XIAOMI_HYPEROS

            combined.contains("samsung") ||
                combined.contains("oneui") -> OemRomFamily.SAMSUNG_ONEUI

            combined.contains("oppo") ||
                combined.contains("realme") ||
                combined.contains("oneplus") ||
                combined.contains("coloros") -> OemRomFamily.OPPO_COLOROS

            combined.contains("vivo") ||
                combined.contains("iqoo") ||
                combined.contains("funtouch") ||
                combined.contains("originos") -> OemRomFamily.VIVO_FUNTOUCH

            else -> OemRomFamily.AOSP_OTHER
        }
    }

    fun inspectBatteryRestrictions(context: Context): OemBatteryAdvice? {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isIgnoringOptimizations = runCatching {
            powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: true
        }.getOrDefault(true)
        val isPowerSave = runCatching {
            powerManager?.isPowerSaveMode == true
        }.getOrDefault(false)

        val oem = detectOemFamily()
        val isAggressiveOem = oem != OemRomFamily.AOSP_OTHER

        if (!isAggressiveOem && !isPowerSave) {
            return null
        }

        if (isIgnoringOptimizations && !isPowerSave) {
            return null
        }

        val title = when (oem) {
            OemRomFamily.XIAOMI_HYPEROS -> "Tips Penghemat Baterai HyperOS / MIUI"
            OemRomFamily.SAMSUNG_ONEUI -> "Tips Baterai Samsung One UI"
            OemRomFamily.OPPO_COLOROS -> "Tips Baterai ColorOS / Realme UI"
            OemRomFamily.VIVO_FUNTOUCH -> "Tips Baterai FuntouchOS / OriginOS"
            OemRomFamily.AOSP_OTHER -> "Mode Penghemat Baterai Aktif"
        }

        val description = when (oem) {
            OemRomFamily.XIAOMI_HYPEROS ->
                "ROM ${oem.displayBrand} sering menghentikan proses pemindaian latar depan yang panjang. Bila audit koleksi besar sering terhenti, pilih \"Tanpa pembatasan\" di setelan baterai aplikasi."
            OemRomFamily.SAMSUNG_ONEUI ->
                "Di One UI, pastikan Mass Void tidak masuk daftar \"Aplikasi tidur\" agar pemindaian ribuan berkas tetap tuntas tanpa jeda paksa."
            OemRomFamily.OPPO_COLOROS ->
                "Pada ${oem.displayBrand}, izinkan aktivitas latar depan di menu Penggunaan Baterai bila audit folder besar sering berhenti di tengah jalan."
            OemRomFamily.VIVO_FUNTOUCH ->
                "Pada ${oem.displayBrand}, ubah kontrol daya latar belakang menjadi tidak dibatasi agar proses audit ruang besar berjalan mulus."
            OemRomFamily.AOSP_OTHER ->
                "Penghemat Baterai sistem sedang aktif. Mass Void otomatis melambatkan ritme pemindaian agar perangkat tetap hemat daya."
        }

        return OemBatteryAdvice(
            oemFamily = oem,
            title = title,
            description = description,
            isPowerSaveActive = isPowerSave,
        )
    }

    fun buildBatterySettingsIntents(context: Context): List<Intent> {
        val pkg = context.packageName
        val oem = detectOemFamily()
        val appDetailsIntent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", pkg, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ignoreOptIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        return buildList {
            when (oem) {
                OemRomFamily.XIAOMI_HYPEROS -> {
                    add(
                        componentIntent(
                            "com.miui.powerkeeper",
                            "com.miui.powerkeeper.ui.HiddenAppsConfigActivity",
                        ).putExtra("package_name", pkg)
                            .putExtra("package_label", "Mass Void"),
                    )
                    add(
                        componentIntent(
                            "com.miui.securitycenter",
                            "com.miui.permcenter.autostart.AutoStartManagementActivity",
                        ),
                    )
                }
                OemRomFamily.SAMSUNG_ONEUI -> {
                    add(appDetailsIntent)
                    add(
                        componentIntent(
                            "com.samsung.android.lool",
                            "com.samsung.android.sm.battery.ui.BatteryActivity",
                        ),
                    )
                }
                OemRomFamily.OPPO_COLOROS -> {
                    add(
                        componentIntent(
                            "com.coloros.safecenter",
                            "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                        ),
                    )
                    add(
                        componentIntent(
                            "com.oplus.battery",
                            "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity",
                        ),
                    )
                }
                OemRomFamily.VIVO_FUNTOUCH -> {
                    add(
                        componentIntent(
                            "com.iqoo.secure",
                            "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
                        ),
                    )
                    add(
                        componentIntent(
                            "com.vivo.permissionmanager",
                            "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
                        ),
                    )
                }
                OemRomFamily.AOSP_OTHER -> Unit
            }
            if (oem != OemRomFamily.SAMSUNG_ONEUI) {
                add(appDetailsIntent)
            }
            add(ignoreOptIntent)
        }
    }

    fun buildBatterySettingsIntent(context: Context): Intent {
        val candidates = buildBatterySettingsIntents(context)
        val pm = context.packageManager
        for (intent in candidates) {
            val resolvable = runCatching { intent.resolveActivity(pm) != null }.getOrDefault(false)
            if (resolvable) {
                return intent
            }
        }
        return Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun openBatterySettings(context: Context): Boolean {
        for (intent in buildBatterySettingsIntents(context)) {
            val started = try {
                context.startActivity(intent)
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            } catch (_: IllegalStateException) {
                false
            }
            if (started) return true
        }
        return false
    }

    private fun componentIntent(pkg: String, cls: String): Intent =
        Intent().setComponent(ComponentName(pkg, cls))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
