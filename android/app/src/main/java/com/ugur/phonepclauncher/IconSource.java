package com.ugur.phonepclauncher;

import java.net.URL;
import java.util.Locale;

final class IconSource {
    private IconSource() { }

    static String sourceFor(String action) {
        String value = action.toLowerCase(Locale.ROOT);
        if (value.startsWith("installed:")) return value.substring(10);
        if (value.startsWith("steam:")) return "tile:steam";
        if (value.startsWith("spotify:")) return "tile:spotify";
        if (value.startsWith("discord:")) return "tile:discord";
        switch (value) {
            case "youtube_music": return "https://music.youtube.com";
            case "youtube": return "https://www.youtube.com";
            case "github": return "https://github.com";
            case "browser": return "https://www.google.com";
        }
        if (value.matches("[a-z0-9_]+")) return "tile:" + value;
        try {
            URL url = new URL(action);
            if (!url.getProtocol().matches("https?") || url.getUserInfo() != null) return null;
            String domain = java.net.IDN.toASCII(url.getHost()).toLowerCase(Locale.ROOT);
            if (!domain.matches("[a-z0-9.-]+\\.[a-z]{2,}") || domain.endsWith(".local")) return null;
            // Don't send the saved path, parameters, credentials or Bridge headers to websites.
            return "https://" + domain;
        } catch (Exception ignored) { return null; }
    }
}
