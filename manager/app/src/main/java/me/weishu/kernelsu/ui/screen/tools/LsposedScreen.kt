package me.weishu.kernelsu.ui.screen.tools

import android.widget.Toast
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.theme.CouiTheme
import kotlinx.coroutines.launch
import me.weishu.kernelsu.R
import me.weishu.kernelsu.data.lsposed.LsposedRepository
import me.weishu.kernelsu.data.lsposed.LsposedStatus
import me.weishu.kernelsu.ui.animation.FolkLivePulseDot
import me.weishu.kernelsu.ui.component.coui.ExpressiveScaffold as CouiScaffold
import me.weishu.kernelsu.ui.component.coui.ManagerLargeTopAppBar
import me.weishu.kernelsu.ui.component.coui.SegmentedColumn as CouiSegmentedColumn
import me.weishu.kernelsu.ui.component.coui.SegmentedListItem as CouiSegmentedListItem
import me.weishu.kernelsu.ui.component.coui.TopBarBackButton as CouiBackButton
import me.weishu.kernelsu.ui.component.coui.rememberManagerOverscrollEffect
import me.weishu.kernelsu.ui.component.coui.rememberManagerTopBarScrollBehavior
import me.weishu.kernelsu.ui.component.material.ExpressiveScaffold
import me.weishu.kernelsu.ui.component.material.SegmentedColumn
import me.weishu.kernelsu.ui.component.material.SegmentedListItem
import me.weishu.kernelsu.ui.component.material.TopBarBackButton
import me.weishu.kernelsu.ui.component.material.expressiveTopAppBarColors
import me.weishu.kernelsu.ui.navigation3.LocalNavigator
import me.weishu.kernelsu.ui.navigation3.Route
import me.weishu.kernelsu.data.model.UiSkin
import me.weishu.kernelsu.ui.LocalUiSkin

