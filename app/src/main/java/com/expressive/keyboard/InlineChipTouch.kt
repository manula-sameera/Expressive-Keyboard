package com.expressive.keyboard

/**
 * Следит за касаниями чипов автозаполнения, чтобы прокрутка их не убирала.
 *
 * Чипы живут в чужом окне. Когда палец поехал, система передаёт касание клавиатуре, но чужое окно просит об этом
 * на каждое движение; вторая просьба после удачной передачи считается ошибкой, и система присылает пустой список.
 * Сами чипы при этом работают: пустой ответ сразу после прокрутки — не повод их убирать.
 */
internal class InlineChipTouch {
    private var touchedAt = NEVER
    /** Система уже считает список пустым и больше о нём не сообщит: убрать чипы должны мы сами. */
    var kept = false
        private set

    /** Палец на ленте чипов. Простое нажатие сюда не попадает — его получает окно чипа. */
    fun touched(now: Long) {
        touchedAt = now
    }

    /** Пустой ответ: true — его вызвала прокрутка, чипы остаются. */
    fun keepOnEmpty(now: Long): Boolean {
        kept = touchedAt != NEVER && now - touchedAt < DRAG_MS
        return kept
    }

    fun reset() {
        touchedAt = NEVER
        kept = false
    }

    companion object {
        private const val NEVER = -1L
        private const val DRAG_MS = 1000L
        /** Пустой ответ и касание идут разными путями: ждём, пока станет ясно, прокрутка ли это. */
        const val EMPTY_DELAY_MS = 300L
    }
}
