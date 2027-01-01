package com.system.location.service.core.carrier

/** Preserve MNC width; only ASCII decimal digits are valid PLMN wire characters. */
data class CarrierPlmnInput(val mcc: Int, val mnc: Int, val mncDigits: Int) {
    companion object {
        fun parse(mcc: String, mnc: String): CarrierPlmnInput {
            if (!(mcc.length == 3 && mcc.all { it in '0'..'9' })) throw CarrierInputException(CarrierIssue.MCC)
            if (!(mnc.length in 2..3 && mnc.all { it in '0'..'9' })) throw CarrierInputException(CarrierIssue.MNC)
            if (mcc.toInt() == 0) throw CarrierInputException(CarrierIssue.CARRIER_MCC_ZERO)
            return CarrierPlmnInput(mcc.toInt(), mnc.toInt(), mnc.length)
        }
    }
}
