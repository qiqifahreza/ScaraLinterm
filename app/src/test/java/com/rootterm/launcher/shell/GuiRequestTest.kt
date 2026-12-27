package com.rootterm.launcher.shell

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuiRequestTest {
    private fun decode(s: String) = GuiRequest.decode(Base64.getEncoder().encodeToString(s.toByteArray()))

    @Test fun preservesBrowserQueryAndEmptyArguments() {
        val request = decode("/usr/bin/firefox-esr\u0000https://localhost/?a=1&b=2\u0000\u0000")!!
        assertEquals("firefox", request.name)
        assertEquals("/usr/bin/firefox-esr 'https://localhost/?a=1&b=2' ''", request.command)
    }

    @Test fun quotesPathsAsOneArgument() {
        assertEquals("/usr/bin/code 'a b'\\''s'", decode("/usr/bin/code\u0000a b's\u0000")?.command)
    }

    @Test fun rejectsInvalidFramesAndMultilineArguments() {
        assertNull(GuiRequest.decode("%%%"))
        assertNull(decode("/usr/bin/kitty"))
        assertNull(decode("/usr/bin/../sbin/example\u0000"))
        assertNull(decode("/usr/bin/kitty\u0000a\nb\u0000"))
    }
}
