package com.kookmin.happyproject.doc;

import java.net.URI;
import java.net.URISyntaxException;

/** 공유 글에서 주소를 추측해 뽑지 않고, 전체가 열 수 있는 웹 주소인지 검사한다. */
final class SharedLink {
    static final int MAX_LENGTH = 2_000;

    private SharedLink() {}

    static String validated(String text) {
        if (text == null || text.length() > MAX_LENGTH) return null;
        String link = text.trim();
        if (link.isEmpty()) return null;
        // 개행이나 제어 문자가 주소 중간에 들어가 다른 앱에서 다르게 해석되지 않게 한다.
        for (int i = 0; i < link.length(); i++)
            if (Character.isWhitespace(link.charAt(i)) || Character.isISOControl(link.charAt(i))) return null;
        try {
            URI uri = new URI(link);
            String scheme = uri.getScheme();
            if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    || uri.getHost() == null || uri.getHost().isEmpty()
                    || uri.getPort() < -1 || uri.getPort() > 65535) return null;
            return link;
        } catch (URISyntaxException e) {
            return null;
        }
    }
}
