package com.example.profedex.ia.msv

import org.json.JSONObject

/**
 * Lo que se guardó en pesos_palabras.json al final de MSV_Profedex.py.
 *
 * @param categorias   `svm.classes_`: nombres de las clases, en el MISMO orden que los pesos.
 * @param sesgos       `svm.intercept_`: un número por categoría (el "b" de w·x + b).
 * @param rangoNgramas `vectorizador.ngram_range`: (1,1) = solo palabras sueltas,
 *                     (1,2) = palabras sueltas y pares de palabras seguidas.
 * @param palabrasVacias stopwords ya normalizadas.
 * @param pesos        palabra (o "par de palabras") -> un peso por categoría.
 *                     Las palabras que no aparecen aquí tienen peso 0.
 */
class ModeloMSV(
    val categorias: List<String>,
    val sesgos: DoubleArray,
    val rangoNgramas: IntRange,
    val palabrasVacias: Set<String>,
    val pesos: Map<String, DoubleArray>,
    /** "l2" (el JSON trae "12" por un typo): el vector del comentario se divide entre su longitud. */
    val normaL2: Boolean = true,
    /** Una categoría se asigna si su puntaje es > umbral. */
    val umbral: Double = 0.0
) {
    init {
        require(categorias.isNotEmpty()) { "El modelo no tiene categorías" }
        // Con 2 categorías scikit-learn guarda un solo sesgo; con 3 o más, uno por categoría.
        val columnas = if (categorias.size == 2) 1 else categorias.size
        require(sesgos.size == columnas) { "Se esperaban $columnas sesgos y hay ${sesgos.size}" }
        pesos.forEach { (palabra, w) ->
            require(w.size == columnas) { "La palabra '$palabra' tiene ${w.size} pesos, se esperaban $columnas" }
        }
    }

    companion object {
        /** Lee el texto de pesos_palabras.json tal como lo escribe Python. */
        fun desdeJson(json: String): ModeloMSV {
            val raiz = JSONObject(json)

            val jsonCategorias = raiz.getJSONArray("Categorias")
            val categorias = List(jsonCategorias.length()) { jsonCategorias.getString(it) }

            val jsonSesgos = raiz.getJSONArray("Sesgos")
            val sesgos = DoubleArray(jsonSesgos.length()) { jsonSesgos.getDouble(it) }

            val jsonRango = raiz.getJSONArray("Rango_ngramas")
            val rango = jsonRango.getInt(0)..jsonRango.getInt(1)

            val jsonVacias = raiz.getJSONArray("Palabras_vacias")
            val vacias = HashSet<String>(jsonVacias.length() * 2)
            for (i in 0 until jsonVacias.length()) vacias.add(jsonVacias.getString(i))

            val jsonPesos = raiz.getJSONObject("Pesos")
            val pesos = HashMap<String, DoubleArray>(jsonPesos.length() * 2)
            for (palabra in jsonPesos.keys()) {
                val w = jsonPesos.getJSONArray(palabra)
                pesos[palabra] = DoubleArray(w.length()) { w.getDouble(it) }
            }
            val norma = raiz.optString("Norma", "").lowercase()
            return ModeloMSV(categorias, sesgos, rango, vacias, pesos,
                normaL2 = norma == "l2",
                umbral = raiz.optDouble("Umbral", 0.0))
        }
    }
}

/**
 * Resultado de clasificar un comentario.
 *
 * @param categoria  la categoría con mayor puntaje.
 * @param categorias MULTIETIQUETA: todas las categorías con puntaje > 0 (cada clasificador
 *                   "categoría vs. resto" dijo que sí). Si ninguna pasa de 0, trae solo [categoria].
 * @param puntajes   puntaje de cada categoría (lo que devuelve `decision_function`).
 * @param tokens     las palabras que quedaron tras normalizar (útil para depurar).
 * @param encaja     false cuando TODOS los puntajes son negativos: el script de Python
 *                   lo interpreta como "probablemente no encaja en ninguna categoría".
 */
data class ResultadoMSV(
    val categoria: String,
    val categorias: List<String>,
    val puntajes: Map<String, Double>,
    val tokens: List<String>,
    val encaja: Boolean
) {
    /** El comentario tiene groserías: se guarda en Firestore pero no se muestra ni se cuenta. */
    val esGrosero: Boolean get() = CATEGORIA_GROSERA in categorias

    /** Se puede mostrar y contar: tiene contenido y no tiene groserías. */
    val esVisible: Boolean get() = categorias.isNotEmpty() && !esGrosero
}

/** Nombre de la categoría de groserías tal como viene en el JSON. */
const val CATEGORIA_GROSERA = "Comentarios groseros"

/**
 * Insultos claros para la regla de respaldo, YA NORMALIZADOS (minúsculas, sin acentos), que es
 * como quedan tras NormalizadorMSV. No incluye palabras ambiguas (wey, madre, naco...) para no
 * censurar reseñas normales ("a toda madre"). Para agregar una, escríbela sin acentos.
 */
