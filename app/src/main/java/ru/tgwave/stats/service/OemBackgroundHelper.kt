package ru.tgwave.stats.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.util.Locale

object OemBackgroundHelper {

    private val brand: String
        get() = "${Build.MANUFACTURER} ${Build.BRAND}".lowercase(Locale.ROOT)

    fun detectVendorLabel(): String = when {
        isXiaomi() -> "Xiaomi / MIUI / HyperOS"
        isSamsung() -> "Samsung OneUI"
        isHuaweiOrHonor() -> "Huawei / Honor"
        isOppoRealmeOnePlus() -> "OPPO / Realme / OnePlus"
        isVivo() -> "Vivo / iQOO"
        isAsus() -> "ASUS"
        isMeizu() -> "Meizu"
        else -> "Android"
    }

    fun hasDedicatedAutostartScreen(): Boolean {
        return isXiaomi() || isHuaweiOrHonor() || isOppoRealmeOnePlus() || isVivo() || isAsus() || isMeizu()
    }

    fun openAutostartSettings(context: Context) {
        val pkg = context.packageName
        val candidates = mutableListOf<Intent>()

        when {
            isXiaomi() -> {
                candidates.add(
                    Intent().setComponent(
                        ComponentName(
                            "com.miui.securitycenter",
                            "com.miui.permcenter.autostart.AutoStartManagementActivity"
                        )
                    )
                )
                candidates.add(
                    Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                        setClassName(
                            "com.miui.securitycenter",
                            "com.miui.permcenter.permissions.PermissionsEditorActivity"
                        )
                        putExtra("extra_pkgname", pkg)
                    }
                )
            }
            isHuaweiOrHonor() -> {
                candidates.add(
                    Intent().setComponent(
                        ComponentName(
                            "com.huawei.systemmanager",
                            "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
                        )
                    )
                )
                candidates.add(
                    Intent().setComponent(
                        ComponentName(
                            "com.huawei.systemmanager",
                            "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"
                        )
                    )
                )
                candidates.add(
                    Intent().setComponent(
                        ComponentName(
                            "com.hihonor.systemmanager",
                            "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
                        )
                    )
                )
            }
            isOppoRealmeOnePlus() -> {
                candidates.add(
                    Intent().setComponent(
                        ComponentName(
                            "com.oplus.safecenter",
                            "com.oplus.safecenter.permission.startup.StartupAppListActivity"
                        )
                    )
                )
                candidates.add(
                    Intent().setComponent(
                        ComponentName(
                            "com.coloros.safecenter",
                            "com.coloros.safecenter.permission.startup.StartupAppListActivity"
                        )
                    )
                )
                candidates.add(
                    Intent().setComponent(
                        ComponentName(
                            "com.coloros.safecenter",
                            "com.coloros.safecenter.startupapp.StartupAppListActivity"
                        )
                    )
                )
                candidates.add(
                    Intent().setComponent(
                        ComponentName(
                            "com.oneplus.security",
                            "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"
                        )
                    )
                )
            }
            isVivo() -> {
                candidates.add(
                    Intent().setComponent(
                        ComponentName(
                            "com.iqoo.secure",
                            "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"
                        )
                    )
                )
                candidates.add(
                    Intent().setComponent(
                        ComponentName(
                            "com.vivo.permissionmanager",
                            "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
                        )
                    )
                )
            }
            isAsus() -> {
                candidates.add(
                    Intent().setComponent(
                        ComponentName(
                            "com.asus.mobilemanager",
                            "com.asus.mobilemanager.autostart.AutoStartActivity"
                        )
                    )
                )
            }
            isMeizu() -> {
                candidates.add(
                    Intent("com.meizu.safe.security.SHOW_APPSEC").apply {
                        putExtra("packageName", pkg)
                    }
                )
            }
        }

        // Universal fallback for Stock Android / Pixel / Samsung / anything else
        candidates.add(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$pkg")
            }
        )
        launchFirstSupported(context, candidates)
    }

    fun openBackgroundBatterySettings(context: Context) {
        val pkg = context.packageName
        val label = runCatching {
            val info = context.applicationInfo
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrDefault("ТГ Волна")

        val candidates = mutableListOf<Intent>()
        when {
            isXiaomi() -> {
                candidates.add(
                    Intent("miui.intent.action.POWER_HIDE_MODE_APP_LIST").apply {
                        putExtra("package_name", pkg)
                        putExtra("package_label", label)
                    }
                )
                candidates.add(
                    Intent().setComponent(
                        ComponentName(
                            "com.miui.powerkeeper",
                            "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"
                        )
                    ).apply {
                        putExtra("package_name", pkg)
                        putExtra("package_label", label)
                    }
                )
            }
            isSamsung() -> {
                candidates.add(
                    Intent().setComponent(
                        ComponentName(
                            "com.samsung.android.lool",
                            "com.samsung.android.sm.battery.ui.BatteryActivity"
                        )
                    )
                )
                candidates.add(
                    Intent().setComponent(
                        ComponentName(
                            "com.samsung.android.sm_cn",
                            "com.samsung.android.sm.ui.battery.BatteryActivity"
                        )
                    )
                )
            }
            isHuaweiOrHonor() -> {
                candidates.add(
                    Intent().setComponent(
                        ComponentName(
                            "com.huawei.systemmanager",
                            "com.huawei.systemmanager.optimize.process.ProtectActivity"
                        )
                    )
                )
            }
        }

        candidates.add(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$pkg")
            }
        )
        candidates.add(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        candidates.add(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$pkg")
            }
        )
        launchFirstSupported(context, candidates)
    }

    private fun launchFirstSupported(context: Context, intents: List<Intent>) {
        for (intent in intents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return
            } catch (_: Throwable) {
            }
        }
    }

    private fun isXiaomi(): Boolean = "xiaomi" in brand || "redmi" in brand || "poco" in brand
    private fun isSamsung(): Boolean = "samsung" in brand
    private fun isHuaweiOrHonor(): Boolean = "huawei" in brand || "honor" in brand
    private fun isOppoRealmeOnePlus(): Boolean = "oppo" in brand || "realme" in brand || "oneplus" in brand
    private fun isVivo(): Boolean = "vivo" in brand || "iqoo" in brand
    private fun isAsus(): Boolean = "asus" in brand
    private fun isMeizu(): Boolean = "meizu" in brand
}
