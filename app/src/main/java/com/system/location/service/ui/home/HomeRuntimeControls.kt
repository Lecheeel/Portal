package com.system.location.service.ui.home

import androidx.compose.ui.res.stringResource
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.system.location.service.R
import com.system.location.service.core.runtime.RuntimePhase
/** Position samples belong to the map renderer and do not invalidate the controls. */
internal data class HomeRuntimeUi(
    val phase: RuntimePhase,
) {
    val isActive get() = phase in setOf(RuntimePhase.PREPARING, RuntimePhase.READY,
        RuntimePhase.RUNNING, RuntimePhase.PAUSED, RuntimePhase.HOLDING, RuntimePhase.STOPPING)

}

@Composable
internal fun HomeRuntimeControls(
    runtime: HomeRuntimeUi,
    canStart: Boolean,
    onStart: () -> Unit,
    onPauseResume: () -> Unit,
    onStop: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val padding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
        Button(onClick = onStart,
            contentPadding = padding,
            enabled = canStart && runtime.phase !in setOf(RuntimePhase.PREPARING, RuntimePhase.STOPPING),
            modifier = Modifier.weight(1f)) {
            Text(if (runtime.isActive) stringResource(R.string.home_switch) else stringResource(R.string.home_start))
        }
        AnimatedVisibility(runtime.phase in setOf(RuntimePhase.RUNNING, RuntimePhase.PAUSED), enter = fadeIn(), exit = fadeOut()) {
            FilledTonalIconButton(onClick = onPauseResume,
                enabled = runtime.phase in setOf(RuntimePhase.RUNNING, RuntimePhase.PAUSED),
                modifier = Modifier.size(48.dp)) {
                val paused = runtime.phase == RuntimePhase.PAUSED
                Icon(painterResource(if (paused) R.drawable.ic_portal_run else R.drawable.ic_portal_pause),
                    contentDescription = if (paused) stringResource(R.string.home_resume) else stringResource(R.string.home_pause))
            }
        }
        OutlinedButton(onClick = onStop, enabled = runtime.isActive && runtime.phase != RuntimePhase.STOPPING,
            contentPadding = padding,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.weight(1f)) { Text(stringResource(R.string.home_stop)) }
    }
}
