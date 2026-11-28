package com.example.profedex.ia.msv

import java.text.Normalizer

/**
 * Réplica exacta de `normalizar_comentario` de MSV_Profedex.py.
 *
 * Python hace, en este orden:
 *   1. comentario.lower()
 *   2. unicodedata.normalize("NFD", ...)        -> separa "á" en "a" + acento
 *   3. quita los caracteres de categoría "Mn"   -> borra los acentos sueltos
 *   4. re.sub(r"[^a-zA-Z0-9\s]", "", ...)       -> deja solo letras ASCII, dígitos y espacios
 *   5. .split()                                  -> parte en palabras
 *   6. quita las palabras vacías (stopwords)
 *
 * Cada paso de abajo corresponde a uno de esos. Si el compañero cambia la
 * normalización en Python, hay que cambiarla aquí también o las predicciones
 * dejarán de coincidir.
 */
object NormalizadorMSV {

    /**
     * Caracteres que Python considera "espacio" (`str.isspace()` y `\s` en `re`).
     * OJO: el `\s` de Java/Kotlin solo reconoce 6 de ellos, por eso no usamos
     * `Regex("\\s")`: con un espacio "raro" (p. ej. el no separable   que
     * sale al copiar de WhatsApp) Kotlin juntaría dos palabras y Python no.
     * Lista obtenida de Python 3: [c for c in range(0x110000) if chr(c).isspace()]
     */
    private val ESPACIOS_PYTHON: Set<Int> = setOf(
        0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x1C, 0x1D, 0x1E, 0x1F, 0x20, 0x85, 0xA0,
        0x1680, 0x2000, 0x2001, 0x2002, 0x2003, 0x2004, 0x2005, 0x2006, 0x2007,
        0x2008, 0x2009, 0x200A, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000
    )

    private fun esEspacio(cp: Int) = cp in ESPACIOS_PYTHON

    /** Equivale a la clase `[a-zA-Z0-9]` del regex de Python (solo ASCII). */
    private fun esAlfanumericoAscii(cp: Int) =
        cp in 'a'.code..'z'.code || cp in 'A'.code..'Z'.code || cp in '0'.code..'9'.code

    /**
     * Pasos 1 a 5: devuelve las palabras limpias, SIN quitar stopwords.
     * (Es lo que hace `normalizar_palabras_vacias` en Python.)
     */
    fun limpiarYPartir(texto: String): List<String> {
        // 1. lower(). lowercase() de Kotlin usa reglas Unicode sin depender del idioma del teléfono.
        val minusculas = texto.lowercase()

        // 2. NFD: "é" -> "e" + "́" (acento combinable)
        val descompuesto = Normalizer.normalize(minusculas, Normalizer.Form.NFD)

        val palabras = mutableListOf<String>()
        val actual = StringBuilder()

        // Recorremos por "code points" (no por Char) para que los emojis,
        // que ocupan 2 Char en Kotlin, se traten como un solo carácter, igual que en Python.
        var i = 0
        while (i < descompuesto.length) {
            val cp = descompuesto.codePointAt(i)
            i += Character.charCount(cp)

            // 3. Quitar marcas "Mn" (acentos, diéresis, la tilde de la ñ...)
            if (Character.getType(cp) == Character.NON_SPACING_MARK.toInt()) continue

            when {
                // 4. Se conservan letras ASCII y dígitos...
                esAlfanumericoAscii(cp) -> actual.appendCodePoint(cp)
                // 5. ...y los espacios sirven para cortar palabras (como split() sin argumentos:
                //    varios espacios seguidos cuentan como uno y no salen palabras vacías).
                esEspacio(cp) -> if (actual.isNotEmpty()) {
                    palabras.add(actual.toString())
                    actual.setLength(0)
                }
                // 4. Todo lo demás (¡, ?, comas, emojis...) se borra SIN cortar la palabra,
                //    igual que re.sub(..., "") en Python: "hola,mundo" -> "holamundo".
                else -> Unit
            }
        }
        if (actual.isNotEmpty()) palabras.add(actual.toString())
        return palabras
    }

    /** Pasos 1 a 6: réplica de `normalizar_comentario(comentario)`. */
    fun normalizar(comentario: String, palabrasVacias: Set<String>): List<String> =
        limpiarYPartir(comentario).filter { it !in palabrasVacias }

    /**
     * Una palabra ya normalizada junto con cómo la escribió el alumno.
     * @param normal lo que ve el modelo: "examenes"
     * @param forma  lo que se le muestra al usuario: "exámenes"
     */
    data class Token(val normal: String, val forma: String)

    /**
     * Igual que [normalizar], pero recuerda la forma original de cada palabra
     * (con acentos y ñ) para poder mostrarla bonita en el resumen.
     *
     * Funciona porque la normalización nunca crea ni borra espacios: si partimos
     * el texto original por espacios y normalizamos cada pedazo, sale exactamente
     * la misma lista de palabras que con [normalizar] (hay una prueba que lo revisa).
     */
    fun normalizarConFormas(comentario: String, palabrasVacias: Set<String>): List<Token> {
        val tokens = mutableListOf<Token>()
        val pedazo = StringBuilder()

        fun cerrarPedazo() {
            if (pedazo.isEmpty()) return
            val original = pedazo.toString()
            pedazo.setLength(0)
            // Un pedazo sin espacios da 0 palabras (p. ej. "😅" o "!") o exactamente 1.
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
