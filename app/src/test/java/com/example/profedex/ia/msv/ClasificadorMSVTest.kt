package com.example.profedex.ia.msv

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Compara la versión Kotlin contra resultados calculados con el código de
 * MSV_Profedex.py (normalizar_comentario + los pesos del JSON).
 * Si alguna prueba falla, Kotlin y Python ya no normalizan/predicen igual.
 */
class ClasificadorMSVTest {

    private val modelo = ModeloMSV.desdeJson(
        File("src/main/assets/pesos_palabras.json").readText(Charsets.UTF_8)
    )
    private val clasificador = ClasificadorMSV(modelo)

    private fun caso(comentario: String, tokens: List<String>, puntajes: DoubleArray, categoria: String) {
        val r = clasificador.clasificar(comentario)
        assertEquals("tokens de: $comentario", tokens, r.tokens)
        assertArrayEquals("puntajes de: $comentario", puntajes, modelo.categorias.map { r.puntajes.getValue(it) }.toDoubleArray(), 1e-9)
        assertEquals("categoría de: $comentario", categoria, r.categoria)
    }

    @Test
    fun ejemploDelScriptPython() = caso(
        "El profesor explica los conceptos de manera clara y responde a todas las preguntas de los estudiantes.",
        listOf("profesor", "explica", "conceptos", "clara", "responde", "todas", "preguntas", "estudiantes"),
        doubleArrayOf(-0.15457021756428863, -0.7698597106513737, -0.2415838692143566, -0.9219587364823605, 0.11554953409559993),
        "Trato y atención al estudiante"
    )

    @Test
    fun mayusculasAcentosSignosYEmoji() = caso(
        "¡Sus EXÁMENES son muy difíciles! Pero califica justo 😅",
        listOf("examenes", "muy", "dificiles", "califica", "justo"),
        doubleArrayOf(-0.3664072175642886, 0.10064528934862632, -0.5494108692143567, -0.2719997364823606, -0.35430446590440007),
        "Evaluación y actividades"
    )

    @Test
    fun enieSeVuelveN() = caso(
        "Llega tarde y no entrega calificaciones a tiempo; año perdido.",
        listOf("llega", "tarde", "no", "entrega", "calificaciones", "tiempo", "ano", "perdido"),
        doubleArrayOf(-0.4085212175642886, -0.28803071065137364, -0.5160708692143565, -0.2522177364823606, -0.3954444659044001),
        "Organización y cumplimiento"
    )

    @Test
    fun espaciosUnicodeCortanPalabrasComoEnPython() = caso(
        "Es muy amable, siempre atiende dudas en asesorías.",
        listOf("muy", "amable", "siempre", "atiende", "dudas", "asesorias"),
        doubleArrayOf(-0.33519021756428863, -0.45120571065137366, -0.5042888692143566, -0.14780573648236062, -0.16177546590440006),
        "Organización y cumplimiento"
    )

    @Test
    fun dieresisNumerosYRomanos() = caso(
        "Domina el tema: pingüino, ñandú, cálculo III y álgebra 2",
        listOf("domina", "tema", "pinguino", "nandu", "calculo", "iii", "algebra", "2"),
        doubleArrayOf(-0.3173702175642886, -0.28461071065137367, -0.2872668692143566, -0.30517273648236065, -0.3246784659044),
        "Evaluación y actividades"
    )

    @Test
    fun comentarioVacioSoloUsaSesgos() = caso(
        "",
        emptyList(),
        doubleArrayOf(-0.2525592175642886, -0.33421871065137365, -0.3330738692143566, -0.20289673648236062, -0.25897846590440005),
        "Organización y cumplimiento"
    )

    @Test
    fun palabraRepetidaCuentaUnaVez() {
        // binary=True en CountVectorizer
        val una = clasificador.clasificar("examenes dificiles")
        val repetida = clasificador.clasificar("examenes examenes examenes dificiles")
        assertEquals(una.puntajes, repetida.puntajes)
    }

    @Test
    fun ngramasRespetanElRango() {
        val bigramas = ClasificadorMSV(
            ModeloMSV(listOf("a", "b", "c"), DoubleArray(3), 1..2, emptySet(), emptyMap())
        )
        assertEquals(listOf("x", "y", "z", "x y", "y z"), bigramas.ngramas(listOf("x", "y", "z")))
    }
}
