package me.weishu.kernelsu.ui.screen.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import me.weishu.kernelsu.R
import me.weishu.kernelsu.data.model.UiSkin
import me.weishu.kernelsu.ui.LocalUiSkin
import me.weishu.kernelsu.ui.animation.FolkStaggeredReveal
import me.weishu.kernelsu.ui.component.coui.ManagerPageScaffold
import me.weishu.kernelsu.ui.component.coui.ManagerTopBarButton
import me.weishu.kernelsu.ui.component.coui.SegmentedColumn as CouiSegmentedColumn
import me.weishu.kernelsu.ui.component.coui.SegmentedListItem as CouiSegmentedListItem
import me.weishu.kernelsu.ui.component.coui.TopBarBackButton as CouiBackButton
import me.weishu.kernelsu.ui.component.material.ExpressiveScaffold
import me.weishu.kernelsu.ui.component.material.FolkButton
import me.weishu.kernelsu.ui.component.material.SegmentedColumn
import me.weishu.kernelsu.ui.component.material.SegmentedListItem
import me.weishu.kernelsu.ui.component.material.SnackBarHost
import me.weishu.kernelsu.ui.component.material.TopBarBackButton
import me.weishu.kernelsu.ui.component.material.expressiveTopAppBarColors
import me.weishu.kernelsu.ui.navigation3.LocalNavigator
import me.weishu.kernelsu.ui.util.RootShell
import java.io.File
import java.util.concurrent.TimeUnit

private data class QuickScriptPreset(
    val labelRes: Int,
    val summaryRes: Int,
    val command: String,
)

