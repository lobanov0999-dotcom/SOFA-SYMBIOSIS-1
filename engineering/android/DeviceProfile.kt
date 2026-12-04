package com.sofa.symbiosis

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.util.Locale

/**
 * Read-only hardware and storage snapshot used to size local inference safely.
 * No permissions, network calls, model downloads, or persistent writes.
 */
data class DeviceProfile(
    val socModel: String,
    val hardware: String,
    val supportedAbis: List<String>,
    val androidRelease: String,
    val sdkInt: Int,
    val totalRamBytes: Long,
    val availableRamBytes: Long,
    val lowMemory: Boolean,
    val internalTotalBytes: Long,
    val internalAvailableBytes: Long
) {
    fun formatForDisplay(): String {
        fun gib(bytes: Long): String =
            String.format(Locale.US, "%.1f GiB", bytes.toDouble() / (1024.0 * 1024.0 * 1024.0))

        return buildString {
            appendLine("SoC: ${socModel.ifBlank { "не определён" }}")
            appendLine("Hardware: ${hardware.ifBlank { "не определено" }}")
            appendLine("ABI: ${supportedAbis.joinToString().ifBlank { "неизвестно" }}")
            appendLine("Android: $androidRelease (API $sdkInt)")
            appendLine("ОЗУ всего: ${gib(totalRamBytes)}")
            appendLine("ОЗУ доступно сейчас: ${gib(availableRamBytes)}")
            appendLine("Режим низкой памяти: ${if (lowMemory) "да" else "нет"}")
            appendLine("Внутренняя память: ${gib(internalAvailableBytes)} свободно из ${gib(internalTotalBytes)}")
        }.trim()
    }

    companion object {
        fun read(context: Context): DeviceProfile {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
            val storage = StatFs(Environment.getDataDirectory().absolutePath)
            return DeviceProfile(
                socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else "",
                hardware = Build.HARDWARE.orEmpty(),
                supportedAbis = Build.SUPPORTED_ABIS.toList(),
                androidRelease = Build.VERSION.RELEASE.orEmpty(),
                sdkInt = Build.VERSION.SDK_INT,
                totalRamBytes = memory.totalMem.coerceAtLeast(0L),
                availableRamBytes = memory.availMem.coerceAtLeast(0L),
                lowMemory = memory.lowMemory,
                internalTotalBytes = storage.totalBytes.coerceAtLeast(0L),
                internalAvailableBytes = storage.availableBytes.coerceAtLeast(0L)
            )
        }
    }
}
