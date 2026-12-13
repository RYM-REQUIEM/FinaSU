package me.weishu.kernelsu.ui.screen.builtinzygisk

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import me.weishu.kernelsu.ui.animation.FolkLivePulseDot
import me.weishu.kernelsu.ui.animation.FolkStaggeredReveal
import me.weishu.kernelsu.ui.util.RootShell
import java.util.concurrent.TimeUnit
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.Dialog as CouiDialog
import com.itos.coui.theme.CouiTheme
import java.text.DateFormat
import java.util.Date
import me.weishu.kernelsu.R
import me.weishu.kernelsu.data.model.FolkZygiskStatus
import me.weishu.kernelsu.ui.component.coui.ManagerPageScaffold
import me.weishu.kernelsu.ui.component.coui.ManagerTopBarButton
import me.weishu.kernelsu.ui.component.coui.SegmentedColumn
import me.weishu.kernelsu.ui.component.coui.SegmentedListItem
import me.weishu.kernelsu.ui.component.coui.TopBarBackButton
import me.weishu.kernelsu.ui.navigation3.LocalNavigator

@Composable
internal fun FolkZygiskPanelCoui(
    state: FolkZygiskPanelUiState,
    onRefresh: () -> Unit,
    onApply: (PanelAction) -> Unit,
    onExport: () -> Unit,
    onCopy: () -> Unit,
) {
    val navigator = LocalNavigator.current
    var pendingAction by remember { mutableStateOf<PanelAction?>(null) }
    val unknown = stringResource(R.string.selinux_status_unknown)
    val status = state.status
    val panel = state.panel
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    pendingAction?.let { action ->
        CouiDialog(
            visible = true,
            onDismissRequest = { pendingAction = null },
            title = stringResource(action.title),
            message = stringResource(action.consequence),
            confirmAction = CouiDialogAction(
                text = stringResource(R.string.confirm),
                onClick = {
                    pendingAction = null
                    onApply(action)
                },
            ),
            dismissAction = CouiDialogAction(
                text = stringResource(android.R.string.cancel),
                onClick = { pendingAction = null },
            ),
            dark = CouiTheme.isDark,
        ) {}
    }

    ManagerPageScaffold(
        title = stringResource(R.string.settings_folk_zygisk),
        navigationIcon = { TopBarBackButton(onClick = { navigator.pop() }) },
        actions = {
            ManagerTopBarButton(onClick = onRefresh, enabled = !state.busy) {
                Icon(Icons.Filled.Refresh, stringResource(R.string.nomount_refresh))
            }
        },
    ) { modifier ->
        Column(
            modifier = modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp + bottomInset),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            FolkStaggeredReveal(0) { StatusSectionCoui(state, status, panel, unknown) }
            if (panel != null) {
                FolkStaggeredReveal(1) { ZygiskRuntimeTelemetryCoui(status) }
                FolkStaggeredReveal(2) { ModuleSectionCoui(panel) }
                if (panel.actions.isNotEmpty()) {
                    FolkStaggeredReveal(3) { ActionSectionCoui(panel.actions, state.busy) { pendingAction = it } }
                }
            }
            FolkStaggeredReveal(4) { DiagnosticsSectionCoui(hasStatus = panel != null, onExport, onCopy) }
        }
    }
}

