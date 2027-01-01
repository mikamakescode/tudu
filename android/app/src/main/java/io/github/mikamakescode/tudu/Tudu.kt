package io.github.mikamakescode.tudu

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import io.github.mikamakescode.tudu.widget.TodayWidget
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.mikamakescode.tudu.data.Api
import io.github.mikamakescode.tudu.data.CalendarRepo
import io.github.mikamakescode.tudu.data.Prefs
import io.github.mikamakescode.tudu.data.Store
import io.github.mikamakescode.tudu.data.SyncWork
import io.github.mikamakescode.tudu.reminders.EveningNotice
import io.github.mikamakescode.tudu.reminders.Morning
import io.github.mikamakescode.tudu.reminders.Reminders
import io.github.mikamakescode.tudu.reminders.TimerNotice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File

/** The app's shared pieces, made once when Android starts TUDU. */
object Tudu {
    lateinit var prefs: Prefs
    lateinit var api: Api
    lateinit var store: Store
    lateinit var calendar: CalendarRepo
    lateinit var plants: io.github.mikamakescode.tudu.data.PlantsRepo
    lateinit var prepare: io.github.mikamakescode.tudu.data.PrepareRepo
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pendingSync: Job? = null
    private var started = false

    fun init(context: Context, fresh: Boolean = false) {
        if (started && !fresh) return
        started = true
        prefs = Prefs(context)
        api = Api({ prefs.server }, { prefs.token })
        store = Store(File(context.filesDir, "tudu.json"), api)
        calendar = CalendarRepo(File(context.filesDir, "calendar.json"), api)
        plants = io.github.mikamakescode.tudu.data.PlantsRepo(api)
        prepare = io.github.mikamakescode.tudu.data.PrepareRepo(File(context.filesDir, "prepare.json"), api)
        io.github.mikamakescode.tudu.data.Goals.init(context)
        io.github.mikamakescode.tudu.data.Habits.init(context)
        io.github.mikamakescode.tudu.data.Sittings.init(context)
        io.github.mikamakescode.tudu.data.Workouts.init(context)
        io.github.mikamakescode.tudu.data.Cleaning.init(context)
        io.github.mikamakescode.tudu.data.Organizer.init(context)
        io.github.mikamakescode.tudu.data.Evening.init(context)
        io.github.mikamakescode.tudu.data.Kitchen.init(context)
        io.github.mikamakescode.tudu.data.Gather.init(context)
        io.github.mikamakescode.tudu.data.Wishes.init(context)
        io.github.mikamakescode.tudu.data.Journal.init(context)
        io.github.mikamakescode.tudu.data.Notes.init(context)
        io.github.mikamakescode.tudu.ui.MyEmoji.app = context.applicationContext
    }

    val loggedIn get() = prefs.token.isNotEmpty()

    /** Sync soon, so several quick changes go together. */
    fun syncSoon(context: Context, delayMs: Long = 800) {
        if (!loggedIn) return
        pendingSync?.cancel()
        pendingSync = scope.launch {
            delay(delayMs)
            syncNow(context)
        }
    }

    /** Tick a habit (or untick it, null). It waits on the phone when there is no connection. */
    fun tickHabit(context: Context, habitId: Long, day: java.time.LocalDate, level: String?) {
        val habits = io.github.mikamakescode.tudu.data.Habits
        habits.tick(habitId, day, level)
        if (loggedIn) scope.launch { if (habits.flush(api) != null) SyncWork.whenOnline(context) }
    }

    private var sendingWorkout: Job? = null

    /** Write a workout as it is now. It is sent a moment later, or waits for a connection. */
    fun writeWorkout(context: Context, w: io.github.mikamakescode.tudu.data.Workout) {
        val workouts = io.github.mikamakescode.tudu.data.Workouts
        workouts.write(w)
        if (!loggedIn) return
        sendingWorkout?.cancel()
        sendingWorkout = scope.launch {
            delay(600)
            if (workouts.flush(api) != null) SyncWork.whenOnline(context)
        }
    }

