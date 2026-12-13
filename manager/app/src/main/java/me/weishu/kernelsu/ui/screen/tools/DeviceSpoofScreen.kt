package me.weishu.kernelsu.ui.screen.tools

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
import me.weishu.kernelsu.ui.component.coui.SegmentedColumn as CouiSegmentedColumn
import me.weishu.kernelsu.ui.component.coui.SegmentedListItem as CouiSegmentedListItem
import me.weishu.kernelsu.ui.component.coui.SegmentedSwitchItem as CouiSegmentedSwitchItem
import me.weishu.kernelsu.ui.component.coui.TopBarBackButton as CouiBackButton
import me.weishu.kernelsu.ui.component.material.ExpressiveScaffold
import me.weishu.kernelsu.ui.component.material.FolkButton
import me.weishu.kernelsu.ui.component.material.SegmentedColumn
import me.weishu.kernelsu.ui.component.material.SegmentedListItem
import me.weishu.kernelsu.ui.component.material.SegmentedSwitchItem
import me.weishu.kernelsu.ui.component.material.SnackBarHost
import me.weishu.kernelsu.ui.component.material.TopBarBackButton
import me.weishu.kernelsu.ui.component.material.expressiveTopAppBarColors
import me.weishu.kernelsu.ui.navigation3.LocalNavigator
import me.weishu.kernelsu.ui.util.RootShell
import java.util.concurrent.TimeUnit

private const val SPOOF_SERVICE_SCRIPT = "/data/adb/service.d/finasu_spoof.sh"

private data class SpoofPreset(
    val title: String,
    val socModel: String,
    val model: String,
    val manufacturer: String,
)

private val SPOOF_PRESETS = listOf(
    SpoofPreset("OnePlus 13 (SM8750 / 8 Elite)", "SM8750", "PJZ110", "OnePlus"),
    SpoofPreset("ROG Phone 9 Pro (144/165 FPS)", "SM8750", "ASUS_AI2501", "asus"),
    SpoofPreset("RedMagic 10 Pro (Gaming 144 FPS)", "SM8750", "NX789J", "nubia"),
    SpoofPreset("iQOO 13 (144 FPS Unlock)", "SM8750", "V2408A", "vivo"),
)

private suspend fun runSpoofRoot(cmd: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
    val shell = withTimeout(15_000L) { RootShell.awaitRoot() }
    val out = mutableListOf<String>()
    val err = mutableListOf<String>()
    val future = shell.newJob().add(cmd).to(out, err).enqueue()
    val res = try {
        future.get(15, TimeUnit.SECONDS)
    } finally {
        if (!future.isDone) future.cancel(false)
    }
    res.isSuccess to out.joinToString("\n").trim()
}

