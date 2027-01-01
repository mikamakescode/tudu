package io.github.mikamakescode.tudu

import androidx.compose.foundation.layout.size
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.splitLines
import io.github.mikamakescode.tudu.reminders.Reminders
import io.github.mikamakescode.tudu.ui.EmojiOutlinedField
import io.github.mikamakescode.tudu.ui.Actions
import io.github.mikamakescode.tudu.ui.EmojiPicker
import io.github.mikamakescode.tudu.ui.GoalScreen
import io.github.mikamakescode.tudu.ui.GoalsScreen
import androidx.compose.ui.draw.clip
import io.github.mikamakescode.tudu.ui.DateSheet
import io.github.mikamakescode.tudu.ui.CalendarScreen
import io.github.mikamakescode.tudu.ui.EventEdit
import io.github.mikamakescode.tudu.ui.EventEditor
import io.github.mikamakescode.tudu.ui.LocalPaper
import io.github.mikamakescode.tudu.ui.LoginScreen
import io.github.mikamakescode.tudu.ui.PROJECT_COLORS
import io.github.mikamakescode.tudu.ui.ProjectScreen
import io.github.mikamakescode.tudu.ui.ProjectsScreen
import io.github.mikamakescode.tudu.ui.Paper
import io.github.mikamakescode.tudu.ui.PlantScreen
import io.github.mikamakescode.tudu.ui.PlantsScreen
import io.github.mikamakescode.tudu.ui.PrepareScreen
import io.github.mikamakescode.tudu.ui.RowHandlers
import io.github.mikamakescode.tudu.ui.SettingsScreen
import io.github.mikamakescode.tudu.ui.TabBar
import io.github.mikamakescode.tudu.ui.TaskEditor
import io.github.mikamakescode.tudu.ui.TodayScreen
import io.github.mikamakescode.tudu.ui.TuduTheme
import io.github.mikamakescode.tudu.ui.WeekScreen
import io.github.mikamakescode.tudu.ui.parseColor
import io.github.mikamakescode.tudu.ui.jsonOf
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    companion object {
        /** Open on this tab ("Calendar", ...), e.g. from the widget. */
        const val EXTRA_TAB = "tab"
        /** Open this chat room, from a chat notification. */
        const val EXTRA_CHAT_ROOM = "chat_room"
        /** Open this board topic (and its board), from a board notification. */
        const val EXTRA_TOPIC = "forum_topic"
        const val EXTRA_BOARD = "forum_board"
        /** Open this event, from a note that a guest answered. */
        const val EXTRA_GATHERING = "gathering"
        /** Open the evening close, from its note. */
        const val EXTRA_EVENING = "evening"
        /** Open the quiet page of a timed habit, from its reminder or its bell. */
        const val EXTRA_SIT = "sit"
        /** Open the Habits page on this habit, from its reminder. */
        const val EXTRA_HABIT = "habit"
        val requestedHabit = kotlinx.coroutines.flow.MutableStateFlow<Long?>(null)
        val requestedEvening = kotlinx.coroutines.flow.MutableStateFlow(false)
        val requestedTab = kotlinx.coroutines.flow.MutableStateFlow<Tab?>(null)
    }

    /** A task to open, from a tapped reminder. */
    private var openTask = mutableLongStateOf(0L)

    override fun attachBaseContext(base: android.content.Context) = super.attachBaseContext(I18n.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        Tudu.init(this)
        handle(intent)
        setContent {
            val mode by Tudu.prefs.theme.collectAsState()
            val hl by Tudu.prefs.highlighter.collectAsState()
            TuduTheme(mode, hl) { TuduApp(openTask.longValue) { openTask.longValue = 0 } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        val id = intent.getLongExtra(Reminders.EXTRA_TASK, 0)
        if (id != 0L) openTask.longValue = id
        intent.getLongExtra(EXTRA_CHAT_ROOM, 0L).takeIf { it != 0L }?.let { io.github.mikamakescode.tudu.data.Chat.requested.value = it }
        intent.getLongExtra(EXTRA_TOPIC, 0L).takeIf { it != 0L }?.let {
            io.github.mikamakescode.tudu.data.Forum.requested.value = intent.getLongExtra(EXTRA_BOARD, 0L) to it
        }
        intent.getLongExtra(EXTRA_GATHERING, 0L).takeIf { it != 0L }?.let { io.github.mikamakescode.tudu.data.requestedGathering.value = it }
        if (intent.getBooleanExtra(EXTRA_EVENING, false)) requestedEvening.value = true
        intent.getLongExtra(EXTRA_SIT, 0L).takeIf { it != 0L }?.let { id ->
            val sit = io.github.mikamakescode.tudu.data.Sittings
            // How an earlier one ended is old news by now.
            if (sit.ending.value?.let { it.habit != id || it.day != java.time.LocalDate.now().toString() } == true) sit.ending.value = null
            sit.open.value = id
        }
        intent.getLongExtra(EXTRA_HABIT, 0L).takeIf { it != 0L }?.let { requestedHabit.value = it }
        intent.getStringExtra(EXTRA_TAB)?.let { name -> Tab.entries.find { it.name == name } }?.let { requestedTab.value = it }
        // Text shared from another app: each line becomes a task under Someday.
        if (intent.action == Intent.ACTION_SEND && Tudu.loggedIn) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            val actions = Actions(this)
            splitLines(text).forEach { actions.quickAdd(it) }
        }
    }
}

