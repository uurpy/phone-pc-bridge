package com.ugur.phonepclauncher;

import java.io.IOException;
import java.net.Proxy;
import java.net.URL;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

// The camera supplies the certificate fingerprint out of band. No global TLS overrides.
final class SecurePc {
    private static final Pattern QR = Pattern.compile(
            "phonepcbridge://pair\\?host=([0-9.]{7,15})&port=([0-9]{1,5})&pin=([A-Za-z0-9_-]{43})&code=([A-Za-z0-9_-]{43})");
    final String host, pin, credential;
    final int port;
    private final byte[] fingerprint;
    private final SSLSocketFactory sockets;

    static SecurePc fromQr(String text) throws Exception {
        Matcher m = QR.matcher(text);
        if (!m.matches()) throw new IOException("Invalid QR");
        return new SecurePc(m.group(1), Integer.parseInt(m.group(2)), m.group(3), m.group(4));
    }

    static boolean local(String host) {
        if (host == null || !host.matches("[0-9.]{7,15}")) return false;
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) return false;
        for (String part : parts) {
            if (!part.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(part) > 255) return false;
        }
        int a = Integer.parseInt(parts[0]), b = Integer.parseInt(parts[1]);
        return a == 10 || (a == 172 && b >= 16 && b <= 31) || (a == 192 && b == 168)
                || (a == 169 && b == 254) || host.equals("127.0.0.1");
    }

    SecurePc(String host, int port, String pin, String credential) throws Exception {
        if (!local(host) || port < 1 || port > 65535 || !credential.matches("[A-Za-z0-9_-]{43}"))
            throw new IOException("Invalid pairing");
        this.host = host;
        this.port = port;
        this.pin = pin;
        this.credential = credential;
        fingerprint = Base64.getUrlDecoder().decode(pin);
        if (fingerprint.length != 32) throw new IOException("Invalid certificate pin");
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, new TrustManager[]{new X509TrustManager() {
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            public void checkClientTrusted(X509Certificate[] chain, String type) throws CertificateException {
                throw new CertificateException("Client certificates unsupported");
            }
            public void checkServerTrusted(X509Certificate[] chain, String type) throws CertificateException {
                if (chain == null || chain.length == 0 || !matches(chain[0]))
                    throw new CertificateException("Unpaired PC");
                chain[0].checkValidity();
            }
        }}, null);
        sockets = context.getSocketFactory();
    }

    private boolean matches(java.security.cert.Certificate cert) {
        try {
            return MessageDigest.isEqual(fingerprint, MessageDigest.getInstance("SHA-256").digest(cert.getEncoded()));
        } catch (Exception ignored) { return false; }
    }

    javax.net.ssl.SSLSocket openMouseSocket() throws IOException {
        javax.net.ssl.SSLSocket socket = (javax.net.ssl.SSLSocket) sockets.createSocket();
        try {
            socket.setTcpNoDelay(true);
            socket.connect(new java.net.InetSocketAddress(host, port), 1000);
            socket.setSoTimeout(1500);
            // The same pinned trust manager as open() verifies the PC before any credentials leave.
            socket.startHandshake();
            if (!matches(socket.getSession().getPeerCertificates()[0])) throw new IOException("Unpaired PC");
            socket.setSoTimeout(400);
            return socket;
        } catch (IOException | RuntimeException e) {
            try { socket.close(); } catch (IOException ignored) {}
            throw e;
        }
    }

    HttpsURLConnection open(String path) throws IOException {
        if (!path.startsWith("/") || path.startsWith("//")) throw new IOException("Invalid path");
        HttpsURLConnection c = (HttpsURLConnection) new URL("https", host, port, path).openConnection(Proxy.NO_PROXY);
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setSSLSocketFactory(sockets);
        c.setHostnameVerifier((name, session) -> {
            try { return host.equals(name) && matches(session.getPeerCertificates()[0]); }
            catch (Exception ignored) { return false; }
        });
        c.setConnectTimeout(2500);
        c.setReadTimeout(3500);
        c.setRequestProperty("Authorization", (path.equals("/pair/enroll") ? "Pair " : "Bearer ") + credential);
        return c;
    }
}