@Composable
fun LsposedScreen() {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { LsposedRepository() }
    var status by remember { mutableStateOf(LsposedStatus()) }
    var loading by remember { mutableStateOf(true) }

    fun refresh() {
        scope.launch {
            loading = true
            status = repo.status(context)
            loading = false
        }
    }

    fun openManager() {
        scope.launch {
            val ok = repo.openLsposedManager()
            if (!ok) {
                Toast.makeText(context, R.string.lsposed_open_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(Unit) { refresh() }

    val skin = LocalUiSkin.current
    if (skin == UiSkin.COUI) {
        val scrollBehavior = rememberManagerTopBarScrollBehavior()
        CouiScaffold(
            topBarScrollBehavior = scrollBehavior,
            topBar = {
                ManagerLargeTopAppBar(
                    title = stringResource(R.string.lsposed_title),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = { CouiBackButton(onClick = { navigator.pop() }) },
                    actions = {
                        IconButton(onClick = { refresh() }) {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                        }
                    },
                )
            },
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        ) { innerPadding ->
            LsposedContent(
                innerPadding = innerPadding,
                modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                status = status,
                loading = loading,
                isCoui = true,
                onOpenManager = ::openManager,
                onOpenLogs = { navigator.push(Route.LogViewer("lsposed")) },
            )
        }
    } else {
        val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
        ExpressiveScaffold(
            topBar = {
                LargeFlexibleTopAppBar(
                    title = { Text(stringResource(R.string.lsposed_title)) },
                    navigationIcon = { TopBarBackButton(onClick = { navigator.pop() }) },
                    actions = {
                        IconButton(onClick = { refresh() }) {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                        }
                    },
                    colors = expressiveTopAppBarColors(),
                    scrollBehavior = scrollBehavior,
                )
            },
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        ) { innerPadding ->
            LsposedContent(
                innerPadding = innerPadding,
                modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                status = status,
                loading = loading,
                isCoui = false,
                onOpenManager = ::openManager,
                onOpenLogs = { navigator.push(Route.LogViewer("lsposed")) },
            )
        }
    }
}

@Composable
private fun LsposedContent(
    innerPadding: PaddingValues,
    modifier: Modifier,
    status: LsposedStatus,
    loading: Boolean,
    isCoui: Boolean,
    onOpenManager: () -> Unit,
    onOpenLogs: () -> Unit,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        overscrollEffect = if (isCoui) rememberManagerOverscrollEffect() else null,
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = innerPadding.calculateTopPadding() + 8.dp,
            bottom = innerPadding.calculateBottomPadding() + 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item("status") {
            val statusLine = when {
                loading -> stringResource(R.string.lsposed_loading)
                !status.installed -> stringResource(R.string.lsposed_not_installed)
                status.running -> stringResource(
                    R.string.lsposed_running_summary,
                    status.version,
                    status.daemonPid,
                    status.activeModuleCount,
                    status.modules.size,
                )
                else -> stringResource(R.string.lsposed_stopped_summary, status.version)
            }
            if (isCoui) {
                CouiSegmentedColumn(
                    title = stringResource(R.string.lsposed_status_section),
                    content = listOf {
                        CouiSegmentedListItem(
                            leadingContent = {
                                FolkLivePulseDot(
                                    color = if (status.running) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline,
                                    active = status.running,
                                )
                            },
                            headlineContent = {
                                Text(
                                    text = if (status.running) stringResource(R.string.lsposed_daemon_active)
                                    else stringResource(R.string.lsposed_daemon_inactive),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            },
                            supportingContent = { Text(statusLine) },
                        )
                    },
                )
            } else {
                SegmentedColumn(
                    title = stringResource(R.string.lsposed_status_section),
                    content = listOf {
                        SegmentedListItem(
                            leadingContent = {
                                FolkLivePulseDot(
                                    color = if (status.running) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline,
                                    active = status.running,
                                )
                            },
                            headlineContent = {
                                Text(
                                    text = if (status.running) stringResource(R.string.lsposed_daemon_active)
                                    else stringResource(R.string.lsposed_daemon_inactive),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            },
                            supportingContent = { Text(statusLine) },
                        )
                    },
                )
            }
        }

        item("actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (isCoui) {
                    CouiButton(
                        modifier = Modifier.weight(1f),
                        text = stringResource(R.string.lsposed_open_manager),
                        style = CouiButtonStyle.Primary,
                        dark = CouiTheme.isDark,
                        enabled = status.installed,
                        onClick = onOpenManager,
                    )
                    CouiButton(
                        modifier = Modifier.weight(1f),
                        text = stringResource(R.string.lsposed_view_logs),
                        style = CouiButtonStyle.Secondary,
                        dark = CouiTheme.isDark,
                        enabled = status.installed,
                        onClick = onOpenLogs,
                    )
                } else {
                    Button(
                        modifier = Modifier.weight(1f),
                        enabled = status.installed,
                        onClick = onOpenManager,
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, null)
                        Spacer(Modifier.padding(horizontal = 4.dp))
                        Text(stringResource(R.string.lsposed_open_manager))
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        enabled = status.installed,
                        onClick = onOpenLogs,
                    ) {
                        Icon(Icons.Filled.Article, null)
                        Spacer(Modifier.padding(horizontal = 4.dp))
                        Text(stringResource(R.string.lsposed_view_logs))
                    }
                }
            }
        }

        if (status.modules.isNotEmpty()) {
            item("mods_header") {
                Text(
                    text = stringResource(R.string.lsposed_modules_section, status.activeModuleCount, status.modules.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
            items(status.modules, key = { it.packageName }) { mod ->
                val scopePreview = if (mod.scopePackages.isEmpty()) {
                    stringResource(R.string.lsposed_no_scope)
                } else {
                    val shown = mod.scopePackages.take(4).joinToString(", ")
                    val more = if (mod.scopePackages.size > 4) " +${mod.scopePackages.size - 4}" else ""
                    stringResource(R.string.lsposed_scope_count, mod.scopePackages.size, shown + more)
                }
                val itemContent: @Composable () -> Unit = {
                    if (isCoui) {
                        CouiSegmentedListItem(
                            leadingContent = {
                                Icon(
                                    Icons.Filled.Extension,
                                    contentDescription = null,
                                    tint = if (mod.enabled) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline,
                                )
                            },
                            headlineContent = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(mod.appLabel, fontWeight = FontWeight.Medium)
                                    Text(
                                        text = if (mod.enabled) "ON" else "OFF",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (mod.enabled) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outline,
                                    )
                                }
                            },
                            supportingContent = {
                                Column {
                                    Text(mod.packageName, style = MaterialTheme.typography.bodySmall)
                                    Spacer(Modifier.height(2.dp))
                                    Text(scopePreview, style = MaterialTheme.typography.bodySmall)
                                }
                            },
                            onClick = onOpenManager,
                        )
                    } else {
                        SegmentedListItem(
                            leadingContent = {
                                Icon(
                                    Icons.Filled.Extension,
                                    contentDescription = null,
                                    tint = if (mod.enabled) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline,
                                )
                            },
                            headlineContent = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(mod.appLabel, fontWeight = FontWeight.Medium)
                                    Text(
                                        text = if (mod.enabled) "ON" else "OFF",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (mod.enabled) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outline,
                                    )
                                }
                            },
                            supportingContent = {
                                Column {
                                    Text(mod.packageName, style = MaterialTheme.typography.bodySmall)
                                    Spacer(Modifier.height(2.dp))
                                    Text(scopePreview, style = MaterialTheme.typography.bodySmall)
                                }
                            },
                            onClick = onOpenManager,
                        )
                    }
                }
                if (isCoui) {
                    CouiSegmentedColumn(content = listOf(itemContent))
                } else {
                    SegmentedColumn(content = listOf(itemContent))
                }
            }
        }
    }
}
