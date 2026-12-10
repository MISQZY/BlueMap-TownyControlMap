package org.misqzy.townycontrolmap;

import java.util.regex.Pattern;

import lombok.experimental.UtilityClass;

@UtilityClass
final class ChatText {
    private static final Pattern FCOLOR = Pattern.compile("</?fcolor:[0-9]+>", Pattern.CASE_INSENSITIVE);
    private static final Pattern EMPHASIS = Pattern.compile(
            "BlueMap-TownyControlMap|/townycontrolmap (?:reload|rescan|status|debug)");

    String withPulsePalette(String message) {
        return FCOLOR.matcher(message).find() ? message
                : "<fcolor:1>" + EMPHASIS.matcher(message).replaceAll("<fcolor:2>$0<fcolor:1>");
    }

    String plain(String message) {
        return FCOLOR.matcher(message).replaceAll("");
    }
}
