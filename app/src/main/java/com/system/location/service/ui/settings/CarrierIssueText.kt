package com.system.location.service.ui.settings

import android.content.Context
import com.system.location.service.R
import com.system.location.service.core.carrier.CarrierGenerationException
import com.system.location.service.core.carrier.CarrierInputException
import com.system.location.service.core.carrier.CarrierIssue

internal fun Throwable.carrierMessage(context: Context): String? {
    val issue = when (this) {
        is CarrierInputException -> issue
        is CarrierGenerationException -> issue
        else -> return message
    }
    return context.getString(when (issue) {
        CarrierIssue.MCC -> R.string.sim_mcc
        CarrierIssue.MNC -> R.string.sim_mnc
        CarrierIssue.NUMBER -> R.string.sim_number
        CarrierIssue.OPERATOR -> R.string.sim_operator
        CarrierIssue.CITY -> R.string.sim_city
        CarrierIssue.NO_RULE -> R.string.sim_no_rule
        CarrierIssue.GENERATE -> R.string.sim_generate
        CarrierIssue.EMPTY -> R.string.sim_empty
        CarrierIssue.SIZE -> R.string.sim_size
        CarrierIssue.CARRIER_MCC_ZERO -> R.string.carrier_mcc_zero
    })
}
