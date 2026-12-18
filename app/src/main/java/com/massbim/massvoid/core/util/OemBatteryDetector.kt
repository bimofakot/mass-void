package com.massbim.massvoid.core.util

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

    fun buildBatterySettingsIntent(context: Context): Intent {
        val appDetailsIntent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        if (appDetailsIntent.resolveActivity(context.packageManager) != null) {
            return appDetailsIntent
        }

        return Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
