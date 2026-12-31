package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The "Turn VPN off" row: the system VPN settings first, then the configured VPN app, then the fallback. */
public class VpnOffTest {

    @Test
    public void systemVpnSettingsWinsWhenTheTvHasIt() {
        // Android TV's VPN settings screen carries the Disconnect button of the active VPN.
        assertEquals(VpnOff.SETTINGS, VpnOff.target(true, true));
        assertEquals(VpnOff.SETTINGS, VpnOff.target(true, false));
    }

    @Test
    public void theConfiguredVpnAppIsTheFallbackWhenNoSettingsScreenAnswers() {
        assertEquals(VpnOff.APP, VpnOff.target(false, true));
    }

    @Test
    public void theSettingsFallbackIsUsedWhenNeitherIsThere() {
        assertEquals(VpnOff.FALLBACK, VpnOff.target(false, false));
    }
}
