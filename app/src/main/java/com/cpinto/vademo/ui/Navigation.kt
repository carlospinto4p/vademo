package com.cpinto.vademo.ui

import android.net.Uri
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.cpinto.vademo.ui.browse.BrowseScreen
import com.cpinto.vademo.ui.conflict.ConflictScreen
import com.cpinto.vademo.ui.diagram.DiagramListScreen
import com.cpinto.vademo.ui.diagram.DiagramScreen
import com.cpinto.vademo.ui.edit.EditScreen
import com.cpinto.vademo.ui.graph.GraphScreen
import com.cpinto.vademo.ui.home.HomeScreen
import com.cpinto.vademo.ui.kb.KbScreen
import com.cpinto.vademo.ui.note.NoteScreen
import com.cpinto.vademo.ui.search.SearchScreen
import com.cpinto.vademo.ui.settings.SettingsScreen

object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val KB = "kb/{kb}?tab={tab}&name={name}"
    const val BROWSE = "browse/{kb}?path={path}"
    const val NOTE = "note/{kb}?path={path}"
    const val EDIT = "edit/{kb}?path={path}&template={template}&title={title}"
    const val CONFLICT = "conflict/{kb}"
    const val MAP_AROUND = "map/{kb}?focus={focus}"
    const val DIAGRAMS = "diagrams/{kb}"
    const val DIAGRAM = "diagram/{kb}?name={name}"
    const val SEARCH = "search?q={q}"

    /** Search, starting with [query] in the field. */
    fun search(query: String = "") = "search?q=${enc(query)}"

    /** Search in the knowledge base [kb] only, with [filters] already typed. */
    fun searchIn(kb: String, filters: String = "") = search("kb:${kb.removePrefix("kb-")} $filters")

    /** The knowledge base [kb]'s first screen, on [tab], with [diagram] as its main diagram. */
    fun kb(kb: String, tab: String, diagram: String?) =
        "kb/${enc(kb)}?tab=${enc(tab)}&name=${enc(diagram.orEmpty())}"

    fun browse(kb: String, path: String = "") = "browse/${enc(kb)}?path=${enc(path)}"

    /** The map round the note at [path]: it and the notes up to two links away. */
    fun mapAround(kb: String, path: String) = "map/${enc(kb)}?focus=${enc(path)}"

    fun diagrams(kb: String) = "diagrams/${enc(kb)}"

    fun diagram(kb: String, name: String) = "diagram/${enc(kb)}?name=${enc(name)}"

    fun note(kb: String, path: String) = "note/${enc(kb)}?path=${enc(path)}"

    fun edit(kb: String, path: String) = "edit/${enc(kb)}?path=${enc(path)}"

    /** A new note at [path], started from the template at [template] with [title] filled in. */
    fun newNote(kb: String, path: String, template: String, title: String) =
        "edit/${enc(kb)}?path=${enc(path)}&template=${enc(template)}&title=${enc(title)}"

    fun conflict(kb: String) = "conflict/${enc(kb)}"

    private fun enc(value: String) = Uri.encode(value)
}

private val kbArgs = listOf(
    navArgument("kb") { type = NavType.StringType },
    navArgument("path") {
        type = NavType.StringType
        defaultValue = ""
    }
)

/** The key, in the saved state of the screen below, of a word that a save just happened: the editor's to the note, Settings' to Home. */
private const val SAVED = "saved"

/** Screens Forward may reopen. The editor, settings and conflicts are steps, not places. */
private val PLACES =
    setOf(
        Routes.KB,
        Routes.BROWSE,
        Routes.NOTE,
        Routes.MAP_AROUND,
        Routes.DIAGRAMS,
        Routes.DIAGRAM,
        Routes.SEARCH
    )

/** The route that opens [entry] again, its pattern with each `{argument}` filled in. */
private fun routeOf(entry: NavBackStackEntry): String =
    Regex("""\{(\w+)\}""").replace(entry.destination.route.orEmpty()) {
        Uri.encode(entry.arguments?.getString(it.groupValues[1]).orEmpty())
    }

