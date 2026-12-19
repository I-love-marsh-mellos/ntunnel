package com.ilmm.tunnel;

public abstract class TunnelDataChannel implements AutoCloseable {
    private TunnelPacketListener receiveListener;
    private TunnelPacketListener sendListener;

    public void sendPacket(byte type, int id, byte[] data) {
        if (sendListener != null) {
            try {
                sendListener.packet(type, id, data);
            } catch (Exception ignored) {}
        }
    }

    synchronized public void receivePacket(byte type, int id, byte[] data) {
        if (receiveListener != null) {
            try {
                receiveListener.packet(type, id, data);
            } catch (Exception ignored) {}
        }
    }

    synchronized public void onSendPacket(TunnelPacketListener listener) {
        this.sendListener = listener;
    }

    public void onReceivePacket(TunnelPacketListener listener) {
        this.receiveListener = listener;
    }

    public void setTarget(EventTarget target) {

    }

    public void setMetrics(Metrics metrics) {

    }

    public void setListener(TunnelConnectionListener tunnelConnectionListener) {

    }

    @Override
    public void close() {

    }
}