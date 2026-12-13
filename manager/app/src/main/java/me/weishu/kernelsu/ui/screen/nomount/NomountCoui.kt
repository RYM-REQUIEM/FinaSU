package me.weishu.kernelsu.ui.screen.nomount

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.weishu.kernelsu.ui.animation.FolkLivePulseDot
import me.weishu.kernelsu.ui.animation.FolkStaggeredReveal
import me.weishu.kernelsu.ui.animation.rememberSmoothProgress
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.Dialog as CouiDialog
import com.itos.coui.theme.CouiTheme
import me.weishu.kernelsu.R
import me.weishu.kernelsu.data.model.FolkMountMode
import me.weishu.kernelsu.data.model.NomountDriverState
import me.weishu.kernelsu.data.model.NomountStatus
import me.weishu.kernelsu.ui.component.coui.ManagerNextIcon
import me.weishu.kernelsu.ui.component.coui.ManagerPageScaffold
import me.weishu.kernelsu.ui.component.coui.ManagerTopBarButton
import me.weishu.kernelsu.ui.component.coui.SegmentedColumn
import me.weishu.kernelsu.ui.component.coui.SegmentedListItem
import me.weishu.kernelsu.ui.component.coui.SegmentedSwitchItem
import me.weishu.kernelsu.ui.component.coui.TopBarBackButton
import me.weishu.kernelsu.ui.component.folkMountWarningText
import me.weishu.kernelsu.ui.navigation3.LocalNavigator
import me.weishu.kernelsu.ui.navigation3.Route
import me.weishu.kernelsu.ui.viewmodel.NomountUiState
import me.weishu.kernelsu.ui.viewmodel.NomountViewModel
import me.weishu.kernelsu.ui.viewmodel.shouldShowNomountSetup

@Composable
internal fun NomountCoui(
    state: NomountUiState,
    viewModel: NomountViewModel,
) {
    val navigator = LocalNavigator.current
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    ManagerPageScaffold(
        title = stringResource(R.string.settings_nomount),
        navigationIcon = { TopBarBackButton(onClick = { navigator.pop() }) },
        actions = {
            ManagerTopBarButton(onClick = viewModel::refresh) {
                Icon(Icons.Filled.Refresh, stringResource(R.string.nomount_refresh))
            }
        },
    ) { modifier ->
        Column(
            modifier = modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            FolkStaggeredReveal(0) { NomountSetupSectionCoui(state, viewModel) }
            FolkStaggeredReveal(1) { NomountDriverSectionCoui(state, viewModel) }
            FolkStaggeredReveal(2) { NomountTelemetrySectionCoui(state) }
            FolkStaggeredReveal(3) { NomountInjectionSectionCoui(state, viewModel) }
            FolkStaggeredReveal(4) { NomountModulesSectionCoui(state, viewModel) }
            FolkStaggeredReveal(5) { NomountVisibilitySectionCoui(state, viewModel, navigator::push) }
            Spacer(Modifier.height(8.dp + bottomInset))
        }
    }
}

@Composable
private fun NomountSetupSectionCoui(state: NomountUiState, viewModel: NomountViewModel) {
    if (!shouldShowNomountSetup(state.status, state.folkMountStatus)) return
    val mount = state.folkMountStatus ?: return
    var showConfirm by remember { mutableStateOf(false) }
    val title = stringResource(R.string.settings_folk_mount_mode_nomount)
    val confirmContent = stringResource(R.string.settings_folk_mount_nomount_confirm)
    val confirmAction = stringResource(R.string.settings_folk_mount_nomount_confirm_ok)
    val warning = folkMountWarningText(mount)
        .takeIf { mount.configuredMode == FolkMountMode.NOMOUNT }
    val summary = listOfNotNull(
        warning ?: stringResource(R.string.settings_folk_mount_mode_nomount_summary),
        stringResource(R.string.settings_folk_mount_reboot_hint),
        stringResource(R.string.nomount_action_failed_summary).takeIf { state.actionError },
    ).joinToString("\n")

    if (showConfirm) {
        CouiDialog(
            visible = true,
            onDismissRequest = { showConfirm = false },
            title = title,
            message = confirmContent,
            confirmAction = CouiDialogAction(
                text = confirmAction,
                onClick = {
                    showConfirm = false
                    viewModel.enableNomount()
                },
            ),
            dismissAction = CouiDialogAction(
                text = stringResource(android.R.string.cancel),
                onClick = { showConfirm = false },
            ),
            dark = CouiTheme.isDark,
        ) {}
    }

    SegmentedColumn(title = stringResource(R.string.settings_folk_mount)) {
        item {
            SegmentedListItem(
                onClick = { showConfirm = true },
                enabled = !state.isWriting,
                headlineContent = { Text(title) },
                supportingContent = { Text(summary) },
                leadingContent = { Icon(Icons.Filled.Layers, null) },
                trailingContent = { ManagerNextIcon() },
            )
        }
    }
}

