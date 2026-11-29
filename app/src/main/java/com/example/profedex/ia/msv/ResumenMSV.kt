package com.example.profedex.ia.msv

/**
 * Una palabra (o par de palabras, si el modelo usa bigramas) que destaca en una categoría.
 *
 * @param rasgo       como la ve el modelo: "examenes"
 * @param texto       como se muestra: "exámenes" (la forma que más usaron los alumnos)
 * @param peso        su peso POSITIVO en el vector de la categoría
 * @param apariciones en cuántos comentarios de la categoría aparece
 * @param aporte      peso × apariciones: lo que suma esta palabra al producto punto
 */
data class PalabraClave(
    val rasgo: String,
    val texto: String,
    val peso: Double,
    val apariciones: Int,
    val aporte: Double
)

/**
 * Qué tan representativo es un comentario de la categoría en la que quedó.
 *
 * @param texto            el comentario tal como lo escribió el alumno
 * @param puntajeSinSesgo  w·x de su categoría: el puntaje de la clasificación SIN sumar el sesgo b
 *                         (con TODOS los pesos, positivos y negativos, no solo los > 0)
 * @param numPalabras      cuántas palabras quedan tras normalizar (se cuentan las repetidas
 *                         y también las que no están en el vocabulario del modelo)
 * @param representatividad puntajeSinSesgo / √numPalabras. Dividir entre la raíz evita que
 *                         un comentario gane solo por ser largo y acumular muchos pesos.
 *                         Si el comentario queda sin palabras vale -∞ (nunca se elige primero).
 */
data class ComentarioMSV(
    val texto: String,
    val puntajeSinSesgo: Double,
    val numPalabras: Int,
    val representatividad: Double
)

/**
 * Resultado de analizar UNA categoría para UN profesor.
 *
 * @param comentarios   los comentarios que el MSV clasificó en esta categoría,
 *                      del más representativo al menos
 * @param detalle       los mismos comentarios con su puntaje y representatividad, en el mismo orden
 * @param productoPunto vectorPositivo · vectorComentarios
 * @param palabras      las palabras que más aportan al producto punto, de mayor a menor
 */
data class ResumenCategoria(
    val categoria: String,
    val comentarios: List<String>,
    val detalle: List<ComentarioMSV>,
    val productoPunto: Double,
    val palabras: List<PalabraClave>
) {
    /** El comentario con mayor representatividad: el que se muestra primero. */
    val masRepresentativo: ComentarioMSV get() = detalle.first()
}

/**
 * Resumen de las reseñas de un profesor hecho SOLO con el MSV (sin Firebase ni internet).
 *
 * Procedimiento, para cada profesor:
 *  1. Se clasifica cada comentario con el MSV -> así sabemos a qué categoría pertenece.
 *  2. Para cada categoría hay un vector de pesos con SOLO los pesos > 0 del JSON
 *     (los demás valen 0). Los pesos positivos son las palabras que empujan
 *     un comentario HACIA esa categoría.
 *  3. Con los comentarios de esa categoría se arma otro vector del mismo tamaño:
 *     en cada posición, en cuántos comentarios aparece esa palabra.
 *  4. Producto punto de ambos vectores. Cada término (peso × apariciones) es el
 *     "aporte" de una palabra; las de mayor aporte son las más representativas.
 *
 * Ambos vectores usan el mismo "vocabulario" (las palabras del JSON, en orden
 * alfabético), así la posición i de un vector y la del otro hablan de la misma palabra.
 *
 * @param percentilMinimo filtro de palabras clave débiles (de 0.0 a 1.0). Con 0.6, una
 *   palabra solo puede ser "palabra clave" si su peso está en el 40 % más alto de los
 *   pesos positivos de SU categoría. Así se van palabras genéricas como "muy" o "clase",
 *   que tienen un peso positivo pero casi cero. Se usa un percentil y no un número fijo
 *   para que siga funcionando si el modelo se reentrena y los pesos cambian de escala.
 *   Con 0.0 no se filtra nada. El filtro solo afecta las palabras que se MUESTRAN:
 *   el producto punto se sigue calculando con el vector positivo completo.
 */
