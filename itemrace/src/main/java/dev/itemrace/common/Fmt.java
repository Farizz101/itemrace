package dev.itemrace.common;

public final class Fmt {
    private Fmt() {}

    /** 05:33.8 */
    public static String ms(long ms) {
        long t = Math.max(0, ms) / 100;
        return String.format("%02d:%02d.%d", t / 600, (t / 10) % 60, t % 10);
    }

    /** 19:44 */
    public static String clock(long ticks) {
        long s = Math.max(0, ticks) / 20;
        return String.format("%d:%02d", s / 60, s % 60);
    }
}
