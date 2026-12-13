package me.weishu.kernelsu.data.vpnhide

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import me.weishu.kernelsu.data.netisolate.NetIsolateRepository
import me.weishu.kernelsu.data.uts.UtsTargetApp
import me.weishu.kernelsu.ui.util.RootShell
import java.util.concurrent.TimeUnit

const val VPNHIDE_MAX_TARGETS = 160
const val VPNHIDE_NETWORK_MASK = 0x3FF
const val VPNHIDE_FS_MASK = 0x2000000
const val VPNHIDE_ALL_KERNEL_MASK = VPNHIDE_NETWORK_MASK or VPNHIDE_FS_MASK

@Immutable
data class VpnHideInterface(
    val name: String,
    val ifIndex: Int,
    val isVpn: Boolean,
    val isUp: Boolean,
)

@Immutable
data class VpnHideStatRow(
    val uid: Int,
    val totalHits: Long,
    val perHook: Map<Int, Long>,
)

@Immutable
data class VpnHideStatus(
    val available: Boolean = false,
    val backendId: Int = -1,
    val kernelVersionHex: String = "",
    val installedHookMask: Int = 0,
    val activeHookMask: Int = 0,
    val errorCode: Int = 0,
    val globalMode: Boolean = false,
    val networkHooksEnabled: Boolean = true,
    val fsHidingEnabled: Boolean = true,
    val debugLogging: Boolean = false,
    val targetUids: List<Int> = emptyList(),
    val persistOnBoot: Boolean = false,
    val interfaces: List<VpnHideInterface> = emptyList(),
    val stats: List<VpnHideStatRow> = emptyList(),
) {
    val backendLabel: String
        get() = when (backendId) {
            0 -> "LKM (.ko)"
            1 -> "KPM"
            2 -> "Zygisk"
            3 -> "LSPosed"
            4 -> "Built-in Kernel"
            else -> "Unknown"
        }

    val activeHookCount: Int
        get() = Integer.bitCount(activeHookMask)

    val installedHookCount: Int
        get() = Integer.bitCount(installedHookMask)

    val vpnInterfaces: List<VpnHideInterface>
        get() = interfaces.filter { it.isVpn && it.isUp }

    val totalInterceptedHits: Long
        get() = stats.sumOf { it.totalHits }

    val isProtecting: Boolean
        get() = available && (globalMode || targetUids.isNotEmpty()) &&
            (networkHooksEnabled || fsHidingEnabled)
}

