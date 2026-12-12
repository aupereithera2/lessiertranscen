package net.minecraft.alice.exception;

import net.minecraft.alice.util.DebugUtil;

public class ShouldNotReachHere extends IllegalStateException {
    public ShouldNotReachHere() {
        super("ShouldNotReachHere: ".concat(DebugUtil.getCaller().toString()));
    }
}
