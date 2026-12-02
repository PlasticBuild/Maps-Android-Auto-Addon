package org.ungoogled.addon.androidauto;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;

/** Authenticate the caller's UID and signing certificate before handing it navigation data. */
final class HostPolicy {
    private static final String ANDROID_AUTO = "com.google.android.projection.gearhead";
    private static final String TRUSTED_HOSTS = "maps.androidauto.addon.TRUSTED_HOSTS";
    // SHA-256 fingerprints from AndroidX Car App Library's hosts_allowlist_sample.
    private static final String[] HOST_CERTIFICATES = {
        "fdb00c43dbde8b51cb312aa81d3b5fa17713adb94b28f598d77f8eb89daceedf",
        "70811a3eacfd2e83e18da9bfede52df16ce91f2e69a44d21f18ab66991130771",
        "1975b2f17177bc89a5dff31f9e64a6cae281a53dc1d1d59b1d147fe1c82afa00"
    };

    private HostPolicy() {}

    static boolean permits(String host, int callerUid, Context context) {
        if (host == null || callerUid < 0) return false;
        PackageManager packages = context.getPackageManager();
        String[] ownedPackages = packages.getPackagesForUid(callerUid);
        if (ownedPackages == null) return false;
        for (String ownedPackage : ownedPackages) {
            if (host.equals(ownedPackage)) return trustedCertificate(host, context, packages);
        }
        return false;
    }

    private static boolean trustedCertificate(String host, Context context, PackageManager packages) {
        if (ANDROID_AUTO.equals(host)) {
            for (String certificate : HOST_CERTIFICATES) {
                if (matches(host, certificate, packages)) return true;
            }
            return false;
        }
        try {
            Bundle metadata = packages.getApplicationInfo(context.getPackageName(), PackageManager.GET_META_DATA).metaData;
            if (metadata == null) return false;
            for (String entry : metadata.getString(TRUSTED_HOSTS, "").split(",")) {
                int separator = entry.indexOf('=');
                if (separator <= 0 || !entry.substring(0, separator).equals(host)) continue;
                if (matches(host, entry.substring(separator + 1), packages)) return true;
            }
        } catch (PackageManager.NameNotFoundException missing) {
            return false;
        }
        return false;
    }

    private static boolean matches(String host, String hex, PackageManager packages) {
        byte[] digest = new byte[32];
        if (hex.length() != digest.length * 2) return false;
        for (int i = 0; i < digest.length; i++) {
            int high = Character.digit(hex.charAt(i * 2), 16);
            int low = Character.digit(hex.charAt(i * 2 + 1), 16);
            if (high < 0 || low < 0) return false;
            digest[i] = (byte) ((high << 4) | low);
        }
        return packages.hasSigningCertificate(host, digest, PackageManager.CERT_INPUT_SHA256);
    }
}
