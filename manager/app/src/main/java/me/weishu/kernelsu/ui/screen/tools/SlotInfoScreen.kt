package me.weishu.kernelsu.ui.screen.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import me.weishu.kernelsu.R
import me.weishu.kernelsu.data.model.UiSkin
import me.weishu.kernelsu.ui.LocalUiSkin
import me.weishu.kernelsu.ui.animation.FolkLivePulseDot
import me.weishu.kernelsu.ui.animation.FolkStaggeredReveal
import me.weishu.kernelsu.ui.component.coui.ManagerPageScaffold
import me.weishu.kernelsu.ui.component.coui.ManagerTopBarButton
import me.weishu.kernelsu.ui.component.coui.SegmentedColumn as CouiSegmentedColumn
import me.weishu.kernelsu.ui.component.coui.SegmentedListItem as CouiSegmentedListItem
import me.weishu.kernelsu.ui.component.coui.TopBarBackButton as CouiBackButton
import me.weishu.kernelsu.ui.component.material.ExpressiveScaffold
import me.weishu.kernelsu.ui.component.material.SegmentedColumn
import me.weishu.kernelsu.ui.component.material.SegmentedListItem
import me.weishu.kernelsu.ui.component.material.SnackBarHost
import me.weishu.kernelsu.ui.component.material.TopBarBackButton
import me.weishu.kernelsu.ui.component.material.expressiveTopAppBarColors
import me.weishu.kernelsu.ui.navigation3.LocalNavigator
import me.weishu.kernelsu.ui.util.RootShell
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

@Immutable
private data class SlotDetails(
    val suffix: String,
    val active: Boolean,
    val kernelBanner: String,
    val bootable: String,
    val successful: String,
)

@Immutable
private data class SlotOverview(
    val loading: Boolean = true,
    val isAb: Boolean = false,
    val activeSuffix: String = "",
    val slots: List<SlotDetails> = emptyList(),
    val busy: Boolean = false,
)

private suspend fun runSlotRoot(cmd: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
    val shell = withTimeout(15_000L) { RootShell.awaitRoot() }
    val out = mutableListOf<String>()
    val err = mutableListOf<String>()
    val future = shell.newJob().add(cmd).to(out, err).enqueue()
    val res = try {
        future.get(30, TimeUnit.SECONDS)
    } finally {
        if (!future.isDone) future.cancel(false)
    }
    res.isSuccess to out.joinToString("\n").trim()
}

