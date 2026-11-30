package app.pua.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.TypeConverters
import androidx.room.Room
import androidx.room.RoomDatabase
import app.pua.feature.gym.Exercise
import app.pua.feature.gym.GymDao
import app.pua.feature.gym.Routine
import app.pua.feature.gym.RoutineItem
import app.pua.feature.gym.SetEntry
import app.pua.feature.gym.WorkoutSession
import app.pua.feature.habits.Habit
import app.pua.feature.habits.HabitCheck
import app.pua.feature.habits.HabitDao
import app.pua.feature.money.Expense
import app.pua.feature.money.MoneyDao
import app.pua.feature.money.Subscription
import app.pua.feature.notes.InlineLink
import app.pua.feature.search.NoteFts
import app.pua.feature.search.NoteIndexDao
import app.pua.feature.notes.InlineLinkDao
import app.pua.feature.reminders.Place
import app.pua.feature.reminders.PlaceDao
import app.pua.feature.reminders.Reminder
import app.pua.feature.reminders.ReminderDao

/** Structured app data. Notes stay as plain files; everything else lives here. */
@Database(
    entities = [
        Reminder::class, Place::class,
        Exercise::class, Routine::class, RoutineItem::class, WorkoutSession::class, SetEntry::class,
        InlineLink::class,
        Habit::class, HabitCheck::class, Expense::class, Subscription::class,
        NoteFts::class,
    ],
    version = 6,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6)],
)
@TypeConverters(Converters::class)
abstract class PuaDatabase : RoomDatabase() {
    abstract fun reminders(): ReminderDao
    abstract fun places(): PlaceDao
    abstract fun gym(): GymDao
    abstract fun inlineLinks(): InlineLinkDao
    abstract fun habits(): HabitDao
    abstract fun money(): MoneyDao
    abstract fun noteIndex(): NoteIndexDao

    companion object {
        fun create(context: Context): PuaDatabase =
            Room.databaseBuilder(context, PuaDatabase::class.java, "pua.db").build()
    }
}
