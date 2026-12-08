package org.misqzy.townycontrolmap;

import java.util.regex.Pattern;

final class ChatText {
    private static final Pattern FCOLOR = Pattern.compile("</?fcolor:[0-9]+>", Pattern.CASE_INSENSITIVE);
    private static final Pattern EMPHASIS = Pattern.compile("BlueMap-TownyControlMap|/townycontrolmap (?:reload|rescan|status)");

    private ChatText() {}

    static String withPulsePalette(String message) {
        return FCOLOR.matcher(message).find() ? message
                : "<fcolor:1>" + EMPHASIS.matcher(message).replaceAll("<fcolor:2>$0<fcolor:1>");
    }

    static String plain(String message) {
        return FCOLOR.matcher(message).replaceAll("");
    }
}
