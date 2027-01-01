package com.system.location.service.ui.settings

import com.system.location.service.R
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import com.system.location.service.ui.navigation.setPortalPageContent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import com.system.location.service.designsystem.components.PortalCard
import com.system.location.service.designsystem.components.PortalSectionTitle
import com.system.location.service.designsystem.theme.PortalTheme
import com.system.location.service.maps.AMapKeySettings
import com.system.location.service.maps.MapProvider
import com.system.location.service.maps.TencentKeySettings
import com.system.location.service.maps.useCustomKey
import com.system.location.service.maps.usesCustomKey
import com.system.location.service.privacy.SdkPrivacy

/**
 * Dedicated map-key screen: one place for AMap and Tencent credentials plus the exact package
 * name/SHA1 values required by their consoles. Values are copied explicitly; the key itself stays
 * in encrypted storage and is rendered as a password field.
 */
class MapKeyComposeFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = ComposeView(requireContext()).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setPortalPageContent(this@MapKeyComposeFragment) {
            PortalTheme {
                val context = LocalContext.current
                val applicationSha1 = remember {
                    runCatching { AMapKeySettings.applicationSha1(context) }
                }
                MapKeyScreen(
                    packageName = context.packageName,
                    sha1 = applicationSha1.getOrNull(),
                    loadCustomKey = { provider ->
                        runCatching {
                            when (provider) {
                                MapProvider.AMAP -> AMapKeySettings.customKey(context)
                                MapProvider.TENCENT -> TencentKeySettings.customKey(context)
                            }
                        }.getOrNull()
                    },
                    effectiveKey = { provider ->
                        runCatching {
                            when (provider) {
                                MapProvider.AMAP -> AMapKeySettings.effectiveKey(context)
                                MapProvider.TENCENT -> TencentKeySettings.effectiveKey(context)
                            }
                        }.getOrDefault("")
                    },
                    onSave = { provider, value -> save(provider, value) },
                    onUseBuiltIn = { provider ->
                        provider.useCustomKey(context, false)
                        if (provider == MapProvider.AMAP && SdkPrivacy.mapsAccepted) AMapKeySettings.apply(context)
                        requireActivity().recreate()
                    },
                    onCopy = ::copy,
                    onOpen = ::open,
                )
            }
        }
    }

    private fun save(provider: MapProvider, value: String) {
        val context = requireContext().applicationContext
        if (value.isBlank()) {
            when (provider) {
                MapProvider.AMAP -> {
                    AMapKeySettings.clearCustomKey(context)
                    if (SdkPrivacy.mapsAccepted) runCatching { AMapKeySettings.apply(context) }
                }
                MapProvider.TENCENT -> TencentKeySettings.clearCustomKey(context)
            }
            if (isAdded) {
                Toast.makeText(requireContext(), getString(R.string.map_key_cleared), Toast.LENGTH_SHORT).show()
                requireActivity().recreate()
            }
            return
        }
        when (provider) {
            MapProvider.AMAP -> {
                AMapKeySettings.saveCustomKey(context, value)
                if (SdkPrivacy.mapsAccepted) {
                    SdkPrivacy.initialize(context)
                    check(AMapKeySettings.apply(context)) { getString(R.string.map_amap_empty) }
                }
            }
            MapProvider.TENCENT -> {
                TencentKeySettings.saveCustomKey(context, value)
                check(TencentKeySettings.apply(context)) { getString(R.string.map_tencent_empty) }
            }
        }
        if (isAdded) requireActivity().recreate()
    }

    private fun copy(label: String, value: String) {
        if (!isAdded || value.isBlank()) return
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(requireContext(), getString(R.string.map_copied, label), Toast.LENGTH_SHORT).show()
    }

    private fun open(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { if (isAdded) Toast.makeText(requireContext(), getString(R.string.map_browser_error), Toast.LENGTH_SHORT).show() }
    }
}

