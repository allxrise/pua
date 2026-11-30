package app.pua.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.TypeConverters
import androidx.room.Room
import androidx.room.RoomDatabase
import app.pua.feature.reminders.Place
import app.pua.feature.reminders.PlaceDao
import app.pua.feature.reminders.Reminder
import app.pua.feature.reminders.ReminderDao

/** Structured app data. Notes stay as plain files; everything else lives here. */
@Database(
    entities = [Reminder::class, Place::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
@TypeConverters(Converters::class)
abstract class PuaDatabase : RoomDatabase() {
    abstract fun reminders(): ReminderDao
    abstract fun places(): PlaceDao

    companion object {
        fun create(context: Context): PuaDatabase =
            Room.databaseBuilder(context, PuaDatabase::class.java, "pua.db").build()
    }
}
