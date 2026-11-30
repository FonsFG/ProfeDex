package com.example.profedex.ui.theme

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.profedex.R
import com.example.profedex.ui.screens.BuscarProfesoresScreen
/** import com.example.profedex.ui.screens.ChatBotScreen  (IA DE FIREBASE DESHABILITADA) */
import com.example.profedex.ui.screens.EvaluationScreen
import com.example.profedex.ui.screens.EvaluarProfesorScreen // ← Tu nueva pantalla de evaluación
import com.example.profedex.ui.screens.InicioScreen
import com.example.profedex.ui.screens.LoginScreen
import com.example.profedex.ui.screens.PerfilUsuarioScreen
import com.example.profedex.ui.screens.ProfesorProfileScreen
import com.example.profedex.ui.screens.RegistroScreen
import com.example.profedex.viewmodel.ProfesorViewModelFB
import com.example.profedex.viewmodel.UsuarioViewModel

object Rutas {
    const val LOGIN = "login"
    const val INICIO = "inicio"
    const val PERFIL = "perfil"
    const val PROFESOR = "profesor"
    const val REGISTRAR = "registrar" // Se queda para la pestaña de crear nuevos profes
    const val BUSCADOR = "buscador"
    const val REGISTRO = "registro"
    const val EVALUAR = "evaluar"     // ← Nueva ruta exclusiva para calificar profesores
    /** const val CHATBOT = "chatbot"     // ← Asistente IA  (IA DE FIREBASE DESHABILITADA) */
}

data class ItemNavBar(
    val ruta: String,
    val icono: Int,
    val descripcion: String
)

/**
 * popBackStack() a prueba de toques repetidos: solo regresa si la pantalla que lo pide sigue
 * siendo la de arriba (RESUMED). Sin esto, picarle 3 veces a "atrás" (o que lleguen 3 avisos de
 * "publicado") sacaba también Inicio y la app se quedaba en blanco.
 */
private fun NavHostController.volverDesde(entrada: NavBackStackEntry) {
    if (entrada.lifecycle.currentState == Lifecycle.State.RESUMED) popBackStack()
}

