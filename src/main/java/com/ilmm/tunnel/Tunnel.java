package com.ilmm.tunnel;

import java.util.Date;

public class Tunnel {
    static final byte NEW_CONN = 1;
    static final byte TCP_DATA = 2;
    static final byte TCP_CLOSE = 3;
    static final byte PING = 4;
    static final byte PONG = 5;
    static final byte UDP_DATA = 6;
    static final byte UDP_CLOSE = 7;

    static final byte AUTH = 16;

    static final byte[] EMPTY_PACKET = new byte[0];

    public static void main(String[] a) {
        ArgParser args = new ArgParser(a);

        String type = args.getFlag("type"); // client or server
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
            case UDP_DATA -> "UDP_DATA";
            case UDP_CLOSE -> "UDP_CLOSE";
            case AUTH -> "AUTH";
            default -> "UNKNOWN(" + type + ")";
        };
    }

    public static EventTarget defaultEventTarget() {
        EventTarget target = new EventTarget();
        target.subscribe(event -> {
            String l = null;
            if (event instanceof TunnelEvent.LogMessage e) {
                l = e.message();
            }
            if (event instanceof TunnelEvent.TunnelConnected e) {
                l = "Tunnel connected: " + e.remoteAddress();
            }
            if (event instanceof TunnelEvent.TunnelDisconnected e) {
                l = "Tunnel disconnected: " + e.reason();
            }
            if (event instanceof TunnelEvent.ClientAuthenticated e) {
                l = e.nonceHex();
            }
            if (event instanceof TunnelEvent.AuthFailed e) {
                l = "Auth FAILED: " + e.reason();
            }
            if (event instanceof TunnelEvent.ConnectionOpened e) {
                l = e.proto() + " #" + e.id() + " opened";
            }
            if (event instanceof TunnelEvent.ConnectionClosed e) {
                l = e.proto() + " #" + e.id() + " closed";
            }
            if (event instanceof TunnelEvent.PacketSent e) {
                l = "-> " + mapType(e.type())
                        + " id=" + e.id() + " payload=" + e.payloadBytes() + "B wire=" + e.tunnelBytes() + "B";
            }
            if (event instanceof TunnelEvent.PacketReceived e) {
                l = "<- " + mapType(e.type())
                        + " id=" + e.id() + " payload=" + e.payloadBytes() + "B wire=" + e.tunnelBytes() + "B";
            }
            if (event instanceof TunnelEvent.BandwidthTick e) {
                l = "BW recv " + formatBytes(e.tunnelBPSIn()) + "/s sent " + formatBytes(e.tunnelBPSOut()) + "/s  conns=" + e.conns().size();
            }
            if (event instanceof TunnelEvent.PingUpdated e) {
                l = "Ping RTT=" + e.rttMs() + "ms";
            }
            if (event instanceof TunnelEvent.Error e) {
                l = "ERROR [" + e.context() + "] " + e.message();
            }

            if (l != null) System.out.println("[" + new Date() + "] " + l);
        });
        return target;
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + "B";
        if (bytes < 1024 * 1024) return String.format("%.1fKB", bytes / 1024.0);
        return String.format("%.2fMB", bytes / (1024.0 * 1024));
    }
}