package me.weishu.kernelsu.ui.screen.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import me.weishu.kernelsu.R
import me.weishu.kernelsu.ui.component.coui.ExpressiveScaffold as CouiScaffold
import me.weishu.kernelsu.ui.component.coui.ManagerLargeTopAppBar
import me.weishu.kernelsu.ui.component.coui.TopBarBackButton as CouiBackButton
import me.weishu.kernelsu.ui.component.coui.rememberManagerTopBarScrollBehavior
import me.weishu.kernelsu.ui.component.material.ExpressiveScaffold
import me.weishu.kernelsu.ui.component.material.TopBarBackButton
import me.weishu.kernelsu.ui.component.material.expressiveTopAppBarColors
import me.weishu.kernelsu.ui.navigation3.LocalNavigator
import me.weishu.kernelsu.data.model.UiSkin
import me.weishu.kernelsu.ui.LocalUiSkin
import me.weishu.kernelsu.ui.util.RootShell
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private enum class LogSource(val key: String, val labelRes: Int) {
    DMESG("dmesg", R.string.log_src_dmesg),
    PANIC("panic", R.string.log_src_panic),
    LOGCAT("logcat", R.string.log_src_logcat),
    LSPOSED("lsposed", R.string.log_src_lsposed),
    ZYGISK("zygisk", R.string.log_src_zygisk),
    KERNEL_SUB("kernel_sub", R.string.log_src_kernel_sub),
    BOOT("boot", R.string.log_src_boot),
}

private suspend fun runLogShell(cmd: String): String = withContext(Dispatchers.IO) {
    runCatching {
        val shell = withTimeout(15_000L) { RootShell.awaitRoot() }
        val out = mutableListOf<String>()
        val err = mutableListOf<String>()
        val future = shell.newJob().add(cmd).to(out, err).enqueue()
        try {
            future.get(15, TimeUnit.SECONDS)
        } finally {
            if (!future.isDone) future.cancel(false)
        }
        (out + err).joinToString("\n")
    }.getOrElse { "Error: ${it.message}" }
}

private fun commandForSource(source: LogSource): String = when (source) {
    LogSource.DMESG -> "dmesg 2>&1 | tail -n 600"
    LogSource.PANIC -> listOf(
        "echo '=== /sys/fs/pstore ==='",
        "if [ -d /sys/fs/pstore ] && [ -n \"\$(ls -A /sys/fs/pstore 2>/dev/null)\" ]; then for f in /sys/fs/pstore/*; do echo \"--- \$f ---\"; tail -n 250 \"\$f\" 2>/dev/null; done; else echo '(empty — no kernel panic/ramoops recorded on last boot)'; fi",
        "if [ -r /proc/last_kmsg ]; then echo '=== /proc/last_kmsg ==='; tail -n 200 /proc/last_kmsg 2>/dev/null; fi",
        "echo '=== Recent Dropbox Panics / Crashes / ANRs ==='",
        "ls -t /data/system/dropbox/ 2>/dev/null | grep -iE 'LAST_KMSG|PANIC|TOMBSTONE|SYSTEM_RESTART|WTF|crash|anr' | head -n 6 | while read -r fn; do echo \"--- dropbox/\$fn ---\"; case \"\$fn\" in *.gz) gzip -dc \"/data/system/dropbox/\$fn\" 2>/dev/null | head -n 80 ;; *) head -n 80 \"/data/system/dropbox/\$fn\" 2>/dev/null ;; esac; done",
    ).joinToString("\n")
    LogSource.LOGCAT -> "logcat -d -t 500 2>&1"
    LogSource.LSPOSED -> listOf(
        "MODLOG=\$(ls -t /data/adb/lspd/log/modules_*.log 2>/dev/null | head -n 1)",
        "VERBLOG=\$(ls -t /data/adb/lspd/log/verbose_*.log 2>/dev/null | head -n 1)",
        "if [ -n \"\$MODLOG\" ]; then echo \"=== \$MODLOG (last 300 lines) ===\"; tail -n 300 \"\$MODLOG\"; else echo 'No LSPosed module logs found in /data/adb/lspd/log/'; fi",
        "if [ -n \"\$VERBLOG\" ]; then echo ''; echo \"=== \$VERBLOG (last 150 lines) ===\"; tail -n 150 \"\$VERBLOG\"; fi",
    ).joinToString("\n")
    LogSource.ZYGISK -> listOf(
        "echo '=== ksud zygisk status ==='",
        "/data/adb/ksud zygisk status 2>&1",
        "echo ''",
        "echo '=== zygisk-boot.json ==='",
        "cat /data/adb/ksu/zygisk-boot.json 2>/dev/null",
        "echo ''",
        "echo '=== logcat (Zygisk / ksud) ==='",
        "logcat -d -t 600 2>/dev/null | grep -iE 'zygisk|folkzygisk|ksud' | tail -n 150",
    ).joinToString("\n")
    LogSource.KERNEL_SUB -> listOf(
        "echo '=== NoMount runtime ==='",
        "cat /data/adb/ksu/nomount_runtime 2>/dev/null",
        "echo ''",
        "echo '=== VPNHide ctl & diag ==='",
        "cat /proc/vpnhide_ctl 2>/dev/null",
        "echo '---'",
        "head -n 8 /proc/vpnhide_diag 2>/dev/null",
        "echo ''",
        "echo '=== dmesg (KernelSU / SUSFS / NoMount / VPNHide) ==='",
        "dmesg 2>/dev/null | grep -iE 'kernelsu|susfs|nomount|vpnhide' | tail -n 200",
    ).joinToString("\n")
    LogSource.BOOT -> listOf(
        "echo '=== /data/adb/ksu/startup_epoch.json ==='",
        "cat /data/adb/ksu/startup_epoch.json 2>/dev/null",
        "echo ''",
        "echo '=== /data/adb/ksu/log ==='",
        "for f in \$(ls -t /data/adb/ksu/log/* 2>/dev/null | head -n 5); do echo \"--- \$f ---\"; tail -n 100 \"\$f\" 2>/dev/null; done",
        "echo ''",
        "echo '=== service.d scripts ==='",
        "ls -la /data/adb/service.d/ /data/adb/post-fs-data.d/ 2>/dev/null",
    ).joinToString("\n")
}

