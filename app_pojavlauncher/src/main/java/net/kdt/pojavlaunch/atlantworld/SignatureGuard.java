package net.kdt.pojavlaunch.atlantworld;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;
import android.util.Log;

import net.kdt.pojavlaunch.BuildConfig;

import java.security.MessageDigest;

/**
 * Tamper check: the official builds are all signed with the same key, so a copy that was modified
 * and re-signed with a different key (the usual way ad-injected or malicious repacks are made)
 * has a different signing certificate. We compare the running app's certificate to the known one
 * and refuse to continue if it was replaced. This is not DRM and cannot stop a rebuild from the
 * open source with the same key; it stops silent repacks signed by someone else.
 */
public final class SignatureGuard {
    private static final String TAG = "AWSignatureGuard";
    /** SHA-256 of the AtlantWorld Mobile signing certificate (androiddebugkey in the repo). */
    private static final String EXPECTED =
            "d0d0886a0d7e3486e6627f9b8011027fe3c6b0fb09424530b6d7be14f8c2cc33";

    private SignatureGuard() {}

    /** @return true when the signature matches or cannot be read (never block on a read error). */
    public static boolean verify(Context context) {
        // Local developer builds (no CI build number) are not signature-pinned.
        if (BuildConfig.AW_BUILD <= 0) return true;
        try {
            for (Signature sig : signatures(context)) {
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                byte[] hash = md.digest(sig.toByteArray());
                StringBuilder hex = new StringBuilder(hash.length * 2);
                for (byte b : hash) hex.append(String.format("%02x", b));
                if (EXPECTED.equalsIgnoreCase(hex.toString())) return true;
            }
            Log.e(TAG, "Signature does not match the official AtlantWorld Mobile certificate");
            return false;
        } catch (Exception e) {
            Log.w(TAG, "Could not read signature, not blocking", e);
            return true;
        }
    }

    private static Signature[] signatures(Context context) throws PackageManager.NameNotFoundException {
        PackageManager pm = context.getPackageManager();
        String pkg = context.getPackageName();
        if (Build.VERSION.SDK_INT >= 28) {
            PackageInfo info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
            SigningInfo signing = info.signingInfo;
            return signing.hasMultipleSigners()
                    ? signing.getApkContentsSigners()
                    : signing.getSigningCertificateHistory();
        }
        //noinspection deprecation
        return pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures;
    }
}
