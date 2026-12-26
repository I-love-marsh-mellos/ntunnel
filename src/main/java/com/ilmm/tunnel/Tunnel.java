package com.ilmm.tunnel;

import com.ilmm.tunnel.tui.SetupHelper;
import com.ilmm.tunnel.tui.TUI;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.concurrent.TimeUnit;

public class Tunnel {
    static final byte NEW_TCP = 1;
    static final byte TCP_DATA = 2;
    static final byte TCP_CLOSE = 3;
    static final byte PING = 4;
    static final byte PONG = 5;
    static final byte NEW_UDP = 6;
    static final byte UDP_DATA = 7;
    static final byte UDP_CLOSE = 8;

    static final byte AUTH = 16;
    static final byte AUTH_OK = 17;
    static final byte AUTH_FAIL = 18;

    static final byte ROUTE_INFO = 19;

    static final byte[] EMPTY_PACKET = new byte[0];

    public static void main(String[] a) throws Exception {
        ArgParser args = new ArgParser(a);

        if (args.hasFlag("setup") || args.getPositionalArgs().contains("setup")) {
            SetupHelper.init();
            return;
        }

        String mode = args.getFlag("mode");
        String type = args.getFlag("type", "tcp");
        String tunnel = args.getFlag("tunnel", "reverse").toLowerCase();

        if (mode == null) {
            System.out.println("""                
                    --type={tcp|udp|tcp+udp}          protocol type (default: tcp)
                    --mode={server|client}            node role
                    --tunnel={reverse|normal}         tunnel direction (default: reverse)
                    --key=encryption_key              optional shared encryption key
    
                    Reverse tunnel (server exposes port, client provides local service):
                      Server:
                        --comm=<bind_ip>:<bind_port>      tunnel control channel
                        --forward=<bind_ip>:<bind_port>   port exposed to incoming connections
                      Client:
                        --host=<host_ip>:<host_port>      tunnel server address
                        --local=<target_ip>:<target_port> local service to reach
    
                    Normal tunnel (client exposes local port, server reaches target service):
                      Server:
                        --comm=<bind_ip>:<bind_port>      tunnel control channel
                        --local=<target_ip>:<target_port> target service to connect to
                      Client:
                        --host=<host_ip>:<host_port>      tunnel server address
                        --forward=<bind_ip>:<bind_port>   local port to listen on and forward
                        
                    Setup
                      --setup                             run the setup helper
                    """);
            return;
        }

        if (!tunnel.equals("reverse") && !tunnel.equals("normal")) {
            System.err.println("Unknown tunnel mode '" + tunnel + "' (expected 'reverse' or 'normal')");
            return;
        }

        EventTarget target = new EventTarget();
        if (args.hasFlag("tui")) {
            TUI.init(target, mode);
        } else {
            // Default subscriber: structured stdout logging
            target.subscribe(event -> {
                String l = null;

                if (event instanceof TunnelEvent.PacketSent e) {
                    l = "-> " + mapType(e.type())
                            + " id=" + e.id() + " payload=" + e.payloadBytes() + "B wire=" + e.tunnelBytes() + "B";
                }
                if (event instanceof TunnelEvent.PacketReceived e) {
                    l = "<- " + mapType(e.type())
                            + " id=" + e.id() + " payload=" + e.payloadBytes() + "B wire=" + e.tunnelBytes() + "B";
                }
                if (event instanceof TunnelEvent.BandwidthTick e) {
                    l = "BW recv " + formatBytes(e.tunnelBPSIn())
                            + "/s sent " + formatBytes(e.tunnelBPSOut()) + "/s  conns=" + e.conns().size();
                }
                if (event instanceof TunnelEvent.PingUpdated e) {
                    l = "Ping RTT=" + e.rttMs() + "ms";
                }
                if (event instanceof TunnelEvent.Error e) {
                    l = "ERROR [" + e.context() + "] " + e.message();
                }
                if (event instanceof TunnelEvent.RouteInfoUpdated e) {
                    l = "Peer info: " + e.peer().hostname + " : " + e.peer().targetIpAndPort;
                }

                if (event instanceof TunnelEvent.ExtraLogMessage) return;

                if (l != null) {
                    System.out.println("[" + new Date() + "] " + l);
                } else {
                    System.out.println(event.getClass());
                }
            });
        }

        String key = args.getFlag("key");
        Crypto crypto = (key != null) ? new Crypto(key) : null;

        if (mode.equalsIgnoreCase("server")) {
            if (!args.hasFlag("comm")) {
                System.err.println("server requires --comm");
                return;
            }
            InetSocketAddress commAdr = parseAddress(args.getFlag("comm"), true);

            if (tunnel.equals("reverse")) {
                if (!args.hasFlag("forward")) {
                    System.err.println("reverse server requires --forward");
                    return;
                }
                InetSocketAddress forwardAdr = parseAddress(args.getFlag("forward"), true);

                // Reverse: Server binds forwardAdr and asks Client to connect to its local service
                Server server = new Server(new ServerTunnelConnection(commAdr, crypto), forwardAdr, target);
                if (type.contains("tcp")) server.startTcp();
                if (type.contains("udp")) server.startUdp();
            } else {
                if (!args.hasFlag("local")) {
                    System.err.println("normal server requires --local");
                    return;
                }
                InetSocketAddress localAdr = parseAddress(args.getFlag("local"), false);

                // Normal: Server connects out to localAdr using ClientTunnelConnection semantics
                Server server = new Server(new ClientTunnelConnection(commAdr, crypto), localAdr, target);
                if (type.contains("tcp")) server.startTcp();
                if (type.contains("udp")) server.startUdp();
            }
        } else if (mode.equalsIgnoreCase("client")) {
            if (!args.hasFlag("host")) {
                System.err.println("client requires --host");
                return;
            }
            InetSocketAddress hostAdr = parseAddress(args.getFlag("host"), false);

            if (tunnel.equals("reverse")) {
                if (!args.hasFlag("local")) {
                    System.err.println("reverse client requires --local");
                    return;
                }
                InetSocketAddress localAdr = parseAddress(args.getFlag("local"), false);

                // Reverse: Client connects to hostAdr and forwards to localAdr
                Client client = new Client(new ClientTunnelConnection(hostAdr, crypto), localAdr, target);
                if (type.contains("tcp")) client.startTcp();
                if (type.contains("udp")) client.startUdp();
            } else {
                if (!args.hasFlag("forward")) {
                    System.err.println("normal client requires --forward");
                    return;
                }
                InetSocketAddress forwardAdr = parseAddress(args.getFlag("forward"), true);

                // Normal: Client binds forwardAdr and sends traffic over the tunnel to hostAdr
                Client client = new Client(new ServerTunnelConnection(hostAdr, crypto), forwardAdr, target);
                if (type.contains("tcp")) client.startTcp();
                if (type.contains("udp")) client.startUdp();
            }
        } else {
            System.out.println("Unknown mode '" + mode + "'");
        }
    }

