package com.expressive.keyboard

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status

// ============================================================================
// SMS CODES
// The keyboard has no SMS permission and never reads messages. While a number or code field is open it asks
// Google Play services (SMS User Consent API) to watch for one message with a one-time code. Play services
// only says "a code has arrived"; the keyboard then shows a chip. Tapping it opens Google's own sheet with
// that message, and its text reaches the keyboard only if the user presses Allow there.
// Works alongside codes offered by the autofill service (KeyboardService.onInlineSuggestionsResponse).
// ============================================================================

/** Which fields can take a code, and where the code is in a message. Plain functions, no Android services. */
internal object SmsCodes {
    private val CODE_HINT = Regex("(?iu)\\b(otp|code|passcode|one[- ]?time|2fa|tac|verification)\\b|код|codigo|código|කේත|OTP")
    private val PHONE_HINT = Regex("(?iu)\\b(phone|mobile|tel|telephone)\\b|телефон|teléfono|දුරකථන")

    /**
     * The field may be asking for a code: a number field, a text field that says so in its hint, or any one-line
     * text field (many apps and web pages use those for codes, without a hint the keyboard can see). Chats, search
     * and e-mail fields are left alone. Only matters in the few minutes after a code has arrived.
     */
    fun acceptsCode(inputType: Int, hint: String?, imeOptions: Int = 0): Boolean {
        val h = hint.orEmpty()
        return when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE -> !PHONE_HINT.containsMatchIn(h)
            InputType.TYPE_CLASS_TEXT -> CODE_HINT.containsMatchIn(h) || oneLine(inputType, imeOptions) && !PHONE_HINT.containsMatchIn(h)
            else -> false
        }
    }

    private fun oneLine(inputType: Int, imeOptions: Int): Boolean {
        if (inputType and (InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE) != 0) return false
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        if (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_SEND) return false
        return when (inputType and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_EMAIL_SUBJECT,
            InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE, InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE -> false
            else -> true
        }
    }

    /**
     * Where to start watching: every text field. Play services never reports a message that came before the
     * request, and the code is often sent from the field before it (phone number, e-mail, password).
     */
    fun shouldListen(inputType: Int): Boolean = inputType and InputType.TYPE_MASK_CLASS != 0

    // "@bank.com #482913": the last line of messages made for browsers
    private val WEB_OTP = Regex("(?m)^@\\S+ #([A-Za-z0-9]{4,10})\\b")
    private val DIGITS = Regex("(?<![\\d.,/:+*])(\\d{3}[ -]\\d{3}|\\d{4,10})(?![\\d%*])(?![.,/:]\\d)")
    private val MIXED = Regex("\\b(?=[A-Z0-9]*\\d)(?=[A-Z0-9]*[A-Z])[A-Z0-9]{4,10}\\b")
    private val CODE_WORD = Regex(
        "(?iu)\\b(code|otp|pin|passcode|password|tac)\\b|код|пароль|código|clave|කේත|අංකය|පින්"
    )
    private val LEAD = Regex("(?iu)(\\bis|\\buse|\\benter|:|=|code|otp|pin|код|пароль|කේතය|අංකය)[\\s:=-]*$")
    private val TAIL = Regex("(?iu)^\\s*(is|as)\\s+(your|the)\\b")
    // the last digits of a card or account, a sum of money, a hotline
    private val OTHER_NUMBER = Regex(
        "(?iu)(card|a/c|acc|acct|account|ending|ending (in|with)|no|ref|x+|\\*+|rs|lkr|usd|eur|inr|call|dial|\\$|€|карт\\p{L}*|тел)[\\s.:#-]*$"
    )

    /** The code from a message already known to hold one; null — nothing that looks like a code. */
    fun extract(message: String): String? {
        WEB_OTP.find(message)?.let { return it.groupValues[1] }
        val words = CODE_WORD.findAll(message).map { it.range }.toList()
        fun score(m: MatchResult): Int {
            val before = message.substring((m.range.first - 24).coerceAtLeast(0), m.range.first)
            val after = message.substring(m.range.last + 1).take(24)
            var s = 0
            if (OTHER_NUMBER.containsMatchIn(before)) s -= 8
            if (LEAD.containsMatchIn(before)) s += 4
            if (TAIL.containsMatchIn(after)) s += 4
            if (m.value.count(Char::isLetterOrDigit) == 6) s += 2
            if (words.any { w -> m.range.first - w.last in 0..30 || w.first - m.range.last in 0..30 }) s += 2
            return s
        }
        // maxByOrNull keeps the first of equals: the code usually comes before other numbers
        val digits = DIGITS.findAll(message).maxByOrNull(::score)
        val mixed = MIXED.findAll(message).maxByOrNull(::score)
        val best = listOfNotNull(digits, mixed).maxByOrNull(::score) ?: return null
        return best.value.filter(Char::isLetterOrDigit)
    }

    /** What is left to insert when the user has already typed the start of the code. */
    fun remainder(code: String, typed: String): String =
        if (typed.isNotEmpty() && typed.length < code.length && code.startsWith(typed)) code.substring(typed.length) else code
}

