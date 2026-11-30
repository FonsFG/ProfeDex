package com.example.profedex.ia.msv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

// casos que encontro la prueba del usuario tonto
class GroseriasRespaldoTest {

    private val clasificador = ClasificadorMSV(
        ModeloMSV.desdeJson(File("src/main/assets/pesos_palabras.json").readText(Charsets.UTF_8))
    )

    private fun censurado(comentario: String) =
        assertTrue("debería censurarse: $comentario", clasificador.clasificar(comentario).esGrosero)

    private fun noCensurado(comentario: String) =
        assertFalse("NO debería censurarse: $comentario", clasificador.clasificar(comentario).esGrosero)

    @Test fun numerosEnLugarDeLetras() {
        censurado("es un p3nd3j0 el profe")
        censurado("el profe es un 1d10t4")
    }

    @Test fun letrasAlargadasYDiminutivos() {
        censurado("es un pendejoooo")
        censurado("es un pendejito")
        censurado("es un p*ndejo")
    }

    @Test fun variantesQueSeColaban() {
        censurado("hijueputa no explica")
        censurado("el pinchi profe no explica")
        censurado("es bien mamon")
    }

    @Test fun palabrasDeBiologiaNoSonGroserias() {
        noCensurado("explica muy bien el ciclo de vida del parásito en biología")
        noCensurado("en la práctica vimos una babosa al microscopio, muy buena clase")
    }

    @Test fun pareceGroseriaNoMarcaPalabrasNormales() {
        listOf("explica", "puntual", "examen", "10", "1010", "perro", "llega", "profe").forEach {
            assertFalse(it, pareceGroseria(it))
        }
    }
}
