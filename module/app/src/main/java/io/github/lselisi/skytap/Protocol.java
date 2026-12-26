package io.github.lselisi.skytap;

final class Protocol {
    private Protocol() {}

    static final int PORT = 45731;
    static final String AUTH_TOKEN = "skytap-v1-9f4c2a71d8e64b03";

    static final String CMD_AUTH = "AUTH";
    static final String CMD_PING = "PING";
    static final String CMD_SHIFT_DOWN = "SD";
    static final String CMD_SHIFT_UP = "SU";
    static final String RESP_OK = "OK";
    static final String RESP_PONG = "PONG";
    static final String RESP_ERR = "ERR";

    static final String TARGET_PACKAGE = "com.netease.sky";
    static final String MAIN_ACTIVITY = "com.tgc.sky.netease.GameActivity_Netease";

    static final float[] ZONE_H = { 0.010f, 0.250f, 0.080f, 0.750f };
    static final long SHIFT_MAX_HOLD_MS = 10000L;
    static final long SHIFT_COOLDOWN_MS = 10000L;

    static boolean inZone(float nx, float ny) {
        return nx >= ZONE_H[0] && nx <= ZONE_H[2] && ny >= ZONE_H[1] && ny <= ZONE_H[3];
    }
}