@Composable
private fun StatusSectionCoui(
    state: FolkZygiskPanelUiState,
    status: FolkZygiskStatus?,
    panel: PanelState?,
    unknown: String,
) {
    val phase = panel?.phase
    val hint = when (phase) {
        Phase.External -> stringResource(phase.hint, status!!.externalProviders.joinToString())
        Phase.Protected -> stringResource(phase.hint, status!!.startupFailures)
        null -> stringResource(if (state.readError) R.string.folkzygisk_read_error else R.string.folkzygisk_loading)
        else -> stringResource(phase.hint)
    }
    val footer = listOfNotNull(
        hint,
        state.checked?.let { stringResource(R.string.fz_checked, DateFormat.getDateTimeInstance().format(Date(it))) },
        status?.takeIf { !state.readError && (it.startupBlocked || it.startupFailures > 0 || it.startupFailureCode != null) }?.let {
            stringResource(R.string.fz_failures, it.startupFailures, it.startupFailureCode ?: unknown)
        },
        status?.startupFailureCode?.takeUnless { state.readError }?.let { stringResource(failureHint(it)) },
        state.message?.let { stringResource(it) },
    ).joinToString("\n")
    val nextBoot = status?.let {
        stringResource(if (it.enabled) R.string.folkzygisk_next_enabled else R.string.folkzygisk_next_disabled)
    }

    SegmentedColumn(footer = footer) {
        item {
            SegmentedListItem(
                headlineContent = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FolkLivePulseDot(
                            color = MaterialTheme.colorScheme.primary,
                            active = status?.injectionState in setOf("injected", "partial"),
                        )
                        Text(stringResource(phase?.title ?: R.string.folkzygisk_unverified))
                    }
                },
                supportingContent = nextBoot?.let { { Text(it) } },
                leadingContent = { Icon(Icons.Filled.Code, null) },
            )
        }
        if (status != null) {
            item { InfoRowCoui(Icons.Filled.Tag, stringResource(R.string.home_version), status.engineVersion ?: unknown) }
            item {
                InfoRowCoui(
                    Icons.Filled.FolderOpen,
                    stringResource(R.string.fz_asset),
                    when (status.matchesAssets) {
                        true -> stringResource(R.string.fz_match)
                        false -> stringResource(R.string.fz_update)
                        null -> unknown
                    },
                )
            }
            item(visible = status.pendingRestart || status.rebootRequired == true) {
                SegmentedListItem(
                    headlineContent = { Text(stringResource(R.string.folkzygisk_reboot_required)) },
                    leadingContent = { Icon(Icons.Filled.RestartAlt, null) },
                )
            }
            for (abi in panel?.abis.orEmpty()) item(key = abi.bits) {
                InfoRowCoui(
                    Icons.Filled.Memory,
                    stringResource(R.string.fz_abi, abi.bits),
                    listOfNotNull(
                        stringResource(abi.label),
                        abi.reason,
                        stringResource(
                            R.string.fz_pids,
                            abi.daemonPid?.toString() ?: unknown,
                            abi.zygotePid?.toString() ?: unknown,
                        ),
                    ).joinToString("\n"),
                )
            }
        }
    }
}

@Composable
private fun ModuleSectionCoui(panel: PanelState) {
    SegmentedColumn(title = stringResource(R.string.module)) {
        if (panel.modules.isEmpty()) item {
            InfoRowCoui(Icons.Filled.Extension, stringResource(R.string.settings_folk_zygisk), stringResource(R.string.fz_no_modules))
        } else for (module in panel.modules) item(key = module.title) {
            InfoRowCoui(Icons.Filled.Extension, module.title, stringResource(R.string.fz_module_bits, module.abis))
        }
    }
}

@Composable
private fun ActionSectionCoui(
    actions: List<PanelAction>,
    busy: Boolean,
    onAction: (PanelAction) -> Unit,
) {
    SegmentedColumn(title = stringResource(R.string.action)) {
        for (action in actions) item(key = action.name) {
            SegmentedListItem(
                enabled = !busy,
                onClick = { onAction(action) },
                headlineContent = { Text(stringResource(action.title)) },
                supportingContent = { Text(stringResource(action.consequence)) },
                leadingContent = { Icon(action.icon, null) },
            )
        }
    }
}