    private static InetSocketAddress parseAddress(String input, boolean allowPortOnly) {
        if (input == null) throw new IllegalArgumentException("null address");
        if (!input.contains(":")) {
            if (!allowPortOnly) throw new IllegalArgumentException("Invalid format: '" + input + "'");
            return new InetSocketAddress(Integer.parseInt(input));
        }
        int idx = input.lastIndexOf(':');
        String host = input.substring(0, idx);
        int port = Integer.parseInt(input.substring(idx + 1));
        return host.isEmpty() ? new InetSocketAddress(port) : new InetSocketAddress(host, port);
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
            case NEW_TCP -> "NEW_CONN";
            case TCP_DATA -> "TCP_DATA";
            case TCP_CLOSE -> "TCP_CLOSE";
            case PING -> "PING";
            case PONG -> "PONG";
            case UDP_DATA -> "UDP_DATA";
            case UDP_CLOSE -> "UDP_CLOSE";
            case AUTH -> "AUTH";
            case AUTH_OK -> "AUTH_OK";
            case AUTH_FAIL -> "AUTH_FAIL";
            case ROUTE_INFO -> "ROUTE_INFO";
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

    public static String getHostname() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (UnknownHostException e) {
            try {
                Process process = new ProcessBuilder("hostname").start();

                if (!process.waitFor(2, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    return "unknown-host";
                }

                try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line = reader.readLine();
                    if (line != null && !line.isBlank()) {
                        return line.trim();
                    }
                }
            } catch (IOException | InterruptedException ex) {
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
            }
            return "unknown-host";
        }
    }
}