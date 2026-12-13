package com.example.geolens.feature.profile

import com.example.geolens.data.ai.GatewayOperation
import com.example.geolens.data.ai.GatewayScope
import com.example.geolens.data.ai.GatewaySession
import com.example.geolens.domain.Failure
import com.example.geolens.domain.Outcome
import com.example.geolens.domain.RunMode
import com.example.geolens.domain.newId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileStateTest {
    @Test fun changingModeInvalidatesPreparedConsentAndTokenState() {
        val gateway = GatewaySession()
        gateway.configureReceiver("https://example.invalid/exploration/")
        gateway.setMode(RunMode.ONLINE)
        val scope = newId()
        gateway.setScope(GatewayScope.MISSION, scope)
        val request = (gateway.prepare(GatewayOperation.MISSION, scope) as Outcome.Success).value
        assertEquals(Outcome.Success(Unit), gateway.authorize(request))
        gateway.setMode(RunMode.DEMO)
        assertFalse(gateway.isCurrent(request))
        assertEquals(Outcome.Error(Failure.NOT_CONFIGURED), gateway.prepare(GatewayOperation.MISSION, scope))
    }

    @Test fun changingReceiverRetiresOldApproval() {
        val gateway = GatewaySession()
        gateway.configureReceiver("https://example.invalid/one/")
        gateway.setMode(RunMode.ONLINE)
        val scope = newId()
        gateway.setScope(GatewayScope.MISSION, scope)
        val request = (gateway.prepare(GatewayOperation.MISSION, scope) as Outcome.Success).value
        gateway.configureReceiver("https://example.invalid/two/")
        assertFalse(gateway.isCurrent(request))
        assertEquals("https://example.invalid/two/", gateway.configuredReceiver()?.root)
    }

    @Test fun malformedGatewayIsRejectedWithoutErasingExistingConfiguration() {
        val gateway = GatewaySession()
        assertNull(gateway.configuredReceiver())
        assertEquals(Outcome.Error(Failure.INVALID_INPUT), gateway.configureReceiver("http://plain.example/"))
        assertNull(gateway.configuredReceiver())
        gateway.configureReceiver("https://example.invalid/valid/")
        assertEquals(Outcome.Error(Failure.INVALID_INPUT), gateway.configureReceiver("https://user:pass@example.invalid/"))
        assertEquals("https://example.invalid/valid/", gateway.configuredReceiver()?.root)
    }
}
