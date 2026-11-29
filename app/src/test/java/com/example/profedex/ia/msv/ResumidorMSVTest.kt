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
        val esperado = doubleArrayOf(0.4306, 0.3867, 0.2963, 0.3421, 0.3230, 0.3407)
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
        assertTrue("dudas" in trato && "asesorías" in trato)
        val dominio = palabras("Dominio de la materia")
        assertTrue("nota sabe" !in dominio && "sabe" in dominio)
        val evaluacion = palabras("Evaluación y actividades")
        assertTrue("tarde" !in evaluacion && "exámenes" in evaluacion)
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
            Esperado("Explicación y claridad", 7, 3.8232963138374614, 1.445070176417697),
            Esperado("Evaluación y actividades", 6, 2.4484343333333336, 0.9995691308963617),
            Esperado("Trato y atención al estudiante", 5, 3.639288287245625, 1.6275391999999997),
            Esperado("Organización y cumplimiento", 6, 3.096883666666667, 1.2642974626821266),
            Esperado("Dominio de la materia", 6, 3.8593146666666662, 1.57555861502878),
            Esperado("Evaluación y actividades", 5, 1.496902, 0.669434925531078),
            Esperado("Explicación y claridad", 5, 2.358421592306218, 1.0547181999999997),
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
        val trato = resumidor.analizar(reseñas).first { it.categoria == "Explicación y claridad" }
        // 0.948 > 0.808 (ver valores de Python arriba)
        assertEquals("Explica muy bien, con ejemplos claros y paso a paso.", trato.masRepresentativo.texto)
    }

    @Test
    fun comentarioSinPalabrasNoSeEligePrimero() {
        // "el de la" son puras stopwords: 0 palabras tras normalizar.
        val (_, p) = resumidor.puntuarComentario("el de la")
        assertEquals(0, p.numPalabras)
        assertEquals(Double.NEGATIVE_INFINITY, p.representatividad, 0.0)
    }

    @Test
    fun groseriasNoEntranAlResumen() {
        val conGroseria = reseñas + "El profe es un pinche baboso, no sirve"
        assertEquals(resumidor.analizar(reseñas), resumidor.analizar(conGroseria))
        assertTrue(resumidor.resumirTexto(conGroseria).contains("de 7 reseñas"))
        assertTrue(resumidor.analizar(conGroseria).none { it.categoria == CATEGORIA_GROSERA })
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