@Composable
private fun NomountDriverSectionCoui(state: NomountUiState, viewModel: NomountViewModel) {
    SegmentedColumn(title = stringResource(R.string.nomount_section_driver)) {
        item {
            SegmentedListItem(
                onClick = viewModel::refresh,
                headlineContent = { Text(stringResource(R.string.nomount_driver_state)) },
                supportingContent = { Text(couiDriverSummary(state)) },
                leadingContent = { Icon(Icons.Filled.Layers, null) },
                trailingContent = { Icon(Icons.Filled.Refresh, null) },
            )
        }
        item(visible = state.status?.deferredTo != null) {
            SegmentedListItem(
                enabled = false,
                headlineContent = { Text(stringResource(R.string.nomount_deferred)) },
                supportingContent = {
                    Text(
                        stringResource(
                            R.string.nomount_deferred_summary,
                            state.status?.deferredTo.orEmpty(),
                        )
                    )
                },
                leadingContent = { Icon(Icons.Filled.Layers, null) },
            )
        }
    }
}

@Composable
private fun couiDriverSummary(state: NomountUiState): String {
    if (state.readError) return stringResource(R.string.nomount_read_error)
    val status = state.status ?: return stringResource(R.string.nomount_loading)
    val label = stringResource(
        when (status.driverState) {
            NomountDriverState.ABSENT -> R.string.nomount_driver_absent
            NomountDriverState.OUTDATED -> R.string.nomount_driver_outdated
            NomountDriverState.READY -> R.string.nomount_driver_ready
        }
    )
    val version = status.driverVersion
    val kind = when (status.driverKind) {
        "builtin" -> stringResource(R.string.nomount_driver_kind_builtin)
        "module" -> stringResource(R.string.nomount_driver_kind_module)
        else -> null
    }
    val reason = if (
        status.unavailableCode == "not_loaded" &&
        state.folkMountStatus?.configuredMode != FolkMountMode.NOMOUNT
    ) {
        stringResource(R.string.settings_folk_mount_mode_nomount_summary)
    } else {
        nomountUnavailableReason(status)
    }
    return listOfNotNull(
        label,
        version?.takeIf { it.isNotEmpty() }?.let { "($it)" },
        kind,
        reason,
    ).joinToString(" ")
}

