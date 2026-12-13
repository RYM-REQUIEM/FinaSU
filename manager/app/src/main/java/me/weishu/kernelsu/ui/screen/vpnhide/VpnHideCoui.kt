package me.weishu.kernelsu.ui.screen.vpnhide

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.weishu.kernelsu.R
import me.weishu.kernelsu.data.uts.UtsTarget
import me.weishu.kernelsu.data.vpnhide.VPNHIDE_MAX_TARGETS
import me.weishu.kernelsu.ui.animation.FolkLivePulseDot
import me.weishu.kernelsu.ui.animation.FolkStaggeredReveal
import me.weishu.kernelsu.ui.component.coui.ManagerNextIcon
import me.weishu.kernelsu.ui.component.coui.ManagerPageScaffold
import me.weishu.kernelsu.ui.component.coui.ManagerTopBarButton
import me.weishu.kernelsu.ui.component.coui.SegmentedColumn
import me.weishu.kernelsu.ui.component.coui.SegmentedListItem
import me.weishu.kernelsu.ui.component.coui.SegmentedSwitchItem
import me.weishu.kernelsu.ui.component.coui.TopBarBackButton
import me.weishu.kernelsu.ui.component.material.SnackBarHost
import me.weishu.kernelsu.ui.navigation3.LocalNavigator
import me.weishu.kernelsu.ui.screen.uts.TargetAppSheetCoui
import me.weishu.kernelsu.ui.viewmodel.VpnHideUiState
import me.weishu.kernelsu.ui.viewmodel.VpnHideViewModel

