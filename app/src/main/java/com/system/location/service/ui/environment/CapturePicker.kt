package com.system.location.service.ui.environment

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
import com.system.location.service.environment.CaptureData

@Composable
internal fun CapturePicker(initial: Set<CaptureData>, active: Boolean, loading: Boolean,
    onDismiss: () -> Unit, onStart: (Set<CaptureData>) -> Unit) {
    var selection by rememberSaveable { mutableStateOf(ArrayList(initial)) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("选择采集内容") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            CaptureData.entries.forEach { type ->
                val checked = type in selection
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox) {
                    selection = ArrayList(selection).apply { if (it) add(type) else remove(type) }
                }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked, onCheckedChange = null)
                    Spacer(Modifier.width(12.dp))
                    Text(type.label)
                }
            }
            TextButton(onClick = {
                selection = if (selection.size == CaptureData.entries.size) arrayListOf() else ArrayList(CaptureData.entries)
            }) { Text(if (selection.size == CaptureData.entries.size) "清空" else "全选") }
            Text("无线数据保存为一条环境记录。卫星单独保存，成功后更新上次观测。")
            if (active) Text("请先停止模拟再采集真实数据。", color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = {
        TextButton(onClick = { onStart(selection.toSet()) },
            enabled = !active && selection.isNotEmpty() && !(loading && CaptureData.GNSS in selection)) { Text("开始采集") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}
