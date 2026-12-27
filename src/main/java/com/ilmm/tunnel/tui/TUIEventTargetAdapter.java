package com.ilmm.tunnel.tui;

import com.googlecode.lanterna.TextColor;
import com.ilmm.tunnel.ConnStats;
import com.ilmm.tunnel.EventTarget;
import com.ilmm.tunnel.TunnelEvent;

import java.util.HashMap;
import java.util.Map;

public class TUIEventTargetAdapter {
    Map<Integer, ConnectionMetric> metricMap = new HashMap<>();

    public TUIEventTargetAdapter(EventTarget target, TunnelTelemetry telemetry) {
        target.subscribe(event -> {
            if (event instanceof TunnelEvent.PacketSent e) {

            }
            if (event instanceof TunnelEvent.PacketReceived e) {

            }
            if (event instanceof TunnelEvent.ConnectionOpened e) {
                ConnectionMetric metric = new ConnectionMetric(e.proto(), e.address(), 0, 0, 0);
                metricMap.put(e.id(), metric);
                telemetry.connections.add(metric);
            }
            if (event instanceof TunnelEvent.ConnectionClosed e) {
                telemetry.connections.remove(metricMap.remove(e.id()));
            }
            if (event instanceof TunnelEvent.BandwidthTick e) {
                telemetry.totalBpsIn = e.tunnelBPSIn();
                telemetry.totalBpsOut = e.tunnelBPSOut();
                TunnelTelemetry.pushHistory(telemetry.rxSeries, telemetry.totalBpsIn);
                TunnelTelemetry.pushHistory(telemetry.txSeries, telemetry.totalBpsOut);
                int deltaS = (int) (e.deltaTime() / 1000);
                for (Map.Entry<Integer, ConnStats> entry : e.conns().entrySet()) {
                    ConnStats stats = entry.getValue();
                    ConnectionMetric metric = metricMap.get(entry.getKey());
                    metric.pushSample(stats.bpsIn(), stats.bpsOut());
                    metric.ageSeconds += deltaS;
                }
            }
            if (event instanceof TunnelEvent.PingUpdated e) {
                long rttMs = e.rttMs();
                telemetry.pingMs = rttMs;
                TunnelTelemetry.pushHistory(telemetry.pingSeries, rttMs);
                telemetry.status = Status.CONNECTED;
            }
            if (event instanceof TunnelEvent.TunnelConnected e) {
                telemetry.status = Status.CONNECTED;
            }
            if (event instanceof TunnelEvent.TunnelDisconnected e) {
                telemetry.status = Status.DISCONNECTED;
                telemetry.localInfo = null;
                telemetry.peerInfo = null;
            }
            if (event instanceof TunnelEvent.AuthFailed e) {
                telemetry.status.label = e.reason();
                telemetry.status.color = TextColor.ANSI.YELLOW;
            }
            if (event instanceof TunnelEvent.RouteInfoUpdated e) {
                telemetry.localInfo = e.local();
                telemetry.peerInfo = e.peer();
            }
            if (event instanceof TunnelEvent.Error e) {

            }
        });
    }
}