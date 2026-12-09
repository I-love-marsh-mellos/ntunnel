package com.ilmm.tunnel;

import java.net.DatagramSocket;
import java.net.InetAddress;

public class UdpSession {
    DatagramSocket socket;
    final InetAddress address;
    final int port;
    volatile long lastSeen;
    final String key;

    UdpSession(InetAddress address, int port, String key) {
        this.address = address;
        this.port = port;
        this.lastSeen = System.currentTimeMillis();
        this.key = key;
    }
}