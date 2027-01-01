package com.system.location.service.update

import com.system.location.service.R
import android.app.Dialog
import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.system.location.service.ui.PortalDialog
import com.system.location.service.ui.PortalDialogContent

class UpdateDialogFragment : DialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val args = requireArguments()
        val title = if (args.getBoolean("beta")) getString(com.system.location.service.R.string.update_release_beta)
            else getString(com.system.location.service.R.string.update_channel_stable)
        val message = getString(R.string.updates_versions, args.getString("version"),
            UpdateChecker.parseLocalVersion().versionName,
            args.getString("body").orEmpty().take(600).ifBlank { getString(R.string.updates_notes) })
        return PortalDialog(requireContext()).content {
            PortalDialogContent(title, message, buttons = {
                TextButton(onClick = { dismiss() }) { Text(getString(R.string.updates_later)) }
                TextButton(onClick = {
                    UpdateChecker.openDownload(requireContext(), args.getString("url")!!)
                    dismiss()
                }) { Text(getString(R.string.updates_download)) }
            })
        }
    }

    companion object {
        private const val TAG = "release-update"

        fun show(manager: FragmentManager, info: UpdateChecker.UpdateInfo): Boolean {
            if (manager.isStateSaved) return false
            if (manager.findFragmentByTag(TAG) == null) {
                UpdateDialogFragment().apply {
                    arguments = bundleOf(
                        "version" to info.versionName,
                        "body" to info.body,
                        "url" to (info.apkUrl ?: info.htmlUrl),
                        "beta" to info.prerelease,
                    )
                }.show(manager, TAG)
            }
            return true
        }
    }
}
