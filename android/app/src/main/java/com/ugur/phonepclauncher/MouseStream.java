package com.ugur.phonepclauncher;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.SSLSocket;

// Owned by the serial input executor. The PC processes requests on one socket in order.
final class MouseStream {
    private static final int WINDOW = 4;
    private SecurePc owner;
    private SSLSocket socket;
    private BufferedInputStream input;
    private OutputStream output;
    private String prefix;
    private int pending;
    private long lastWrite;

    void prepare(SecurePc pc) throws IOException {
        // Retire idle connections before the PC's 12-second read timeout.
        if (pc != owner || System.nanoTime() - lastWrite > 9_000_000_000L) close();
        if (socket == null) {
            socket = pc.openMouseSocket();
            owner = pc;
            input = new BufferedInputStream(socket.getInputStream());
            output = socket.getOutputStream();
            prefix = " HTTP/1.1\r\nHost: " + pc.host + ":" + pc.port
                    + "\r\nAuthorization: Bearer " + pc.credential
                    + "\r\nContent-Type: application/json\r\nContent-Length: ";
            lastWrite = System.nanoTime();
        }
        // Bound the number of outstanding responses, not one round trip per motion.
        if (pending >= WINDOW) receive();
    }

    void move(int dx, int dy) throws IOException {
        String body = "{\"dx\":" + dx + ",\"dy\":" + dy + "}";
        send("move", body);
    }

    void scroll(int steps) throws IOException {
        send("scroll", "{\"delta\":" + steps + "}");
    }

    private void send(String action, String body) throws IOException {
        output.write(("POST /mouse/" + action + prefix + body.length() + "\r\n\r\n" + body).getBytes(StandardCharsets.US_ASCII));
        output.flush();
        pending++;
        lastWrite = System.nanoTime();
    }

    // A click or key must not overtake a movement on a different connection.
    void finishMoves() throws IOException {
        try {
            while (pending > 0) receive();
        } catch (IOException e) {
            close();
            throw e;
        }
    }

    private String line() throws IOException {
        StringBuilder text = new StringBuilder();
        while (text.length() < 1024) {
            int b = input.read();
            if (b == -1) throw new IOException("PC disconnected");
            if (b == '\n') return text.toString();
            if (b != '\r') text.append((char)b);
        }
        throw new IOException("Invalid response header");
    }

    // Bridge replies are fixed-length HTTP/1.1 JSON, never chunked.
    private void receive() throws IOException {
        if (!line().startsWith("HTTP/1.1 200 ")) throw new IOException("Move rejected");
        int size = -1;
        for (int i = 0; i < 32; i++) {
            String header = line();
            if (header.isEmpty()) {
                if (size < 0 || size > 4096) throw new IOException("Invalid response length");
                for (int j = 0; j < size; j++) {
                    if (input.read() == -1) throw new IOException("Incomplete response");
                }
                pending--;
                return;
            }
            if (header.regionMatches(true, 0, "Content-Length:", 0, 15)) {
                try { size = Integer.parseInt(header.substring(15).trim()); }
                catch (NumberFormatException e) { throw new IOException(e); }
            }
        }
        throw new IOException("Invalid response");
    }

    void close() {
        if (socket != null) {
            try { socket.close(); } catch (IOException ignored) {}
        }
        owner = null;
        socket = null;
        input = null;
        output = null;
        prefix = null;
        pending = 0;
    }
}
