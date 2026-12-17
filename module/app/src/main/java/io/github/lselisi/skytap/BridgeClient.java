package io.github.lselisi.skytap;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

final class BridgeClient {
    private Socket socket;
    private OutputStream out;

    boolean shiftDown() {
        return send(Protocol.CMD_SHIFT_DOWN);
    }

    boolean shiftUp() {
        return send(Protocol.CMD_SHIFT_UP);
    }

    boolean shortPressC() {
        return send(Protocol.CMD_C);
    }

    private synchronized boolean send(String command) {
        try {
            return write(command, false);
        } catch (IOException first) {
            Diag.w("bridge first attempt failed: " + first);
            closeQuietly();
            try {
                return write(command, true);
            } catch (IOException second) {
                Diag.w("bridge reconnect failed: " + second);
                closeQuietly();
                return false;
            }
        }
    }

    private boolean write(String command, boolean forceReconnect) throws IOException {
        if (forceReconnect) closeQuietly();
        if (socket == null || socket.isClosed() || !socket.isConnected()) connect();
        out.write((command + "\n").getBytes(StandardCharsets.US_ASCII));
        out.flush();
        return true;
    }

    private void connect() throws IOException {
        Socket s = new Socket();

        InetAddress loopback = InetAddress.getByAddress(new byte[] { 127, 0, 0, 1 });
        s.connect(new InetSocketAddress(loopback, Protocol.PORT), 250);
        s.setTcpNoDelay(true);
        OutputStream o = s.getOutputStream();
        o.write((Protocol.CMD_AUTH + " " + Protocol.AUTH_TOKEN + "\n").getBytes(StandardCharsets.US_ASCII));
        o.flush();
        socket = s;
        out = o;
    }

    synchronized void closeQuietly() {
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
        socket = null;
        out = null;
    }
}
