package com.android.keyguard;

/** Compile-only stub for KeyguardSelectorView's package-private/private interface. */
public interface KeyguardSecurityCallback {
    void dismiss(boolean securityVerified);
    void userActivity(long timeout);
    void reportSuccessfulUnlockAttempt();
    void reportFailedUnlockAttempt();
}