@Composable
fun InicioApp() {
    val navController = rememberNavController()
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    val profesorViewModel: ProfesorViewModelFB = viewModel()
    val usuarioViewModel: UsuarioViewModel = viewModel()

    // Profesor seleccionado EN VIVO: state es la copia del momento en que se tocó la tarjeta;
    // aquí se busca su versión más reciente en la lista que manda Firestore. Así, al regresar
    // de evaluar, el perfil ya muestra la reseña nueva.
    val todosLosProfesores by profesorViewModel.dataProfeDex.collectAsState()
    val profesorEnVivo = todosLosProfesores.firstOrNull { it.idDoc == profesorViewModel.state.idDoc }
        ?: profesorViewModel.state

    val itemsNavBar = listOf(
        ItemNavBar(Rutas.INICIO,     R.drawable.home,     "Inicio"),
        ItemNavBar(Rutas.PERFIL,     R.drawable.perfil,   "Perfil"),
        ItemNavBar(Rutas.REGISTRAR,  R.drawable.registro, "Registrar")
    )

    val backStack by navController.currentBackStackEntryAsState()
    val rutaActual = backStack?.destination?.route
    // Ocultamos la barra tanto en pantallas de login/registro como en el buscador y el formulario de evaluar
    val mostrarBottomBar = rutaActual != Rutas.LOGIN &&
            rutaActual != Rutas.BUSCADOR &&
            rutaActual != Rutas.REGISTRO &&
            rutaActual != Rutas.EVALUAR /** &&
            rutaActual != Rutas.CHATBOT */

    Scaffold(
        bottomBar = {
            if (mostrarBottomBar) {
                NavigationBar(
                    containerColor = colorScheme.surface,
                    tonalElevation = NavigationBarDefaults.Elevation
                ) {
                    itemsNavBar.forEach { item ->
                        NavigationBarItem(
                            selected = rutaActual == item.ruta,
                            onClick = {
                                if (rutaActual != item.ruta) {
                                    navController.navigate(item.ruta) {
                                        popUpTo(Rutas.INICIO) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = {
                                Icon(
                                    painter = painterResource(id = item.icono),
                                    contentDescription = item.descripcion
                                )
                            },
                            label = {
                                Text(
                                    text = item.descripcion,
                                    style = typography.bodyLarge.copy(fontSize = 10.sp)
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = colorScheme.onError,
                                selectedTextColor = colorScheme.onError,
                                unselectedIconColor = colorScheme.onSurfaceVariant,
                                unselectedTextColor = colorScheme.onSurfaceVariant,
                                indicatorColor = colorScheme.secondaryContainer
                            )
                        )
                    }
                }
            }
        }
    ) { paddingValues ->
        NavHost(
            navController = navController,
            startDestination = Rutas.LOGIN,
            modifier = Modifier.padding(paddingValues)
        ) {
            composable(Rutas.LOGIN) {
                LoginScreen(
                    viewModel = usuarioViewModel,
                    onLoginSuccess = { username ->
                        usuarioViewModel.fetchUsuario(username)
                        navController.navigate(Rutas.INICIO) {
                            popUpTo(Rutas.LOGIN) { inclusive = true }
                        }
                    },
                    onRegisterClick = {
                        navController.navigate(Rutas.REGISTRO)
                    }
                )
            }

            composable(Rutas.REGISTRO) { entrada ->
                RegistroScreen(
                    viewModel = usuarioViewModel,
                    onRegistroExitoso = { username ->
                        usuarioViewModel.fetchUsuario(username)
                        navController.navigate(Rutas.INICIO) {
                            popUpTo(Rutas.LOGIN) { inclusive = true }
                        }
                    },
                    onVolverClick = { navController.volverDesde(entrada) }
                )
            }

            composable(Rutas.INICIO) {
                InicioScreen(
                    onProfesorClick = { profesor ->
                        profesorViewModel.seleccionarProfesor(profesor)
                        navController.navigate(Rutas.PROFESOR) { launchSingleTop = true }
                    },
                    onSearchClick = {
                        navController.navigate(Rutas.BUSCADOR)
                    },
                    /** (IA DE FIREBASE DESHABILITADA)
                    onChatClick = {
                        navController.navigate(Rutas.CHATBOT)
                    } */
                )
            }

            /** (IA DE FIREBASE DESHABILITADA)
            composable(Rutas.CHATBOT) {
                ChatBotScreen(
                    onBackClick = { navController.popBackStack() },
                    profesorViewModel = profesorViewModel
                )
            }
            */

            composable(Rutas.PERFIL) {
                PerfilUsuarioScreen(viewModel = usuarioViewModel)
            }

            // Mantiene la pantalla original para dar de alta nuevos profesores desde el NavBar
            composable(Rutas.REGISTRAR) { entrada ->
                EvaluationScreen(
                    onBackClick = { navController.volverDesde(entrada) }
                )
            }

            composable(Rutas.PROFESOR) { entrada ->
                ProfesorProfileScreen(
                    professor = profesorEnVivo,
                    viewModel = profesorViewModel,
                    onBackClick = { navController.volverDesde(entrada) },
                    onEvaluarClick = { navController.navigate(Rutas.EVALUAR) { launchSingleTop = true } } // ← Redirecciona a la nueva ruta
                )
            }

            // NUEVO DESTINO: Abre el formulario de calificación cargando el profesor guardado en el State
            composable(Rutas.EVALUAR) { entrada ->
                EvaluarProfesorScreen(
                    professor = profesorEnVivo,
                    viewModel = profesorViewModel,
                    onBackClick = { navController.volverDesde(entrada) }
                )
            }

            composable(Rutas.BUSCADOR) { entrada ->
                BuscarProfesoresScreen(
                    onVolverClick = { navController.volverDesde(entrada) },
                    onProfesorClick = { profesor ->
                        profesorViewModel.seleccionarProfesor(profesor)
                        navController.navigate(Rutas.PROFESOR) { launchSingleTop = true }
                    }
                )
            }
        }
    }
}