/**
 * Every tab, in the order they are shown. [key] is its name on the server and in the web app (see
 * frontend/src/lib/tabs.svelte.ts), used to remember which ones are switched off in Settings.
 */
enum class Tab(val key: String) {
    Today("today"), Week("week"), Calendar("calendar"), Projects("projects"), Kitchen("kitchen"), Plants("plants"), Cleaning("cleaning"), Organizer("organizer"),
    Goals("goals"), Workouts("workouts"), Journal("journal"), Notes("notes"), Gather("gather"), Wishes("wishes"), Prepared("prepare");

    val title: String get() = when (this) {
        Prepared -> "SHTF"
        // The home organizer is called after an octopus: it can hold eight things at once.
        Organizer -> "Marcellus"
        else -> tr(name)
    }
}

/** Pigeon Post's picture. It is a button next to Settings, not a tab in the bar. */
fun pigeonIcon(paper: Paper): Int = paper.icons["chat"] ?: if (paper.dark) R.drawable.nav_chat_dark else R.drawable.nav_chat_light

/** The look's own tab picture, or the usual hand-painted one, in their day (parchment) or night (forest) version. */
fun navIcon(t: Tab, paper: Paper): Int = paper.icons[t.key] ?: usualIcon(t, paper.dark)

private fun usualIcon(t: Tab, dark: Boolean): Int = when (t) {
    Tab.Today -> if (dark) R.drawable.nav_today_dark else R.drawable.nav_today_light
    Tab.Week -> if (dark) R.drawable.nav_week_dark else R.drawable.nav_week_light
    Tab.Calendar -> if (dark) R.drawable.nav_calendar_dark else R.drawable.nav_calendar_light
    Tab.Projects -> if (dark) R.drawable.nav_projects_dark else R.drawable.nav_projects_light
    Tab.Kitchen -> if (dark) R.drawable.nav_kitchen_dark else R.drawable.nav_kitchen_light
    Tab.Plants -> if (dark) R.drawable.nav_plants_dark else R.drawable.nav_plants_light
    Tab.Cleaning -> if (dark) R.drawable.nav_cleaning_dark else R.drawable.nav_cleaning_light
    Tab.Organizer -> if (dark) R.drawable.nav_organizer_dark else R.drawable.nav_organizer_light
    Tab.Goals -> if (dark) R.drawable.nav_goals_dark else R.drawable.nav_goals_light
    Tab.Workouts -> if (dark) R.drawable.nav_workouts_dark else R.drawable.nav_workouts_light
    Tab.Journal -> if (dark) R.drawable.nav_journal_dark else R.drawable.nav_journal_light
    Tab.Notes -> if (dark) R.drawable.nav_notes_dark else R.drawable.nav_notes_light
    Tab.Gather -> if (dark) R.drawable.nav_gather_dark else R.drawable.nav_gather_light
    Tab.Wishes -> if (dark) R.drawable.nav_wishes_dark else R.drawable.nav_wishes_light
    Tab.Prepared -> if (dark) R.drawable.nav_prepare_dark else R.drawable.nav_prepare_light
}

