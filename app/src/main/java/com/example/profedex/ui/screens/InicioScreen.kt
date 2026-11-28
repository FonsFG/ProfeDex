package com.example.profedex.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
/** import androidx.compose.material.icons.filled.AutoAwesome  (IA DE FIREBASE DESHABILITADA) */
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.profedex.R
import com.example.profedex.data.model.ProfesorFB
import com.example.profedex.ui.components.ProfeDexHeader
import com.example.profedex.viewmodel.InicioViewModel
import com.example.profedex.viewmodel.MSVViewModel

@Composable
fun InicioScreen(
    onProfesorClick: (ProfesorFB) -> Unit = {},
    onSearchClick: () -> Unit = {},
    /** onChatClick: () -> Unit = {},  (IA DE FIREBASE DESHABILITADA) */
    viewModel: InicioViewModel = viewModel(),
    msvViewModel: MSVViewModel = viewModel()
) {
    val profesoresRecomendados by viewModel.profesoresRecomendados.collectAsStateWithLifecycle()
    val profesoresPesados by viewModel.profesoresPesados.collectAsStateWithLifecycle()
    val todosLosProfesores by viewModel.todosLosProfesores.collectAsStateWithLifecycle()
    val rankingMSV by msvViewModel.rankingCategorias.collectAsStateWithLifecycle()

    // Cada vez que Firestore manda una lista nueva de profesores, el MSV vuelve a
    // clasificar sus comentarios. LaunchedEffect solo se repite si la lista cambia.
    LaunchedEffect(todosLosProfesores) {
        msvViewModel.calcularRanking(todosLosProfesores)
    }
    
    var categoriaSeleccionada by remember { mutableStateOf<String?>(null) }
    
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.background)
                .verticalScroll(rememberScrollState())
        ) {
            // ── HEADER REUTILIZABLE ────────────────────────
            ProfeDexHeader()

            // ── IMAGEN BANNER ────────────────────────────────────────
            Image(
                painter = painterResource(id = R.drawable.banner_fi),
                contentDescription = "Banner FI",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
            )

            // ── BIENVENIDA ───────────────────────────────────────────
            Surface(
                color = colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "¡BIENVENIDO A PROFEDEX!",
                    color = colorScheme.onSecondaryContainer,
                    style = typography.titleLarge.copy(fontSize = 16.sp),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }

            // ── BARRA DE BÚSQUEDA ────────────────────────────────────
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .clickable { onSearchClick() },
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.busqueda),
                        contentDescription = "Buscar",
                        tint = colorScheme.error,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Buscar profesor o materia...",
                        color = colorScheme.onSurfaceVariant,
                        style = typography.bodyLarge.copy(fontSize = 14.sp),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // ── TARJETAS DE CATEGORÍA ──────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                TarjetaCategoria(
                    modifier = Modifier.weight(1f),
                    icono = R.drawable.estrella_recomendado,
                    titulo = "PROFES MÁS RECOMENDADOS",
                    descripcion = "Los mejores evaluados.",
                    valoracion = profesoresRecomendados.firstOrNull()?.averageRating ?: 0.0,
                    etiqueta = "Promedio",
                    colorEtiqueta = colorScheme.tertiary,
                    seleccionada = categoriaSeleccionada == "recomendados",
                    onClick = { 
                        categoriaSeleccionada = if (categoriaSeleccionada == "recomendados") null else "recomendados"
                    }
                )

                TarjetaCategoria(
                    modifier = Modifier.weight(1f),
                    icono = R.drawable.logo_norecomendado,
                    titulo = "PROFES PESADOS",
                    descripcion = "Alto nivel de exigencia.",
                    valoracion = profesoresPesados.firstOrNull()?.difficulty ?: 0.0,
                    etiqueta = "Dificultad",
                    colorEtiqueta = colorScheme.error,
                    seleccionada = categoriaSeleccionada == "pesados",
                    onClick = { 
                        categoriaSeleccionada = if (categoriaSeleccionada == "pesados") null else "pesados"
                    }
                )
            }

            // ── CATEGORÍAS DEL MSV ───────────────────────────────────
            // Una tarjeta por cada categoría que conoce el modelo (salen del JSON).
            // Se desliza hacia los lados porque son 5 y no caben en la pantalla.
            if (rankingMSV.isNotEmpty()) {
                Spacer(modifier = Modifier.height(24.dp))
                SectionHeader("¿QUÉ DICEN LOS ALUMNOS?", colorScheme.secondary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rankingMSV.forEach { categoria ->
                        val clave = CLAVE_MSV + categoria.categoria
                        val info = infoCategoriaMSV(categoria.categoria)
                        TarjetaCategoria(
                            modifier = Modifier.width(150.dp),
                            iconoVector = info.icono,
                            titulo = categoria.categoria.uppercase(),
                            descripcion = info.descripcion,
                            textoValor = textoComentarios(categoria.totalComentarios),
                            colorEtiqueta = colorScheme.secondary,
                            seleccionada = categoriaSeleccionada == clave,
                            onClick = {
                                categoriaSeleccionada = if (categoriaSeleccionada == clave) null else clave
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            when (categoriaSeleccionada) {
                "recomendados" -> {
                    SectionHeader("LISTADO: RECOMENDADOS", colorScheme.tertiary)
                    if (profesoresRecomendados.isEmpty()) {
                        Text("No hay profesores recomendados", modifier = Modifier.padding(16.dp), color = colorScheme.onSurface)
                    } else {
                        profesoresRecomendados.forEach { profesor ->
                            ProfesorCardInicio(
                                profesor = profesor,
                                colorEtiqueta = colorScheme.tertiary,
                                etiqueta = "Promedio",
                                valor = profesor.averageRating,
                                onClick = { onProfesorClick(profesor) }
                            )
                        }
                    }
                }
                "pesados" -> {
                    SectionHeader("LISTADO: PESADOS", colorScheme.error)
                    if (profesoresPesados.isEmpty()) {
                        Text("No hay profesores pesados", modifier = Modifier.padding(16.dp), color = colorScheme.onSurface)
                    } else {
                        profesoresPesados.forEach { profesor ->
                            ProfesorCardInicio(
                                profesor = profesor,
                                colorEtiqueta = colorScheme.error,
                                etiqueta = "Dificultad",
                                valor = profesor.difficulty,
                                onClick = { onProfesorClick(profesor) }
                            )
                        }
                    }
                }
                null -> Unit
                else -> {
                    // Categoría del MSV: los profesores con más comentarios en ella.
                    val nombre = categoriaSeleccionada.orEmpty().removePrefix(CLAVE_MSV)
                    val categoria = rankingMSV.firstOrNull { it.categoria == nombre }
                    SectionHeader("LISTADO: ${nombre.uppercase()}", colorScheme.secondary)
                    if (categoria == null || categoria.ranking.isEmpty()) {
                        Text("Aún no hay comentarios en esta categoría", modifier = Modifier.padding(16.dp), color = colorScheme.onSurface)
                    } else {
                        categoria.ranking.forEach { item ->
                            ProfesorCardInicio(
                                profesor = item.elemento,
                                colorEtiqueta = colorScheme.secondary,
                                etiqueta = "de ${textoComentarios(item.total)}",
                                valor = item.comentarios.toDouble(),
                                textoValor = item.comentarios.toString(),
                                onClick = { onProfesorClick(item.elemento) }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }

        /** (IA DE FIREBASE DESHABILITADA)
        // ── FAB CHATBOT IA ──────────────────────────────
        FloatingActionButton(
            onClick = onChatClick,
            containerColor = colorScheme.onError,
            contentColor = colorScheme.primary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.AutoAwesome,
                contentDescription = "Asistente IA"
            )
        }
        */
    }
}

@Composable
fun TarjetaCategoria(
    modifier: Modifier = Modifier,
    icono: Int? = null,                 // imagen de res/drawable (las tarjetas de siempre)
    iconoVector: ImageVector? = null,   // ícono de Material (las tarjetas del MSV)
    titulo: String,
    descripcion: String,
    valoracion: Double = 0.0,
    etiqueta: String = "",
    textoValor: String? = null,         // si viene, se muestra en lugar de "valoración etiqueta"
    colorEtiqueta: Color,
    seleccionada: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    
    ElevatedCard(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        onClick = onClick,
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (seleccionada) colorEtiqueta.copy(alpha = 0.1f) else colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(if (seleccionada) 8.dp else 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (iconoVector != null) {
                Icon(
                    imageVector = iconoVector,
                    contentDescription = null,
                    tint = colorEtiqueta,
                    modifier = Modifier.size(40.dp)
                )
            } else if (icono != null) {
                Image(
                    painter = painterResource(id = icono),
                    contentDescription = null,
                    modifier = Modifier.size(40.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = titulo,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface),
                textAlign = TextAlign.Center,
                minLines = 2
            )
            Text(
                text = descripcion,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 10.sp, color = colorScheme.onSurfaceVariant),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = textoValor ?: "%.1f %s".format(valoracion, etiqueta),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colorEtiqueta)
            )
        }
    }
}

@Composable
fun SectionHeader(titulo: String, color: Color) {
    Text(
        text = titulo,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.titleLarge.copy(
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
    )
}

@Composable
fun ProfesorCardInicio(
    profesor: ProfesorFB,
    colorEtiqueta: Color,
    etiqueta: String,
    valor: Double,
    textoValor: String? = null,   // si viene, se muestra en lugar de "%.1f" (p. ej. un conteo)
    onClick: () -> Unit
) {
    val typography = MaterialTheme.typography
    val colorScheme = MaterialTheme.colorScheme

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(16.dp),
        onClick = onClick,
        colors = CardDefaults.elevatedCardColors(containerColor = colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = obtenerPokemonPixelUrl(profesor.avatarUrl, profesor.idDoc),
                contentDescription = "Sprite de ${profesor.name}",
                placeholder = painterResource(id = R.drawable.profe_placeholder),
                error = painterResource(id = R.drawable.profe_placeholder),
                modifier = Modifier
                    .size(70.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .padding(1.dp),
                contentScale = ContentScale.Fit
            )

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = profesor.name,
                    style = typography.titleLarge.copy(fontSize = 15.sp, color = colorScheme.onSurface),
                    maxLines = 1
                )
                Text(
                    text = profesor.materia.firstOrNull() ?: "Sin materia",
                    style = typography.bodyLarge.copy(fontSize = 12.sp, color = colorScheme.onSurfaceVariant),
                    maxLines = 1
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = textoValor ?: "%.1f".format(valor),
                    style = typography.titleLarge.copy(fontSize = 18.sp, color = colorEtiqueta)
                )
                Text(
                    text = etiqueta,
                    style = typography.bodyLarge.copy(fontSize = 10.sp, color = colorScheme.onSurfaceVariant)
                )
            }
        }
    }
}

/** Prefijo para distinguir las categorías del MSV de "recomendados" y "pesados". */
private const val CLAVE_MSV = "msv:"

private fun textoComentarios(n: Int) = if (n == 1) "1 comentario" else "$n comentarios"

private data class InfoCategoriaMSV(val icono: ImageVector, val descripcion: String)

/**
 * Ícono y descripción de cada categoría del MSV. Los nombres deben coincidir EXACTO
 * con "Categorias" de pesos_palabras.json. Si el modelo se reentrena con otra
 * categoría, sale con un ícono genérico en vez de fallar.
 */
private fun infoCategoriaMSV(categoria: String): InfoCategoriaMSV = when (categoria) {
    "Dominio de la materia" -> InfoCategoriaMSV(Icons.Filled.School, "Saben a fondo su tema.")
    "Evaluación y actividades" -> InfoCategoriaMSV(Icons.Filled.Quiz, "Exámenes, tareas y calificación.")
    "Explicación y claridad" -> InfoCategoriaMSV(Icons.Filled.Lightbulb, "Qué tan claro explican.")
    "Organización y cumplimiento" -> InfoCategoriaMSV(Icons.Filled.Schedule, "Puntualidad y orden.")
    "Trato y atención al estudiante" -> InfoCategoriaMSV(Icons.Filled.Handshake, "Cómo tratan a los alumnos.")
    else -> InfoCategoriaMSV(Icons.Filled.Category, "Según los comentarios.")
}

fun obtenerPokemonPixelUrl(avatarUrl: String, profesorId: String, limitePokemon: Int = 151): String {
    val pokemonId = if (avatarUrl.isNotEmpty()) {
        avatarUrl
    } else {
        (kotlin.math.abs(profesorId.hashCode()) % limitePokemon + 1).toString()
    }
    return "https://raw.githubusercontent.com/PokeAPI/sprites/master/sprites/pokemon/$pokemonId.png"
}
