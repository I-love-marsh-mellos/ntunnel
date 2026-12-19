package com.ilmm.tunnel;

public interface TunnelPacketListener {
    void packet(byte type, int id, byte[] data) throws Exception;
}