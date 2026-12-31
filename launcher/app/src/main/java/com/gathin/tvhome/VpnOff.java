package com.gathin.tvhome;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

/**
 * Where the "Turn VPN off" menu goes. Android has no API with which one app can disconnect another app's
 * VpnService, so the launcher opens the VPN app itself (the configured {@code vpn_app} first, then the VPN apps
 * installed on the TV): that screen carries the disconnect switch. Android also does not tell a normal app which
 * VPN app owns the active VPN network, so when several VPN apps are installed the menu lists them with the one
 * opened most recently first. Only when no VPN app can be opened does it fall back to the system VPN settings,
 * then the settings fallback the rest of the launcher uses. Kept free of Android types so the JVM tests can
 * prove the choice.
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
     * The VPN apps in the order the menu offers them: nulls and duplicates dropped, user-installed apps ahead of
     * system stubs, and within each group the most recently opened app first. Ties keep the order they were found
     * in, so an app never opened stays where discovery put it. {@code lastOpened} gives milliseconds since the
     * epoch (0 when never), as LastOpened.get does.
     */
    static List<String> order(List<String> candidates, Predicate<String> isSystem,
                              ToLongFunction<String> lastOpened) {
        List<String> user = new ArrayList<>();
        List<String> system = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (candidates != null) {
            for (String pkg : candidates) {
                if (pkg == null || pkg.isEmpty() || !seen.add(pkg)) continue;
                if (isSystem != null && isSystem.test(pkg)) system.add(pkg);
                else user.add(pkg);
            }
        }
        Comparator<String> recentFirst = (a, b) -> Long.compare(
                lastOpened == null ? 0L : lastOpened.applyAsLong(b),
                lastOpened == null ? 0L : lastOpened.applyAsLong(a));
        // List.sort is stable: equal timestamps (including both 0) keep discovery order.
        user.sort(recentFirst);
        system.sort(recentFirst);
        List<String> ordered = new ArrayList<>(user.size() + system.size());
        ordered.addAll(user);
        ordered.addAll(system);
        return ordered;
    }

    /**
     * Picks the one VPN app to open when the menu has a single row: a user-installed app beats a system stub,
     * and ties keep the order they were found in.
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
