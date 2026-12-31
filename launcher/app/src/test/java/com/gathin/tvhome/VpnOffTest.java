package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The "Turn VPN off" menu opens the VPN app itself first (the one opened most recently when several are
 * installed), and only falls back to the system VPN settings when no VPN app can be opened.
 */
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

    @Test
    public void theMostRecentlyOpenedVpnAppComesFirst() {
        List<String> found = Arrays.asList("com.a.vpn", "com.b.vpn", "com.c.vpn");
        Map<String, Long> opened = new HashMap<>();
        opened.put("com.a.vpn", 100L);
        opened.put("com.b.vpn", 300L);
        opened.put("com.c.vpn", 200L);
        assertEquals(Arrays.asList("com.b.vpn", "com.c.vpn", "com.a.vpn"),
                VpnOff.order(found, pkg -> false, pkg -> opened.getOrDefault(pkg, 0L)));
    }

    @Test
    public void duplicatesAndBlanksAreDropped() {
        List<String> found = Arrays.asList("com.a.vpn", null, "", "com.a.vpn", "com.b.vpn", "com.b.vpn");
        assertEquals(Arrays.asList("com.a.vpn", "com.b.vpn"),
                VpnOff.order(found, pkg -> false, pkg -> 0L));
    }

    @Test
    public void userInstalledAppsStayAheadOfASystemStubEvenWhenTheStubIsNewer() {
        List<String> found = Arrays.asList("com.vendor.vpn.stub", "com.a.vpn", "com.b.vpn");
        Map<String, Long> opened = new HashMap<>();
        opened.put("com.vendor.vpn.stub", 900L);
        opened.put("com.a.vpn", 100L);
        opened.put("com.b.vpn", 200L);
        assertEquals(Arrays.asList("com.b.vpn", "com.a.vpn", "com.vendor.vpn.stub"),
                VpnOff.order(found, pkg -> pkg.startsWith("com.vendor"), pkg -> opened.getOrDefault(pkg, 0L)));
    }

    @Test
    public void tiesKeepDiscoveryOrderAndMissingInputsAreEmpty() {
        assertEquals(Arrays.asList("com.a.vpn", "com.b.vpn"),
                VpnOff.order(Arrays.asList("com.a.vpn", "com.b.vpn"), pkg -> false, null));
        assertTrue(VpnOff.order(null, pkg -> false, pkg -> 0L).isEmpty());
        assertTrue(VpnOff.order(Collections.emptyList(), pkg -> false, pkg -> 0L).isEmpty());
    }
}
