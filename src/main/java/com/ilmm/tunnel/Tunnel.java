package com.ilmm.tunnel;

public class Tunnel {
    static final byte NEW_CONN = 1;
    static final byte TCP_DATA = 2;
    static final byte TCP_CLOSE = 3;
    static final byte PING = 4;
    static final byte PONG = 5;

    public static void main(String[] a) {
        ArgParser args = new ArgParser(a);
    }

    public static void sleep(int i) {
        try {
            Thread.sleep(i);
        } catch (InterruptedException ignored) {}
    }

    public static void log(String s) {
        System.out.println(s);
    }

    public static String mapType(byte type) {
        return switch (type) {
            case NEW_CONN -> "NEW_CONN";
            case TCP_DATA -> "TCP_DATA";
            case TCP_CLOSE -> "TCP_CLOSE";
            case PING -> "PING";
            case PONG -> "PONG";
            default -> "UNKNOWN";
        };
    }
}