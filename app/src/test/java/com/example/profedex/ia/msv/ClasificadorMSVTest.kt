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
        doubleArrayOf(-0.5155644280606188, -0.844747850046091, -1.3166741898508807, 0.726580588258594, -1.7074699128563073, 0.7803515129690775),
        "Trato y atención al estudiante",
        listOf("Explicación y claridad", "Trato y atención al estudiante")
    )

    @Test
    fun mayusculasAcentosSignosYEmoji() = caso(
        "¡Sus EXÁMENES son muy difíciles! Pero califica justo 😅",
        listOf("examenes", "muy", "dificiles", "califica", "justo"),  // "muy" volvió a no ser stopword
        doubleArrayOf(-1.3758358572600642, -1.0478875660409819, 2.120041248976811, -1.1117115924858874, -1.081104735783078, -1.2679887476659306),
        "Evaluación y actividades"
    )

    @Test
    fun enieSeVuelveN() = caso(
        "Llega tarde y no entrega calificaciones a tiempo; año perdido.",
        listOf("llega", "tarde", "no", "entrega", "calificaciones", "tiempo", "ano", "perdido"),
        doubleArrayOf(-0.3887185274320115, -1.2172945181418808, 0.6634383877454796, -1.630947891275716, 2.2457047842380624, -0.9810699705834522),
        "Organización y cumplimiento",
        listOf("Evaluación y actividades", "Organización y cumplimiento")  // dos categorías con score > 0
    )

    @Test
    fun espaciosUnicodeCortanPalabrasComoEnPython() = caso(
        "Es muy amable, siempre atiende dudas en asesorías.",
        listOf("muy", "amable", "siempre", "atiende", "dudas", "asesorias"),
        doubleArrayOf(-1.3076085222499036, -1.1871289534966172, -0.9608601788781533, -0.8921286087870413, -0.7414050720500602, 2.596234607521456),
        "Trato y atención al estudiante"
    )

    @Test
    fun dieresisNumerosYRomanos() = caso(
        "Domina el tema: pingüino, ñandú, cálculo III y álgebra 2",
        listOf("domina", "tema", "pinguino", "nandu", "calculo", "iii", "algebra", "2"),
        doubleArrayOf(-1.3517495, 1.5609275, -0.7748189999999999, -0.11123700000000002, -0.5584745, -1.2401455000000001),
        "Dominio de la materia"
    )

    @Test
    fun comentarioVacioSoloUsaSesgos() = caso(
        "",
        emptyList(),
        doubleArrayOf(-0.303239, -0.658404, -0.600567, -0.741797, -0.692276, -0.61943),
        // La más alta es la de groserías, pero sin pasar el umbral NO se marca como grosero.
        CATEGORIA_GROSERA,
        emptyList()   // vacío: sin categoría, no se muestra
    )

    @Test
    fun comentariosSinContenidoNoSonVisibles() {
        for (t in listOf("hola", "Ola!!", "el de la", "asdfgh", "😅")) {
            assertEquals(t, false, clasificador.clasificar(t).esVisible)
        }
        assertEquals(true, clasificador.clasificar("hola profe, explica muy bien").esVisible)
    }

    @Test
    fun groseriasSeDetectan() {
        assertEquals(true, clasificador.clasificar("El profe es un pinche baboso, no sirve").esGrosero)
        assertEquals(true, clasificador.clasificar("Qué mierda de clase wey").esGrosero)
        assertEquals(false, clasificador.clasificar("Sus exámenes son muy difíciles y deja demasiada tarea.").esGrosero)
        assertEquals(false, clasificador.clasificar("").esGrosero)
        assertEquals(true, modelo.normaL2)
    }

    @Test
    fun reglaDeRespaldoAtrapaGroseriaEnResenaLarga() {
        val larga = "Las clases son organizadas, explica los temas paso a paso y deja ejemplos claros " +
            "para repasar en casa antes del examen final"
        assertEquals(false, clasificador.clasificar(larga).esGrosero)
        assertEquals(true, clasificador.clasificar("$larga pero es un PINCHE").esGrosero)    // mayúsculas
        assertEquals(true, clasificador.clasificar("$larga, qué pendejos").esGrosero)        // variante
        assertEquals(true, clasificador.clasificar("$larga, es un imbécil").esGrosero)       // con acento
        // La regla no agrega falsos positivos. (Ojo: "a toda madre" SÍ lo marca el MSV solo, por el peso de "madre".)
        assertEquals(false, clasificador.clasificar("Seguro aprendes mucho en esta clase").esGrosero)
    }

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
