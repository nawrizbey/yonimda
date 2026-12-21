package com.nauka.yonimda.feature.auth

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

/** Space positions for the 9-digit national number: "90 123 45 67". */
private val GROUP_BREAKS = intArrayOf(2, 5, 7)

/** "901234567" → "90 123 45 67" (partial input is grouped the same way). */
fun formatNationalNumber(digits: String): String = buildString {
    digits.forEachIndexed { i, c ->
        if (i in GROUP_BREAKS) append(' ')
        append(c)
    }
}

/** "+998901234567" → "+998 90 123 45 67"; other formats are returned unchanged. */
fun formatUzPhone(phone: String?): String {
    if (phone.isNullOrBlank()) return ""
    val digits = phone.filter { it.isDigit() }
    return if (digits.length == 12 && digits.startsWith("998")) {
        "+998 " + formatNationalNumber(digits.substring(3))
    } else {
        phone
    }
}

/** Visual mask for the national-number field: digits only in the state, spaces drawn. */
object UzPhoneVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val out = formatNationalNumber(raw)
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                offset + GROUP_BREAKS.count { it < offset && it < raw.length }

            override fun transformedToOriginal(offset: Int): Int {
                var spaces = 0
                for (i in 0 until minOf(offset, out.length)) if (out[i] == ' ') spaces++
                return (offset - spaces).coerceIn(0, raw.length)
            }
        }
        return TransformedText(AnnotatedString(out), mapping)
    }
}
