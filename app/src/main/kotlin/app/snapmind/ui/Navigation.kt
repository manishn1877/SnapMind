package app.snapmind.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.WindowInsets
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

/** The list the viewer swipes through. Empty after process death, in which case the whole library is used. */
object ViewerSession {
    var ids: List<Long> = emptyList()
}

fun NavHostController.openShot(id: Long, among: List<Long>) {
    ViewerSession.ids = among
    navigate("viewer/$id")
}

private val tabs = listOf(
    Triple("gallery", "Gallery", Icons.Filled.PhotoLibrary),
    Triple("watchlist", "Discoveries", Icons.Filled.Checklist),
    Triple("notes", "Notes", Icons.Filled.Description),
    Triple("search", "Search", Icons.Filled.Search),
    Triple("more", "More", Icons.Filled.MoreHoriz),
)

@Composable
fun SnapMindNavigation(request: OpenRequest?, handled: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val app = appContext()
    val reduce = live(app.settings.current) { app.settings.prefs }.value.reduceAnimations
    val inboxCount = live(emptyList<app.snapmind.data.Suggestion>()) { app.repository.discoveries() }.value.count { it.type == "TITLE" }
    LaunchedEffect(request?.serial) {
        if (request != null) {
            ViewerSession.ids = emptyList()
            nav.navigate(request.route) { launchSingleTop = true }
            handled()
        }
    }
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (tabs.any { it.first == route }) NavigationBar {
                tabs.forEach { (name, label, icon) ->
                    NavigationBarItem(
                        selected = route == name,
                        onClick = { nav.navigate(name) { popUpTo("gallery") { saveState = true }; launchSingleTop = true; restoreState = true } },
                        icon = {
                            if (name == "watchlist" && inboxCount > 0) androidx.compose.material3.BadgedBox(badge = { androidx.compose.material3.Badge { Text(inboxCount.toString()) } }) { Icon(icon, contentDescription = null) }
                            else Icon(icon, contentDescription = null)
                        },
                        label = { Text(label, maxLines = 1) },
                    )
                }
            }
        },
    ) { padding ->
        val long = listOf(navArgument("id") { type = NavType.LongType })
        NavHost(
            nav, startDestination = "gallery", modifier = Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding()),
            enterTransition = { if (reduce) androidx.compose.animation.EnterTransition.None else androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200)) + androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(220)) { it / 24 } },
            exitTransition = { if (reduce) androidx.compose.animation.ExitTransition.None else androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)) },
            popEnterTransition = { if (reduce) androidx.compose.animation.EnterTransition.None else androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200)) },
            popExitTransition = { if (reduce) androidx.compose.animation.ExitTransition.None else androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)) + androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(200)) { it / 24 } },
        ) {
            composable("gallery") { GalleryScreen(nav) }
            composable("notes") { NotesScreen(nav) }
            composable("watchlist") { WatchlistScreen(nav) }
            composable("search") { SearchScreen(nav) }
            composable("more") { MoreScreen(nav) }
            composable("collections") { CollectionsScreen(nav) }
            composable("collection/{id}", long) { CollectionScreen(nav, it.arguments!!.getLong("id")) }
            composable("links") { LinksScreen(nav) }
            composable("settings") { SettingsScreen(nav) }
            composable("ai") { AiScreen(nav) }
            composable("reminders") { RemindersScreen(nav) }
            composable("duplicates") { DuplicatesScreen(nav) }
            composable("viewer/{id}", long) { ViewerScreen(nav, it.arguments!!.getLong("id")) }
            composable("reader/{id}", long) { ReaderScreen(nav, it.arguments!!.getLong("id")) }
            composable("editor/{id}", long) { EditorScreen(nav, it.arguments!!.getLong("id")) }
            composable("note/{id}", long) { NoteScreen(nav, it.arguments!!.getLong("id")) }
            composable("title/{id}", long) { TitleScreen(nav, it.arguments!!.getLong("id")) }
            composable("titleedit/{kind}") { TitleEditorScreen(nav, it.arguments?.getString("kind").orEmpty()) }
            composable("newnote/{kind}") { NewNoteScreen(nav, it.arguments?.getString("kind").orEmpty()) }
            composable("vocabedit/{id}", long) { VocabEditorScreen(nav, it.arguments!!.getLong("id")) }
            composable("flashcards") { FlashcardsScreen(nav) }
            composable("updates") { UpdatesScreen(nav) }
        }
    }
}
