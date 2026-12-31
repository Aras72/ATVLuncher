package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The "Turn VPN off" row opens the VPN app itself first, and only falls back to the system VPN settings. */
public class VpnOffTest {

    @Test
    public void theVpnAppIsOpenedBeforeTheSettingsScreen() {
        // Tapping "Turn VPN off" opens the VPN app (where the switch is) even when the system VPN settings answer.
        assertEquals(VpnOff.APP, VpnOff.target(true, true));
        assertEquals(VpnOff.APP, VpnOff.target(false, true));
    }

    @Test
    public void systemVpnSettingsIsOnlyTheFallbackWhenNoVpnAppCanBeOpened() {
        assertEquals(VpnOff.SETTINGS, VpnOff.target(true, false));
    }

    @Test
    public void theSettingsFallbackIsUsedWhenNeitherIsThere() {
        assertEquals(VpnOff.FALLBACK, VpnOff.target(false, false));
    }

    @Test
    public void aUserInstalledVpnAppIsPreferredOverASystemOne() {
        List<String> found = Arrays.asList("com.vendor.vpn.stub", "com.example.vpn");
        assertEquals("com.example.vpn", VpnOff.choose(found, pkg -> pkg.startsWith("com.vendor")));
        assertEquals("com.vendor.vpn.stub", VpnOff.choose(found, pkg -> true));
        assertEquals("com.vendor.vpn.stub", VpnOff.choose(found, pkg -> false));
        assertNull(VpnOff.choose(Collections.emptyList(), pkg -> false));
        assertNull(VpnOff.choose(null, pkg -> false));
    }

    @Test
    public void knownVpnPackagesIncludeTheCommonClients() {
        List<String> known = VpnOff.knownVpnPackages();
        for (String pkg : new String[]{"com.v2ray.ang", "app.hiddify.com", "moe.nb4a", "io.nekohasekai.sfa",
                "com.github.kr328.clash", "com.wireguard.android", "net.openvpn.openvpn",
                "org.outline.android.client", "ch.protonvpn.android"}) {
            assertTrue(pkg, known.contains(pkg));
        }
    }
}
