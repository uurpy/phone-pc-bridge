package com.ugur.phonepclauncher;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLException;

public class SecurePcCheck {
    static void check(boolean success) {
        if (!success) throw new AssertionError();
    }

    static HttpsURLConnection enroll(SecurePc qr) throws Exception {
        HttpsURLConnection c = qr.open("/pair/enroll");
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setFixedLengthStreamingMode(0);
        c.getOutputStream().close();
        return c;
    }

    public static void main(String[] args) throws Exception {
        SecurePc qr = SecurePc.fromQr(new BufferedReader(new InputStreamReader(System.in)).readLine());
        check(!SecurePc.local("203.0.113.1"));
        try {
            new SecurePc(qr.host, qr.port, "A".repeat(43), qr.credential).open("/health").getResponseCode();
            throw new AssertionError("Wrong certificate accepted");
        } catch (SSLException expected) { }
        check(qr.open("/health").getResponseCode() == 401);
        check(qr.open("/status").getResponseCode() == 401);
        HttpsURLConnection c = enroll(qr);
        check(c.getResponseCode() == 200);
        Matcher token = Pattern.compile("\"token\":\"([A-Za-z0-9_-]{43})\"")
                .matcher(new String(c.getInputStream().readAllBytes()));
        check(token.find());
        SecurePc pc = new SecurePc(qr.host, qr.port, qr.pin, token.group(1));
        check(pc.open("/health").getResponseCode() == 200);
        check(enroll(qr).getResponseCode() == 401);
    }
}
