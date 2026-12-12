package net.minecraft.lessiertranscen;


public final class ShouldNotReachHere extends IllegalStateException {
    private static final long serialVersionUID = -6152449888539964563L;

    public ShouldNotReachHere() {
        super("ShouldNotReachHere: ".concat(DebugUtil.getCaller().toString()));
    }
}
