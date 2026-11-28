package com.example.profedex.ia.msv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RankingMSVTest {

    private val modelo = ModeloMSV.desdeJson(
        File("src/main/assets/pesos_palabras.json").readText(Charsets.UTF_8)
    )
    private val clasificador = ClasificadorMSV(modelo)

    // Comentarios cuya categoría ya se comprobó contra Python en ResumidorMSVTest.
    private val eval1 = "Sus exámenes son muy difíciles y deja demasiada tarea."
    private val eval2 = "Los exámenes no se parecen a lo que ve en clase."
    private val trato1 = "Siempre es amable y atiende dudas en asesorías."
    private val trato2 = "¡Explica clarísimo! Resuelve todas las dudas 😅"
    private val orga = "Llega tarde y no entrega calificaciones a tiempo."

    private data class Profe(val nombre: String, val comentarios: List<String>)

    private fun ranking(profes: List<Profe>, max: Int = 10) =
        rankingPorCategoria(clasificador, modelo.categorias, profes, max) { it.comentarios }

    private fun nombres(r: List<CategoriaRanking<Profe>>, categoria: String) =
        r.first { it.categoria == categoria }.ranking.map { it.elemento.nombre to it.comentarios }

    @Test
    fun comentariosDePruebaCaenDondeEsperamos() {
        assertEquals("Evaluación y actividades", clasificador.clasificar(eval1).categoria)
        assertEquals("Evaluación y actividades", clasificador.clasificar(eval2).categoria)
        assertEquals("Trato y atención al estudiante", clasificador.clasificar(trato1).categoria)
        assertEquals("Trato y atención al estudiante", clasificador.clasificar(trato2).categoria)
        assertEquals("Organización y cumplimiento", clasificador.clasificar(orga).categoria)
    }

    @Test
    fun ordenaPorNumeroDeComentariosEnLaCategoria() {
        val r = ranking(listOf(
            Profe("Ana", listOf(eval1, eval2, trato1)),
            Profe("Beto", listOf(eval1)),
            Profe("Caro", emptyList()),
            Profe("Dani", listOf(trato1, trato2, "   ")),   // el blanco no cuenta
        ))

        // Siempre sale una entrada por categoría del modelo, en el orden del JSON.
        assertEquals(modelo.categorias, r.map { it.categoria })

        assertEquals(listOf("Ana" to 2, "Beto" to 1), nombres(r, "Evaluación y actividades"))
        assertEquals(listOf("Dani" to 2, "Ana" to 1), nombres(r, "Trato y atención al estudiante"))
        assertTrue(nombres(r, "Organización y cumplimiento").isEmpty())

        val evaluacion = r.first { it.categoria == "Evaluación y actividades" }
        assertEquals(3, evaluacion.totalComentarios)
        assertEquals(3, evaluacion.ranking.first().total)   // Ana tiene 3 comentarios en total
        assertEquals(2, r.first { it.categoria == "Trato y atención al estudiante" }.ranking.first().total)
    }

    @Test
    fun enEmpateGanaQuienTieneMayorProporcion() {
        val r = ranking(listOf(
            Profe("Muchos", listOf(eval1, trato1, trato2, orga)),  // 1 de 4 en Evaluación
            Profe("Pocos", listOf(eval2)),                         // 1 de 1 en Evaluación
        ))
        assertEquals(listOf("Pocos" to 1, "Muchos" to 1), nombres(r, "Evaluación y actividades"))
    }

    @Test
    fun respetaElMaximoPorCategoria() {
        val profes = (1..15).map { Profe("P$it", listOf(eval1)) }
        val evaluacion = ranking(profes, max = 10).first { it.categoria == "Evaluación y actividades" }
        assertEquals(10, evaluacion.ranking.size)
        assertEquals(15, evaluacion.totalComentarios)   // el total sí cuenta a todos
        assertEquals((1..10).map { "P$it" }, evaluacion.ranking.map { it.elemento.nombre })
    }
}
