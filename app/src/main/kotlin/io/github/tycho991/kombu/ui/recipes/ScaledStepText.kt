package io.github.tycho991.kombu.ui.recipes

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import io.github.tycho991.kombu.ingredientparser.ScaledText

/** The step text with its scaled quantities in bold (design D3 of cooking-mode). */
fun highlighted(step: ScaledText): AnnotatedString = buildAnnotatedString {
    append(step.text)
    step.highlights.forEach { addStyle(SpanStyle(fontWeight = FontWeight.Bold), it.first, it.last + 1) }
}
