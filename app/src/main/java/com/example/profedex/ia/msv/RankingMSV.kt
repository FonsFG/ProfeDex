package com.example.profedex.ia.msv

// un profe y cuantos comentarios suyos cayeron en la categoria
data class ElementoEnCategoria<T>(
    val elemento: T,
    val comentarios: Int,
    val total: Int
)

// una categoria con su top de profes
data class CategoriaRanking<T>(
    val categoria: String,
    val totalComentarios: Int,
    val ranking: List<ElementoEnCategoria<T>>
)

// clasifica todos los comentarios y arma el top de profes por categoria
fun <T> rankingPorCategoria(
    clasificador: ClasificadorMSV,
    categorias: List<String>,
    elementos: List<T>,
    maxPorCategoria: Int = 10,
    comentariosDe: (T) -> List<String>
): List<CategoriaRanking<T>> {
    val conteo = categorias.associateWith { mutableListOf<ElementoEnCategoria<T>>() }

    for (elemento in elementos) {
        val clasificados = comentariosDe(elemento).filter { it.isNotBlank() }
            .map { clasificador.clasificar(it) }.filter { it.esVisible }
        if (clasificados.isEmpty()) continue

        val porCategoria = clasificados
            .flatMap { it.categorias }
            .groupingBy { it }
            .eachCount()

        for ((categoria, n) in porCategoria) {
            conteo[categoria]?.add(ElementoEnCategoria(elemento, n, clasificados.size))
        }
    }

    return categorias.map { categoria ->
        val lista = conteo.getValue(categoria)
        CategoriaRanking(
            categoria = categoria,
            totalComentarios = lista.sumOf { it.comentarios },
            ranking = lista
                .sortedWith(
                    compareByDescending<ElementoEnCategoria<T>> { it.comentarios }
                        .thenByDescending { it.comentarios.toDouble() / it.total }
                )
                .take(maxPorCategoria)
        )
    }
}