class VpnHideRepository(
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    companion object {
        private const val PROC_CTL = "/proc/vpnhide_ctl"
        private const val PROC_DIAG = "/proc/vpnhide_diag"
        private const val CONF_DIR = "/data/adb/vpnhide"
        private const val CONF_FILE = "$CONF_DIR/finasu_vpnhide.conf"
        private const val SERVICE_SCRIPT = "/data/adb/service.d/finasu_vpnhide.sh"

        fun buildControlV2Payload(
            debug: Boolean,
            globalMode: Boolean,
            hookMask: Int,
            uids: List<Int>,
        ): String {
            val cleanUids = uids.filter { it >= 10000 }.distinct().sorted().take(VPNHIDE_MAX_TARGETS)
            val maskHex = hookMask.toUInt().toString(16)
            return buildString {
                appendLine("vpnhide 2 config")
                appendLine("debug ${if (debug) 1 else 0}")
                if (globalMode) {
                    // Global mode: apply mask to all apps by default; listed UIDs are excluded (mask 0)
                    appendLine("default $maskHex")
                    cleanUids.chunked(8).forEach { chunk ->
                        append("targets 0")
                        chunk.forEach { uid ->
                            append(' ')
                            append(uid.toUInt().toString(16))
                        }
                        appendLine()
                    }
                    appendLine("end ${cleanUids.size.toUInt().toString(16)}")
                } else {
                    // Blacklist mode: default 0; apply mask only to selected UIDs
                    appendLine("default 0")
                    if (cleanUids.isNotEmpty() && hookMask != 0) {
                        cleanUids.chunked(8).forEach { chunk ->
                            append("targets $maskHex")
                            chunk.forEach { uid ->
                                append(' ')
                                append(uid.toUInt().toString(16))
                            }
                            appendLine()
                        }
                        appendLine("end ${cleanUids.size.toUInt().toString(16)}")
                    } else {
                        appendLine("end 0")
                    }
                }
            }
        }
    }

    private suspend fun runRoot(cmd: String): Pair<Boolean, String> = withContext(dispatcher) {
        val shell = try {
            withTimeout(15_000L) { RootShell.awaitRoot() }
        } catch (e: TimeoutCancellationException) {
            throw IllegalStateException("Root shell unavailable", e)
        }
        val out = mutableListOf<String>()
        val err = mutableListOf<String>()
        val future = shell.newJob().add(cmd).to(out, err).enqueue()
        val res = try {
            future.get(15, TimeUnit.SECONDS)
        } finally {
            if (!future.isDone) future.cancel(false)
        }
        res.isSuccess to out.joinToString("\n")
    }

    suspend fun status(): VpnHideStatus {
        val (exists, _) = runRoot("[ -e $PROC_CTL ]")
        if (!exists) return VpnHideStatus(available = false)

        val (_, ctlOut) = runRoot("cat $PROC_CTL 2>/dev/null")
        val (_, diagOut) = runRoot("cat $PROC_DIAG 2>/dev/null")
        val (_, savedConf) = runRoot("cat $CONF_FILE 2>/dev/null")
        val (bootScriptExists, _) = runRoot("[ -x $SERVICE_SCRIPT ]")

        var backendId = 4
        var kverHex = ""
        var installedMask = 0
        var activeMask = 0
        var errorCode = 0
        var section = ""
        val stats = mutableListOf<VpnHideStatRow>()

        ctlOut.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            if (line.startsWith("vpnhide ")) {
                section = line.split(Regex("\\s+")).getOrNull(2).orEmpty()
                return@forEach
            }
            val parts = line.split(Regex("\\s+"))
            when (section) {
                "status" -> when (parts.firstOrNull()) {
                    "backend" -> backendId = parseHexOrDec(parts.getOrNull(1))
                    "kver" -> kverHex = parts.getOrNull(1).orEmpty()
                    "hooks" -> installedMask = parseHexOrDec(parts.getOrNull(1))
                    "error" -> errorCode = parseHexOrDec(parts.getOrNull(1))
                }
                "stats" -> {
                    val uid = parseHexOrDec(parts.firstOrNull())
                    if (uid >= 10000) {
                        val hookMap = linkedMapOf<Int, Long>()
                        var total = 0L
                        parts.drop(1).forEach { token ->
                            val kv = token.split(':')
                            if (kv.size == 2) {
                                val hid = parseHexOrDec(kv[0])
                                val cnt = parseHexOrDecLong(kv[1])
                                hookMap[hid] = cnt
                                total += cnt
                            }
                        }
                        if (total > 0L) {
                            stats += VpnHideStatRow(uid = uid, totalHits = total, perHook = hookMap)
                        }
                    }
                }
            }
        }

        val interfaces = mutableListOf<VpnHideInterface>()
        diagOut.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.startsWith("backend ")) {
                val parts = line.split(Regex("\\s+"))
                for (i in 0 until parts.size - 1) {
                    when (parts[i]) {
                        "active_hook_mask" -> activeMask = parseHexOrDec(parts[i + 1])
                        "installed_hook_mask" -> installedMask = parseHexOrDec(parts[i + 1])
                    }
                }
            } else if (line.startsWith("iface ")) {
                val parts = line.split(Regex("\\s+"))
                val name = parts.getOrNull(1) ?: return@forEach
                var ifIndex = 0
                var isVpn = false
                var isUp = false
                parts.drop(2).forEach { kv ->
                    when {
                        kv.startsWith("ifindex=") -> ifIndex = kv.substringAfter('=').toIntOrNull() ?: 0
                        kv.startsWith("is_vpn=") -> isVpn = kv.substringAfter('=') == "1"
                        kv.startsWith("up=") -> isUp = kv.substringAfter('=') == "1"
                    }
                }
                interfaces += VpnHideInterface(name = name, ifIndex = ifIndex, isVpn = isVpn, isUp = isUp)
            }
        }

        // Parse persisted FinaSU control config (if any) to reflect current user choices
        var globalMode = false
        var debugLogging = false
        var effectiveMask = if (activeMask != 0) activeMask else installedMask
        val targetUids = mutableListOf<Int>()
        if (savedConf.isNotBlank()) {
            savedConf.lineSequence().forEach { raw ->
                val line = raw.trim()
                val parts = line.split(Regex("\\s+"))
                when (parts.firstOrNull()) {
                    "debug" -> debugLogging = parts.getOrNull(1) == "1"
                    "default" -> {
                        val defMask = parseHexRaw(parts.getOrNull(1))
                        if (defMask != 0) {
                            globalMode = true
                            effectiveMask = defMask
                        }
                    }
                    "targets" -> {
                        val mask = parseHexRaw(parts.getOrNull(1))
                        if (mask != 0) effectiveMask = mask
                        parts.drop(2).forEach { uidHex ->
                            val uid = parseHexRaw(uidHex)
                            if (uid >= 10000) targetUids += uid
                        }
                    }
                }
            }
        }

        val netEnabled = (effectiveMask and VPNHIDE_NETWORK_MASK) != 0
        val fsEnabled = (effectiveMask and VPNHIDE_FS_MASK) != 0

        return VpnHideStatus(
            available = true,
            backendId = backendId,
            kernelVersionHex = kverHex,
            installedHookMask = installedMask,
            activeHookMask = activeMask,
            errorCode = errorCode,
            globalMode = globalMode,
            networkHooksEnabled = netEnabled,
            fsHidingEnabled = fsEnabled,
            debugLogging = debugLogging,
            targetUids = targetUids.distinct().sorted(),
            persistOnBoot = bootScriptExists,
            interfaces = interfaces,
            stats = stats.sortedByDescending { it.totalHits },
        )
    }

    suspend fun apply(
        globalMode: Boolean,
        networkHooks: Boolean,
        fsHiding: Boolean,
        debugLogging: Boolean,
        targetUids: List<Int>,
        persistOnBoot: Boolean,
    ): VpnHideStatus {
        val hookMask = (if (networkHooks) VPNHIDE_NETWORK_MASK else 0) or
            (if (fsHiding) VPNHIDE_FS_MASK else 0)
        val payload = buildControlV2Payload(
            debug = debugLogging,
            globalMode = globalMode,
            hookMask = hookMask,
            uids = targetUids,
        )
        val quoted = "'" + payload.replace("'", "'\\''") + "'"
        val bootCmd = if (persistOnBoot) {
            """
            mkdir -p /data/adb/service.d
            cat <<'EOF' > $SERVICE_SCRIPT
            #!/system/bin/sh
            [ -w $PROC_CTL ] && [ -f $CONF_FILE ] && cat $CONF_FILE > $PROC_CTL
            EOF
            chmod 755 $SERVICE_SCRIPT
            """.trimIndent()
        } else {
            "rm -f $SERVICE_SCRIPT"
        }
        val script = """
            mkdir -p $CONF_DIR
            printf '%s' $quoted > $CONF_FILE
            printf '%s' $quoted > $PROC_CTL
            $bootCmd
        """.trimIndent()
        val (ok, _) = runRoot(script)
        check(ok) { "Failed to write /proc/vpnhide_ctl" }
        return status()
    }

    suspend fun clearAll(): VpnHideStatus {
        val emptyPayload = buildControlV2Payload(
            debug = false,
            globalMode = false,
            hookMask = 0,
            uids = emptyList(),
        )
        val quoted = "'" + emptyPayload.replace("'", "'\\''") + "'"
        val (ok, _) = runRoot("printf '%s' $quoted > $PROC_CTL; rm -f $CONF_FILE $SERVICE_SCRIPT")
        check(ok) { "Failed to clear /proc/vpnhide_ctl" }
        return status()
    }

    suspend fun loadApps(): List<UtsTargetApp> = NetIsolateRepository(dispatcher).loadApps()

    private fun parseHexOrDec(raw: String?): Int {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return 0
        return if (s.startsWith("0x", ignoreCase = true)) {
            s.substring(2).toLongOrNull(16)?.toInt() ?: 0
        } else {
            s.toLongOrNull(10)?.toInt() ?: 0
        }
    }

    private fun parseHexOrDecLong(raw: String?): Long {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return 0L
        return if (s.startsWith("0x", ignoreCase = true)) {
            s.substring(2).toLongOrNull(16) ?: 0L
        } else {
            s.toLongOrNull(10) ?: 0L
        }
    }

    private fun parseHexRaw(raw: String?): Int {
        val s = raw?.trim()?.removePrefix("0x")?.removePrefix("0X").orEmpty()
        if (s.isEmpty()) return 0
        return s.toLongOrNull(16)?.toInt() ?: 0
    }
}