private val QUICK_PRESETS = listOf(
    QuickScriptPreset(
        R.string.script_preset_health,
        R.string.script_preset_health_summary,
        "uname -a; echo '--- VPNHide ---'; head -n 12 /proc/vpnhide_ctl 2>/dev/null || echo absent; echo '--- NoMount ---'; /data/adb/ksud nomount status --json 2>/dev/null; echo '--- SELinux ---'; getenforce",
    ),
    QuickScriptPreset(
        R.string.script_preset_tcp,
        R.string.script_preset_tcp_summary,
        "sysctl net.ipv4.tcp_congestion_control net.core.default_qdisc net.ipv4.tcp_available_congestion_control 2>/dev/null",
    ),
    QuickScriptPreset(
        R.string.script_preset_dmesg,
        R.string.script_preset_dmesg_summary,
        "dmesg | grep -iE 'ksu|susfs|vpnhide|nomount' | tail -n 35",
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScriptRunScreen() {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var commandText by rememberSaveable { mutableStateOf("") }
    var outputText by rememberSaveable { mutableStateOf("") }
    var exitCode by rememberSaveable { mutableStateOf<Int?>(null) }
    var running by remember { mutableStateOf(false) }

    fun executeCommand(cmd: String) {
        if (running || cmd.isBlank()) return
        scope.launch {
            running = true
            exitCode = null
            outputText = "$ $cmd\n"
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val shell = withTimeout(15_000L) { RootShell.awaitRoot() }
                    val out = mutableListOf<String>()
                    val err = mutableListOf<String>()
                    val future = shell.newJob().add(cmd).to(out, err).enqueue()
                    val res = try {
                        future.get(60, TimeUnit.SECONDS)
                    } finally {
                        if (!future.isDone) future.cancel(false)
                    }
                    val combined = buildString {
                        if (out.isNotEmpty()) appendLine(out.joinToString("\n"))
                        if (err.isNotEmpty()) {
                            appendLine("[stderr]")
                            appendLine(err.joinToString("\n"))
                        }
                    }.trim()
                    res.code to combined
                }
            }
            running = false
            result.onSuccess { (code, text) ->
                exitCode = code
                outputText = buildString {
                    appendLine("$ $cmd")
                    if (text.isNotEmpty()) appendLine(text)
                    appendLine("[exit $code]")
                }
            }.onFailure { err ->
                exitCode = -1
                outputText = "$ $cmd\n[error] ${err.message}"
            }
        }
    }

    val pickScript = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val path = withContext(Dispatchers.IO) {
                runCatching {
                    val tmp = File(context.cacheDir, "finasu_run_script.sh")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        tmp.outputStream().use { input.copyTo(it) }
                    }
                    tmp.setExecutable(true)
                    tmp.absolutePath
                }.getOrNull()
            }
            if (path != null) {
                executeCommand("sh '$path'")
            } else {
                snackbar.showSnackbar("Failed to read script file")
            }
        }
    }

    fun copyOutput() {
        if (outputText.isBlank()) return
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("FinaSU Script Output", outputText))
        scope.launch { snackbar.showSnackbar(resources.getString(R.string.script_output_copied)) }
    }

    @Composable
    fun TerminalBlock() {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = when {
                    running -> stringResource(R.string.script_running)
                    exitCode != null -> stringResource(R.string.script_finished_code, exitCode!!)
                    else -> stringResource(R.string.script_console_ready)
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (exitCode == 0) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = outputText.ifBlank { stringResource(R.string.script_console_placeholder) },
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }

    if (LocalUiSkin.current == UiSkin.COUI) {
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        ManagerPageScaffold(
            title = stringResource(R.string.script_runner_title),
            navigationIcon = { CouiBackButton(onClick = { navigator.pop() }) },
            actions = {
                ManagerTopBarButton(onClick = ::copyOutput, enabled = outputText.isNotBlank()) {
                    Icon(Icons.Filled.ContentCopy, stringResource(R.string.script_copy_output))
                }
            },
            snackbarHost = { SnackBarHost(hostState = snackbar) },
        ) { modifier ->
            Column(
                modifier = modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                FolkStaggeredReveal(0) {
                    CouiSegmentedColumn(title = stringResource(R.string.script_section_run)) {
                        item {
                            CouiSegmentedListItem(
                                onClick = { pickScript.launch("*/*") },
                                enabled = !running,
                                leadingContent = { Icon(Icons.Filled.FolderOpen, null) },
                                headlineContent = { Text(stringResource(R.string.script_pick_file)) },
                                supportingContent = { Text(stringResource(R.string.script_pick_file_summary)) },
                            )
                        }
                    }
                }
                FolkStaggeredReveal(1) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = commandText,
                            onValueChange = { commandText = it },
                            label = { Text(stringResource(R.string.script_command_hint)) },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 2,
                            maxLines = 4,
                        )
                        CouiButton(
                            text = stringResource(R.string.script_execute),
                            onClick = { executeCommand(commandText.trim()) },
                            enabled = !running && commandText.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                            style = CouiButtonStyle.Primary,
                        )
                    }
                }
                FolkStaggeredReveal(2) {
                    CouiSegmentedColumn(title = stringResource(R.string.script_section_presets)) {
                        QUICK_PRESETS.forEach { preset ->
                            item {
                                CouiSegmentedListItem(
                                    onClick = {
                                        commandText = preset.command
                                        executeCommand(preset.command)
                                    },
                                    enabled = !running,
                                    leadingContent = { Icon(Icons.Filled.Terminal, null) },
                                    headlineContent = { Text(stringResource(preset.labelRes)) },
                                    supportingContent = { Text(stringResource(preset.summaryRes)) },
                                    trailingContent = { Icon(Icons.Filled.PlayArrow, null) },
                                )
                            }
                        }
                    }
                }
                FolkStaggeredReveal(3) { TerminalBlock() }
                Spacer(Modifier.height(8.dp + bottomInset))
            }
        }
        return
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    ExpressiveScaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.script_runner_title)) },
                navigationIcon = { TopBarBackButton(onClick = { navigator.pop() }) },
                colors = expressiveTopAppBarColors(),
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackBarHost(hostState = snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .verticalScroll(rememberScrollState())
                .padding(PaddingValues(16.dp)),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            FolkStaggeredReveal(0) {
                SegmentedColumn(title = stringResource(R.string.script_section_run)) {
                    item {
                        SegmentedListItem(
                            leadingContent = { Icon(Icons.Filled.FolderOpen, null) },
                            headlineContent = { Text(stringResource(R.string.script_pick_file)) },
                            supportingContent = { Text(stringResource(R.string.script_pick_file_summary)) },
                            enabled = !running,
                            onClick = { pickScript.launch("*/*") },
                        )
                    }
                }
            }
            FolkStaggeredReveal(1) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = commandText,
                        onValueChange = { commandText = it },
                        label = { Text(stringResource(R.string.script_command_hint)) },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                    )
                    FolkButton(
                        onClick = { executeCommand(commandText.trim()) },
                        enabled = !running && commandText.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.script_execute))
                    }
                }
            }
            FolkStaggeredReveal(2) {
                SegmentedColumn(title = stringResource(R.string.script_section_presets)) {
                    QUICK_PRESETS.forEach { preset ->
                        item {
                            SegmentedListItem(
                                leadingContent = { Icon(Icons.Filled.Terminal, null) },
                                headlineContent = { Text(stringResource(preset.labelRes)) },
                                supportingContent = { Text(stringResource(preset.summaryRes)) },
                                trailingContent = { Icon(Icons.Filled.PlayArrow, null) },
                                enabled = !running,
                                onClick = {
                                    commandText = preset.command
                                    executeCommand(preset.command)
                                },
                            )
                        }
                    }
                }
            }
            FolkStaggeredReveal(3) { TerminalBlock() }
        }
    }
}