@Composable
fun VademoNavHost() {
    val nav = rememberNavController()
    val history = remember { NavHistory() }
    history.open = { nav.navigate(it) }
    LaunchedEffect(nav) {
        nav.currentBackStackEntryFlow.collect { entry ->
            history.onTop(entry.id, routeOf(entry), entry.destination.route in PLACES)
        }
    }
    val openings = remember { NoteOpenings() }
    CompositionLocalProvider(
        LocalNavHistory provides history,
        LocalNoteOpenings provides openings
    ) {
        AppNavHost(nav, openings)
    }
}

/**
 * Material's shared-axis X motion between screens, so a screen change says
 * which way it went: going in (Home, a knowledge base, a note, its editor)
 * the new screen slides in a little from the right as it fades in, and Back
 * slides the other way. The old screen fades out first, in [FADE_OUT] ms,
 * and the new one fades in over the rest.
 */
private const val MOTION = 300
private const val FADE_OUT = 90

private fun slide(fullWidth: Int) = fullWidth / 10

private fun enter(forward: Boolean): EnterTransition =
    slideInHorizontally(tween(MOTION, easing = FastOutSlowInEasing)) {
        if (forward) slide(it) else -slide(it)
    } +
        fadeIn(tween(MOTION - FADE_OUT, delayMillis = FADE_OUT, easing = LinearOutSlowInEasing))

private fun exit(forward: Boolean): ExitTransition =
    slideOutHorizontally(tween(MOTION, easing = FastOutSlowInEasing)) {
        if (forward) -slide(it) else slide(it)
    } +
        fadeOut(tween(FADE_OUT, easing = FastOutSlowInEasing))

/**
 * Keeps a screen as it is until the change is over, for the screen a note
 * grows over or shrinks back onto: [growFrom] does the moving.
 */
private val HOLD: ExitTransition = fadeOut(snap(MOTION))

