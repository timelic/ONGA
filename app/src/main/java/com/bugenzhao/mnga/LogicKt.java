package com.bugenzhao.mnga;

public final class LogicKt {
    private LogicKt() {}

    public interface Callback {
        void run(byte[] data, String error);
    }

    public static native byte[] rustCall(byte[] data);
    public static native void rustCallAsync(byte[] data, Callback callback);
}
