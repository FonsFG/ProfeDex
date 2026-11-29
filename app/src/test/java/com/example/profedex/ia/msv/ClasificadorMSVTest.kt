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

    private fun caso(comentario: String, tokens: List<String>, puntajes: DoubleArray, categoria: String,
                     categorias: List<String> = listOf(categoria)) {
        val r = clasificador.clasificar(comentario)
        assertEquals("tokens de: $comentario", tokens, r.tokens)
        assertArrayEquals("puntajes de: $comentario", puntajes, modelo.categorias.map { r.puntajes.getValue(it) }.toDoubleArray(), 1e-9)
        assertEquals("categoría de: $comentario", categoria, r.categoria)
        assertEquals("categorías (multietiqueta) de: $comentario", categorias, r.categorias)
    }

    @Test
    fun ejemploDelScriptPython() = caso(
        "El profesor explica los conceptos de manera clara y responde a todas las preguntas de los estudiantes.",
        listOf("profesor", "explica", "conceptos", "clara", "responde", "todas", "preguntas", "estudiantes"),
        doubleArrayOf(-0.2224357800433865, -0.19642285346637817, -0.19564150672542915, -0.358438118450072, -0.09164670529932599),
        "Trato y atención al estudiante"
    )

    @Test
    fun mayusculasAcentosSignosYEmoji() = caso(
        "¡Sus EXÁMENES son muy difíciles! Pero califica justo 😅",
        listOf("examenes", "dificiles", "califica", "justo"),  // "muy" ahora es stopword
        doubleArrayOf(-0.21590478004338648, 0.008460146533621826, -0.24083950672542914, -0.05839511845007206, -0.19582570529932597),
        "Evaluación y actividades"
    )

    @Test
    fun enieSeVuelveN() = caso(
        "Llega tarde y no entrega calificaciones a tiempo; año perdido.",
        listOf("llega", "tarde", "no", "entrega", "calificaciones", "tiempo", "ano", "perdido"),
        doubleArrayOf(-0.1990197800433865, 0.05985514653362181, -0.13445250672542913, 0.22158188154992794, -0.22645370529932596),
        "Organización y cumplimiento",
        listOf("Evaluación y actividades", "Organización y cumplimiento")  // dos categorías con score > 0
    )

    @Test
    fun espaciosUnicodeCortanPalabrasComoEnPython() = caso(
        "Es muy amable, siempre atiende dudas en asesorías.",
        listOf("amable", "siempre", "atiende", "dudas", "asesorias"),
        doubleArrayOf(-0.2825327800433865, -0.045248853466378164, -0.3079365067254291, -0.05888611845007206, 0.182532294700674),
        "Trato y atención al estudiante"
    )

    @Test
    fun dieresisNumerosYRomanos() = caso(
        "Domina el tema: pingüino, ñandú, cálculo III y álgebra 2",
        listOf("domina", "tema", "pinguino", "nandu", "calculo", "iii", "algebra", "2"),
        doubleArrayOf(-0.25245278004338645, -0.13843085346637818, -0.008711506725429141, -0.10260611845007206, -0.25169070529932597),
        "Explicación y claridad"
    )

    @Test
    fun comentarioVacioSoloUsaSesgos() = caso(
        "",
        emptyList(),
        doubleArrayOf(-0.16474278004338647, -0.10002685346637817, -0.20001450672542914, -0.012363118450072055, -0.16423970529932597),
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
