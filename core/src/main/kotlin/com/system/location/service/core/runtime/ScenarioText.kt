package com.system.location.service.core.runtime

enum class ScenarioNotice {
    PARAMETERS, REBUILT, LOG, DIAGNOSE, RESELECT, CLEAN, CLEANUP, RESTART, RETRY,
    RECENT, HEALTH, START_HOLD, END_HOLD, DONE, RELEASED,
}

fun interface ScenarioText {
    operator fun invoke(notice: ScenarioNotice, vararg values: Any?): String
}
