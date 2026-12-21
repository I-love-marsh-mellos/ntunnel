package com.ilmm.tunnel;

public interface TunnelConnectionListener {
    void opened(String s);

    void closed(String message);
}