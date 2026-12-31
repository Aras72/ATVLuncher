package com.gathin.tvhome;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

/**
 * Where the "Turn VPN off" menu row goes. Android has no API with which one app can disconnect another app's
 * VpnService, so the launcher opens the VPN app itself (the configured {@code vpn_app} first, then any
 * installed launchable VPN app it finds): that screen carries the disconnect switch. Only when no VPN app can
 * be opened does the row fall back to the system VPN settings, then the settings fallback the rest of the
 * launcher uses. Kept free of Android types so the JVM tests can prove the choice.
 */
final class VpnOff {
    private VpnOff() {
    }

    static final int SETTINGS = 0, APP = 1, FALLBACK = 2;

    /** Well-known VPN apps checked by package name when the service query finds none. */
    private static final List<String> KNOWN_VPN_PACKAGES = Collections.unmodifiableList(Arrays.asList(
            "com.v2ray.ang", "app.hiddify.com", "moe.nb4a", "io.nekohasekai.sfa", "com.github.kr328.clash",
            "com.wireguard.android", "net.openvpn.openvpn", "org.outline.android.client", "ch.protonvpn.android",
            "de.blinkt.openvpn", "com.tailscale.ipn", "com.nordvpn.android"));

    /**
     * @param settingsHandled the TV has a real Settings screen answering {@code Settings.ACTION_VPN_SETTINGS}
     * @param appLaunchable   a VPN app can be opened (configured {@code vpn_app}, or one found installed)
     */
    static int target(boolean settingsHandled, boolean appLaunchable) {
        if (appLaunchable) return APP;
        return settingsHandled ? SETTINGS : FALLBACK;
    }

    /** Package names of common VPN clients, used as a last scan when the VpnService query finds nothing. */
    static List<String> knownVpnPackages() {
        return KNOWN_VPN_PACKAGES;
    }

    /**
     * Picks the VPN app to open among the launchable ones found on the device: a user-installed app beats a
     * system stub, and ties keep the order they were found in.
     */
    static String choose(List<String> candidates, Predicate<String> isSystem) {
        if (candidates == null || candidates.isEmpty()) return null;
        for (String pkg : candidates) {
            if (pkg != null && !pkg.isEmpty() && !isSystem.test(pkg)) return pkg;
        }
        for (String pkg : candidates) {
            if (pkg != null && !pkg.isEmpty()) return pkg;
        }
        return null;
    }
}
