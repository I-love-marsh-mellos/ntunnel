
package com.ilmm.tunnel;

import java.util.Map;

sealed public interface TunnelEvent permits TunnelEvent.LogMessage, TunnelEvent.ExtraLogMessage, TunnelEvent.TunnelConnected,
        TunnelEvent.TunnelDisconnected, TunnelEvent.ClientAuthenticated, TunnelEvent.AuthFailed,
        TunnelEvent.ConnectionOpened, TunnelEvent.ConnectionClosed, TunnelEvent.PacketSent,
        TunnelEvent.PacketReceived, TunnelEvent.BandwidthTick, TunnelEvent.PingUpdated, TunnelEvent.RouteInfoUpdated, TunnelEvent.Error {

    record LogMessage(String message) implements TunnelEvent {}
    record ExtraLogMessage(String message) implements TunnelEvent {}
    record TunnelConnected(String remoteAddress) implements TunnelEvent {}
    record TunnelDisconnected(String reason) implements TunnelEvent {}
    record ClientAuthenticated(String nonceHex) implements TunnelEvent {}
    record AuthFailed(String reason) implements TunnelEvent {}
    record ConnectionOpened(int id, Protocol proto, String address) implements TunnelEvent {}
    record ConnectionClosed(int id, Protocol proto) implements TunnelEvent {}
    record PacketSent(byte type, int id, int payloadBytes, int tunnelBytes) implements TunnelEvent {}
    record PacketReceived(byte type, int id, int payloadBytes, int tunnelBytes) implements TunnelEvent {}
    record BandwidthTick(long tunnelBPSIn, long tunnelBPSOut, Map<Integer, ConnStats> conns, long deltaTime) implements TunnelEvent { }
    record PingUpdated(long rttMs) implements TunnelEvent {}
    record RouteInfoUpdated(RouteInfo local, RouteInfo remote) implements TunnelEvent {}
    record Error(String context, String message) implements TunnelEvent {}
    enum Protocol { TCP, UDP }
}