    /** Tick a chore, or untick it. Waits like a habit; its stars are in the same jar. */
    fun tickChore(context: Context, chore: io.github.mikamakescode.tudu.data.Chore, day: java.time.LocalDate, on: Boolean) {
        val cleaning = io.github.mikamakescode.tudu.data.Cleaning
        cleaning.tick(chore.id, day, on)
        if (loggedIn) scope.launch {
            if (cleaning.flush(api) != null) SyncWork.whenOnline(context)
            else if (chore.stars > 0 && prefs.showsTab("goals")) io.github.mikamakescode.tudu.data.Habits.sync(api)
        }
    }

    /** Close a day, or change when it's offered. Waits like a habit. */
    fun changeEvening(context: Context, change: io.github.mikamakescode.tudu.data.EveningChange) {
        val evening = io.github.mikamakescode.tudu.data.Evening
        evening.change(change)
        if (loggedIn) scope.launch { if (evening.sync(api) != null) SyncWork.whenOnline(context) }
    }

    /** Tick something on the shopping list. Waits for a connection if there is none in the shop. */
    fun tickShopItem(context: Context, id: String, on: Boolean) {
        val kitchen = io.github.mikamakescode.tudu.data.Kitchen
        kitchen.tick(id, on)
        if (loggedIn) scope.launch { if (kitchen.flush(api) != null) SyncWork.whenOnline(context) }
    }

    suspend fun syncNow(context: Context): Store.Result {
        if (!loggedIn) return Store.Result.LoggedOut
        val result = store.sync()
        // Journal pages written offline go along with every sync.
        if (result == Store.Result.Done) {
            runCatching { io.github.mikamakescode.tudu.data.Journal.flush(api) }
            // Notes too, quietly: the list is fetched in the background, never in front of anything.
            runCatching { io.github.mikamakescode.tudu.data.Notes.sync(api) }
            // Habits ticked offline, and everyone's stars.
            if (prefs.showsTab("goals")) runCatching { io.github.mikamakescode.tudu.data.Habits.sync(api) }
            if (prefs.showsTab("workouts")) runCatching { io.github.mikamakescode.tudu.data.Workouts.sync(api) }
            if (prefs.showsTab("cleaning")) runCatching { io.github.mikamakescode.tudu.data.Cleaning.sync(api) }
            if (prefs.showsTab("organizer")) runCatching { io.github.mikamakescode.tudu.data.Organizer.sync(api) }
            if (prefs.showsTab("kitchen")) runCatching { io.github.mikamakescode.tudu.data.Kitchen.sync(api) }
            // Gatherings, for the flags on their days in Today.
            runCatching { io.github.mikamakescode.tudu.data.Gather.refresh(api) }
            runCatching { prefs.syncTabs(api) }
            runCatching { I18n.matchAccount(context, api) }
            runCatching { io.github.mikamakescode.tudu.data.Evening.sync(api) }
        }
        when (result) {
            is Store.Result.Later -> syncSoon(context, result.ms + 200)
            // No connection: Android runs the sync again once there is one.
            Store.Result.Offline -> SyncWork.whenOnline(context)
            Store.Result.LoggedOut -> prefs.token = ""
            Store.Result.Done -> {}
        }
        return result
    }
}

class TuduApp : Application() {
    /** The language comes first: everything after this can use it. */
    override fun attachBaseContext(base: Context) {
        I18n.load(base)
        super.attachBaseContext(I18n.wrap(base))
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        I18n.setLocale()
    }

    /** "Add task" when the app icon is long-pressed. */
    private fun addQuickAddShortcut() = runCatching {
        val shortcut = ShortcutInfoCompat.Builder(this, "add")
            .setShortLabel(tr("Add task"))
            .setLongLabel(tr("Add a task"))
            .setIcon(IconCompat.createWithResource(this, R.drawable.shortcut_add))
            .setIntent(Intent(this, QuickAddActivity::class.java).setAction(Intent.ACTION_VIEW))
            .build()
        ShortcutManagerCompat.pushDynamicShortcut(this, shortcut)
    }

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        Tudu.init(this)
        Reminders.createChannel(this)
        TimerNotice.createChannel(this)
        Morning.createChannel(this)
        EveningNotice.createChannel(this)
        io.github.mikamakescode.tudu.reminders.SitNotice.createChannel(this)
        io.github.mikamakescode.tudu.reminders.ChatNotice.createChannel(this)
        io.github.mikamakescode.tudu.reminders.GuestNotice.createChannel(this)
        io.github.mikamakescode.tudu.reminders.InviteNotice.createChannel(this)
        if (Tudu.loggedIn) SyncWork.schedulePeriodic(this)