/** What the settings page says about SMS codes: shows whether Google is reporting them at all. Memory only. */
internal object SmsCodeStatus {
    /** Wall clock time of the last code message reported by Play services; 0 — none yet. */
    var lastCodeAt by mutableLongStateOf(0L)
    /** Why Play services refused to watch; null — it agreed, or was not asked yet. */
    var error by mutableStateOf<String?>(null)
}

/** Asks Play services to watch for a code and tells the keyboard when one arrives. */
internal class SmsCodeListener(private val context: Context, private val onReady: (Boolean) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var registered = false
    private var startedAt = 0L
    private var consent: Intent? = null
    private val expire = Runnable { clear() }

    /** When the last code message arrived (elapsedRealtime). */
    var receivedAt = 0L
        private set

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            if (intent.action != SmsRetriever.SMS_RETRIEVED_ACTION) return
            startedAt = 0L
            val extras = intent.extras ?: return
            @Suppress("DEPRECATION")
            val status = extras.get(SmsRetriever.EXTRA_STATUS) as? Status ?: return
            if (status.statusCode != CommonStatusCodes.SUCCESS) return
            val ask = IntentCompat.getParcelableExtra(intent, SmsRetriever.EXTRA_CONSENT_INTENT, Intent::class.java) ?: return
            // only Google's own window may be opened from here
            val target = ask.component?.packageName ?: ask.`package`
            if (target != null && target != GMS) return
            consent = ask
            receivedAt = SystemClock.elapsedRealtime()
            SmsCodeStatus.lastCodeAt = System.currentTimeMillis()
            main.removeCallbacks(expire)
            main.postDelayed(expire, LIFE_MS)
            onReady(true)
        }
    }

    /** Start watching, unless it is already on or a code is waiting. Phones without Google services: does nothing. */
    fun listen() {
        val now = SystemClock.elapsedRealtime()
        if (consent != null || startedAt != 0L && now - startedAt < RENEW_MS) return
        startedAt = now
        runCatching {
            if (!registered) {
                // SEND_PERMISSION: only Play services can send this broadcast
                ContextCompat.registerReceiver(
                    context, receiver, IntentFilter(SmsRetriever.SMS_RETRIEVED_ACTION),
                    SmsRetriever.SEND_PERMISSION, null, ContextCompat.RECEIVER_EXPORTED
                )
                registered = true
            }
            SmsRetriever.getClient(context).startSmsUserConsent(null)
                .addOnSuccessListener { SmsCodeStatus.error = null }
                .addOnFailureListener(::failed)
        }.onFailure(::failed)
    }

    /** Not watching after all: the next field tries again. */
    private fun failed(e: Throwable) {
        startedAt = 0L
        SmsCodeStatus.error = (e as? ApiException)?.let { CommonStatusCodes.getStatusCodeString(it.statusCode) } ?: e.javaClass.simpleName
    }

    /** Google's window for the waiting message; it can be opened once. */
    fun takeConsent(): Intent? = consent.also { clear() }

    fun clear() {
        main.removeCallbacks(expire)
        consent = null
        onReady(false)
    }

    fun release() {
        clear()
        if (registered) runCatching { context.unregisterReceiver(receiver) }
        registered = false
    }

    private companion object {
        const val GMS = "com.google.android.gms"
        /** Play services stop watching after five minutes; renew a little earlier. */
        const val RENEW_MS = 4 * 60_000L + 30_000L
        /** The window must be opened within five minutes of the message. */
        const val LIFE_MS = 4 * 60_000L + 50_000L
    }
}

/** Carries the code from [SmsCodeActivity] back to the app where the chip was tapped. Memory only. */
internal object SmsCodeBridge {
    private const val KEEP_MS = 60_000L
    internal var consent: Intent? = null
    private var code: String? = null
    private var app = ""
    private var at = 0L

    val hasPending: Boolean get() = code != null

    fun launch(context: Context, ask: Intent, forApp: String): Boolean = runCatching {
        code = null
        app = forApp
        consent = ask
        context.startActivity(
            Intent(context, SmsCodeActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
        )
        true
    }.getOrDefault(false)

    fun deliver(message: String?) {
        code = message?.let(SmsCodes::extract)
        at = SystemClock.elapsedRealtime()
    }

    /** The code, once, and only for the app that asked for it. */
    fun take(forApp: String): String? {
        if (code != null && SystemClock.elapsedRealtime() - at > KEEP_MS) code = null
        if (forApp != app) return null
        return code.also { code = null }
    }
}

/** Invisible: opens Google's "Allow to read this message?" sheet and waits for the answer (a keyboard cannot). */
class SmsCodeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // recreated on rotation: the sheet is already open
        if (savedInstanceState != null) return
        val ask = SmsCodeBridge.consent
        SmsCodeBridge.consent = null
        if (ask == null) return finish()
        @Suppress("DEPRECATION")
        runCatching { startActivityForResult(ask, REQUEST) }.onFailure { finish() }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST && resultCode == RESULT_OK) {
            SmsCodeBridge.deliver(data?.getStringExtra(SmsRetriever.EXTRA_SMS_MESSAGE))
        }
        finish()
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private companion object {
        const val REQUEST = 8
    }
}
