package com.example.profedex.ia.msv

import org.json.JSONObject

// los numeros del modelo que sacamos del json de python
class ModeloMSV(
    val categorias: List<String>,
    val sesgos: DoubleArray,
    val rangoNgramas: IntRange,
    val palabrasVacias: Set<String>,
    val pesos: Map<String, DoubleArray>,
    val normaL2: Boolean = true,
    val umbral: Double = 0.0
) {
    init {
        require(categorias.isNotEmpty()) { "El modelo no tiene categorías" }
        val columnas = if (categorias.size == 2) 1 else categorias.size
        require(sesgos.size == columnas) { "Se esperaban $columnas sesgos y hay ${sesgos.size}" }
        pesos.forEach { (palabra, w) ->
            require(w.size == columnas) { "La palabra '$palabra' tiene ${w.size} pesos, se esperaban $columnas" }
        }
    }

    companion object {
        // lee el json tal cual lo escupe python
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

// lo que sale al clasificar un comentario
data class ResultadoMSV(
    val categoria: String,
    val categorias: List<String>,
    val puntajes: Map<String, Double>,
    val tokens: List<String>,
    val encaja: Boolean
) {
    val esGrosero: Boolean get() = CATEGORIA_GROSERA in categorias

    val esVisible: Boolean get() = categorias.isNotEmpty() && !esGrosero
}

// asi se llama la categoria de groserias en el json
const val CATEGORIA_GROSERA = "Comentarios groseros"

// insultos que se censuran si o si aunque el modelo no los cache
val GROSERIAS_FUERTES = setOf(
    "pinche", "pinches", "pinchi", "pinchis", "cabron", "cabrones", "cabrona", "cabroncito",
    "pendejo", "pendeja", "pendejos", "pendejas", "pendejito", "pendejita", "pendejitos", "pendejote",
    "pendejada", "pndj", "pndjo", "pndejo", "mierda", "verga", "vrg", "puto", "puta", "putos", "putas",
    "putito", "hijueputa", "hijoeputa", "hijodeputa", "ptm", "chtm", "ctm", "alv", "hdp",
    "chingada", "chingado", "chingar", "culero", "culera", "culerito", "baboso",
    "imbecil", "idiota", "idiotas", "estupido", "estupida", "mamada", "mamadas", "mamon", "mamona",
    "joto"
)

// le quita los disfraces tipo p3nd3j0 o pendejoooo
private fun quitarDisfraz(palabra: String): String {
    val letras = palabra.map {
        when (it) { '0' -> 'o'; '1' -> 'i'; '3' -> 'e'; '4' -> 'a'; '5' -> 's'; '7' -> 't'; else -> it }
    }
    val sb = StringBuilder()
    for (c in letras) if (sb.isEmpty() || sb.last() != c) sb.append(c)
    return sb.toString()
}

private val GROSERIAS_SIN_DISFRAZ: Set<String> = GROSERIAS_FUERTES.mapTo(HashSet()) { quitarDisfraz(it) }

// dice si una palabra es groseria aunque venga disfrazada
fun pareceGroseria(palabra: String): Boolean =
    palabra in GROSERIAS_FUERTES || quitarDisfraz(palabra) in GROSERIAS_SIN_DISFRAZ

// hace lo mismo que el predict de python pero en kotlin
class ClasificadorMSV(private val modelo: ModeloMSV) {

    // arma palabras sueltas y pares de palabras
    fun ngramas(tokens: List<String>): List<String> {
        val resultado = mutableListOf<String>()
        for (n in modelo.rangoNgramas) {
            for (i in 0..tokens.size - n) {
                resultado.add(tokens.subList(i, i + n).joinToString(" "))
            }
        }
        return resultado
    }

    // suma los pesos de cada palabra para cada categoria
    fun puntajes(comentario: String): Pair<List<String>, DoubleArray> {
        val tokens = NormalizadorMSV.normalizar(comentario, modelo.palabrasVacias)
        val puntos = modelo.sesgos.copyOf()

        val presentes = ngramas(tokens).distinct().mapNotNull { modelo.pesos[it] }
        val x = if (modelo.normaL2 && presentes.isNotEmpty()) 1.0 / Math.sqrt(presentes.size.toDouble()) else 1.0
        for (w in presentes) {
            for (k in puntos.indices) puntos[k] += w[k] * x
        }
        return tokens to puntos
    }

    // decide en que categorias cae el comentario
    fun clasificar(comentario: String): ResultadoMSV {
        val (tokens, puntos) = puntajes(comentario)
        val cats = modelo.categorias

        return if (cats.size == 2) {
            val s = puntos[0]
            ResultadoMSV(
                categoria = if (s > 0) cats[1] else cats[0],
                categorias = listOf(if (s > 0) cats[1] else cats[0]),
                puntajes = mapOf(cats[0] to -s, cats[1] to s),
                tokens = tokens,
                encaja = true
            )
        } else {
            var mejor = 0
            for (k in 1 until puntos.size) if (puntos[k] > puntos[mejor]) mejor = k
            ResultadoMSV(
                categoria = cats[mejor],
                categorias = cats.indices.filter { puntos[it] > modelo.umbral }.map { cats[it] }
                    .ifEmpty { listOf(cats[cats.indices.filter { cats[it] != CATEGORIA_GROSERA }.maxBy { puntos[it] }]) }
                    .let { c ->
                        // si trae un insulto de la lista se marca grosero aunque el modelo diga que no
                        if (CATEGORIA_GROSERA in cats && CATEGORIA_GROSERA !in c && tokens.any { pareceGroseria(it) })
                            c + CATEGORIA_GROSERA else c
                    }
                    // si ninguna palabra esta en el modelo se queda sin categoria y no se muestra
                    .let { c -> if (CATEGORIA_GROSERA !in c && ngramas(tokens).none { it in modelo.pesos }) emptyList() else c },
                puntajes = cats.indices.associate { cats[it] to puntos[it] },
                tokens = tokens,
                encaja = puntos[mejor] >= 0
            )
        }
    }
}
