package net.minecraft.alice.exception;

import net.minecraft.alice.util.DebugUtil;

public final class ShouldNotReachHere extends IllegalStateException {
    private static final long serialVersionUID = -6152449888539964563L;

    public ShouldNotReachHere() {
        super("ShouldNotReachHere: ".concat(DebugUtil.getCaller().toString()));
    }
}
