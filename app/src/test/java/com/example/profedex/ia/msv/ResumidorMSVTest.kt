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
                assertTrue(texto, c.categoria in clasificador.clasificar(texto).categorias)
            }
        }
        // Multietiqueta: cada reseña aparece una vez por cada una de sus categorías.
        assertEquals(reseñas.sumOf { clasificador.clasificar(it).categorias.size },
            resumidor.analizar(reseñas).sumOf { it.comentarios.size })
        val llegaTarde = "Llega tarde y no entrega calificaciones a tiempo."
        assertEquals(listOf("Evaluación y actividades", "Organización y cumplimiento"),
            resumidor.analizar(reseñas).filter { llegaTarde in it.comentarios }.map { it.categoria }.sorted())
        assertTrue(resumidor.resumirTexto(reseñas).contains("de 7 reseñas"))  // el total no se duplica
    }

    @Test
    fun pesoMinimoEsElPercentil60DeCadaCategoria() {
        // Valores calculados en Python con el mismo JSON:
        // sorted(pesos > 0)[int(0.6 * (n - 1))] para cada categoría
        val esperado = doubleArrayOf(0.0389, 0.0320, 0.0378, 0.0354, 0.0353)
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
        // Calculado en Python: palabras por debajo / encima del percentil 60 de cada categoría.
        fun palabras(cat: String) = conFiltro.first { it.categoria == cat }.palabras.map { it.texto }
        val trato = palabras("Trato y atención al estudiante")
        assertTrue("explica" !in trato && "dudas" in trato && "asesorías" in trato)
        val organizacion = palabras("Organización y cumplimiento")
        assertTrue("entrega" !in organizacion && "tiempo" in organizacion)
        val evaluacion = palabras("Evaluación y actividades")
        assertTrue("llega" !in evaluacion && "exámenes" in evaluacion)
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
                // ngramas: el modelo nuevo también usa pares de palabras.
                for (p in clasificador.ngramas(NormalizadorMSV.normalizar(texto, modelo.palabrasVacias)).distinct()) {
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
            Esperado("Organización y cumplimiento", 6, 0.15913300000000002, 0.06496577520638593),
            Esperado("Evaluación y actividades", 5, 0.126411, 0.056532717820745176),
            Esperado("Trato y atención al estudiante", 5, 0.34677199999999997, 0.1550811529387114),
            Esperado("Organización y cumplimiento", 6, 0.23394500000000001, 0.09550764631256844),
            Esperado("Explicación y claridad", 6, 0.143126, 0.058430944820930864),
            Esperado("Explicación y claridad", 5, 0.238932, 0.10685363879999595),
            Esperado("Trato y atención al estudiante", 5, 0.36173599999999995, 0.16177325718177277),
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
