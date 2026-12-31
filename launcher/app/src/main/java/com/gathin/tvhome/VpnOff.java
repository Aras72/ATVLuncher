package com.gathin.tvhome;

/**
 * Where the "Turn VPN off" menu row goes. Android has no API with which one app can disconnect another app's
 * VpnService, so the launcher opens the screen that can: the system VPN settings (the active VPN's Disconnect
 * button), else the configured VPN app ({@code vpn_app}, which has its own switch), else the settings fallback
 * the rest of the launcher uses. Kept free of Android types so the JVM tests can prove the choice.
 */
final class VpnOff {
    private VpnOff() {
    }

    static final int SETTINGS = 0, APP = 1, FALLBACK = 2;

    /**
     * @param settingsHandled the TV has a real Settings screen answering {@code Settings.ACTION_VPN_SETTINGS}
     * @param appConfigured   {@code vpn_app} is set and its app is installed
     */
    static int target(boolean settingsHandled, boolean appConfigured) {
        if (settingsHandled) return SETTINGS;
        return appConfigured ? APP : FALLBACK;
    }
}
