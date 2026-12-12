package com.udfps.anim;

/**
 * Plain status class with zero Xposed API dependencies so the app process can load it safely.
 */
public final class ModuleStatus {
    private ModuleStatus() {}

    public static boolean isModuleActive() {
        return false;
    }
}
