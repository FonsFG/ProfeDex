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

// el modelo corriendo en el cel sin internet
class MSVViewModel(application: Application) : AndroidViewModel(application) {

    // carga el json una sola vez en segundo plano
    private val modelo: Deferred<ModeloMSV> = viewModelScope.async(Dispatchers.IO) {
        val json = application.assets.open(ARCHIVO_PESOS)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        ModeloMSV.desdeJson(json)
    }
    private val clasificador = viewModelScope.async { ClasificadorMSV(modelo.await()) }
    private val resumidor = viewModelScope.async(Dispatchers.Default) { ResumidorMSV(modelo.await()) }

    // estado del resumen
    private val _resumen = MutableStateFlow<String?>(null)
    val resumen: StateFlow<String?> = _resumen.asStateFlow()

    private val _resumenCargando = MutableStateFlow(false)
    val resumenCargando: StateFlow<Boolean> = _resumenCargando.asStateFlow()

    // clasifica un comentario
    suspend fun clasificar(comentario: String): ResultadoMSV =
        clasificador.await().clasificar(comentario)

    // categorias de cada comentario para el filtro del perfil
    suspend fun categoriasDe(comentarios: List<String>): List<List<String>> =
        withContext(Dispatchers.Default) {
            val c = clasificador.await()
            comentarios.map { if (it.isBlank()) emptyList() else c.clasificar(it).categorias }
        }

    // el analisis completo por categoria
    suspend fun analizar(comentarios: List<String>): List<ResumenCategoria> =
        withContext(Dispatchers.Default) { resumidor.await().analizar(comentarios) }

    // genera el resumen y lo publica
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

    // estado del top de profes por categoria para inicio
    private val _rankingCategorias = MutableStateFlow<List<CategoriaRanking<ProfesorFB>>>(emptyList())
    val rankingCategorias: StateFlow<List<CategoriaRanking<ProfesorFB>>> = _rankingCategorias.asStateFlow()

    private var trabajoRanking: Job? = null

    // recalcula el top cada que firestore manda datos nuevos y cancela el calculo viejo
    fun calcularRanking(profesores: List<ProfesorFB>) {
        trabajoRanking?.cancel()
        trabajoRanking = viewModelScope.launch {
            val m = modelo.await()
            val c = clasificador.await()
            _rankingCategorias.value = withContext(Dispatchers.Default) {
                // sin la categoria de groserias
                rankingPorCategoria(c, m.categorias - com.example.profedex.ia.msv.CATEGORIA_GROSERA, profesores) { it.listaComment }
            }
        }
    }

    private companion object {
        const val ARCHIVO_PESOS = "pesos_palabras.json"
    }
}
