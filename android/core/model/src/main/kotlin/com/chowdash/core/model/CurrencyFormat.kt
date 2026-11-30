package com.chowdash.core.model

import kotlin.math.abs

/**
 * Formats integer pesewas into Ghana Cedis (`GH₵ XX.XX`).
 */
fun formatPesewas(pesewas: Int): String {
    val absPesewas = abs(pesewas.toLong())
    val cedis = absPesewas / 100L
    val remainder = absPesewas % 100L
    val prefix = if (pesewas < 0) "-GH₵ " else "GH₵ "
    val fraction = remainder.toString().padStart(2, '0')
    return "$prefix$cedis.$fraction"
}
