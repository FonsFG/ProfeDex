package com.example.profedex.ia.msv

/**
 * Un profesor (o lo que sea que tenga comentarios) dentro de una categoría del MSV.
 *
 * @param elemento    el profesor
 * @param comentarios cuántos de SUS comentarios clasificó el MSV en esta categoría
 * @param total       cuántos comentarios tiene en total (para mostrar "3 de 5", por ejemplo)
 */
data class ElementoEnCategoria<T>(
    val elemento: T,
    val comentarios: Int,
    val total: Int
)

/**
 * Una categoría del MSV con los profesores que más comentarios tienen en ella.
 *
 * @param categoria         nombre de la categoría tal como viene en el JSON
 * @param totalComentarios  cuántos comentarios de TODOS los profesores cayeron aquí
 * @param ranking           profesores con al menos 1 comentario aquí, de más a menos comentarios
 */
data class CategoriaRanking<T>(
    val categoria: String,
    val totalComentarios: Int,
    val ranking: List<ElementoEnCategoria<T>>
)

/**
 * Clasifica los comentarios de cada profesor y arma, por categoría, la lista de
 * profesores con más comentarios en ella.
 *
 * Es genérico (`<T>`) para no depender de Firestore: recibe la lista de profesores y
 * una función que dice cómo sacar los comentarios de cada uno. Así se puede probar
 * sin Firebase. Desde la app se usa con `ProfesorFB` y `{ it.listaComment }`.
 *
 * @param maxPorCategoria cuántos profesores guardar como máximo en cada categoría
 * @return una entrada por CADA categoría del modelo (aunque no tenga comentarios),
 *         en el mismo orden que el JSON, para que las tarjetas no cambien de lugar.
 */
fun <T> rankingPorCategoria(
    clasificador: ClasificadorMSV,
    categorias: List<String>,
    elementos: List<T>,
    maxPorCategoria: Int = 10,
    comentariosDe: (T) -> List<String>
): List<CategoriaRanking<T>> {
    // conteo[categoría] = lista de (profesor, cuántos comentarios suyos cayeron ahí, total)
    val conteo = categorias.associateWith { mutableListOf<ElementoEnCategoria<T>>() }

    for (elemento in elementos) {
        // Sin blancos ni groserías (esos se guardan pero no se cuentan).
        val clasificados = comentariosDe(elemento).filter { it.isNotBlank() }
            .map { clasificador.clasificar(it) }.filter { it.esVisible }   // sin groserías ni vacíos
        if (clasificados.isEmpty()) continue

        // 1. Clasificar cada comentario del profesor y contar cuántos van a cada categoría.
        //    Multietiqueta: un comentario cuenta en CADA una de sus categorías.
        val porCategoria = clasificados
            .flatMap { it.categorias }
            .groupingBy { it }
            .eachCount()

        // 2. Anotar al profesor en cada categoría donde tenga al menos un comentario.
        for ((categoria, n) in porCategoria) {
            conteo[categoria]?.add(ElementoEnCategoria(elemento, n, clasificados.size))
        }
    }

    return categorias.map { categoria ->
        val lista = conteo.getValue(categoria)
        CategoriaRanking(
            categoria = categoria,
            totalComentarios = lista.sumOf { it.comentarios },
            // 3. Más comentarios primero. En empate, el que tiene mayor proporción
            //    (3 de 3 va antes que 3 de 10). sortedWith es estable: si sigue el empate,
            //    se respeta el orden original de la lista.
            ranking = lista
                .sortedWith(
                    compareByDescending<ElementoEnCategoria<T>> { it.comentarios }
                        .thenByDescending { it.comentarios.toDouble() / it.total }
                )
                .take(maxPorCategoria)
        )
    }
}
