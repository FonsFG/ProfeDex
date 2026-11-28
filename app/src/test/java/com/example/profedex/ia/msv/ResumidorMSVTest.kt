package com.example.profedex.ia.msv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ResumidorMSVTest {

    private val modelo = ModeloMSV.desdeJson(
        File("src/main/assets/pesos_palabras.json").readText(Charsets.UTF_8)
    )
    private val resumidor = ResumidorMSV(modelo)
    private val clasificador = ClasificadorMSV(modelo)

    private val reseñas = listOf(
        "Explica muy bien, con ejemplos claros y paso a paso.",
        "Sus exámenes son muy difíciles y deja demasiada tarea.",
        "Siempre es amable y atiende dudas en asesorías.",
        "Llega tarde y no entrega calificaciones a tiempo.",
        "Domina el tema, se nota que sabe muchísimo de la materia.",
        "Los exámenes no se parecen a lo que ve en clase.",
        "¡Explica clarísimo! Resuelve todas las dudas 😅",
    )

    @Test
    fun vectoresPositivosSoloTienenPesosMayoresACeroDelJson() {
        for ((k, vector) in resumidor.vectoresPositivos.withIndex()) {
            assertEquals(resumidor.vocabulario.size, vector.size)
            for ((i, palabra) in resumidor.vocabulario.withIndex()) {
                val delJson = modelo.pesos.getValue(palabra)[k]
                assertEquals(if (delJson > 0) delJson else 0.0, vector[i], 0.0)
            }
        }
    }

    @Test
    fun cadaComentarioQuedaEnLaCategoriaQueDiceElMSV() {
        for (c in resumidor.analizar(reseñas)) {
            for (texto in c.comentarios) {
                assertEquals(texto, clasificador.clasificar(texto).categoria, c.categoria)
            }
        }
        assertEquals(reseñas.size, resumidor.analizar(reseñas).sumOf { it.comentarios.size })
    }

    @Test
    fun pesoMinimoEsElPercentil60DeCadaCategoria() {
        // Valores calculados en Python con el mismo JSON:
        // sorted(pesos > 0)[int(0.6 * (n - 1))] para cada categoría
        val esperado = doubleArrayOf(0.0607, 0.0779, 0.0734, 0.0620, 0.0670)
        org.junit.Assert.assertArrayEquals(esperado, resumidor.pesoMinimo, 0.00005)
        // Sin filtro, el mínimo es el peso positivo más pequeño: no se descarta ninguno.
        val sinFiltro = ResumidorMSV(modelo, percentilMinimo = 0.0)
        for (k in modelo.categorias.indices) {
            assertEquals(sinFiltro.vectoresPositivos[k].filter { it > 0 }.min(), sinFiltro.pesoMinimo[k], 0.0)
        }
    }

    @Test
    fun filtroQuitaPalabrasDebilesPeroNoCambiaElProductoPunto() {
        val sinFiltro = ResumidorMSV(modelo, percentilMinimo = 0.0).analizar(reseñas, Int.MAX_VALUE)
        val conFiltro = resumidor.analizar(reseñas, Int.MAX_VALUE)
        assertEquals(sinFiltro.map { it.categoria }, conFiltro.map { it.categoria })

        for ((a, b) in sinFiltro.zip(conFiltro)) {
            val k = modelo.categorias.indexOf(b.categoria)
            assertEquals(a.productoPunto, b.productoPunto, 0.0)
            assertTrue(b.palabras.all { it.peso >= resumidor.pesoMinimo[k] })
            // Lo que se quitó es exactamente lo que estaba por debajo del mínimo.
            assertEquals(a.palabras.filter { it.peso >= resumidor.pesoMinimo[k] }, b.palabras)
        }
        val todas = conFiltro.flatMap { c -> c.palabras.map { it.texto } }
        for (debil in listOf("muy", "clase", "entrega", "nota", "deja")) {
            assertTrue("«$debil» debió filtrarse", debil !in todas)
        }
        for (fuerte in listOf("exámenes", "dudas", "asesorías", "claros", "tiempo")) {
            assertTrue("«$fuerte» debió quedarse", fuerte in todas)
        }
    }

    @Test
    fun productoPuntoCoincideConLaSumaHechaAMano() {
        // Sin filtro, para que la suma de aportes sea el producto punto completo.
        val resumidor = ResumidorMSV(modelo, percentilMinimo = 0.0)
        for (c in resumidor.analizar(reseñas, maxPalabras = Int.MAX_VALUE)) {
            val k = modelo.categorias.indexOf(c.categoria)
            // Cálculo directo, sin vectores: por cada palabra distinta de cada comentario,
            // sumar su peso del JSON si es positivo.
            var esperado = 0.0
            for (texto in c.comentarios) {
                for (p in NormalizadorMSV.normalizar(texto, modelo.palabrasVacias).distinct()) {
                    val w = modelo.pesos[p]?.get(k) ?: 0.0
                    if (w > 0) esperado += w
                }
            }
            assertEquals(esperado, c.productoPunto, 1e-9)
            // Y el producto punto es exactamente la suma de los aportes de sus palabras.
            assertEquals(c.productoPunto, c.palabras.sumOf { it.aporte }, 1e-9)
            // Las palabras salen de mayor a menor aporte y todas tienen peso positivo.
            assertEquals(c.palabras.sortedByDescending { it.aporte }, c.palabras)
            assertTrue(c.palabras.all { it.peso > 0 && it.apariciones > 0 })
        }
    }

    @Test
    fun formasConAcentosDanLasMismasPalabrasQueNormalizar() {
        val casos = reseñas + listOf(
            "Es muy amable, siempre atiende dudas en asesorías.",
            "Domina el tema: pingüino, ñandú, cálculo III y álgebra 2",
            "hola,mundo   ¡¡¡   !!!  ",
        )
        for (c in casos) {
            assertEquals(c,
                NormalizadorMSV.normalizar(c, modelo.palabrasVacias),
                NormalizadorMSV.normalizarConFormas(c, modelo.palabrasVacias).map { it.normal })
        }
        val formas = NormalizadorMSV.normalizarConFormas("Sus EXÁMENES, ¡difíciles!", modelo.palabrasVacias)
        assertEquals(listOf("exámenes", "difíciles"), formas.map { it.forma })
    }

    @Test
    fun representatividadCoincideConPython() {
        // Calculado en Python: (decision_function de su categoría − b) / sqrt(len(normalizar_comentario(c)))
        data class Esperado(val categoria: String, val n: Int, val sinSesgo: Double, val rep: Double)
        val esperados = listOf(
            Esperado("Dominio de la materia", 7, 0.142289, 0.05378018690000993),
            Esperado("Evaluación y actividades", 6, 0.413054, 0.16862858936926048),
            Esperado("Trato y atención al estudiante", 5, 0.11717, 0.05240001698473007),
            Esperado("Organización y cumplimiento", 6, -0.049321000000000004, -0.02013521393396819),
            Esperado("Trato y atención al estudiante", 6, 0.0006659999999999999, 0.0002718933614489328),
            Esperado("Evaluación y actividades", 5, 0.15842499999999995, 0.07084981386708081),
            Esperado("Trato y atención al estudiante", 5, 0.174764, 0.07815683680395465),
        )
        for ((texto, e) in reseñas.zip(esperados)) {
            val (k, p) = resumidor.puntuarComentario(texto)
            assertEquals(texto, e.categoria, modelo.categorias[k])
            assertEquals(texto, e.n, p.numPalabras)
            assertEquals(texto, e.sinSesgo, p.puntajeSinSesgo, 1e-9)
            assertEquals(texto, e.rep, p.representatividad, 1e-9)
        }
    }

    @Test
    fun elMasRepresentativoVaPrimeroEnCadaCategoria() {
        for (c in resumidor.analizar(reseñas)) {
            val reps = c.detalle.map { it.representatividad }
            assertEquals(c.categoria, reps.sortedDescending(), reps)
            assertEquals(c.detalle.map { it.texto }, c.comentarios)
            assertEquals(c.comentarios.first(), c.masRepresentativo.texto)
        }
        val trato = resumidor.analizar(reseñas).first { it.categoria == "Trato y atención al estudiante" }
        // 0.078 > 0.052 > 0.0003 (ver valores de Python arriba)
        assertEquals("¡Explica clarísimo! Resuelve todas las dudas 😅", trato.masRepresentativo.texto)
    }

    @Test
    fun comentarioSinPalabrasNoSeEligePrimero() {
        // "el de la" son puras stopwords: 0 palabras tras normalizar.
        val (_, p) = resumidor.puntuarComentario("el de la")
        assertEquals(0, p.numPalabras)
        assertEquals(Double.NEGATIVE_INFINITY, p.representatividad, 0.0)
    }

    @Test
    fun sinReseñas() {
        assertEquals("Aún no hay reseñas para resumir.", resumidor.resumirTexto(emptyList()))
        assertEquals("Aún no hay reseñas para resumir.", resumidor.resumirTexto(listOf("  ")))
    }

    @Test
    fun imprimeEjemploDeResumen() {
        // No revisa nada: solo deja ver cómo queda el texto, en app/build/ejemplo-resumen.txt
        // (se escribe en archivo UTF-8 porque la consola de Windows corta el texto en los emojis).
        val texto = buildString {
            appendLine(resumidor.resumirTexto(reseñas))
            appendLine()
            for (c in resumidor.analizar(reseñas)) {
                appendLine("${c.categoria}: producto punto = ${"%.4f".format(c.productoPunto)}")
                c.detalle.forEach { appendLine("   [${"%.4f".format(it.representatividad)}] = ${"%.4f".format(it.puntajeSinSesgo)} / √${it.numPalabras}  ${it.texto}") }
                c.palabras.forEach { appendLine("   ${it.texto}: peso ${"%.4f".format(it.peso)} × ${it.apariciones} = ${"%.4f".format(it.aporte)}") }
            }
        }
        File("build/ejemplo-resumen.txt").writeText(texto, Charsets.UTF_8)
    }
}
