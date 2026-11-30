package com.example.profedex.ia.msv

import java.text.Normalizer

// limpia el texto igualito que en python para que salgan las mismas palabras
object NormalizadorMSV {

    // todos los caracteres que python cuenta como espacio
    private val ESPACIOS_PYTHON: Set<Int> = setOf(
        0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x1C, 0x1D, 0x1E, 0x1F, 0x20, 0x85, 0xA0,
        0x1680, 0x2000, 0x2001, 0x2002, 0x2003, 0x2004, 0x2005, 0x2006, 0x2007,
        0x2008, 0x2009, 0x200A, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000
    )

    private fun esEspacio(cp: Int) = cp in ESPACIOS_PYTHON

    private fun esAlfanumericoAscii(cp: Int) =
        cp in 'a'.code..'z'.code || cp in 'A'.code..'Z'.code || cp in '0'.code..'9'.code

    // minusculas sin acentos sin signos y partido en palabras
    fun limpiarYPartir(texto: String): List<String> {
        val minusculas = texto.lowercase()

        val descompuesto = Normalizer.normalize(minusculas, Normalizer.Form.NFD)

        val palabras = mutableListOf<String>()
        val actual = StringBuilder()

        var i = 0
        while (i < descompuesto.length) {
            val cp = descompuesto.codePointAt(i)
            i += Character.charCount(cp)

            if (Character.getType(cp) == Character.NON_SPACING_MARK.toInt()) continue

            when {
                esAlfanumericoAscii(cp) -> actual.appendCodePoint(cp)
                esEspacio(cp) -> if (actual.isNotEmpty()) {
                    palabras.add(actual.toString())
                    actual.setLength(0)
                }
                else -> Unit
            }
        }
        if (actual.isNotEmpty()) palabras.add(actual.toString())
        return palabras
    }

    // lo mismo pero sin palabras vacias
    fun normalizar(comentario: String, palabrasVacias: Set<String>): List<String> =
        limpiarYPartir(comentario).filter { it !in palabrasVacias }

    // la palabra limpia y como la escribio el alumno
    data class Token(val normal: String, val forma: String)

    // igual que normalizar pero se acuerda de como venia escrita cada palabra
    fun normalizarConFormas(comentario: String, palabrasVacias: Set<String>): List<Token> {
        val tokens = mutableListOf<Token>()
        val pedazo = StringBuilder()

        fun cerrarPedazo() {
            if (pedazo.isEmpty()) return
            val original = pedazo.toString()
            pedazo.setLength(0)
            val normal = limpiarYPartir(original).firstOrNull() ?: return
            if (normal in palabrasVacias) return
            val forma = original.lowercase().filter { it.isLetterOrDigit() }.ifEmpty { normal }
            tokens.add(Token(normal, forma))
        }

        var i = 0
        while (i < comentario.length) {
            val cp = comentario.codePointAt(i)
            i += Character.charCount(cp)
            if (esEspacio(cp)) cerrarPedazo() else pedazo.appendCodePoint(cp)
        }
        cerrarPedazo()
        return tokens
    }
}