@Composable
private fun MapKeyScreen(
    onUseBuiltIn: (MapProvider) -> Unit,
    packageName: String,
    sha1: String?,
    loadCustomKey: (MapProvider) -> String?,
    effectiveKey: (MapProvider) -> String,
    onSave: (MapProvider, String) -> Unit,
    onCopy: (String, String) -> Unit,
    onOpen: (String) -> Unit,
) {
    var providerName by rememberSaveable { mutableStateOf(MapProvider.AMAP.name) }
    val provider = MapProvider.valueOf(providerName)
    val context = LocalContext.current
    val strings = LocalResources.current
    var custom by remember(provider) { mutableStateOf(false) }
    var keyText by remember(providerName) { mutableStateOf("") }
    var visible by remember(providerName) { mutableStateOf(false) }
    var status by remember(provider) { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableIntStateOf(0) }

    fun submit(value: String) {
        error = submitMapKeyChange(
            fallback = strings.getString(R.string.map_save_key_error),
            change = { onSave(provider, value) },
            onSuccess = { revision++ },
        )
    }

    LaunchedEffect(providerName, revision) {
        keyText = loadCustomKey(provider).orEmpty()
        custom = keyText.isNotBlank() && provider.usesCustomKey(context)
        status = when {
            custom -> R.string.map_custom
            effectiveKey(provider).isNotBlank() -> R.string.map_builtin
            else -> R.string.map_unconfigured
        }
        error = null
    }

    val validation = remember(providerName, keyText) {
        runCatching {
            if (keyText.isNotBlank()) when (provider) {
                MapProvider.AMAP -> com.system.location.service.maps.AMapKeyPolicy.normalize(keyText)
                MapProvider.TENCENT -> com.system.location.service.maps.TencentKeyPolicy.normalize(keyText)
            }
        }.exceptionOrNull()?.let {
            strings.getString(R.string.map_key_invalid, strings.getString(provider.labelRes))
        }
    }
    val consoleUrl = when (provider) {
        MapProvider.AMAP -> "https://console.amap.com/dev/key/app"
        MapProvider.TENCENT -> "https://lbs.qq.com/dev/console/application/mine"
    }
    val docsUrl = when (provider) {
        MapProvider.AMAP -> "https://lbs.amap.com/api/android-sdk/guide/create-project/get-key"
        MapProvider.TENCENT -> "https://lbs.qq.com/mobile/androidMapSDK/developerGuide/getKey"
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 720.dp),
            contentPadding = PaddingValues(20.dp, 16.dp, 20.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "intro") {
                PortalSectionTitle(
                    strings.getString(R.string.nav_map_key),
                    strings.getString(R.string.map_key_intro),
                )
            }
            item(key = "provider") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MapProvider.entries.forEach { entry ->
                        FilterChip(
                            selected = provider == entry,
                            onClick = { providerName = entry.name },
                            label = { Text(strings.getString(entry.labelRes)) },
                        )
                    }
                }
            }
            item(key = "source") {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !custom, onClick = { custom = false; visible = false; error = null },
                            label = { Text(strings.getString(R.string.map_builtin)) })
                        FilterChip(selected = custom, onClick = { custom = true; error = null },
                            label = { Text(strings.getString(R.string.map_custom)) })
                    }
                    if (!custom) {
                        if (status == R.string.map_custom) {
                            Button(onClick = {
                                error = submitMapKeyChange(strings.getString(R.string.map_save_key_error),
                                    { onUseBuiltIn(provider) }, { revision++ })
                            }) { Text(strings.getString(R.string.map_use_builtin)) }
                        } else if (status == R.string.map_unconfigured) Text(strings.getString(R.string.map_no_builtin))
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            if (!custom) return@LazyColumn
            item(key = "key") {
                PortalCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(strings.getString(R.string.map_current, status?.let { strings.getString(it) }.orEmpty()), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(12.dp))
                        AssistChip(onClick = { onOpen(consoleUrl) }, label = { Text(strings.getString(R.string.map_apply_key)) })
                    }
                    Text(
                        if (provider == MapProvider.AMAP) strings.getString(R.string.map_amap_key) else strings.getString(R.string.map_tencent_key),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    OutlinedTextField(
                        value = keyText,
                        onValueChange = { keyText = it.trim(); error = null },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        singleLine = true,
                        label = { Text(strings.getString(R.string.map_key_label, strings.getString(provider.labelRes))) },
                        placeholder = { Text(strings.getString(R.string.map_key_placeholder)) },
                        isError = validation != null,
                        supportingText = validation?.let { { Text(it) } },
                        visualTransformation = if (visible) VisualTransformation.None
                        else PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = { visible = !visible }) {
                                Text(if (visible) strings.getString(R.string.common_hide) else strings.getString(R.string.common_show))
                            }
                        },
                    )
                    Row(
                        modifier = Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            enabled = keyText.isNotBlank() && validation == null,
                            onClick = { submit(keyText) },
                        ) { Text(strings.getString(R.string.map_save_apply)) }
                        if (keyText.isNotBlank()) {
                            TextButton(onClick = { submit("") }) { Text(strings.getString(R.string.map_clear_custom)) }
                        }
                    }
                    error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp))
                    }
                    Text(
                        when (provider) {
                            MapProvider.AMAP ->
                                strings.getString(R.string.map_amap_effect)
                            MapProvider.TENCENT ->
                                strings.getString(R.string.map_tencent_effect)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            item(key = "application-info") {
                PortalCard {
                    PortalSectionTitle(strings.getString(R.string.map_info), strings.getString(R.string.map_console, strings.getString(provider.labelRes)))
                    KeyInfoRow(strings.getString(R.string.map_package), packageName) { onCopy(strings.getString(R.string.map_package), packageName) }
                    val sha1Value = sha1
                    if (sha1Value.isNullOrBlank()) {
                        Text(
                            strings.getString(R.string.map_signature_failed),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        sha1Value.lines().filter(String::isNotBlank).forEachIndexed { index, line ->
                            val label = when {
                                provider == MapProvider.TENCENT -> strings.getString(R.string.map_signature_optional)
                                index == 0 -> "SHA1"
                                else -> strings.getString(R.string.map_signature_index, index + 1)
                            }
                            KeyInfoRow(label, line) { onCopy("SHA1", line) }
                        }
                    }
                    Row(
                        modifier = Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(onClick = {
                            val info = buildString {
                                appendLine(strings.getString(R.string.map_package_value, packageName))
                                if (provider == MapProvider.AMAP) {
                                    append("SHA1：\n")
                                    append(sha1.orEmpty())
                                } else {
                                    append(strings.getString(R.string.map_signature_note))
                                }
                            }
                            onCopy(strings.getString(R.string.map_info), info)
                        }) { Text(strings.getString(R.string.map_copy_info)) }
                        TextButton(onClick = { onOpen(docsUrl) }) { Text(strings.getString(R.string.map_docs)) }
                    }
                }
            }
            item(key = "steps") {
                PortalCard {
                    PortalSectionTitle(strings.getString(R.string.map_steps))
                    Text(
                        when (provider) {
                            MapProvider.AMAP ->
                                strings.getString(R.string.map_amap_steps)
                            MapProvider.TENCENT ->
                                strings.getString(R.string.map_tencent_steps)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyInfoRow(label: String, value: String, onCopy: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            SelectionContainer {
                Text(value, style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace)
            }
        }
        TextButton(onClick = onCopy) { Text(androidx.compose.ui.res.stringResource(R.string.common_copy)) }
    }
}
