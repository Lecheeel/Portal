package com.system.location.service.ui.gnss

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.system.location.service.designsystem.components.PortalCard
import com.system.location.service.designsystem.components.PortalSectionTitle
import com.system.location.service.designsystem.theme.PortalSpacing
import com.system.location.service.ui.viewmodel.GnssCaptureViewModel
import com.system.location.service.ui.preferenceRevision
import com.system.location.service.ext.minSatelliteCount
import java.util.Locale

@Composable
internal fun GnssCaptureCard(model: GnssCaptureViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val revision = preferenceRevision()
    val minimumSatellites = remember(context, revision) { context.minSatelliteCount }
    PortalCard {
        Column(verticalArrangement = Arrangement.spacedBy(PortalSpacing.sm)) {
            PortalSectionTitle("卫星采集")
            Text("通过「采集当前环境」更新卫星观测。记录保存在本机。",
                style = MaterialTheme.typography.bodySmall)
            state.profile?.let { profile ->
                Text("${profile.deviceModel} · ${profile.frameCount} 帧 · ${profile.totalSatelliteSamples} 个卫星样本",
                    style = MaterialTheme.typography.bodyMedium)
                Text(profile.constellations.joinToString("\n") { item ->
                    String.format(Locale.getDefault(), "%s：平均 %.1f 颗，占比 %.1f%%，在用 %.1f%%",
                        item.constellation.name, item.meanSatellitesPerFrame, item.ratio * 100, item.usedRatio * 100)
                }, style = MaterialTheme.typography.bodySmall)
            }
            GnssCaptureStatus(model, minimumSatellites)
            if (state.collecting) Text("正在采集：${state.frames} 帧", style = MaterialTheme.typography.bodyMedium)
        }
    }
}
