package com.system.location.service

import com.system.location.service.core.backend.BackendType
import com.system.location.service.runtime.ScenarioRuntime
import kotlinx.coroutines.runBlocking
import org.junit.rules.ExternalResource

/** UI state only; no simulation, system module or Root prompt is started. */
class FullModeFixture : ExternalResource() {
    private lateinit var original: BackendType

    override fun before() {
        check(!ScenarioRuntime.state.value.isActive)
        original = ScenarioRuntime.state.value.backend
        check(runBlocking { ScenarioRuntime.selectBackend(BackendType.XPOSED).await() })
    }

    override fun after() {
        check(runBlocking { ScenarioRuntime.selectBackend(original).await() })
    }
}
