package com.system.location.service.ui.settings

import com.system.location.service.R
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import com.system.location.service.ui.navigation.setPortalPageContent
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.system.location.service.core.sensors.SensorTargets
import com.system.location.service.designsystem.theme.PortalTheme

/** Only explicit save updates live preferences. */
class PackageEditorFragment : Fragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            val initial = requireArguments().getStringArrayList("selected").orEmpty().sorted().joinToString("\n")
            setPortalPageContent(this@PackageEditorFragment) {
                PortalTheme {
                    var text by rememberSaveable { mutableStateOf(initial) }
                    var error by rememberSaveable { mutableStateOf<String?>(null) }
                    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(context.getString(R.string.package_editor_hint),
                                style = MaterialTheme.typography.bodyMedium)
                            Text(context.getString(R.string.package_editor_scope),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedTextField(text, { text = it; error = null },
                                modifier = Modifier.fillMaxWidth(), minLines = 8,
                                label = { Text(context.getString(R.string.package_editor_label)) }, isError = error != null,
                                supportingText = { Text(error ?: context.getString(R.string.package_editor_limit)) })
                        }
                        Button(onClick = {
                            runCatching { SensorTargets.parse(text) }
                                .onSuccess { selected ->
                                    parentFragmentManager.setFragmentResult(AppSelectionFragment.RESULT, Bundle().apply {
                                        putString("purpose", "sensors")
                                        putStringArrayList("selected", ArrayList(selected))
                                    })
                                    findNavController().popBackStack()
                                }
                                .onFailure { error = context.getString(R.string.package_editor_invalid) }
                        }, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) { Text(context.getString(R.string.package_editor_save)) }
                    }
                }
            }
        }
}
