package org.misqzy.townycontrolmap;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ChatTextTest {
    @Test
    void appliesPulsePaletteAndKeepsFallbackReadable() {
        String text = "BlueMap-TownyControlMap settings reloaded.";
        String themed = ChatText.withPulsePalette(text);
        assertEquals("<fcolor:1><fcolor:2>BlueMap-TownyControlMap<fcolor:1> settings reloaded.", themed);
        assertEquals(text, ChatText.plain(themed));
        String custom = "<fcolor:2>Custom<fcolor:1> message";
        assertEquals(custom, ChatText.withPulsePalette(custom));
        assertEquals("Custom message", ChatText.plain(custom));
    }
}
