package com.system.location.service.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.system.location.service.core.routing.*
import com.system.location.service.designsystem.components.PortalActionRow
import com.system.location.service.designsystem.components.PortalCard
import com.system.location.service.designsystem.components.PortalSectionTitle

private val RouteContent.label get() = when (this) {
    RouteContent.LOCATION -> "定位"
    RouteContent.CELLS -> "环境 · 基站"
    RouteContent.WIFI -> "环境 · Wi-Fi"
    RouteContent.BLE -> "环境 · 蓝牙与信标"
    RouteContent.GNSS -> "卫星"
    RouteContent.SENSORS -> "传感器"
    RouteContent.CARRIER -> "运营商"
}

@Composable
internal fun RoutingPolicies(raw: String, enabled: Boolean,
    onSelect: (Set<RouteContent>, Boolean, Set<String>) -> Unit) {
    val config = remember(raw) { runCatching { readRoutingSettings(raw) }.getOrNull() }
    if (config == null) {
        Text("无法读取原有规则，已暂停编辑。", color = MaterialTheme.colorScheme.error)
        return
    }
    var editing by rememberSaveable { mutableStateOf(false) }
    var allow by rememberSaveable { mutableStateOf(true) }
    var types by rememberSaveable { mutableStateOf(arrayListOf<RouteContent>()) }
    var source by rememberSaveable { mutableStateOf<RouteContent?>(null) }
    var apps by rememberSaveable { mutableStateOf(false) }
    PortalCard {
        PortalSectionTitle("名单策略", if (!enabled) "需要 System 模式" else "每项内容可设置一份名单。全局排除优先，修改后下次启动生效。")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!apps, { apps = false }, label = { Text("按规则") })
            FilterChip(apps, { apps = true }, label = { Text("按应用") })
        }
        if (apps) {
            val packages = remember(config) { (config.policies.values.flatMap { it.packages } + config.deniedPackages).distinct().sorted() }
            var query by rememberSaveable { mutableStateOf("") }
            OutlinedTextField(query, { query = it }, singleLine = true, label = { Text("搜索名单中的包名") })
            Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                packages.filter { it.contains(query, ignoreCase = true) }.forEach { pkg ->
                    Text(pkg, style = MaterialTheme.typography.titleSmall)
                    Text(if (pkg in config.deniedPackages) "全局排除" else config.policies.entries
                        .filter { pkg in it.value.packages }.joinToString { "${it.key.label} · ${if (it.value.allowOnly) "白名单" else "黑名单"}" },
                        style = MaterialTheme.typography.bodySmall)
                }
                if (packages.isEmpty()) Text("尚未配置名单")
            }
        } else {
            config.policies.entries.groupBy({ it.value }, { it.key }).forEach { (policy, contents) ->
                PortalActionRow(contents.joinToString { it.label },
                    "${if (policy.allowOnly) "白名单" else "黑名单"} · ${policy.packages.size} 个应用", enabled = enabled,
                    onClick = {
                        source = contents.first(); allow = policy.allowOnly
                        types = ArrayList(contents); editing = true
                    })
            }
        }
        Button(onClick = { source = null; types = arrayListOf(); allow = true; editing = true }, enabled = enabled) { Text("配置规则") }
    }
    if (editing && enabled) AlertDialog(onDismissRequest = { editing = false }, title = { Text("路由内容") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(allow, { allow = true }, label = { Text("白名单") })
                FilterChip(!allow, { allow = false }, label = { Text("黑名单") })
            }
            Text(if (allow) "只有名单内的应用参与所选模拟。" else "名单内的应用不参与所选模拟。")
            RouteContent.entries.forEach { type ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(type in types, role = Role.Checkbox) {
                    types = ArrayList(types).apply { if (it) add(type) else remove(type) }
                }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(type in types, null)
                    Spacer(Modifier.width(8.dp))
                    Text(type.label + if (type in config.policies) " · 已配置" else "")
                }
            }
            Text("保存会替换勾选项的名单。未勾选项保持原样。清空应用后保存可移除所选规则。", style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = {
        TextButton(enabled = types.isNotEmpty(), onClick = {
            editing = false
            onSelect(types.toSet(), allow, source?.let { config.policies[it]?.packages }.orEmpty())
        }) { Text("选择应用") }
    }, dismissButton = { TextButton(onClick = { editing = false }) { Text("取消") } })
}
