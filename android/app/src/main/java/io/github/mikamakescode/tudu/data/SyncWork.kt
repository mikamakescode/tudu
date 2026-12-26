package io.github.mikamakescode.tudu.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.mikamakescode.tudu.Tudu
import java.util.concurrent.TimeUnit

/** Background syncing through Android's WorkManager. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Tudu.init(applicationContext)
        if (!Tudu.loggedIn) return Result.success()
        // New appointments made elsewhere get their reminders set too.
        Tudu.calendar.refresh()
        // Invitations from people here, and their answers to yours.
        if (Tudu.prefs.showsTab("calendar")) io.github.mikamakescode.tudu.reminders.InviteNotice.show(applicationContext, Tudu.calendar.state.value)
        runCatching { Tudu.prefs.syncTabs(Tudu.api) }
        runCatching { Evening.sync(Tudu.api) }
        // With the Forum tab switched off, nothing about it either.
        val forum = Tudu.prefs.showsTab("chat")
        // New chat messages: a note for each room someone wrote in.
        if (forum && Chat.refresh(Tudu.api) == null) io.github.mikamakescode.tudu.reminders.ChatNotice.show(applicationContext, Chat.rooms.value)
        // New replies in board topics you started or wrote in.
        if (forum && Forum.refresh(Tudu.api) == null) io.github.mikamakescode.tudu.reminders.ChatNotice.showTopics(applicationContext, Forum.news.value)
        // Guests who answered an invitation.
        if (Tudu.prefs.showsTab("gather") && runCatching { Gather.refresh(Tudu.api) }.isSuccess) {
            io.github.mikamakescode.tudu.reminders.GuestNotice.show(applicationContext)
        }
        return when (val r = Tudu.store.sync()) {
            Store.Result.Done -> {
                runCatching { Journal.flush(Tudu.api) }
                runCatching { Notes.sync(Tudu.api) }
                runCatching { Habits.flush(Tudu.api) }
                runCatching { Workouts.flush(Tudu.api) }
                runCatching { Cleaning.flush(Tudu.api) }
                runCatching { Kitchen.flush(Tudu.api) }
                if (Journal.unsent.value.isEmpty() && Notes.unsent.value.isEmpty() && Habits.unsent.value.isEmpty() && Workouts.unsent.value.isEmpty() && Cleaning.unsent.value.isEmpty() && Kitchen.unsent.value.isEmpty && Evening.unsent.isEmpty) Result.success() else Result.retry()
            }
            Store.Result.Offline -> Result.retry()
            Store.Result.LoggedOut -> Result.success()
            is Store.Result.Later -> {
                SyncWork.whenOnline(applicationContext, r.ms)
                Result.success()
            }
        }
    }
}

object SyncWork {
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** About every 15 minutes (Android's shortest), only with a connection. */
    fun schedulePeriodic(context: Context) {
        val req = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(online).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("sync", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** Once, as soon as there's a connection (and not before [delayMs]). */
    fun whenOnline(context: Context, delayMs: Long = 0) {
        val req = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(online)
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("sync-once", ExistingWorkPolicy.REPLACE, req)
    }

    fun cancelAll(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork("sync")
        WorkManager.getInstance(context).cancelUniqueWork("sync-once")
    }
}