@Composable
private fun DiagnosticsSectionCoui(hasStatus: Boolean, onExport: () -> Unit, onCopy: () -> Unit) {
    SegmentedColumn(title = stringResource(R.string.uts_view_diagnostics)) {
        item {
            SegmentedListItem(
                onClick = onExport,
                headlineContent = { Text(stringResource(R.string.save_log)) },
                supportingContent = { Text(stringResource(R.string.fz_log_hint)) },
                leadingContent = { Icon(Icons.Filled.Save, null) },
            )
        }
        item(visible = hasStatus) {
            SegmentedListItem(
                onClick = onCopy,
                headlineContent = { Text(stringResource(R.string.fz_copy)) },
                supportingContent = { Text(stringResource(R.string.fz_copy_hint)) },
                leadingContent = { Icon(Icons.Filled.ContentCopy, null) },
            )
        }
    }
}

@Composable
private fun InfoRowCoui(icon: ImageVector, title: String, value: String) {
    SegmentedListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(value) },
        leadingContent = { Icon(icon, null) },
    )
}

@Composable
private fun ZygiskRuntimeTelemetryCoui(status: FolkZygiskStatus?) {
    if (status == null) return
    var showLogs by remember { mutableStateOf(false) }
    val pids = remember(status) {
        status.runtime?.abis?.values?.mapNotNull { abi ->
            abi.daemonPid.takeIf { it > 0 }?.let { "daemon($it)" to it }
        }.orEmpty() + status.runtime?.abis?.values?.mapNotNull { abi ->
            abi.zygotePid.takeIf { it > 0 }?.let { "zygote($it)" to it }
        }.orEmpty()
    }
    val procSummary by produceState(initialValue = "", key1 = pids) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val shell = withTimeout(10_000L) { RootShell.awaitRoot() }
                val cmd = buildString {
                    if (pids.isEmpty()) {
                        append("echo 'No active FolkZygisk daemon PID'")
                    } else {
                        pids.forEach { (label, pid) ->
                            append("RSS=$(awk '/VmRSS/{print $2\" \"$3}' /proc/$pid/status 2>/dev/null); ")
                            append("CTX=$(cat /proc/$pid/attr/current 2>/dev/null | tr -d '\\0'); ")
                            append("echo \"$label: ${'$'}{RSS:-n/a} | ${'$'}{CTX:-n/a}\"; ")
                        }
                    }
                }
                val out = mutableListOf<String>()
                val future = shell.newJob().add(cmd).to(out).enqueue()
                future.get(10, TimeUnit.SECONDS)
                out.joinToString("\n").trim()
            }.getOrDefault("")
        }
    }
    val recentLogs by produceState(initialValue = "", key1 = showLogs) {
        if (!showLogs) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val shell = withTimeout(10_000L) { RootShell.awaitRoot() }
                val out = mutableListOf<String>()
                val future = shell.newJob()
                    .add("grep -E 'zygisk|ksud::zygisk' /data/adb/ksu/log/logcat.log 2>/dev/null | tail -n 18")
                    .to(out)
                    .enqueue()
                future.get(10, TimeUnit.SECONDS)
                out.joinToString("\n").trim()
            }.getOrDefault("")
        }
    }

    SegmentedColumn(title = stringResource(R.string.fz_telemetry_section)) {
        if (procSummary.isNotBlank()) {
            item {
                SegmentedListItem(
                    enabled = false,
                    leadingContent = { Icon(Icons.Filled.Analytics, null) },
                    headlineContent = { Text(stringResource(R.string.fz_telemetry_proc)) },
                    supportingContent = { Text(procSummary) },
                )
            }
        }
        item {
            SegmentedListItem(
                onClick = { showLogs = !showLogs },
                leadingContent = { Icon(Icons.Filled.Terminal, null) },
                headlineContent = { Text(stringResource(R.string.fz_telemetry_logs)) },
                supportingContent = {
                    if (!showLogs) {
                        Text(stringResource(R.string.fz_telemetry_logs_show))
                    } else {
                        Text(
                            text = recentLogs.ifBlank { stringResource(R.string.fz_telemetry_logs_empty) },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                        )
                    }
                },
            )
        }
    }
}