class ResumidorMSV(
    private val modelo: ModeloMSV,
    private val percentilMinimo: Double = 0.6
) {
    init {
        require(percentilMinimo in 0.0..1.0) { "percentilMinimo debe estar entre 0.0 y 1.0" }
    }

    private val clasificador = ClasificadorMSV(modelo)

    /** Vocabulario: posición -> palabra. Mismo orden en todos los vectores. */
    val vocabulario: List<String> = modelo.pesos.keys.sorted()

    /** Palabra -> posición en el vocabulario. */
    private val indice: Map<String, Int> = vocabulario.withIndex().associate { it.value to it.index }

    /**
     * Peso de un rasgo para la categoría k.
     * Con 3 o más categorías hay una columna por categoría. Con 2 (caso binario de
     * scikit-learn) hay una sola columna: positivo favorece a la categoría 1 y
     * negativo a la 0, por eso para la 0 se usa el peso con signo cambiado.
     */
    private fun peso(rasgo: String, k: Int): Double {
        val w = modelo.pesos.getValue(rasgo)
        return if (modelo.categorias.size == 2) (if (k == 1) w[0] else -w[0]) else w[k]
    }

    /** Sesgo b de la categoría k (mismo truco de signo que [peso] en el caso binario). */
    private fun sesgo(k: Int): Double {
        val b = modelo.sesgos
        return if (modelo.categorias.size == 2) (if (k == 1) b[0] else -b[0]) else b[k]
    }

    /**
     * Representatividad de un comentario para la categoría en la que lo puso el MSV:
     * (puntaje de la clasificación − b) / √(número de palabras normalizadas).
     */
    fun puntuarComentario(comentario: String): Pair<Int, ComentarioMSV> {
        val r = clasificador.clasificar(comentario)
        val k = modelo.categorias.indexOf(r.categoria)
        return k to puntuar(r, comentario, k)
    }

    /** Lo mismo, pero para la categoría k (en multietiqueta un comentario tiene varias). */
    private fun puntuar(r: ResultadoMSV, comentario: String, k: Int): ComentarioMSV {
        val sinSesgo = r.puntajes.getValue(modelo.categorias[k]) - sesgo(k)   // w·x + b − b = w·x
        val n = r.tokens.size
        val representatividad = if (n == 0) Double.NEGATIVE_INFINITY else sinSesgo / Math.sqrt(n.toDouble())
        return ComentarioMSV(comentario, sinSesgo, n, representatividad)
    }

    /**
     * Paso 2: un vector por categoría con los pesos > 0 del JSON; el resto en 0.
     * vectoresPositivos[k][i] = peso de vocabulario[i] en la categoría k, si es > 0.
     */
    val vectoresPositivos: List<DoubleArray> = modelo.categorias.indices.map { k ->
        DoubleArray(vocabulario.size) { i -> peso(vocabulario[i], k).coerceAtLeast(0.0) }
    }

    /**
     * Peso mínimo para que una palabra cuente como palabra clave, uno por categoría:
     * el percentil [percentilMinimo] de los pesos > 0 de esa categoría.
     * (Mismo cálculo que en Python: ordenar y tomar la posición int(p * (n - 1)).)
     */
    val pesoMinimo: DoubleArray = DoubleArray(modelo.categorias.size) { k ->
        val positivos = vectoresPositivos[k].filter { it > 0 }.sorted()
        if (positivos.isEmpty()) 0.0 else positivos[(percentilMinimo * (positivos.size - 1)).toInt()]
    }

    /**
     * Paso 3: vector de los comentarios de una categoría.
     * Cada comentario cuenta como mucho 1 vez por palabra (igual que binary=True
     * del modelo), así una palabra repetida en un solo comentario no domina.
     */
    fun vectorComentarios(tokensPorComentario: List<List<String>>): IntArray {
        val v = IntArray(vocabulario.size)
        for (tokens in tokensPorComentario) {
            for (rasgo in clasificador.ngramas(tokens).distinct()) {
                indice[rasgo]?.let { v[it]++ }   // palabra fuera del vocabulario -> se ignora
            }
        }
        return v
    }

    /** Paso 4: producto punto clásico  a·b = Σ a[i]·b[i]. */
    fun productoPunto(a: DoubleArray, b: IntArray): Double {
        require(a.size == b.size) { "Los vectores deben medir lo mismo" }
        var suma = 0.0
        for (i in a.indices) suma += a[i] * b[i]
        return suma
    }

    /**
     * Pasos 1-4 para todos los comentarios de un profesor.
     * Devuelve solo las categorías que tienen al menos un comentario,
     * de la más mencionada a la menos.
     *
     * @param maxPalabras cuántas palabras representativas guardar por categoría
     */
    fun analizar(comentarios: List<String>, maxPalabras: Int = 4): List<ResumenCategoria> {
        // Paso 1: clasificar. Guardamos también los tokens con su forma original.
        data class Clasificado(
            val texto: String,
            val categoria: Int,
            val tokens: List<NormalizadorMSV.Token>,
            val puntuado: ComentarioMSV
        )

        // Multietiqueta: el comentario entra en CADA una de sus categorías (score > 0).
        val clasificados = comentarios.filter { it.isNotBlank() }.flatMap { c ->
            val r = clasificador.clasificar(c)
            if (r.esGrosero) return@flatMap emptyList()   // con groserías: no entra al resumen
            val tokens = NormalizadorMSV.normalizarConFormas(c, modelo.palabrasVacias)
            r.categorias.map { cat ->
                val k = modelo.categorias.indexOf(cat)
                Clasificado(c, k, tokens, puntuar(r, c, k))
            }
        }

        return clasificados.groupBy { it.categoria }.map { (k, grupoSinOrden) ->
            // El más representativo primero. sortedByDescending es estable:
            // en empate se respeta el orden original de las reseñas.
            val grupo = grupoSinOrden.sortedByDescending { it.puntuado.representatividad }
            val tokens = grupo.map { g -> g.tokens.map { it.normal } }
            val vPesos = vectoresPositivos[k]          // paso 2
            val vComentarios = vectorComentarios(tokens) // paso 3

            // Paso 4, desglosado palabra por palabra para saber cuáles aportan más.
            val formas = formasMasUsadas(grupo.map { it.tokens })
            val palabras = vocabulario.indices
                // Solo palabras que están en los comentarios y con peso suficiente (filtro de débiles).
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

    /**
     * Para mostrar "exámenes" en vez de "examenes": por cada rasgo, la forma
     * original que más se repite en los comentarios. Si el modelo usa bigramas,
     * también arma "explica bien" a partir de las dos palabras seguidas.
     */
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

    /** Para que una reseña muy larga no llene la tarjeta: corta en la última palabra completa. */
    private fun recortar(texto: String, maxCaracteres: Int = 160): String {
        if (texto.length <= maxCaracteres) return texto
        val corte = texto.lastIndexOf(' ', maxCaracteres).takeIf { it > 0 } ?: maxCaracteres
        return texto.substring(0, corte).trimEnd() + "…"
    }

    /** Convierte el análisis en el texto que se muestra en el perfil del profesor. */
    fun resumirTexto(comentarios: List<String>, maxPalabras: Int = 4): String {
        val categorias = analizar(comentarios, maxPalabras)
        if (categorias.isEmpty()) return "Aún no hay reseñas para resumir."

        // Reseñas reales (una reseña puede contar en varias categorías, así que no se suman).
        val total = comentarios.count { it.isNotBlank() && !clasificador.clasificar(it).esGrosero }
        val principal = categorias.first()

        return buildString {
            append("Los alumnos hablan sobre todo de ${principal.categoria} ")
            append("(${principal.comentarios.size} de $total reseñas).")
            for (c in categorias) {
                append("\n\n• ${c.categoria} — ${c.comentarios.size} ")
                append(if (c.comentarios.size == 1) "reseña" else "reseñas")
                // Primero, el comentario más representativo de la categoría.
                append("\n   -${recortar(c.masRepresentativo.texto.trim())}-")
            }
        }
    }
}
