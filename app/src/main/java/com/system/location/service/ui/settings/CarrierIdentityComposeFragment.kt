package com.system.location.service.ui.settings

import android.content.Context
import android.os.Bundle
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.system.location.service.R
import com.system.location.service.core.carrier.CarrierCountries
import com.system.location.service.core.carrier.CarrierIdentityConfig
import com.system.location.service.core.carrier.CarrierIdentityMode
import com.system.location.service.core.carrier.CarrierRadio
import com.system.location.service.core.carrier.SimCarrierProfile
import com.system.location.service.designsystem.theme.PortalTheme
import com.system.location.service.ext.carrierIdentityEnabled
import com.system.location.service.ext.carrierIdentityJson
import com.system.location.service.ext.sharedPrefs
import com.system.location.service.ui.navigation.setPortalPageContent
import java.util.Locale

/**
 * SIM/operator identity editor. The master switch is intentionally here and on the
 * system settings page; both write the same persisted boolean. GLOBAL is the default mode and
 * intentionally affects the system phone stack/status bar; PER_APP keeps system callers real.
 */
class CarrierIdentityComposeFragment : Fragment() {
    private var pendingAppSelection by mutableStateOf<List<String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingAppSelection = savedInstanceState?.getStringArrayList("pending_carrier_apps")
        parentFragmentManager.setFragmentResultListener(
            AppSelectionFragment.RESULT, this,
        ) { _, result ->
            if (result.getString("purpose") == "carrier") {
                pendingAppSelection = result.getStringArrayList("selected").orEmpty().toList()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingAppSelection?.let { outState.putStringArrayList("pending_carrier_apps", ArrayList(it)) }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = ComposeView(requireContext()).apply {
        id = R.id.nav_carrier_identity
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setPortalPageContent(this@CarrierIdentityComposeFragment) {
            PortalTheme {
                val context = LocalContext.current
                val strings = LocalResources.current
                val initial = remember { loadConfig(context) }
                CarrierIdentityScreen(
                    context = context,
                    initialEnabled = context.carrierIdentityEnabled,
                    initial = initial,
                    selectedPackages = pendingAppSelection,
                    onAppSelectionConsumed = { pendingAppSelection = null },
                    onAddApps = { selected ->
                        findNavController().navigate(R.id.nav_app_selection, Bundle().apply {
                            putString("purpose", "carrier")
                            putString("title", strings.getString(R.string.carrier_select_apps))
                            putStringArrayList("selected", ArrayList(selected.sorted()))
                        })
                    },
                )
            }
        }
    }

    private fun loadConfig(context: Context): CarrierIdentityConfig {
        val saved = context.carrierIdentityJson
        if (saved.isNotBlank()) {
            runCatching { com.system.location.service.data.persistence.CarrierIdentityPreferences.migrate(context.sharedPrefs,
                com.system.location.service.data.persistence.CarrierIdentityPreferences.occupiedIds(context)) }
                .getOrNull()?.let { return it }
        }
        return CarrierIdentityConfig(
            mode = CarrierIdentityMode.GLOBAL,
            sims = realSimProfiles(context),
        )
    }

    private fun realSimProfiles(context: Context): List<SimCarrierProfile> {
        val telephony = context.getSystemService(TelephonyManager::class.java)
        val subscriptions = context.getSystemService(SubscriptionManager::class.java)
        val infos = try {
            subscriptions?.activeSubscriptionInfoList.orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        }
        return infos.mapNotNull { info ->
            val slot = info.simSlotIndex + 1
            if (slot !in 1..2) return@mapNotNull null
            val perSub = runCatching { telephony?.createForSubscriptionId(info.subscriptionId) }
                .getOrNull() ?: return@mapNotNull null
            val numeric = perSub.simOperator?.takeIf { it.length >= 5 } ?: return@mapNotNull null
            val mcc = numeric.take(3).toIntOrNull() ?: return@mapNotNull null
            val mncDigits = numeric.length - 3
            if (mncDigits !in 2..3) return@mapNotNull null
            val mnc = numeric.drop(3).toIntOrNull() ?: return@mapNotNull null
            val iso = (perSub.simCountryIso ?: info.countryIso)
                ?.uppercase(Locale.ROOT)
                ?.takeIf { it.length == 2 }
                ?: CarrierCountries.byIso("CN")?.iso
                ?: return@mapNotNull null
            SimCarrierProfile(
                slot = slot,
                enabled = true,
                countryIso = iso,
                mcc = mcc,
                mnc = mnc,
                mncDigits = mncDigits,
                carrierName = perSub.simOperatorName?.takeIf { it.isNotBlank() }
                    ?: info.carrierName?.toString()?.takeIf { it.isNotBlank() } ?: "SIM $slot",
                operatorName = perSub.simOperatorName?.takeIf { it.isNotBlank() } ?: "SIM $slot",
                radio = CarrierRadio.NR,
            )
        }
    }
}