@Composable
internal fun VpnHideCoui(
    state: VpnHideUiState,
    viewModel: VpnHideViewModel,
    snackbar: SnackbarHostState,
) {
    val navigator = LocalNavigator.current
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val status = state.status
    val canEdit = status.available && !state.busy
    val showTargets = rememberSaveable { mutableStateOf(false) }

    val packageByUid = remember(state.apps) { state.apps.associate { it.uid to it.packageName } }
    val labelByUid = remember(state.apps) { state.apps.associate { it.uid to it.label } }
    val targets = remember(status.targetUids, packageByUid) {
        status.targetUids.map { uid -> UtsTarget(packageByUid[uid] ?: "UID $uid", uid) }
    }

    LaunchedEffect(showTargets.value, status.stats.isNotEmpty()) {
        if (showTargets.value || status.stats.isNotEmpty()) viewModel.loadApps()
    }

    TargetAppSheetCoui(
        visible = showTargets,
        apps = state.apps,
        selectedTargets = targets,
        loading = state.appsLoading || !state.appsLoaded,
        maxTargets = VPNHIDE_MAX_TARGETS,
        title = stringResource(
            if (status.globalMode) R.string.vpnhide_excluded_apps else R.string.vpnhide_target_apps,
        ),
        countText = { sel, max -> stringResource(R.string.vpnhide_target_count, sel, max) },
        onConfirm = {
            showTargets.value = false
            viewModel.setTargets(it)
        },
    )

    ManagerPageScaffold(
        title = stringResource(R.string.vpnhide_title),
        navigationIcon = { TopBarBackButton(onClick = { navigator.pop() }) },
        actions = {
            ManagerTopBarButton(onClick = viewModel::refresh, enabled = !state.busy) {
                Icon(Icons.Filled.Refresh, stringResource(R.string.nomount_refresh))
            }
        },
        snackbarHost = { SnackBarHost(hostState = snackbar) },
    ) { modifier ->
        Column(
            modifier = modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            FolkStaggeredReveal(0) {
                SegmentedColumn(title = stringResource(R.string.vpnhide_section_status)) {
                    item {
                        SegmentedListItem(
                            onClick = viewModel::refresh,
                            leadingContent = { Icon(Icons.Filled.VpnLock, null) },
                            headlineContent = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    FolkLivePulseDot(
                                        color = if (status.available) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outline,
                                        active = status.available && status.errorCode == 0,
                                    )
                                    Text(
                                        if (status.available) {
                                            stringResource(R.string.vpnhide_status_ready, status.backendLabel)
                                        } else {
                                            stringResource(R.string.vpnhide_status_absent)
                                        },
                                    )
                                }
                            },
                            supportingContent = {
                                Text(
                                    if (status.available) {
                                        stringResource(
                                            R.string.vpnhide_status_detail,
                                            status.activeHookCount,
                                            status.installedHookCount,
                                            status.totalInterceptedHits,
                                        )
                                    } else {
                                        stringResource(R.string.vpnhide_status_absent_summary)
                                    },
                                )
                            },
                        )
                    }
                    if (status.available) {
                        val vpnIfaces = status.vpnInterfaces
                        item {
                            SegmentedListItem(
                                enabled = false,
                                leadingContent = { Icon(Icons.Filled.Router, null) },
                                headlineContent = { Text(stringResource(R.string.vpnhide_active_interfaces)) },
                                supportingContent = {
                                    Text(
                                        if (vpnIfaces.isEmpty()) {
                                            stringResource(R.string.vpnhide_no_active_vpn)
                                        } else {
                                            vpnIfaces.joinToString(", ") { "${it.name} (#${it.ifIndex})" }
                                        },
                                    )
                                },
                            )
                        }
                    }
                }
            }

            if (status.available) {
                FolkStaggeredReveal(1) {
                    SegmentedColumn(title = stringResource(R.string.vpnhide_section_controls)) {
                        item {
                            SegmentedSwitchItem(
                                icon = Icons.Filled.Public,
                                title = stringResource(R.string.vpnhide_global_mode),
                                summary = stringResource(R.string.vpnhide_global_mode_summary),
                                checked = status.globalMode,
                                enabled = canEdit,
                                onCheckedChange = viewModel::setGlobalMode,
                            )
                        }
                        item {
                            SegmentedListItem(
                                onClick = { showTargets.value = true },
                                enabled = canEdit,
                                leadingContent = { Icon(Icons.Filled.Apps, null) },
                                headlineContent = {
                                    Text(
                                        stringResource(
                                            if (status.globalMode) R.string.vpnhide_excluded_apps
                                            else R.string.vpnhide_target_apps,
                                        ),
                                    )
                                },
                                supportingContent = {
                                    Text(
                                        stringResource(
                                            R.string.vpnhide_target_count,
                                            status.targetUids.size,
                                            VPNHIDE_MAX_TARGETS,
                                        ),
                                    )
                                },
                                trailingContent = { ManagerNextIcon() },
                            )
                        }
                        item {
                            SegmentedSwitchItem(
                                icon = Icons.Filled.Shield,
                                title = stringResource(R.string.vpnhide_network_hooks),
                                summary = stringResource(R.string.vpnhide_network_hooks_summary),
                                checked = status.networkHooksEnabled,
                                enabled = canEdit,
                                onCheckedChange = viewModel::setNetworkHooks,
                            )
                        }
                        item {
                            SegmentedSwitchItem(
                                icon = Icons.Filled.FolderOff,
                                title = stringResource(R.string.vpnhide_fs_hiding),
                                summary = stringResource(R.string.vpnhide_fs_hiding_summary),
                                checked = status.fsHidingEnabled,
                                enabled = canEdit,
                                onCheckedChange = viewModel::setFsHiding,
                            )
                        }
                        item {
                            SegmentedSwitchItem(
                                icon = Icons.Filled.RestartAlt,
                                title = stringResource(R.string.vpnhide_persist_boot),
                                summary = stringResource(R.string.vpnhide_persist_boot_summary),
                                checked = status.persistOnBoot,
                                enabled = canEdit,
                                onCheckedChange = viewModel::setPersistOnBoot,
                            )
                        }
                        item {
                            SegmentedSwitchItem(
                                icon = Icons.Filled.BugReport,
                                title = stringResource(R.string.vpnhide_debug_log),
                                summary = stringResource(R.string.vpnhide_debug_log_summary),
                                checked = status.debugLogging,
                                enabled = canEdit,
                                onCheckedChange = viewModel::setDebugLogging,
                            )
                        }
                        item {
                            SegmentedListItem(
                                onClick = viewModel::clearAll,
                                enabled = canEdit,
                                leadingContent = { Icon(Icons.Filled.DeleteSweep, null) },
                                headlineContent = { Text(stringResource(R.string.vpnhide_clear_rules)) },
                                supportingContent = { Text(stringResource(R.string.vpnhide_clear_rules_summary)) },
                            )
                        }
                    }
                }

                if (status.stats.isNotEmpty()) {
                    FolkStaggeredReveal(2) {
                        SegmentedColumn(title = stringResource(R.string.vpnhide_section_stats)) {
                            status.stats.take(15).forEach { row ->
                                item(key = row.uid) {
                                    val appTitle = labelByUid[row.uid] ?: packageByUid[row.uid] ?: "UID ${row.uid}"
                                    SegmentedListItem(
                                        enabled = false,
                                        leadingContent = { Icon(Icons.Filled.Shield, null) },
                                        headlineContent = { Text(appTitle) },
                                        supportingContent = {
                                            Text(
                                                stringResource(
                                                    R.string.vpnhide_stat_row_summary,
                                                    row.uid,
                                                    row.totalHits,
                                                    row.perHook.size,
                                                ),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp + bottomInset))
        }
    }
}