@Composable
private fun NomountTelemetrySectionCoui(state: NomountUiState) {
    val status = state.status ?: return
    if (!status.apiOk) return
    val ratio = if (status.rulesExpected > 0) {
        (status.rulesApplied.toFloat() / status.rulesExpected.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val smoothRatio = rememberSmoothProgress(ratio, label = "NomountVfsProgress")
    SegmentedColumn(title = stringResource(R.string.nomount_telemetry_section)) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FolkLivePulseDot(
                        color = if (status.injected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outline,
                        active = status.injected,
                    )
                    Text(
                        text = stringResource(
                            R.string.nomount_telemetry_nodes,
                            status.rulesApplied,
                            status.rulesExpected,
                            status.kernelRules,
                        ),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                LinearProgressIndicator(
                    progress = { smoothRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50)),
                )
                Text(
                    text = stringResource(
                        R.string.nomount_telemetry_uid_summary,
                        status.uidsActive.size,
                        status.uids.size,
                        status.modules.size,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        status.dataVerified?.takeIf { it.isNotBlank() }?.let { probe ->
            item {
                SegmentedListItem(
                    enabled = false,
                    leadingContent = { Icon(Icons.Filled.CheckCircle, null) },
                    headlineContent = { Text(stringResource(R.string.nomount_telemetry_verified)) },
                    supportingContent = { Text(probe) },
                )
            }
        }
    }
}

@Composable
private fun NomountInjectionSectionCoui(state: NomountUiState, viewModel: NomountViewModel) {
    val status = state.status
    val ready = status?.apiOk == true && !state.isWriting
    SegmentedColumn(title = stringResource(R.string.nomount_section_injection)) {
        item {
            SegmentedListItem(
                onClick = viewModel::injectRules,
                enabled = ready,
                headlineContent = { Text(stringResource(R.string.nomount_rules)) },
                supportingContent = { Text(couiRulesSummary(status)) },
                leadingContent = { Icon(Icons.Filled.PlayArrow, null) },
                trailingContent = { Icon(Icons.Filled.PlayArrow, null) },
            )
        }
        item {
            SegmentedListItem(
                onClick = viewModel::clearRules,
                enabled = ready,
                headlineContent = { Text(stringResource(R.string.nomount_clear_rules)) },
                supportingContent = { Text(stringResource(R.string.nomount_clear_rules_summary)) },
                leadingContent = { Icon(Icons.Filled.DeleteSweep, null) },
            )
        }
        item(visible = state.actionError) {
            SegmentedListItem(
                enabled = false,
                headlineContent = { Text(stringResource(R.string.nomount_action_failed)) },
                supportingContent = {
                    Text(stringResource(R.string.nomount_action_failed_summary))
                },
                leadingContent = { Icon(Icons.Filled.Refresh, null) },
            )
        }
    }
}

@Composable
private fun couiRulesSummary(status: NomountStatus?): String {
    val state = status ?: return stringResource(R.string.nomount_loading)
    val summary = stringResource(
        R.string.nomount_rules_value,
        state.rulesApplied,
        state.rulesExpected,
    )
    return if (state.injected) summary else "$summary\n${stringResource(R.string.nomount_not_injected)}"
}

@Composable
private fun NomountVisibilitySectionCoui(
    state: NomountUiState,
    viewModel: NomountViewModel,
    push: (Route) -> Unit,
) {
    val status = state.status
    val ready = status?.apiOk == true && !state.isWriting
    SegmentedColumn(title = stringResource(R.string.nomount_section_visibility)) {
        item {
            SegmentedListItem(
                onClick = { push(Route.NomountExclusions) },
                enabled = ready,
                headlineContent = { Text(stringResource(R.string.nomount_uid_exclusions)) },
                supportingContent = {
                    val count = status?.uidsActive?.size ?: (status?.uidCount ?: 0)
                    Text(
                        if (count == 0) {
                            stringResource(R.string.nomount_uid_exclusions_none)
                        } else {
                            stringResource(R.string.nomount_uid_exclusions_value, count)
                        }
                    )
                },
                overlineContent = { Text(stringResource(R.string.nomount_uid_source_hint)) },
                leadingContent = { Icon(Icons.Filled.VisibilityOff, null) },
                trailingContent = { ManagerNextIcon() },
            )
        }
        item {
            SegmentedListItem(
                enabled = false,
                headlineContent = { Text(stringResource(R.string.nomount_visibility_model)) },
                supportingContent = {
                    Text(stringResource(R.string.nomount_visibility_model_hint))
                },
                leadingContent = { Icon(Icons.Filled.VisibilityOff, null) },
            )
        }
        item {
            SegmentedListItem(
                onClick = viewModel::clearExclusions,
                enabled = ready && status.uids.isNotEmpty(),
                headlineContent = { Text(stringResource(R.string.nomount_clear_exclusions)) },
                supportingContent = {
                    Text(stringResource(R.string.nomount_clear_exclusions_summary))
                },
                leadingContent = { Icon(Icons.Filled.DeleteSweep, null) },
            )
        }
        item {
            SegmentedListItem(
                onClick = viewModel::clearEverything,
                enabled = ready && (status.rulesApplied > 0 || status.uids.isNotEmpty()),
                headlineContent = { Text(stringResource(R.string.nomount_clear_everything)) },
                supportingContent = {
                    Text(stringResource(R.string.nomount_clear_everything_summary))
                },
                leadingContent = { Icon(Icons.Filled.DeleteSweep, null) },
            )
        }
        item {
            SegmentedSwitchItem(
                icon = Icons.Filled.VisibilityOff,
                title = stringResource(R.string.nomount_block_isolated),
                summary = stringResource(R.string.nomount_block_isolated_summary),
                checked = status?.isolatedBlocked == true,
                enabled = ready,
                onCheckedChange = viewModel::setIsolated,
            )
        }
    }
}

@Composable
private fun NomountModulesSectionCoui(state: NomountUiState, viewModel: NomountViewModel) {
    val status = state.status
    val modules = status?.modules.orEmpty()
    if (modules.isEmpty()) return
    val ready = status?.apiOk == true && !state.isWriting
    SegmentedColumn(title = stringResource(R.string.nomount_section_modules)) {
        item {
            SegmentedListItem(
                enabled = false,
                headlineContent = {
                    Text(stringResource(R.string.nomount_modules_count, modules.size))
                },
                supportingContent = { Text(stringResource(R.string.nomount_modules_hint)) },
                leadingContent = { Icon(Icons.Filled.Layers, null) },
            )
        }
        modules.forEach { module ->
            item(key = module.id) {
                SegmentedListItem(
                    onClick = { viewModel.hotLoad(module.id) },
                    enabled = ready,
                    headlineContent = { Text(module.id) },
                    supportingContent = {
                        Text(stringResource(R.string.nomount_module_rules, module.rules))
                    },
                    leadingContent = { Icon(Icons.Filled.PlayArrow, null) },
                    trailingContent = {
                        CouiButton(
                            text = stringResource(R.string.nomount_hot_unload),
                            onClick = { viewModel.hotUnload(module.id) },
                            enabled = ready,
                            style = CouiButtonStyle.Secondary,
                        )
                    },
                )
            }
        }
    }
}
