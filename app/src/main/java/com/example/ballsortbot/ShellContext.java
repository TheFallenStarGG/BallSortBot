package com.example.ballsortbot;

import android.content.AttributionSource;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Process;

/**
 * Context handed to the hidden DisplayManager inside the Shizuku (shell uid) process.
 * Android checks that the package name we pass matches the calling uid, so everything that can
 * report a package name reports "com.android.shell". getOpPackageName() is a hidden API, so this is
 * Java: it can declare the method without @Override and it still overrides at runtime.
 */
public class ShellContext extends ContextWrapper {
    private static final String SHELL = "com.android.shell";

    public ShellContext(Context base) {
        super(base);
    }

    @Override
    public String getPackageName() {
        return SHELL;
    }

    public String getOpPackageName() {
        return SHELL;
    }

    @Override
    public String getAttributionTag() {
        return null;
    }

    @Override
    public Context getApplicationContext() {
        return this;
    }

    @Override
    public AttributionSource getAttributionSource() {
        return new AttributionSource.Builder(Process.myUid()).setPackageName(SHELL).build();
    }
}
