package com.frost.launcher

import kotlin.math.abs

/**
 * The calculator in search. It reads a sum one character at a time, with one small function per level of precedence, from loosest to
 * tightest: expr (+ and -), term (* and /), pow (^), atom (a number, a minus sign, or something in brackets). Each level asks the next for
 * its parts, which is what makes 2+3*4 come out as 14. To add an operator, handle it in the level it belongs to and add its character to
 * the two patterns at the top of [eval].
 */
object Calc {
    /** the answer to [raw], or null if it isn't a sum (a plain number or a word isn't) */
    fun eval(raw: String): Double? {
        val s = raw.replace(Regex("\\s+"), "").replace('×', '*').replace('÷', '/').replace(",", "")
        if (
            !Regex("^[\\d.+\\-*/^%()]+$").matches(s) || !Regex("[+\\-*/^%]").containsMatchIn(s.removePrefix("-")) || !s.any { it.isDigit() }
        )
            return null
        var i = 0
        fun eat(c: Char) =
            if (i < s.length && s[i] == c) {
                i++
                true
            } else false
        lateinit var expr: () -> Double
        fun num(): Double {
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            if (st == i) throw IllegalStateException()
            return s.substring(st, i).toDouble()
        }
        fun atom(): Double {
            if (eat('(')) {
                val v = expr()
                if (!eat(')')) throw IllegalStateException()
                return v
            }
            if (eat('-')) return -atom()
            if (eat('+')) return atom()
            var v = num()
            if (eat('%')) v /= 100
            return v
        }
        fun pow(): Double {
            val b = atom()
            return if (eat('^')) Math.pow(b, pow()) else b
        }
        fun term(): Double {
            var v = pow()
            while (true) {
                v = if (eat('*')) v * pow() else if (eat('/')) v / pow() else return v
            }
        }
        expr = {
            var v = term()
            while (true) {
                v = if (eat('+')) v + term() else if (eat('-')) v - term() else break
            }
            v
        }
        return try {
            val v = expr()
            if (i != s.length || v.isNaN() || v.isInfinite()) null else v
        } catch (e: Exception) {
            null
        }
    }

    /** the answer as text, with thousands separators and no trailing zeros */
    fun fmt(v: Double): String =
        if (v == Math.floor(v) && kotlin.math.abs(v) < 1e15) String.format(java.util.Locale.getDefault(), "%,d", v.toLong())
        else String.format(java.util.Locale.getDefault(), "%,.10f", v).trimEnd('0').trimEnd('.')
}