@Composable
fun TuduApp(openTask: Long, onOpened: () -> Unit) {
    val token by Tudu.prefs.tokenFlow.collectAsState()
    if (token.isEmpty()) LoginScreen(onLoggedIn = {})
    else MainScreen(Tab.Today, openTask, onOpened)
}

/** For screenshots: start on [tab], optionally with a task open. */
@Composable
fun TuduAppForShots(tab: Tab, editTask: Long, plants: Boolean = false, plant: Long? = null, goal: Long? = null, chat: Long? = null, note: String? = null, project: Long? = null, gathering: Long? = null, wishList: Long? = null, habits: Long? = null, workout: String? = null, place: String? = null) =
    MainScreen(if (plants) Tab.Plants else tab, editTask, {}, plant, goal, chat, note, project, gathering, wishList, habits, workout, place)

@Composable
fun MainScreen(startTab: Tab, openTask: Long, onOpened: () -> Unit, startPlant: Long? = null, startGoal: Long? = null, startChat: Long? = null, startNote: String? = null, startProject: Long? = null, startGathering: Long? = null, startWishList: Long? = null, startHabits: Long? = null, startWorkout: String? = null, startPlace: String? = null) {
    val context = LocalContext.current
    val paper = LocalPaper.current
    val data by Tudu.store.data.collectAsState()
    val status by Tudu.store.status.collectAsState()
    val actions = remember { Actions(context) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var tab by rememberSaveable { mutableStateOf(startTab) }
    val hiddenTabs by Tudu.prefs.hiddenTabs.collectAsState()
    // Switching off the tab you were on leads back to Today.
    LaunchedEffect(hiddenTabs) { if (tab.key in hiddenTabs) tab = Tab.Today }
    val asked by MainActivity.requestedTab.collectAsState()
    LaunchedEffect(asked) {
        asked?.let { tab = it; MainActivity.requestedTab.value = null }
    }
    var settings by rememberSaveable { mutableStateOf(false) }
    // The chat: open at all (startChat 0 = the room list), and which room.
    var chatOpen by rememberSaveable { mutableStateOf(startChat != null) }
    var chatRoom by rememberSaveable { mutableStateOf(startChat?.takeIf { it > 0 }) }
    val askedChat by io.github.mikamakescode.tudu.data.Chat.requested.collectAsState()
    LaunchedEffect(askedChat) {
        askedChat?.let { chatOpen = true; chatRoom = it.takeIf { id -> id > 0 }; io.github.mikamakescode.tudu.data.Chat.requested.value = null }
    }
    // A board topic to open: the chat screen opens it (and clears the request).
    val askedTopic by io.github.mikamakescode.tudu.data.Forum.requested.collectAsState()
    LaunchedEffect(askedTopic) {
        if (askedTopic != null) chatOpen = true
    }
    // Keep the unread count fresh while the app is open.
    LaunchedEffect(Unit) {
        while (true) {
            if (Tudu.prefs.showsTab("chat") && androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                val chat = io.github.mikamakescode.tudu.data.Chat
                // Seen here already: no note about these later.
                if (chat.refresh(Tudu.api) == null) chat.news(context, chat.rooms.value).forEach { chat.markNotified(context, it) }
                val forum = io.github.mikamakescode.tudu.data.Forum
                if (forum.refresh(Tudu.api) == null) forum.fresh(context, forum.news.value).forEach { forum.markNotified(context, it) }
            }
            kotlinx.coroutines.delay(30_000)
        }
    }
    var projectId by rememberSaveable { mutableStateOf(startProject) }
    // The evening close, inside Today.
    var evening by rememberSaveable { mutableStateOf(false) }
    // The page to open the Journal on, when it isn't today's.
    var journalDay by rememberSaveable { mutableStateOf<String?>(null) }
    var plantId by rememberSaveable { mutableStateOf(startPlant) }
    // The Habits half of the Goals tab: null = goals, 0 = all habits, otherwise that habit unfolded.
    var habitId by rememberSaveable { mutableStateOf(startHabits) }
    // Inside the Workouts tab: a workout, a routine being written, or a plan to suggest. See WorkoutPage.
    var workoutPage by rememberSaveable { mutableStateOf(startWorkout) }
    // Inside the Organizer tab: a place, or the overhaul. See OrganizerPages.
    var organizerPage by rememberSaveable { mutableStateOf(startPlace) }
    var goalId by rememberSaveable { mutableStateOf(startGoal) }
    var gatheringId by rememberSaveable { mutableStateOf(startGathering) }
    var wishListId by rememberSaveable { mutableStateOf(startWishList) }
    var noteUid by rememberSaveable { mutableStateOf(startNote) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var dating by rememberSaveable { mutableStateOf<Long?>(null) }
    var editProject by rememberSaveable { mutableStateOf<Long?>(null) }
    var eventEdit by remember { mutableStateOf<EventEdit?>(null) }
    val cal by Tudu.calendar.state.collectAsState()
    val onEvent: (EventEdit) -> Unit = { eventEdit = it }

    LaunchedEffect(openTask) {
        if (openTask != 0L) {
            editing = openTask
            onOpened()
        }
    }

    val askedGathering by io.github.mikamakescode.tudu.data.requestedGathering.collectAsState()
    LaunchedEffect(askedGathering) {
        askedGathering?.let {
            tab = Tab.Gather; gatheringId = it; projectId = null; plantId = null; goalId = null; wishListId = null; settings = false; chatOpen = false
            io.github.mikamakescode.tudu.data.requestedGathering.value = null
        }
    }

    fun openEvening() {
        tab = Tab.Today; evening = true; projectId = null; plantId = null; goalId = null; gatheringId = null; settings = false; chatOpen = false
    }
    val askedEvening by MainActivity.requestedEvening.collectAsState()
    LaunchedEffect(askedEvening) {
        if (askedEvening) { openEvening(); MainActivity.requestedEvening.value = false }
    }

    val askedHabit by MainActivity.requestedHabit.collectAsState()
    LaunchedEffect(askedHabit) {
        askedHabit?.let {
            tab = Tab.Goals; habitId = it; projectId = null; plantId = null; goalId = null; gatheringId = null; settings = false; chatOpen = false
            MainActivity.requestedHabit.value = null
        }
    }

    fun delete(t: Task) {
        val gone = actions.delete(t.id)
        scope.launch {
            snack.currentSnackbarData?.dismiss()
            val r = snack.showSnackbar(tr("Deleted “{title}”", "title" to t.title.take(40)), actionLabel = tr("Undo"), duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) actions.undoDelete(gone)
        }
    }

    /** What was just done, with a way back. */
    fun sayUndo(said: String, undo: () -> Unit) {
        scope.launch {
            snack.currentSnackbarData?.dismiss()
            if (snack.showSnackbar(said, actionLabel = tr("Undo"), duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) undo()
        }
    }

    val h = RowHandlers(
        toggle = { actions.toggle(it) },
        open = { editing = it.id },
        date = { dating = it.id },
        delete = ::delete,
    )

    BackHandler(enabled = settings || chatOpen || projectId != null || plantId != null || goalId != null || gatheringId != null || (tab == Tab.Wishes && wishListId != null) || (tab == Tab.Notes && noteUid != null) || (tab == Tab.Workouts && workoutPage != null) || (tab == Tab.Organizer && organizerPage != null) || (tab == Tab.Today && evening)) {
        when {
            settings -> settings = false
            chatRoom != null -> chatRoom = null
            chatOpen -> chatOpen = false
            tab == Tab.Notes && noteUid != null && projectId == null && plantId == null && goalId == null && gatheringId == null -> noteUid = null
            plantId != null -> plantId = null
            goalId != null -> goalId = null
            gatheringId != null -> gatheringId = null
            tab == Tab.Wishes && wishListId != null && projectId == null -> wishListId = null
            tab == Tab.Workouts && workoutPage != null && projectId == null -> workoutPage = null
            // From a box to what it's in, and from there to the home.
            tab == Tab.Organizer && organizerPage != null && projectId == null ->
                organizerPage = organizerPage?.toLongOrNull()?.let { io.github.mikamakescode.tudu.data.Organizer.home.value.place(it)?.parent_id?.toString() }
            tab == Tab.Today && evening && projectId == null -> evening = false
            else -> projectId = null
        }
    }

    val todayCount = data.planned.count {
        !it.done && it.due_date != null && it.due_date <= java.time.LocalDate.now().toString()
    }

    androidx.compose.runtime.CompositionLocalProvider(
        // What the figure of Goose, Cat and Christmas is doing: it goes by the page that is open.
        io.github.mikamakescode.tudu.ui.LocalPose provides io.github.mikamakescode.tudu.data.Pose.on(
            when {
                settings || chatOpen || projectId != null && plantId == null && goalId == null && gatheringId == null -> ""
                plantId != null -> "plants"
                goalId != null -> "goals"
                gatheringId != null -> "gather"
                tab == Tab.Today && evening -> "evening"
                else -> tab.key
            },
        ),
        io.github.mikamakescode.tudu.ui.LocalOpenProject provides { id -> projectId = id },
        io.github.mikamakescode.tudu.ui.LocalOpenNote provides { uid -> tab = Tab.Notes; noteUid = uid; projectId = null },
        io.github.mikamakescode.tudu.ui.LocalOpenChat provides { chatOpen = true; chatRoom = null },
        io.github.mikamakescode.tudu.ui.LocalOpenGathering provides { id: Long -> tab = Tab.Gather; gatheringId = id },
        io.github.mikamakescode.tudu.ui.LocalOpenEvening provides { openEvening() },
        io.github.mikamakescode.tudu.ui.LocalOpenKitchen provides { tab = Tab.Kitchen },
        io.github.mikamakescode.tudu.ui.LocalOpenCleaning provides { tab = Tab.Cleaning },
        io.github.mikamakescode.tudu.ui.LocalOpenHabit provides { id: Long -> tab = Tab.Goals; habitId = id },
        io.github.mikamakescode.tudu.ui.LocalOpenWorkout provides { page: String? -> tab = Tab.Workouts; workoutPage = page },
    ) {
    Scaffold(
        containerColor = paper.bg,
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            if (!settings && !chatOpen) {
                TabBar(
                    // Inside a project (or a plant or goal opened from elsewhere) no tab is lit.
                    current = tab.takeIf { projectId == null && (plantId == null || it == Tab.Plants) && (goalId == null || it == Tab.Goals) && (gatheringId == null || it == Tab.Gather) },
                    hidden = hiddenTabs,
                    badge = todayCount,
                    onPick = { t -> if (tab == t && t == Tab.Notes) noteUid = null; wishListId = null; workoutPage = null; organizerPage = null; evening = false; journalDay = null; tab = t; projectId = null; plantId = null; goalId = null; gatheringId = null },
                    onChoose = { settings = true },
                )
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad).background(paper.bg)) {
            // [pad] already keeps clear of the status bar; adding it here again leaves an empty strip.
            Column(Modifier.fillMaxSize()) {
                io.github.mikamakescode.tudu.ui.OopsBar()
                val project = data.projects.find { it.id == projectId }
                when {
                    settings -> SettingsScreen(data, status, onBack = { settings = false }, onLoggedOut = { settings = false })
                    chatOpen -> io.github.mikamakescode.tudu.ui.ChatScreen(chatRoom, onOpen = { chatRoom = it }, onClose = { chatOpen = false; chatRoom = null })
                    plantId != null -> PlantScreen(plantId!!, status, data.outbox.size, onBack = { plantId = null })
                    goalId != null -> GoalScreen(goalId!!, data, status, actions, h, onBack = { goalId = null })
                    gatheringId != null -> io.github.mikamakescode.tudu.ui.GatheringScreen(gatheringId!!, data, status, actions, h, onBack = { gatheringId = null })
                    project != null -> ProjectScreen(project, data, status, actions, h, onBack = { projectId = null }, onEdit = { editProject = project.id })
                    tab == Tab.Today && evening -> io.github.mikamakescode.tudu.ui.EveningScreen(
                        data, status, actions, h, onEvent,
                        say = ::sayUndo,
                        onClose = { evening = false },
                        onJournal = { d -> evening = false; journalDay = d.toString(); tab = Tab.Journal },
                    )
                    tab == Tab.Today -> TodayScreen(data, status, actions, h, onEvent, ::sayUndo) { settings = true }
                    tab == Tab.Week -> WeekScreen(data, status, actions, h, onEvent) { settings = true }
                    tab == Tab.Calendar -> CalendarScreen(data, status, cal, h, onEvent, onSettings = { settings = true }, onQuickAdd = { text, d, picked -> actions.quickAdd(text, date = d, picked = picked) }, say = { said, undo ->
                        scope.launch {
                            snack.currentSnackbarData?.dismiss()
                            val r = snack.showSnackbar(said, actionLabel = if (undo != null) tr("Undo") else null, duration = SnackbarDuration.Short)
                            if (r == SnackbarResult.ActionPerformed) undo?.invoke()
                        }
                    })
                    tab == Tab.Projects -> ProjectsScreen(data, status, actions, onOpen = { projectId = it.id }) { settings = true }
                    tab == Tab.Plants -> PlantsScreen(status, data.outbox.size, onOpen = { plantId = it }) { settings = true }
                    tab == Tab.Kitchen -> io.github.mikamakescode.tudu.ui.KitchenScreen(status, data.outbox.size) { settings = true }
                    tab == Tab.Cleaning -> io.github.mikamakescode.tudu.ui.CleaningScreen(status, data.outbox.size) { settings = true }
                    tab == Tab.Organizer -> io.github.mikamakescode.tudu.ui.OrganizerPages(organizerPage, status, data.outbox.size, actions, ::sayUndo, onOpen = { organizerPage = it }) { settings = true }
                    tab == Tab.Goals && habitId != null -> io.github.mikamakescode.tudu.ui.HabitsScreen(habitId!!, status, data.outbox.size, onGoals = { habitId = null }) { settings = true }
                    tab == Tab.Goals -> GoalsScreen(data, status, onOpen = { goalId = it }, onHabits = { habitId = 0 }) { settings = true }
                    tab == Tab.Workouts -> io.github.mikamakescode.tudu.ui.WorkoutPages(workoutPage, status, data.outbox.size, onOpen = { workoutPage = it }) { settings = true }
                    tab == Tab.Journal -> io.github.mikamakescode.tudu.ui.JournalScreen(data, status, onSettings = { settings = true }, startDay = journalDay?.let(java.time.LocalDate::parse))
                    tab == Tab.Notes -> io.github.mikamakescode.tudu.ui.NotesScreen(data, status, actions, noteUid, onOpen = { noteUid = it }, onSettings = { settings = true })
                    tab == Tab.Gather -> io.github.mikamakescode.tudu.ui.GatherScreen(data, status, onOpen = { gatheringId = it }) { settings = true }
                    tab == Tab.Wishes && wishListId != null -> io.github.mikamakescode.tudu.ui.WishListScreen(wishListId!!, status, data.outbox.size, onBack = { wishListId = null })
                    tab == Tab.Wishes -> io.github.mikamakescode.tudu.ui.WishesScreen(status, data.outbox.size, onOpen = { wishListId = it }) { settings = true }
                    tab == Tab.Prepared -> PrepareScreen(status, data.outbox.size) { settings = true }
                }
            }
        }
    }
    }

    // A timed habit, over everything else.
    val sitting by io.github.mikamakescode.tudu.data.Sittings.open.collectAsState()
    sitting?.let { io.github.mikamakescode.tudu.ui.SitScreen(it) }

    editing?.let { id ->
        val t = data.tasks.find { it.id == id }
        if (t == null) editing = null
        else TaskEditor(
            task = t,
            projects = data.projects,
            subtasks = data.tasks.filter { it.parent_id == t.id }.sortedWith(compareBy({ it.done }, { it.sort_order }, { it.id })),
            actions = actions,
            onDelete = { delete(t) },
            onDismiss = { editing = null },
        )
    }
    eventEdit?.let { e ->
        EventEditor(
            e, cal,
            onAddTask = { title, day, time, notes ->
                actions.add(buildMap {
                    put("title", jsonOf(title))
                    put("due_date", jsonOf(day))
                    time?.let { put("due_time", jsonOf(it.toString().take(5))) }
                    if (notes.isNotBlank()) put("notes", jsonOf(notes))
                })
            },
            onSaid = { said -> scope.launch { snack.showSnackbar(said) } },
        ) { eventEdit = null }
    }
    dating?.let { id ->
        val t = data.tasks.find { it.id == id }
        if (t == null) dating = null
        else DateSheet(
            t,
            onMove = { actions.move(t.id, it) },
            onChange = { actions.update(t.id, it) },
            onDismiss = { dating = null },
            onSnooze = { days ->
                scope.launch {
                    // The server moves it and notes it in the plant's log; offline, just move it.
                    runCatching { Tudu.api.snooze(t.id, days); Tudu.syncNow(context) }
                        .onFailure { actions.move(t.id, java.time.LocalDate.now().plusDays(days.toLong())) }
                }
            },
            onPlant = if (t.plant_id != null) ({ tab = Tab.Plants; projectId = null; plantId = t.plant_id })
                else if (t.plant_care != null) ({ tab = Tab.Plants; projectId = null; plantId = null }) else null,
            roundPlants = if (t.plant_care?.startsWith("round-") == true) data.tasks.filter { it.parent_id == t.id && !it.done } else emptyList(),
            onSnoozeOne = { k ->
                scope.launch {
                    runCatching { Tudu.api.snooze(k.id, 2); Tudu.syncNow(context) }
                        .onFailure { snack.showSnackbar(tr("Couldn't reach the server")) }
                }
            },
        )
    }
    editProject?.let { id ->
        val p = data.projects.find { it.id == id }
        if (p == null) editProject = null
        else {
            var name by remember(id) { mutableStateOf(p.name) }
            var color by remember(id) { mutableStateOf(p.color) }
            var icon by remember(id) { mutableStateOf(p.icon) }
            var picking by remember(id) { mutableStateOf(false) }
            if (picking) EmojiPicker(icon, tr("Project emoji"), onPick = { icon = it; picking = false }, onDismiss = { picking = false })
            AlertDialog(
                onDismissRequest = { editProject = null },
                title = { Text(tr("Project")) },
                text = {
                    Column {
                        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Box(
                                Modifier.padding(end = 10.dp).size(52.dp).clip(RoundedCornerShape(12.dp))
                                    .background(paper.surface2).clickable { picking = true },
                                contentAlignment = androidx.compose.ui.Alignment.Center,
                            ) { Text(icon.ifEmpty { "☺" }, fontSize = 26.sp, color = if (icon.isEmpty()) paper.muted else paper.text) }
                            EmojiOutlinedField(name, { name = it }, singleLine = true, label = { Text(tr("Name")) })
                        }
                        androidx.compose.foundation.layout.Row(Modifier.padding(top = 16.dp)) {
                            PROJECT_COLORS.forEach { c ->
                                Box(
                                    Modifier.padding(4.dp).weight(1f).height(28.dp)
                                        .background(parseColor(c), RoundedCornerShape(if (c == color) 14.dp else 4.dp))
                                        .clickable { color = c },
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (name.isNotBlank()) actions.renameProject(id, name.trim(), color, icon.takeIf { it != p.icon })
                        editProject = null
                    }) { Text(tr("Save")) }
                },
                dismissButton = { TextButton(onClick = { editProject = null }) { Text(tr("Cancel")) } },
            )
        }
    }
}
