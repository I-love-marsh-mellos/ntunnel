package com.ilmm.tunnel.tui;

import com.googlecode.lanterna.TextColor;
import com.ilmm.tunnel.ConnStats;
import com.ilmm.tunnel.EventTarget;
import com.ilmm.tunnel.TunnelEvent;

import java.util.HashMap;
import java.util.Map;

public class TUIEventTargetAdapter {
    Map<Integer, String> remoteAddress = new HashMap<>();
    Map<Integer, TunnelEvent.Protocol> protocols = new HashMap<>();
    Map<Integer, Long> openedAt = new HashMap<>();

    public TUIEventTargetAdapter(EventTarget target, TunnelTelemetry telemetry) {
        target.subscribe(event -> {
            if (event instanceof TunnelEvent.PacketSent e) {

            }
            if (event instanceof TunnelEvent.PacketReceived e) {

            }
            if (event instanceof TunnelEvent.ConnectionOpened e) {
                remoteAddress.put(e.id(), e.address());
                protocols.put(e.id(), e.proto());
                openedAt.put(e.id(), System.currentTimeMillis());
            }
            if (event instanceof TunnelEvent.ConnectionClosed e) {
                remoteAddress.remove(e.id());
                protocols.remove(e.id());
                openedAt.remove(e.id());
            }
            if (event instanceof TunnelEvent.BandwidthTick e) {
                telemetry.connections.clear();
                for (Map.Entry<Integer, ConnStats> entry : e.conns().entrySet()) {
                    int id = entry.getKey();
                    if (id == -1) continue;
                    ConnStats stats = entry.getValue();
                    telemetry.connections.add(new ConnectionMetric(
                            protocols.getOrDefault(id, TunnelEvent.Protocol.TCP),
                            remoteAddress.getOrDefault(id, "Unknown"),
                            (System.currentTimeMillis() - openedAt.getOrDefault(id, 0L)) / 1000,
                            stats.bpsIn(),
                            stats.bpsOut()
                    ));
                }
            }
            if (event instanceof TunnelEvent.PingUpdated e) {
                telemetry.pingMs = e.rttMs();
            }
            if (event instanceof TunnelEvent.TunnelConnected e) {
                telemetry.status = Status.CONNECTED;
            }
            if (event instanceof TunnelEvent.TunnelDisconnected e) {
                telemetry.status = Status.DISCONNECTED;
            }
            if (event instanceof TunnelEvent.AuthFailed e) {
                telemetry.status.label = e.reason();
                telemetry.status.color = TextColor.ANSI.YELLOW;
            }
            if (event instanceof TunnelEvent.Error e) {
                telemetry.status = Status.DISCONNECTED;
            }
        });
    }
}