package com.example.profedex.ia.msv

// una palabra que pesa mucho en la categoria
data class PalabraClave(
    val rasgo: String,
    val texto: String,
    val peso: Double,
    val apariciones: Int,
    val aporte: Double
)

// que tanto representa un comentario a su categoria
data class ComentarioMSV(
    val texto: String,
    val puntajeSinSesgo: Double,
    val numPalabras: Int,
    val representatividad: Double
)

// todo lo que sale de analizar una categoria de un profe
data class ResumenCategoria(
    val categoria: String,
    val comentarios: List<String>,
    val detalle: List<ComentarioMSV>,
    val productoPunto: Double,
    val palabras: List<PalabraClave>
) {
    val masRepresentativo: ComentarioMSV get() = detalle.first()
}

// arma el resumen de los comentarios usando solo el modelo
class ResumidorMSV(
    private val modelo: ModeloMSV,
    private val percentilMinimo: Double = 0.6
) {
    init {
        require(percentilMinimo in 0.0..1.0) { "percentilMinimo debe estar entre 0.0 y 1.0" }
    }

    private val clasificador = ClasificadorMSV(modelo)

    // todas las palabras del modelo en orden
    val vocabulario: List<String> = modelo.pesos.keys.sorted()

    private val indice: Map<String, Int> = vocabulario.withIndex().associate { it.value to it.index }

    // peso de una palabra para una categoria
    private fun peso(rasgo: String, k: Int): Double {
        val w = modelo.pesos.getValue(rasgo)
        return if (modelo.categorias.size == 2) (if (k == 1) w[0] else -w[0]) else w[k]
    }

    // lo mismo pero con el sesgo
    private fun sesgo(k: Int): Double {
        val b = modelo.sesgos
        return if (modelo.categorias.size == 2) (if (k == 1) b[0] else -b[0]) else b[k]
    }

    // que tan representativo es un comentario
    fun puntuarComentario(comentario: String): Pair<Int, ComentarioMSV> {
        val r = clasificador.clasificar(comentario)
        val k = modelo.categorias.indexOf(r.categoria)
        return k to puntuar(r, comentario, k)
    }

    private fun puntuar(r: ResultadoMSV, comentario: String, k: Int): ComentarioMSV {
        val sinSesgo = r.puntajes.getValue(modelo.categorias[k]) - sesgo(k)
        val n = r.tokens.size
        val representatividad = if (n == 0) Double.NEGATIVE_INFINITY else sinSesgo / Math.sqrt(n.toDouble())
        return ComentarioMSV(comentario, sinSesgo, n, representatividad)
    }

    // un vector por categoria solo con los pesos positivos
    val vectoresPositivos: List<DoubleArray> = modelo.categorias.indices.map { k ->
        DoubleArray(vocabulario.size) { i -> peso(vocabulario[i], k).coerceAtLeast(0.0) }
    }

    // el peso minimo para que una palabra cuente como clave
    val pesoMinimo: DoubleArray = DoubleArray(modelo.categorias.size) { k ->
        val positivos = vectoresPositivos[k].filter { it > 0 }.sorted()
        if (positivos.isEmpty()) 0.0 else positivos[(percentilMinimo * (positivos.size - 1)).toInt()]
    }

    // en cuantos comentarios sale cada palabra
    fun vectorComentarios(tokensPorComentario: List<List<String>>): IntArray {
        val v = IntArray(vocabulario.size)
        for (tokens in tokensPorComentario) {
            for (rasgo in clasificador.ngramas(tokens).distinct()) {
                indice[rasgo]?.let { v[it]++ }
            }
        }
        return v
    }

    // producto punto de toda la vida
    fun productoPunto(a: DoubleArray, b: IntArray): Double {
        require(a.size == b.size) { "Los vectores deben medir lo mismo" }
        var suma = 0.0
        for (i in a.indices) suma += a[i] * b[i]
        return suma
    }

    // todo el proceso para los comentarios de un profe
    fun analizar(comentarios: List<String>, maxPalabras: Int = 4): List<ResumenCategoria> {
        data class Clasificado(
            val texto: String,
            val categoria: Int,
            val tokens: List<NormalizadorMSV.Token>,
            val puntuado: ComentarioMSV
        )

        val clasificados = comentarios.filter { it.isNotBlank() }.flatMap { c ->
            val r = clasificador.clasificar(c)
            if (r.esGrosero) return@flatMap emptyList()
            val tokens = NormalizadorMSV.normalizarConFormas(c, modelo.palabrasVacias)
            r.categorias.map { cat ->
                val k = modelo.categorias.indexOf(cat)
                Clasificado(c, k, tokens, puntuar(r, c, k))
            }
        }

        return clasificados.groupBy { it.categoria }.map { (k, grupoSinOrden) ->
            val grupo = grupoSinOrden.sortedByDescending { it.puntuado.representatividad }
            val tokens = grupo.map { g -> g.tokens.map { it.normal } }
            val vPesos = vectoresPositivos[k]
            val vComentarios = vectorComentarios(tokens)

            val formas = formasMasUsadas(grupo.map { it.tokens })
            val palabras = vocabulario.indices
                .filter { vPesos[it] > 0 && vPesos[it] >= pesoMinimo[k] && vComentarios[it] > 0 }
                .map { i ->
                    PalabraClave(
                        rasgo = vocabulario[i],
                        texto = formas[vocabulario[i]] ?: vocabulario[i],
                        peso = vPesos[i],
                        apariciones = vComentarios[i],
                        aporte = vPesos[i] * vComentarios[i]
                    )
                }
                .sortedByDescending { it.aporte }

            ResumenCategoria(
                categoria = modelo.categorias[k],
                comentarios = grupo.map { it.texto },
                detalle = grupo.map { it.puntuado },
                productoPunto = productoPunto(vPesos, vComentarios),
                palabras = palabras.take(maxPalabras)
            )
        }.sortedWith(compareByDescending<ResumenCategoria> { it.comentarios.size }.thenByDescending { it.productoPunto })
    }

    // para mostrar las palabras con acento como las escribieron
    private fun formasMasUsadas(comentarios: List<List<NormalizadorMSV.Token>>): Map<String, String> {
        val conteo = HashMap<String, HashMap<String, Int>>()
        for (tokens in comentarios) {
            for (n in modelo.rangoNgramas) {
                for (i in 0..tokens.size - n) {
                    val trozo = tokens.subList(i, i + n)
                    val rasgo = trozo.joinToString(" ") { it.normal }
                    val forma = trozo.joinToString(" ") { it.forma }
                    conteo.getOrPut(rasgo) { HashMap() }.merge(forma, 1, Int::plus)
                }
            }
        }
        return conteo.mapValues { (_, formas) -> formas.maxBy { it.value }.key }
    }

    // corta los comentarios muy largos
    private fun recortar(texto: String, maxCaracteres: Int = 160): String {
        if (texto.length <= maxCaracteres) return texto
        val corte = texto.lastIndexOf(' ', maxCaracteres).takeIf { it > 0 } ?: maxCaracteres
        return texto.substring(0, corte).trimEnd() + "…"
    }

    // arma el texto que sale en el perfil del profe
    fun resumirTexto(comentarios: List<String>, maxPalabras: Int = 4): String {
        val categorias = analizar(comentarios, maxPalabras)
        if (categorias.isEmpty()) return "Aún no hay reseñas para resumir."

        val total = comentarios.count { it.isNotBlank() && clasificador.clasificar(it).esVisible }
        val principal = categorias.first()

        return buildString {
            append("Los alumnos hablan sobre todo de ${principal.categoria} ")
            append("(${principal.comentarios.size} de $total reseñas).")
            for (c in categorias) {
                append("\n\n• ${c.categoria} — ${c.comentarios.size} ")
                append(if (c.comentarios.size == 1) "reseña" else "reseñas")
                append("\n   -${recortar(c.masRepresentativo.texto.trim())}-")
            }
        }
    }
}
