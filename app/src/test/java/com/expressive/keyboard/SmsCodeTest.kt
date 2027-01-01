package com.expressive.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsCodeTest {
    private fun x(s: String) = SmsCodes.extract(s)

    @Test fun plainCodes() {
        assertEquals("482913", x("Your verification code is 482913. Do not share it."))
        assertEquals("482913", x("482913 is your Facebook confirmation code"))
        assertEquals("482913", x("G-482913 is your Google verification code."))
        assertEquals("482913", x("Your WhatsApp code: 482-913"))
        assertEquals("5521", x("Ваш код: 5521"))
        assertEquals("773204", x("ඔබගේ OTP අංකය 773204 වේ"))
    }

    @Test fun bankMessagesWithOtherNumbers() {
        assertEquals("482913", x("Your OTP for LKR 5,000.00 at DARAZ using card ending 1234 is 482913. Valid for 5 min."))
        assertEquals("482913", x("Txn of Rs. 12500 on card ****9876. OTP: 482913. Never share. Call 0112303050"))
        assertEquals("4829", x("OTP 4829 for a/c 00123456. Call 0112303050 if not you"))
        assertEquals("482913", x("Use 482913 to log in. Expires 24/12/2026 10:30"))
    }

    @Test fun lettersAndBrowserFormat() {
        assertEquals("A7K9Q2", x("Your login code is A7K9Q2"))
        assertEquals("771200", x("Your code for card 4455 is ready.\n\n@bank.lk #771200"))
        assertNull(x("Hello, see you soon"))
    }

    @Test fun fields() {
        val number = InputType.TYPE_CLASS_NUMBER
        val phone = InputType.TYPE_CLASS_PHONE
        val text = InputType.TYPE_CLASS_TEXT
        assertTrue(SmsCodes.acceptsCode(number, null))
        assertTrue(SmsCodes.acceptsCode(number or InputType.TYPE_NUMBER_VARIATION_PASSWORD, ""))
        assertTrue(SmsCodes.acceptsCode(text, "Enter OTP"))
        // one-line fields without a hint (web pages), but not chats, search or e-mail
        assertTrue(SmsCodes.acceptsCode(text, null, EditorInfo.IME_ACTION_DONE))
        assertTrue(SmsCodes.acceptsCode(text or InputType.TYPE_TEXT_VARIATION_PASSWORD, null))
        assertFalse(SmsCodes.acceptsCode(text or InputType.TYPE_TEXT_FLAG_MULTI_LINE, "Message"))
        assertFalse(SmsCodes.acceptsCode(text, "Search", EditorInfo.IME_ACTION_SEARCH))
        assertFalse(SmsCodes.acceptsCode(text, null, EditorInfo.IME_ACTION_SEND))
        assertFalse(SmsCodes.acceptsCode(text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, null))
        // the code is not pasted into the phone number field, but watching starts there
        assertFalse(SmsCodes.acceptsCode(phone, "Mobile number"))
        assertTrue(SmsCodes.shouldListen(phone))
        // the code may be sent from the e-mail or password field before it
        assertTrue(SmsCodes.shouldListen(text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
        assertFalse(SmsCodes.shouldListen(0))
    }

    @Test fun startAlreadyTyped() {
        assertEquals("2913", SmsCodes.remainder("482913", "48"))
        assertEquals("482913", SmsCodes.remainder("482913", ""))
        assertEquals("482913", SmsCodes.remainder("482913", "77"))
        assertEquals("482913", SmsCodes.remainder("482913", "482913"))
    }
}
