package com.ilmm.tunnel;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

public class RouteInfo {
    public String hostname;
    public String targetIpAndPort;

    private RouteInfo() {}

    public RouteInfo(String hostname, String targetIpAndPort) {
        this.hostname = hostname;
        this.targetIpAndPort = targetIpAndPort;
    }

    public byte[] toBytes() {
        byte[] hostBytes = hostname.getBytes(StandardCharsets.UTF_8);
        byte[] targetBytes = targetIpAndPort.getBytes(StandardCharsets.UTF_8);

        ByteBuffer buffer = ByteBuffer.allocate(4 + hostBytes.length + 4 + targetBytes.length);

        buffer.putInt(hostBytes.length);
        buffer.put(hostBytes);

        buffer.putInt(targetBytes.length);
        buffer.put(targetBytes);

        return buffer.array();
    }

    public static byte[] toBytes(String hostname, String targetIpAndPort) {
        byte[] hostBytes = hostname.getBytes(StandardCharsets.UTF_8);
        byte[] targetBytes = targetIpAndPort.getBytes(StandardCharsets.UTF_8);

        ByteBuffer buffer = ByteBuffer.allocate(4 + hostBytes.length + 4 + targetBytes.length);

        buffer.putInt(hostBytes.length);
        buffer.put(hostBytes);

        buffer.putInt(targetBytes.length);
        buffer.put(targetBytes);

        return buffer.array();
    }

    public static RouteInfo fromBytes(byte[] b) {
        ByteBuffer buffer = ByteBuffer.wrap(b);
        RouteInfo info = new RouteInfo();

        int hostLen = buffer.getInt();
        byte[] hostBytes = new byte[hostLen];
        buffer.get(hostBytes);
        info.hostname = new String(hostBytes, StandardCharsets.UTF_8);

        int targetLen = buffer.getInt();
        byte[] targetBytes = new byte[targetLen];
        buffer.get(targetBytes);
        info.targetIpAndPort = new String(targetBytes, StandardCharsets.UTF_8);

        return info;
    }
}