@Composable
private fun AppNavHost(nav: NavHostController, openings: NoteOpenings) {
    // A note opened from a box on the map or a diagram grows out of that box and, on Back, shrinks into it.
    fun AnimatedContentTransitionScope<NavBackStackEntry>.grows() =
        openings.bind(targetState.id, targetState.destination.route == Routes.NOTE) != null

    fun AnimatedContentTransitionScope<NavBackStackEntry>.shrinks() =
        (openings.of(initialState.id) != null).also { if (it) openings.back(initialState.id) }
    NavHost(
        navController = nav,
        startDestination = Routes.HOME,
        enterTransition = { if (grows()) EnterTransition.None else enter(forward = true) },
        exitTransition = {
            // A note that grew from a box and now opens a link slides away like any other screen.
            openings.onward(initialState.id)
            if (grows()) HOLD else exit(forward = true)
        },
        popEnterTransition = {
            // A note that grew from a box, come back to from a link, slides in rather than growing again.
            openings.returnTo(targetState.id)
            if (shrinks()) EnterTransition.None else enter(forward = false)
        },
        popExitTransition = { if (shrinks()) HOLD else exit(forward = false) }
    ) {
        composable(Routes.HOME) { entry ->
            // Set by Settings on its way back after a save, so Home can say it was saved.
            val settingsSaved by entry.savedStateHandle.getStateFlow(SAVED, false).collectAsState()
            HomeScreen(
                settingsSaved = settingsSaved,
                onSettingsSavedShown = { entry.savedStateHandle[SAVED] = false },
                onOpenKb = { nav.navigate(Routes.kb(it.kb, it.tab.name, it.diagram)) },
                onResolve = { nav.navigate(Routes.conflict(it)) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
                onSearch = { nav.navigate(Routes.search()) }
            )
        }
        composable(
            Routes.SEARCH,
            arguments = listOf(
                navArgument("q") {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        ) {
            SearchScreen(
                onBack = { nav.popBackStack() },
                onOpenNote = { kb, path -> nav.navigate(Routes.note(kb, path)) }
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onDone = { nav.popBackStack() },
                onSaved = {
                    nav.previousBackStackEntry?.savedStateHandle?.set(SAVED, true)
                    nav.popBackStack()
                }
            )
        }
        composable(
            Routes.KB,
            arguments = listOf(
                navArgument("kb") { type = NavType.StringType },
                navArgument("tab") {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument("name") {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        ) {
            KbScreen(
                onBack = { nav.popBackStack() },
                onOpenFolder = { kb, path -> nav.navigate(Routes.browse(kb, path)) },
                onOpenNote = { kb, path -> nav.navigate(Routes.note(kb, path)) },
                onOpenDiagram = { kb, name -> nav.navigate(Routes.diagram(kb, name)) },
                onAllDiagrams = { nav.navigate(Routes.diagrams(it)) },
                onSearch = { kb, filters -> nav.navigate(Routes.searchIn(kb, filters)) },
                onNewNote = { kb, path, template, title ->
                    nav.navigate(Routes.newNote(kb, path, template, title))
                }
            )
        }
        composable(Routes.BROWSE, arguments = kbArgs) {
            BrowseScreen(
                onBack = { nav.popBackStack() },
                onOpenFolder = { kb, path -> nav.navigate(Routes.browse(kb, path)) },
                onOpenNote = { kb, path -> nav.navigate(Routes.note(kb, path)) },
                onSearch = { kb, filters -> nav.navigate(Routes.searchIn(kb, filters)) },
                onNewNote = { kb, path, template, title ->
                    nav.navigate(Routes.newNote(kb, path, template, title))
                }
            )
        }
        composable(
            Routes.DIAGRAMS,
            arguments = listOf(navArgument("kb") { type = NavType.StringType })
        ) {
            DiagramListScreen(
                onBack = { nav.popBackStack() },
                onOpen = { kb, name -> nav.navigate(Routes.diagram(kb, name)) }
            )
        }
        composable(
            Routes.DIAGRAM,
            arguments = listOf(
                navArgument("kb") { type = NavType.StringType },
                navArgument("name") { type = NavType.StringType }
            )
        ) {
            DiagramScreen(
                onBack = { nav.popBackStack() },
                onOpenNote = { kb, path -> nav.navigate(Routes.note(kb, path)) }
            )
        }
        composable(
            Routes.MAP_AROUND,
            arguments = listOf(
                navArgument("kb") { type = NavType.StringType },
                navArgument("focus") {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        ) {
            GraphScreen(
                onBack = { nav.popBackStack() },
                onOpenNote = { kb, path -> nav.navigate(Routes.note(kb, path)) }
            )
        }
        composable(Routes.NOTE, arguments = kbArgs) { entry ->
            // Set by the editor on its way back after a save, so the note can say it was saved.
            val saved by entry.savedStateHandle.getStateFlow(SAVED, false).collectAsState()
            remember(entry) {
                entry.lifecycle.addObserver(
                    LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_DESTROY) openings.forget(entry.id)
                    }
                )
            }
            Box(Modifier.growFrom({ leaving -> openings.drawn(entry.id, leaving) }, this, MOTION)) {
                NoteScreen(
                    saved = saved,
                    onSavedShown = { entry.savedStateHandle[SAVED] = false },
                    onOpenFolder = { kb, path -> nav.navigate(Routes.browse(kb, path)) },
                    onBack = { nav.popBackStack() },
                    onOpenNote = { kb, path -> nav.navigate(Routes.note(kb, path)) },
                    onEdit = { kb, path -> nav.navigate(Routes.edit(kb, path)) },
                    onShowOnMap = { kb, path -> nav.navigate(Routes.mapAround(kb, path)) },
                    onOpenDiagram = { kb, name -> nav.navigate(Routes.diagram(kb, name)) },
                    onSearch = { kb, filters -> nav.navigate(Routes.searchIn(kb, filters)) }
                )
            }
        }
        composable(
            Routes.EDIT,
            arguments = kbArgs + listOf(
                navArgument("template") {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument("title") {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        ) {
            EditScreen(
                onDone = { nav.popBackStack() },
                onSaved = {
                    nav.previousBackStackEntry?.savedStateHandle?.set(SAVED, true)
                    nav.popBackStack()
                }
            )
        }
        composable(
            Routes.CONFLICT,
            arguments = listOf(navArgument("kb") { type = NavType.StringType })
        ) {
            ConflictScreen(onDone = { nav.popBackStack() })
        }
    }
}