private suspend fun loadSlotOverview(): SlotOverview {
    val (_, activeRaw) = runSlotRoot("getprop ro.boot.slot_suffix")
    val active = activeRaw.trim()
    val isAb = active == "_a" || active == "_b"
    if (!isAb) {
        val (_, banner) = runSlotRoot("uname -r")
        return SlotOverview(
            loading = false,
            isAb = false,
            activeSuffix = "",
            slots = listOf(SlotDetails("", true, banner.ifBlank { "unknown" }, "yes", "yes")),
        )
    }
    val slots = listOf("_a" to 0, "_b" to 1).map { (suf, idx) ->
        val (_, banner) = runSlotRoot(
            "strings /dev/block/by-name/boot$suf 2>/dev/null | grep -oE 'Linux version [^ ]+' -m1 | cut -d' ' -f3",
        )
        val (_, bootableOut) = runSlotRoot(
            "if command -v bootctl >/dev/null 2>&1; then bootctl is-slot-bootable $idx >/dev/null 2>&1 && echo yes || echo no; else echo n/a; fi",
        )
        val (_, succOut) = runSlotRoot(
            "if command -v bootctl >/dev/null 2>&1; then bootctl is-slot-marked-successful $idx >/dev/null 2>&1 && echo yes || echo no; else echo n/a; fi",
        )
        SlotDetails(
            suffix = suf,
            active = suf == active,
            kernelBanner = banner.ifBlank { "unavailable" },
            bootable = bootableOut.ifBlank { "n/a" },
            successful = succOut.ifBlank { "n/a" },
        )
    }
    return SlotOverview(loading = false, isAb = true, activeSuffix = active, slots = slots)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SlotInfoScreen() {
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var overview by remember { mutableStateOf(SlotOverview()) }

    fun refresh() {
        scope.launch {
            overview = overview.copy(loading = true)
            overview = runCatching { loadSlotOverview() }.getOrElse {
                SlotOverview(loading = false)
            }
        }
    }

    fun backupSlot(suffix: String) {
        if (overview.busy) return
        scope.launch {
            overview = overview.copy(busy = true)
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outPath = "/sdcard/Download/FinaSU_boot${suffix}_$ts.img"
            val (ok, _) = runCatching {
                runSlotRoot("dd if=/dev/block/by-name/boot$suffix of=$outPath bs=1048576 2>/dev/null")
            }.getOrDefault(false to "")
            overview = overview.copy(busy = false)
            snackbar.showSnackbar(
                if (ok) "Saved: $outPath" else "Boot backup failed for boot$suffix",
            )
        }
    }

    fun switchToSlot(suffix: String) {
        if (overview.busy) return
        val idx = if (suffix == "_b") 1 else 0
        scope.launch {
            overview = overview.copy(busy = true)
            val (ok, _) = runCatching {
                runSlotRoot("bootctl set-active-boot-slot $idx")
            }.getOrDefault(false to "")
            overview = overview.copy(busy = false)
            snackbar.showSnackbar(
                if (ok) "Next boot slot set to $suffix (reboot to apply)" else "bootctl switch failed",
            )
            refresh()
        }
    }

    LaunchedEffect(Unit) { refresh() }

    if (LocalUiSkin.current == UiSkin.COUI) {
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        ManagerPageScaffold(
            title = stringResource(R.string.slot_info_title),
            navigationIcon = { CouiBackButton(onClick = { navigator.pop() }) },
            actions = {
                ManagerTopBarButton(onClick = ::refresh, enabled = !overview.busy) {
                    Icon(Icons.Filled.Refresh, stringResource(R.string.nomount_refresh))
                }
            },
            snackbarHost = { SnackBarHost(hostState = snackbar) },
        ) { modifier ->
            Column(
                modifier = modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                overview.slots.forEachIndexed { i, slot ->
                    FolkStaggeredReveal(i) {
                        CouiSegmentedColumn(
                            title = if (slot.active) {
                                stringResource(R.string.slot_active_header, slot.suffix.ifEmpty { "default" })
                            } else {
                                stringResource(R.string.slot_inactive_header, slot.suffix)
                            },
                        ) {
                            item {
                                CouiSegmentedListItem(
                                    enabled = false,
                                    leadingContent = { Icon(Icons.Filled.Memory, null) },
                                    headlineContent = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            FolkLivePulseDot(
                                                color = if (slot.active) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.outline,
                                                active = slot.active,
                                            )
                                            Text(slot.kernelBanner)
                                        }
                                    },
                                    supportingContent = {
                                        Text("bootable=${slot.bootable} • successful=${slot.successful}")
                                    },
                                )
                            }
                            item {
                                CouiSegmentedListItem(
                                    onClick = { backupSlot(slot.suffix) },
                                    enabled = !overview.busy,
                                    leadingContent = { Icon(Icons.Filled.Backup, null) },
                                    headlineContent = { Text(stringResource(R.string.slot_backup_boot, "boot${slot.suffix}")) },
                                    supportingContent = { Text(stringResource(R.string.slot_backup_boot_summary)) },
                                )
                            }
                            if (overview.isAb && !slot.active) {
                                item {
                                    CouiSegmentedListItem(
                                        onClick = { switchToSlot(slot.suffix) },
                                        enabled = !overview.busy,
                                        leadingContent = { Icon(Icons.Filled.SwapHoriz, null) },
                                        headlineContent = { Text(stringResource(R.string.slot_switch_to, slot.suffix)) },
                                        supportingContent = { Text(stringResource(R.string.slot_switch_summary)) },
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp + bottomInset))
            }
        }
        return
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    ExpressiveScaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.slot_info_title)) },
                navigationIcon = { TopBarBackButton(onClick = { navigator.pop() }) },
                actions = {
                    TextButton(onClick = ::refresh, enabled = !overview.busy) {
                        Text(stringResource(R.string.nomount_refresh))
                    }
                },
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
            overview.slots.forEachIndexed { i, slot ->
                FolkStaggeredReveal(i) {
                    SegmentedColumn(
                        title = if (slot.active) {
                            stringResource(R.string.slot_active_header, slot.suffix.ifEmpty { "default" })
                        } else {
                            stringResource(R.string.slot_inactive_header, slot.suffix)
                        },
                    ) {
                        item {
                            SegmentedListItem(
                                leadingContent = { Icon(Icons.Filled.Memory, null) },
                                headlineContent = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        FolkLivePulseDot(
                                            color = if (slot.active) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outline,
                                            active = slot.active,
                                        )
                                        Text(slot.kernelBanner)
                                    }
                                },
                                supportingContent = {
                                    Text("bootable=${slot.bootable} • successful=${slot.successful}")
                                },
                            )
                        }
                        item {
                            SegmentedListItem(
                                leadingContent = { Icon(Icons.Filled.Backup, null) },
                                headlineContent = { Text(stringResource(R.string.slot_backup_boot, "boot${slot.suffix}")) },
                                supportingContent = { Text(stringResource(R.string.slot_backup_boot_summary)) },
                                enabled = !overview.busy,
                                onClick = { backupSlot(slot.suffix) },
                            )
                        }
                        if (overview.isAb && !slot.active) {
                            item {
                                SegmentedListItem(
                                    leadingContent = { Icon(Icons.Filled.SwapHoriz, null) },
                                    headlineContent = { Text(stringResource(R.string.slot_switch_to, slot.suffix)) },
                                    supportingContent = { Text(stringResource(R.string.slot_switch_summary)) },
                                    enabled = !overview.busy,
                                    onClick = { switchToSlot(slot.suffix) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
