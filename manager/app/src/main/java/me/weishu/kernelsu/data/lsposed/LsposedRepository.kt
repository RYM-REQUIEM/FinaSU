package me.weishu.kernelsu.data.lsposed

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import me.weishu.kernelsu.ksuApp
import me.weishu.kernelsu.ui.util.RootShell
import java.io.File
import java.util.concurrent.TimeUnit

@Immutable
data class LsposedModuleInfo(
    val packageName: String,
    val appLabel: String,
    val enabled: Boolean,
    val scopePackages: List<String>,
)

@Immutable
data class LsposedStatus(
    val installed: Boolean = false,
    val running: Boolean = false,
    val daemonPid: String = "",
    val version: String = "",
    val modules: List<LsposedModuleInfo> = emptyList(),
) {
    val activeModuleCount: Int
        get() = modules.count { it.enabled }
}

@Immutable
data class AppLsposedInfo(
    val lsposedAvailable: Boolean = false,
    val isXposedModule: Boolean = false,
    val moduleEnabled: Boolean = false,
    val moduleScopeCount: Int = 0,
    val hookedByModules: List<String> = emptyList(),
)

class LsposedRepository(
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private suspend fun runRoot(cmd: String): Pair<Boolean, String> = withContext(dispatcher) {
        val shell = withTimeout(12_000L) { RootShell.awaitRoot() }
        val out = mutableListOf<String>()
        val err = mutableListOf<String>()
        val future = shell.newJob().add(cmd).to(out, err).enqueue()
        val res = try {
            future.get(12, TimeUnit.SECONDS)
        } finally {
            if (!future.isDone) future.cancel(false)
        }
        res.isSuccess to out.joinToString("\n")
    }

    suspend fun status(context: Context = ksuApp): LsposedStatus = withContext(dispatcher) {
        val (_, probe) = runRoot(
            "PID=\$(pidof lspd 2>/dev/null); " +
                "VER=\$(grep -m1 '^version=' /data/adb/modules/zygisk_lsposed/module.prop 2>/dev/null | cut -d= -f2-); " +
                "INST=0; [ -d /data/adb/lspd ] || [ -d /data/adb/modules/zygisk_lsposed ] && INST=1; " +
                "echo \"INST=\$INST\"; echo \"PID=\$PID\"; echo \"VER=\$VER\""
        )
        var installed = false
        var pid = ""
        var version = ""
        probe.lineSequence().forEach { line ->
            when {
                line.startsWith("INST=") -> installed = line.substringAfter('=') == "1"
                line.startsWith("PID=") -> pid = line.substringAfter('=').trim()
                line.startsWith("VER=") -> version = line.substringAfter('=').trim()
            }
        }
        if (!installed) return@withContext LsposedStatus(installed = false)

        val modules = readModulesFromDb(context)
        LsposedStatus(
            installed = true,
            running = pid.isNotEmpty(),
            daemonPid = pid,
            version = version.ifBlank { "LSPosed" },
            modules = modules,
        )
    }

    suspend fun appInfo(packageName: String, context: Context = ksuApp): AppLsposedInfo = withContext(dispatcher) {
        if (packageName.isBlank()) return@withContext AppLsposedInfo()
        val st = status(context)
        if (!st.installed) return@withContext AppLsposedInfo(lsposedAvailable = false)
        val selfMod = st.modules.firstOrNull { it.packageName == packageName }
        val hookedBy = st.modules
            .filter { it.enabled && packageName in it.scopePackages }
            .map { it.appLabel.ifBlank { it.packageName } }
        AppLsposedInfo(
            lsposedAvailable = true,
            isXposedModule = selfMod != null,
            moduleEnabled = selfMod?.enabled == true,
            moduleScopeCount = selfMod?.scopePackages?.size ?: 0,
            hookedByModules = hookedBy,
        )
    }

    suspend fun openLsposedManager(): Boolean {
        val cmd = """
            if [ -x /data/adb/modules/zygisk_lsposed/action.sh ] || [ -f /data/adb/modules/zygisk_lsposed/action.sh ]; then
                sh /data/adb/modules/zygisk_lsposed/action.sh
            else
                am broadcast -a android.telephony.action.SECRET_CODE -d android_secret_code://5776733 android
            fi
        """.trimIndent()
        return runRoot(cmd).first
    }

    private suspend fun readModulesFromDb(context: Context): List<LsposedModuleInfo> {
        val tmpDir = File(context.cacheDir, "lspd_snapshot").apply { mkdirs() }
        val dstDb = File(tmpDir, "modules_config.db")
        val uid = android.os.Process.myUid()
        val copyCmd = "cp -f /data/adb/lspd/config/modules_config.db '${dstDb.absolutePath}' 2>/dev/null && " +
            "cp -f /data/adb/lspd/config/modules_config.db-wal '${dstDb.absolutePath}-wal' 2>/dev/null; " +
            "cp -f /data/adb/lspd/config/modules_config.db-shm '${dstDb.absolutePath}-shm' 2>/dev/null; " +
            "chown $uid:$uid '${dstDb.absolutePath}' '${dstDb.absolutePath}-wal' '${dstDb.absolutePath}-shm' 2>/dev/null; " +
            "chmod 600 '${dstDb.absolutePath}' '${dstDb.absolutePath}-wal' '${dstDb.absolutePath}-shm' 2>/dev/null"
        runRoot(copyCmd)
        if (!dstDb.exists() || dstDb.length() == 0L) return emptyList()

        return runCatching {
            val pm = context.packageManager
            val enabledMap = linkedMapOf<String, Boolean>()
            val allModules = linkedSetOf<String>()
            val scopeMap = linkedMapOf<String, MutableList<String>>()

            SQLiteDatabase.openDatabase(dstDb.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                runCatching {
                    db.rawQuery("SELECT module_pkg_name FROM modules", null).use { c ->
                        while (c.moveToNext()) {
                            c.getString(0)?.takeIf { it.isNotBlank() }?.let { allModules += it }
                        }
                    }
                }
                runCatching {
                    db.rawQuery("SELECT module_pkg_name, enabled FROM modules_state WHERE user_id = 0", null).use { c ->
                        while (c.moveToNext()) {
                            val pkg = c.getString(0) ?: continue
                            val en = c.getInt(1) != 0
                            allModules += pkg
                            enabledMap[pkg] = en
                        }
                    }
                }
                runCatching {
                    db.rawQuery("SELECT module_pkg_name, app_pkg_name FROM scope WHERE user_id = 0", null).use { c ->
                        while (c.moveToNext()) {
                            val modPkg = c.getString(0) ?: continue
                            val appPkg = c.getString(1) ?: continue
                            scopeMap.getOrPut(modPkg) { mutableListOf() }.add(appPkg)
                        }
                    }
                }
            }

            allModules.map { pkg ->
                val label = runCatching {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                }.getOrDefault(pkg)
                LsposedModuleInfo(
                    packageName = pkg,
                    appLabel = label,
                    enabled = enabledMap[pkg] == true,
                    scopePackages = scopeMap[pkg]?.distinct()?.sorted().orEmpty(),
                )
            }.sortedWith(compareByDescending<LsposedModuleInfo> { it.enabled }.thenBy { it.appLabel.lowercase() })
        }.getOrDefault(emptyList()).also {
            runCatching {
                dstDb.delete()
                File("${dstDb.absolutePath}-wal").delete()
                File("${dstDb.absolutePath}-shm").delete()
            }
        }
    }
}