@Composable
fun LogViewerScreen(initialTab: String = "dmesg") {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    var selected by remember {
        mutableStateOf(LogSource.entries.firstOrNull { it.key == initialTab } ?: LogSource.DMESG)
    }
    var rawText by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var errorsOnly by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }

    fun load(source: LogSource) {
        scope.launch {
            loading = true
            rawText = runLogShell(commandForSource(source))
            loading = false
        }
    }

    LaunchedEffect(selected) { load(selected) }

    val displayText = remember(rawText, search, errorsOnly) {
        val lines = rawText.lineSequence()
            .filter { line ->
                val okErr = !errorsOnly || line.contains(" E ") || line.contains(" F ") ||
                    line.contains("error", ignoreCase = true) ||
                    line.contains("fail", ignoreCase = true) ||
                    line.contains("panic", ignoreCase = true) ||
                    line.contains("fatal", ignoreCase = true) ||
                    line.contains("exception", ignoreCase = true) ||
                    line.startsWith("===") || line.startsWith("---")
                val okQuery = search.isBlank() || line.contains(search, ignoreCase = true)
                okErr && okQuery
            }
            .toList()
        if (lines.isEmpty()) "(no matching log lines)" else lines.joinToString("\n")
    }

    fun copyLogs() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("FinaSU Logs (${selected.key})", displayText))
        Toast.makeText(context, R.string.log_viewer_copied, Toast.LENGTH_SHORT).show()
    }

    fun exportLogs() {
        scope.launch {
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outPath = "/sdcard/Download/FinaSU_${selected.key}_$ts.log"
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val tmp = java.io.File(context.cacheDir, "export_log.txt")
                    tmp.writeText(displayText)
                    val res = runLogShell("cp -f '${tmp.absolutePath}' '$outPath' && chmod 644 '$outPath'")
                    tmp.delete()
                    !res.startsWith("Error:")
                }.getOrDefault(false)
            }
            Toast.makeText(
                context,
                if (ok) resources.getString(R.string.log_viewer_saved, outPath)
                else resources.getString(R.string.log_viewer_save_failed),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    val topActions: @Composable () -> Unit = {
        IconButton(onClick = { load(selected) }) { Icon(Icons.Filled.Refresh, null) }
        IconButton(onClick = ::copyLogs) { Icon(Icons.Filled.ContentCopy, null) }
        IconButton(onClick = ::exportLogs) { Icon(Icons.Filled.Save, null) }
    }

    val body: @Composable (PaddingValues, Modifier) -> Unit = { innerPadding, mod ->
        Column(
            modifier = mod
                .fillMaxSize()
                .padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = innerPadding.calculateTopPadding() + 6.dp,
                    bottom = innerPadding.calculateBottomPadding() + 12.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LogSource.entries.forEach { src ->
                    FilterChip(
                        selected = selected == src,
                        onClick = { selected = src },
                        label = { Text(stringResource(src.labelRes)) },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.log_viewer_search_hint)) },
                )
                FilterChip(
                    selected = errorsOnly,
                    onClick = { errorsOnly = !errorsOnly },
                    label = { Text(stringResource(R.string.log_viewer_errors_only)) },
                )
            }
            if (loading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                tonalElevation = 1.dp,
            ) {
                SelectionContainer {
                    Text(
                        text = displayText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp),
                    )
                }
            }
        }
    }

    if (LocalUiSkin.current == UiSkin.COUI) {
        val scrollBehavior = rememberManagerTopBarScrollBehavior()
        CouiScaffold(
            topBarScrollBehavior = scrollBehavior,
            topBar = {
                ManagerLargeTopAppBar(
                    title = stringResource(R.string.log_viewer_title),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = { CouiBackButton(onClick = { navigator.pop() }) },
                    actions = { topActions() },
                )
            },
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        ) { innerPadding ->
            body(innerPadding, Modifier.nestedScroll(scrollBehavior.nestedScrollConnection))
        }
    } else {
        val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
        ExpressiveScaffold(
            topBar = {
                LargeFlexibleTopAppBar(
                    title = { Text(stringResource(R.string.log_viewer_title)) },
                    navigationIcon = { TopBarBackButton(onClick = { navigator.pop() }) },
                    actions = { topActions() },
                    colors = expressiveTopAppBarColors(),
                    scrollBehavior = scrollBehavior,
                )
            },
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        ) { innerPadding ->
            body(innerPadding, Modifier.nestedScroll(scrollBehavior.nestedScrollConnection))
        }
    }
}
