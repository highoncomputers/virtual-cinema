package com.buddyapps.virtualcinema;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.os.Build;

/**
 * Tiny wrapper to keep the toggle-code simple where an unused import would be flagged.
 */
final class Network {
    private Network() {}

    static String type(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return "none";
            if (Build.VERSION.SDK_INT >= 23) {
                NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
                if (nc == null) return "none";
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "wifi";
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return "mobile data";
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "ethernet";
                return "other";
            }
            NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni == null ? "none" : ni.getTypeName();
        } catch (Exception e) {
            return "unknown";
        }
    }
}