private fun shQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceSpoofScreen() {
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var socModel by rememberSaveable { mutableStateOf("") }
    var deviceModel by rememberSaveable { mutableStateOf("") }
    var securityPatch by rememberSaveable { mutableStateOf("") }
    var persistOnBoot by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching {
            val (_, curSoc) = runSpoofRoot("getprop ro.soc.model")
            val (_, curModel) = runSpoofRoot("getprop ro.product.model")
            val (_, curPatch) = runSpoofRoot("getprop ro.build.version.security_patch")
            val (hasScript, _) = runSpoofRoot("[ -x $SPOOF_SERVICE_SCRIPT ]")
            socModel = curSoc
            deviceModel = curModel
            securityPatch = curPatch
            persistOnBoot = hasScript
        }
    }

    fun applySpoof(soc: String, model: String, patch: String, persist: Boolean) {
        if (busy) return
        scope.launch {
            busy = true
            val commands = buildList {
                if (soc.isNotBlank()) {
                    add("resetprop -n ro.soc.model ${shQuote(soc)}")
                    add("resetprop -n ro.hardware.chipname ${shQuote(soc)}")
                }
                if (model.isNotBlank()) {
                    add("resetprop -n ro.product.model ${shQuote(model)}")
                    add("resetprop -n ro.product.odm.model ${shQuote(model)}")
                }
                if (patch.isNotBlank()) {
                    add("resetprop -n ro.build.version.security_patch ${shQuote(patch)}")
                }
            }
            val scriptBody = buildString {
                appendLine("#!/system/bin/sh")
                commands.forEach { appendLine(it) }
            }
            val fullCmd = buildString {
                commands.forEach { appendLine(it) }
                if (persist && commands.isNotEmpty()) {
                    appendLine("mkdir -p /data/adb/service.d")
                    appendLine("printf '%s' ${shQuote(scriptBody)} > $SPOOF_SERVICE_SCRIPT")
                    appendLine("chmod 755 $SPOOF_SERVICE_SCRIPT")
                } else {
                    appendLine("rm -f $SPOOF_SERVICE_SCRIPT")
                }
            }
            val (ok, _) = runCatching { runSpoofRoot(fullCmd) }.getOrDefault(false to "")
            busy = false
            snackbar.showSnackbar(
                if (ok) "Spoof props applied (resetprop)" else "Failed to apply spoof props",
            )
        }
    }

    fun clearBootSpoof() {
        if (busy) return
        scope.launch {
            busy = true
            runCatching { runSpoofRoot("rm -f $SPOOF_SERVICE_SCRIPT") }
            persistOnBoot = false
            busy = false
            snackbar.showSnackbar("Boot spoof script removed (reboot restores stock props)")
        }
    }

    if (LocalUiSkin.current == UiSkin.COUI) {
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        ManagerPageScaffold(
            title = stringResource(R.string.device_spoof_title),
            navigationIcon = { CouiBackButton(onClick = { navigator.pop() }) },
            snackbarHost = { SnackBarHost(hostState = snackbar) },
        ) { modifier ->
            Column(
                modifier = modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                FolkStaggeredReveal(0) {
                    CouiSegmentedColumn(title = stringResource(R.string.device_spoof_presets)) {
                        SPOOF_PRESETS.forEach { preset ->
                            item {
                                CouiSegmentedListItem(
                                    onClick = {
                                        socModel = preset.socModel
                                        deviceModel = preset.model
                                    },
                                    enabled = !busy,
                                    leadingContent = { Icon(Icons.Filled.SportsEsports, null) },
                                    headlineContent = { Text(preset.title) },
                                    supportingContent = { Text("SoC: ${preset.socModel} • Model: ${preset.model}") },
                                )
                            }
                        }
                    }
                }
                FolkStaggeredReveal(1) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = socModel,
                            onValueChange = { socModel = it },
                            label = { Text(stringResource(R.string.device_spoof_soc_label)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = deviceModel,
                            onValueChange = { deviceModel = it },
                            label = { Text(stringResource(R.string.device_spoof_model_label)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = securityPatch,
                            onValueChange = { securityPatch = it },
                            label = { Text(stringResource(R.string.device_spoof_patch_label)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                    }
                }
                FolkStaggeredReveal(2) {
                    CouiSegmentedColumn(title = stringResource(R.string.device_spoof_options)) {
                        item {
                            CouiSegmentedSwitchItem(
                                icon = Icons.Filled.Security,
                                title = stringResource(R.string.device_spoof_persist),
                                summary = stringResource(R.string.device_spoof_persist_summary),
                                checked = persistOnBoot,
                                enabled = !busy,
                                onCheckedChange = { persistOnBoot = it },
                            )
                        }
                        item {
                            CouiSegmentedListItem(
                                onClick = ::clearBootSpoof,
                                enabled = !busy,
                                leadingContent = { Icon(Icons.Filled.Restore, null) },
                                headlineContent = { Text(stringResource(R.string.device_spoof_reset)) },
                                supportingContent = { Text(stringResource(R.string.device_spoof_reset_summary)) },
                            )
                        }
                    }
                }
                CouiButton(
                    text = stringResource(R.string.device_spoof_apply),
                    onClick = { applySpoof(socModel.trim(), deviceModel.trim(), securityPatch.trim(), persistOnBoot) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    style = CouiButtonStyle.Primary,
                )
                Spacer(Modifier.height(8.dp + bottomInset))
            }
        }
        return
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    ExpressiveScaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.device_spoof_title)) },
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
                SegmentedColumn(title = stringResource(R.string.device_spoof_presets)) {
                    SPOOF_PRESETS.forEach { preset ->
                        item {
                            SegmentedListItem(
                                leadingContent = { Icon(Icons.Filled.SportsEsports, null) },
                                headlineContent = { Text(preset.title) },
                                supportingContent = { Text("SoC: ${preset.socModel} • Model: ${preset.model}") },
                                enabled = !busy,
                                onClick = {
                                    socModel = preset.socModel
                                    deviceModel = preset.model
                                },
                            )
                        }
                    }
                }
            }
            FolkStaggeredReveal(1) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = socModel,
                        onValueChange = { socModel = it },
                        label = { Text(stringResource(R.string.device_spoof_soc_label)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = deviceModel,
                        onValueChange = { deviceModel = it },
                        label = { Text(stringResource(R.string.device_spoof_model_label)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = securityPatch,
                        onValueChange = { securityPatch = it },
                        label = { Text(stringResource(R.string.device_spoof_patch_label)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                }
            }
            FolkStaggeredReveal(2) {
                SegmentedColumn(title = stringResource(R.string.device_spoof_options)) {
                    item {
                        SegmentedSwitchItem(
                            icon = Icons.Filled.Security,
                            title = stringResource(R.string.device_spoof_persist),
                            summary = stringResource(R.string.device_spoof_persist_summary),
                            checked = persistOnBoot,
                            enabled = !busy,
                            onCheckedChange = { persistOnBoot = it },
                        )
                    }
                    item {
                        SegmentedListItem(
                            leadingContent = { Icon(Icons.Filled.Restore, null) },
                            headlineContent = { Text(stringResource(R.string.device_spoof_reset)) },
                            supportingContent = { Text(stringResource(R.string.device_spoof_reset_summary)) },
                            enabled = !busy,
                            onClick = ::clearBootSpoof,
                        )
                    }
                }
            }
            FolkButton(
                onClick = { applySpoof(socModel.trim(), deviceModel.trim(), securityPatch.trim(), persistOnBoot) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.device_spoof_apply))
            }
        }
    }
}
