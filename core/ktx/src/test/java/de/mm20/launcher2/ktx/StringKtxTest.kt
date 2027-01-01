package de.mm20.launcher2.ktx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StringKtxTest {
    @Test fun decodeUrlDecodesValidInput() {
        assertEquals("a b+c", "a+b%2Bc".decodeUrl("UTF-8"))
    }

    @Test fun decodeUrlReturnsNullOnMalformedInput() {
        assertNull("%zz".decodeUrl("UTF-8"))
        assertNull("abc".decodeUrl("no-such-charset"))
    }

    @Test fun stripStartOrNullAndStripEndOrNull() {
        assertEquals("bar", "foobar".stripStartOrNull("foo"))
        assertNull("foobar".stripStartOrNull("baz"))
        assertEquals("foo", "foobar".stripEndOrNull("bar"))
        assertNull("foobar".stripEndOrNull("baz"))
    }
}
