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
        doubleArrayOf(-0.9976830132032277, -0.49508658941645245, -0.6623439649247297, 0.7967932762179144, -1.218997344452097, 0.1897362560566797),
        "Explicación y claridad",
        listOf("Explicación y claridad", "Trato y atención al estudiante")
    )

    @Test
    fun mayusculasAcentosSignosYEmoji() = caso(
        "¡Sus EXÁMENES son muy difíciles! Pero califica justo 😅",
        listOf("examenes", "muy", "dificiles", "califica", "justo"),  // "muy" volvió a no ser stopword
        doubleArrayOf(-1.1334328972360934, -1.0229538202365809, 1.2328018821780238, -0.8120374690099729, -0.8356124263530078, -0.7795131873748311),
        "Evaluación y actividades"
    )

    @Test
    fun enieSeVuelveN() = caso(
        "Llega tarde y no entrega calificaciones a tiempo; año perdido.",
        listOf("llega", "tarde", "no", "entrega", "calificaciones", "tiempo", "ano", "perdido"),
        doubleArrayOf(-0.7287441650133248, -1.1530736905678491, 0.6881064354656341, -1.148319112143366, 1.8425851673388824, -0.8135984241169484),
        "Organización y cumplimiento",
        listOf("Evaluación y actividades", "Organización y cumplimiento")  // dos categorías con score > 0
    )

    @Test
    fun espaciosUnicodeCortanPalabrasComoEnPython() = caso(
        "Es muy amable, siempre atiende dudas en asesorías.",
        listOf("muy", "amable", "siempre", "atiende", "dudas", "asesorias"),
        doubleArrayOf(-1.272490021685604, -0.9585600008851347, -0.6335035446843647, -0.5387193210273211, -0.2604971378932359, 1.3953597696137299),
        "Trato y atención al estudiante"
    )

    @Test
    fun dieresisNumerosYRomanos() = caso(
        "Domina el tema: pingüino, ñandú, cálculo III y álgebra 2",
        listOf("domina", "tema", "pinguino", "nandu", "calculo", "iii", "algebra", "2"),
        doubleArrayOf(-0.9304597486410612, 1.4098936561972977, -1.0044470311007143, -0.1585904330899388, -0.6286330414069623, -0.891435632540933),
        "Dominio de la materia"
    )

    @Test
    fun comentarioVacioSoloUsaSesgos() = caso(
        "",
        emptyList(),
        doubleArrayOf(-0.359219, -0.572084, -0.431577, -0.555502, -0.509905, -0.495423),
        // La más alta es la de groserías, pero sin pasar el umbral NO se marca como grosero.
        CATEGORIA_GROSERA,
        listOf("Evaluación y actividades")
    )

    @Test
    fun groseriasSeDetectan() {
        assertEquals(true, clasificador.clasificar("El profe es un pinche baboso, no sirve").esGrosero)
        assertEquals(true, clasificador.clasificar("Qué mierda de clase wey").esGrosero)
        assertEquals(false, clasificador.clasificar("Sus exámenes son muy difíciles y deja demasiada tarea.").esGrosero)
        assertEquals(false, clasificador.clasificar("").esGrosero)
        assertEquals(true, modelo.normaL2)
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
