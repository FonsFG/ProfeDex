package com.example.profedex.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.profedex.data.model.ProfesorFB
import com.example.profedex.ia.msv.CategoriaRanking
import com.example.profedex.ia.msv.ClasificadorMSV
import com.example.profedex.ia.msv.rankingPorCategoria
import kotlinx.coroutines.Job
import com.example.profedex.ia.msv.ModeloMSV
import com.example.profedex.ia.msv.ResultadoMSV
import com.example.profedex.ia.msv.ResumenCategoria
import com.example.profedex.ia.msv.ResumidorMSV
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Clasificador MSV (SVM) local: funciona sin internet y sin Firebase.
 * Lee app/src/main/assets/pesos_palabras.json, que es el archivo que genera
 * MSV_Profedex.py. Si el modelo se reentrena, basta con reemplazar ese archivo.
 *
 * Reemplaza al resumen de reseñas que antes hacía Gemini en IAViewModel.
 */
class MSVViewModel(application: Application) : AndroidViewModel(application) {

    // Se carga una sola vez, en segundo plano, para no trabar la pantalla.
    private val modelo: Deferred<ModeloMSV> = viewModelScope.async(Dispatchers.IO) {
        val json = application.assets.open(ARCHIVO_PESOS)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        ModeloMSV.desdeJson(json)
    }
    private val clasificador = viewModelScope.async { ClasificadorMSV(modelo.await()) }
    private val resumidor = viewModelScope.async(Dispatchers.Default) { ResumidorMSV(modelo.await()) }

    // ─── ESTADO: RESUMEN DE RESEÑAS (misma forma que tenía IAViewModel) ───
    private val _resumen = MutableStateFlow<String?>(null)
    val resumen: StateFlow<String?> = _resumen.asStateFlow()

    private val _resumenCargando = MutableStateFlow(false)
    val resumenCargando: StateFlow<Boolean> = _resumenCargando.asStateFlow()

    /** Clasifica un comentario en una de las categorías del modelo. */
    suspend fun clasificar(comentario: String): ResultadoMSV =
        clasificador.await().clasificar(comentario)

    /**
     * Para el filtro del perfil: las categorías (multietiqueta) de cada comentario,
     * en el MISMO orden que la lista recibida. Un comentario en blanco no tiene categorías.
     */
    suspend fun categoriasDe(comentarios: List<String>): List<List<String>> =
        withContext(Dispatchers.Default) {
            val c = clasificador.await()
            comentarios.map { if (it.isBlank()) emptyList() else c.clasificar(it).categorias }
        }

    /** El análisis completo por categoría (vectores, producto punto, palabras clave). */
    suspend fun analizar(comentarios: List<String>): List<ResumenCategoria> =
        withContext(Dispatchers.Default) { resumidor.await().analizar(comentarios) }

    /** Genera el texto del resumen del profesor y lo publica en [resumen]. */
    fun resumirReseñas(comentarios: List<String>) {
        viewModelScope.launch {
            _resumenCargando.value = true
            try {
                _resumen.value = withContext(Dispatchers.Default) {
                    resumidor.await().resumirTexto(comentarios)
                }
            } catch (e: Exception) {
                _resumen.value = "Error al generar resumen: ${e.message}"
            } finally {
                _resumenCargando.value = false
            }
        }
    }

    fun limpiarResumen() {
        _resumen.value = null
    }

    // ─── ESTADO: CATEGORÍAS DEL MSV EN LA PANTALLA DE INICIO ───────
    private val _rankingCategorias = MutableStateFlow<List<CategoriaRanking<ProfesorFB>>>(emptyList())
    /** Una entrada por categoría del MSV, con los profesores que más comentarios tienen en ella. */
    val rankingCategorias: StateFlow<List<CategoriaRanking<ProfesorFB>>> = _rankingCategorias.asStateFlow()

    private var trabajoRanking: Job? = null

    /**
     * Clasifica TODOS los comentarios de todos los profesores y actualiza [rankingCategorias].
     * Se llama cada vez que Firestore manda una lista nueva; si llega otra antes de terminar,
     * se cancela el cálculo anterior para no mostrar datos viejos.
     */
    fun calcularRanking(profesores: List<ProfesorFB>) {
        trabajoRanking?.cancel()
        trabajoRanking = viewModelScope.launch {
            val m = modelo.await()
            val c = clasificador.await()
            _rankingCategorias.value = withContext(Dispatchers.Default) {
                // Sin la categoría de groserías: no se muestra como tarjeta en Inicio.
                rankingPorCategoria(c, m.categorias - com.example.profedex.ia.msv.CATEGORIA_GROSERA, profesores) { it.listaComment }
            }
        }
    }

    private companion object {
        const val ARCHIVO_PESOS = "pesos_palabras.json"
    }
}
