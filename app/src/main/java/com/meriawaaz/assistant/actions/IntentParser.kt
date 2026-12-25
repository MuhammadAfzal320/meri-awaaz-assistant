package com.meriawaaz.assistant.actions

/**
 * Normalizes Urdu/Arabic Unicode characters, Roman Urdu spelling variants,
 * Urdu numerals, and extracts phone numbers, times, and contact names.
 */
object IntentParser {

    private val URDU_DIGITS = mapOf(
        '۰' to '0', '۱' to '1', '۲' to '2', '۳' to '3', '۴' to '4',
        '۵' to '5', '۶' to '6', '۷' to '7', '۸' to '8', '۹' to '9',
        '٠' to '0', '١' to '1', '٢' to '2', '٣' to '3', '٤' to '4',
        '٥' to '5', '٦' to '6', '٧' to '7', '٨' to '8', '٩' to '9'
    )

    private val WORD_NUMBERS = mapOf(
        "zero" to 0, "صفر" to 0,
        "one" to 1, "ek" to 1, "aik" to 1, "ایک" to 1,
        "two" to 2, "do" to 2, "دو" to 2,
        "three" to 3, "teen" to 3, "تین" to 3,
        "four" to 4, "char" to 4, "chaar" to 4, "چار" to 4,
        "five" to 5, "panch" to 5, "paanch" to 5, "پانچ" to 5,
        "six" to 6, "chay" to 6, "che" to 6, "چھ" to 6,
        "seven" to 7, "saat" to 7, "sat" to 7, "سات" to 7,
        "eight" to 8, "aath" to 8, "ath" to 8, "آٹھ" to 8,
        "nine" to 9, "nau" to 9, "no" to 9, "نو" to 9,
        "ten" to 10, "das" to 10, "dus" to 10, "دس" to 10,
        "fifteen" to 15, "pandra" to 15, "پندرہ" to 15,
        "twenty" to 20, "bees" to 20, "بیس" to 20,
        "thirty" to 30, "tees" to 30, "تیس" to 30,
        "fifty" to 50, "pachas" to 50, "پچاس" to 50,
        "eighty" to 80, "assi" to 80, "اسی" to 80,
        "hundred" to 100, "so" to 100, "سو" to 100
    )

    fun normalize(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input.lowercase()) {
            val mapped = when {
                URDU_DIGITS.containsKey(ch) -> URDU_DIGITS[ch]!!
                ch == 'ي' || ch == 'ى' -> 'ی'
                ch == 'ك' -> 'ک'
                ch == 'ة' || ch == 'ۀ' -> 'ہ'
                ch == 'أ' || ch == 'إ' || ch == 'آ' -> 'ا'
                ch == 'ؤ' -> 'و'
                ch in '\u064B'..'\u065F' -> continue // Strip Arabic diacritics
                ch == '،' || ch == '۔' || ch == ',' || ch == '.' || ch == '!' || ch == '?' || ch == '؟' -> ' '
                else -> ch
            }
            sb.append(mapped)
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    fun extractFirstInt(text: String): Int? {
        val numMatch = Regex("(\\d+)").find(text)
        if (numMatch != null) return numMatch.groupValues[1].toIntOrNull()
        val tokens = text.split(" ")
        for (t in tokens) {
            WORD_NUMBERS[t]?.let { return it }
        }
        return null
    }

    fun extractPhoneNumber(text: String): String? {
        val compact = text.replace(Regex("[\\s\\-()]"), "")
        val match = Regex("(\\+?\\d{7,15})").find(compact)
        return match?.groupValues?.get(1)
    }

    /**
     * Parses spoken hour/minute from Urdu/Roman Urdu/English phrases like:
     * "subah 6 baje", "7:30 pm", "رات 10 بجے", "6 15"
     */
    fun extractTime(text: String): Pair<Int, Int>? {
        val colonMatch = Regex("(\\d{1,2})\\s*[:.]\\s*(\\d{1,2})").find(text)
        var hour: Int
        var minute = 0
        if (colonMatch != null) {
            hour = colonMatch.groupValues[1].toIntOrNull() ?: return null
            minute = colonMatch.groupValues[2].toIntOrNull() ?: 0
        } else {
            val h = extractFirstInt(text) ?: return null
            hour = h
            if (text.contains("سوا") || text.contains("sawa")) minute = 15
            else if (text.contains("ساڑھے") || text.contains("sarhe") || text.contains("sadhe")) minute = 30
            else if (text.contains("پونے") || text.contains("paune")) {
                hour = if (hour > 0) hour - 1 else 23
                minute = 45
            }
        }
        val isPm = text.contains("pm") || text.contains("شام") || text.contains("رات") ||
            text.contains("دوپہر") || text.contains("shaam") || text.contains("raat") || text.contains("dopahar")
        val isAm = text.contains("am") || text.contains("صبح") || text.contains("subah") || text.contains("فجر") || text.contains("fajr")
        if (isPm && hour in 1..11) hour += 12
        if (isAm && hour == 12) hour = 0
        if (hour !in 0..23 || minute !in 0..59) return null
        return hour to minute
    }

    fun containsAny(text: String, keywords: List<String>): Boolean =
        keywords.any { text.contains(it) }

    /**
     * Simple Urdu -> English phonetic mapping so saying "خالد" can match contact "Khalid" in the phonebook!
     */
    fun urduToPhoneticLatin(text: String): String {
        val map = mapOf(
            'ا' to "a", 'ب' to "b", 'پ' to "p", 'ت' to "t", 'ٹ' to "t", 'ث' to "s",
            'ج' to "j", 'چ' to "ch", 'ح' to "h", 'خ' to "kh", 'د' to "d", 'ڈ' to "d",
            'ذ' to "z", 'ر' to "r", 'ڑ' to "r", 'ز' to "z", 'ژ' to "zh", 'س' to "s",
            'ش' to "sh", 'ص' to "s", 'ض' to "z", 'ط' to "t", 'ظ' to "z", 'ع' to "a",
            'غ' to "gh", 'ف' to "f", 'ق' to "q", 'ک' to "k", 'گ' to "g", 'ل' to "l",
            'م' to "m", 'ن' to "n", 'ں' to "n", 'و' to "o", 'ہ' to "h", 'ھ' to "h",
            'ی' to "i", 'ے' to "e", 'ء' to ""
        )
        val sb = StringBuilder()
        for (ch in text) {
            sb.append(map[ch] ?: ch)
        }
        return sb.toString().lowercase().trim()
    }

    /**
     * Strips vowels for loose phonetic comparison ("khld" matches "khalid", "ahmd" matches "ahmed").
     */
    fun consonantSkeleton(text: String): String =
        urduToPhoneticLatin(text)
            .replace(Regex("[^a-z]"), "")
            .replace(Regex("[aeiou]"), "")
            .replace(Regex("(.)\\1+"), "$1")
}