val GROSERIAS_FUERTES = setOf(
    "pinche", "pinches", "cabron", "cabrones", "cabrona", "pendejo", "pendeja", "pendejos", "pendejas",
    "pendejada", "pndj", "pndjo", "p3nd3jo", "mierda", "verga", "vrg", "puto", "puta", "putos", "putas",
    "ptm", "chtm", "alv", "hdp", "chingada", "chingado", "chingar", "culero", "culera", "baboso", "babosa",
    "imbecil", "idiota", "idiotas", "estupido", "estupida", "mamada", "mamadas", "joto", "parasito"
)

/**
 * Hace en Kotlin lo mismo que `mejor_modelo.predict(...)` y
 * `mejor_modelo.decision_function(...)` del pipeline de Python
 * (CountVectorizer(binary=True) + LinearSVC), usando solo los números del JSON.
 */
class ClasificadorMSV(private val modelo: ModeloMSV) {

    /**
     * Equivale a lo que CountVectorizer hace después del tokenizer:
     * con rango (1,2) y tokens [a, b, c] produce [a, b, c, "a b", "b c"].
     */
    fun ngramas(tokens: List<String>): List<String> {
        val resultado = mutableListOf<String>()
        for (n in modelo.rangoNgramas) {
            for (i in 0..tokens.size - n) {
                resultado.add(tokens.subList(i, i + n).joinToString(" "))
            }
        }
        return resultado
    }

    /** `decision_function`: un puntaje por columna del modelo. */
    fun puntajes(comentario: String): Pair<List<String>, DoubleArray> {
        val tokens = NormalizadorMSV.normalizar(comentario, modelo.palabrasVacias)
        val puntos = modelo.sesgos.copyOf()   // empezamos en b

        // binary=True: cada palabra cuenta UNA vez aunque se repita ("muy muy muy" = "muy").
        // Por eso usamos distinct(). LinkedHashSet conserva el orden -> suma reproducible.
        val presentes = ngramas(tokens).distinct().mapNotNull { modelo.pesos[it] }  // desconocida -> se ignora
        // Norma L2 (binary + l2 de scikit-learn): cada rasgo vale 1/√(rasgos presentes) en vez de 1.
        val x = if (modelo.normaL2 && presentes.isNotEmpty()) 1.0 / Math.sqrt(presentes.size.toDouble()) else 1.0
        for (w in presentes) {
            for (k in puntos.indices) puntos[k] += w[k] * x  // w·x
        }
        return tokens to puntos
    }

    /** `predict` + `decision_function` juntos. */
    fun clasificar(comentario: String): ResultadoMSV {
        val (tokens, puntos) = puntajes(comentario)
        val cats = modelo.categorias

        return if (cats.size == 2) {
            // Caso binario de scikit-learn: un solo puntaje; > 0 => segunda clase.
            val s = puntos[0]
            ResultadoMSV(
                categoria = if (s > 0) cats[1] else cats[0],
                categorias = listOf(if (s > 0) cats[1] else cats[0]),
                puntajes = mapOf(cats[0] to -s, cats[1] to s),
                tokens = tokens,
                encaja = true
            )
        } else {
            // numpy.argmax: en empate gana el primero, igual que aquí.
            var mejor = 0
            for (k in 1 until puntos.size) if (puntos[k] > puntos[mejor]) mejor = k
            ResultadoMSV(
                categoria = cats[mejor],
                // Si ninguna pasa el umbral, la mejor que NO sea la de groserías (para no marcar por descarte).
                categorias = cats.indices.filter { puntos[it] > modelo.umbral }.map { cats[it] }
                    .ifEmpty { listOf(cats[cats.indices.filter { cats[it] != CATEGORIA_GROSERA }.maxBy { puntos[it] }]) }
                    // Regla de respaldo: con norma L2 una grosería dentro de una reseña larga se "diluye"
                    // y el MSV no la marca. Si trae un insulto claro de la lista, se marca de todos modos.
                    .let { c ->
                        if (CATEGORIA_GROSERA in cats && CATEGORIA_GROSERA !in c && tokens.any { it in GROSERIAS_FUERTES })
                            c + CATEGORIA_GROSERA else c
                    }
                    // Sin contenido ("hola", "ola", "asdf", puros signos): ninguna palabra está en el modelo
                    // -> sin categoría (no se muestra). Si la regla lo marcó grosero, se queda censurado.
                    .let { c -> if (CATEGORIA_GROSERA !in c && ngramas(tokens).none { it in modelo.pesos }) emptyList() else c },
                puntajes = cats.indices.associate { cats[it] to puntos[it] },
                tokens = tokens,
                encaja = puntos[mejor] >= 0
            )
        }
    }
}