        // Keep Android's reminder alarms in step with the tasks.
        Tudu.scope.launch {
            Tudu.store.data
                .map { s -> s.tasks.filter { !it.done && it.remind_at != null }.map { Triple(it.id, it.remind_at, it.title) } }
                .distinctUntilChanged()
                .debounce(500)
                .collect { Reminders.reschedule(this@TuduApp, Tudu.store.data.value.tasks) }
        }
        Tudu.scope.launch {
            kotlinx.coroutines.flow.combine(Tudu.calendar.state.map { it.upcoming }, Tudu.prefs.eventRemind, Tudu.prefs.hiddenCalendars) { e, r, h -> Triple(e, r, h) }
                .distinctUntilChanged()
                .debounce(500)
                .collect { Reminders.reschedule(this@TuduApp, Tudu.store.data.value.tasks) }
        }

        // Keep the home-screen widgets in step with tasks and appointments.
        Tudu.scope.launch {
            kotlinx.coroutines.flow.combine(
                Tudu.store.data.map { it.tasks to it.projects }, Tudu.calendar.state.map { it.events to it.status.configured },
                Tudu.prefs.showAppointments, Tudu.prefs.hiddenCalendars, Tudu.prefs.tokenFlow,
            ) { a, b, c, d, e -> listOf(a, b, c, d, e) }
                .distinctUntilChanged()
                .debounce(700)
                .collect { TodayWidget.refresh(this@TuduApp) }
        }
        addQuickAddShortcut()

        // The running timer's notification follows the task.
        Tudu.scope.launch {
            Tudu.store.data
                .map { s -> TimerNotice.running(s.tasks)?.let { listOf(it.id, it.timer_started_at, it.time_spent_sec, it.duration_min, it.title) } }
                .distinctUntilChanged()
                .collect { TimerNotice.update(this@TuduApp, Tudu.store.data.value.tasks) }
        }
        // The morning summary alarm follows its setting.
        Tudu.scope.launch {
            kotlinx.coroutines.flow.combine(Tudu.prefs.morning, Tudu.prefs.tokenFlow) { m, t -> m to t.isNotEmpty() }
                .distinctUntilChanged()
                .collect { Morning.schedule(this@TuduApp) }
        }

        // So does the one for the evening close.
        Tudu.scope.launch {
            kotlinx.coroutines.flow.combine(io.github.mikamakescode.tudu.data.Evening.state.map { it.evening_from }, Tudu.prefs.eveningNote, Tudu.prefs.tokenFlow) { from, on, t -> Triple(from, on, t.isNotEmpty()) }
                .distinctUntilChanged()
                .collect { EveningNotice.schedule(this@TuduApp) }
        }

        // And the reminders of habits: they follow what is planned, and what is ticked already.
        Tudu.scope.launch {
            kotlinx.coroutines.flow.combine(io.github.mikamakescode.tudu.data.Habits.family.map { it.habits }, Tudu.prefs.hiddenTabs, Tudu.prefs.tokenFlow) { h, tabs, t -> Triple(h, "goals" in tabs, t.isNotEmpty()) }
                .distinctUntilChanged()
                .collect { io.github.mikamakescode.tudu.reminders.HabitNotice.schedule(this@TuduApp) }
        }

        // Sync each time the app comes to the front.
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                Tudu.syncSoon(this@TuduApp, 0)
                if (Tudu.loggedIn) Tudu.scope.launch { Tudu.calendar.refresh() }
            }

            override fun onStop(owner: LifecycleOwner) {
                // Leaving the app: send what's waiting without the undo pause for anything else.
                if (Tudu.store.hasPending()) SyncWork.whenOnline(this@TuduApp)
            }
        })
    }
}
