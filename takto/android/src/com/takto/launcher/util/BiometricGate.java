package com.takto.launcher.util;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import java.util.HashMap;
import java.util.Map;

/**
 * BiometricGate: Framework-only biometric/PIN gate (no AndroidX).
 * Uses BiometricPrompt on API 28+ and KeyguardManager fallback on API 26-27.
 */
public final class BiometricGate {

    public static final int REQUEST_CODE_KEYGUARD = 4301;
    private static final long UNLOCK_TTL_MS = 30_000L;
    private static final Map<String, Long> recentUnlocks = new HashMap<>();
    private static Runnable pendingKeyguardSuccess;

    public interface GateCallback {
        void onUnlocked();
        void onFailed();
    }

    private BiometricGate() {}

    public static boolean isLocked(Context ctx, String pkg, String category) {
        if (ctx == null) return false;
        boolean flag = (pkg != null && TaktoPrefs.isPackageLocked(ctx, pkg))
                || (category != null && TaktoPrefs.isCategoryLocked(ctx, category));
        if (!flag) return false;
        String key = pkg != null ? pkg : ("cat:" + category);
        Long ts = recentUnlocks.get(key);
        return ts == null || (System.currentTimeMillis() - ts) > UNLOCK_TTL_MS;
    }

    public static void markUnlocked(String key) {
        if (key != null) {
            recentUnlocks.put(key, System.currentTimeMillis());
        }
    }

    public static void clearSessionUnlocks() {
        recentUnlocks.clear();
    }

    public static void authenticate(final Activity activity, final String key, String title, final GateCallback cb) {
        if (activity == null) {
            if (cb != null) cb.onFailed();
            return;
        }
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                BiometricPrompt.Builder builder = new BiometricPrompt.Builder(activity)
                        .setTitle(title != null ? title : "Unlock App")
                        .setSubtitle("Authenticate to continue");
                if (Build.VERSION.SDK_INT >= 30) {
                    builder.setAllowedAuthenticators(
                            BiometricManager.Authenticators.BIOMETRIC_WEAK
                                    | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
                } else {
                    builder.setNegativeButton("Cancel", activity.getMainExecutor(), new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface dialog, int which) {
                            if (cb != null) cb.onFailed();
                        }
                    });
                }
                BiometricPrompt prompt = builder.build();
                prompt.authenticate(new CancellationSignal(), activity.getMainExecutor(),
                        new BiometricPrompt.AuthenticationCallback() {
                            @Override
                            public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                                markUnlocked(key);
                                if (cb != null) cb.onUnlocked();
                            }

                            @Override
                            public void onAuthenticationError(int errorCode, CharSequence errString) {
                                if (cb != null) cb.onFailed();
                            }
                        });
                return;
            } catch (Exception ignored) {
            }
        }

        // API 26-27 or fallback: KeyguardManager credential prompt
        KeyguardManager km = (KeyguardManager) activity.getSystemService(Context.KEYGUARD_SERVICE);
        if (km != null && km.isKeyguardSecure()) {
            Intent intent = km.createConfirmDeviceCredentialIntent(title != null ? title : "Unlock", "Confirm device PIN or pattern");
            if (intent != null) {
                pendingKeyguardSuccess = new Runnable() {
                    @Override
                    public void run() {
                        markUnlocked(key);
                        if (cb != null) cb.onUnlocked();
                    }
                };
                activity.startActivityForResult(intent, REQUEST_CODE_KEYGUARD);
                return;
            }
        }
        // No device lock configured: allow
        markUnlocked(key);
        if (cb != null) cb.onUnlocked();
    }

    public static void handleKeyguardResult(int resultCode) {
        Runnable r = pendingKeyguardSuccess;
        pendingKeyguardSuccess = null;
        if (resultCode == Activity.RESULT_OK && r != null) {
            r.run();
        }
    }
}
