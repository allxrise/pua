package app.pua.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import app.pua.feature.reminders.Reminder
import app.pua.feature.reminders.ReminderDao

/** Structured app data. Notes stay as plain files; everything else lives here. */
@Database(entities = [Reminder::class], version = 1, exportSchema = true)
abstract class PuaDatabase : RoomDatabase() {
    abstract fun reminders(): ReminderDao

    companion object {
        fun create(context: Context): PuaDatabase =
            Room.databaseBuilder(context, PuaDatabase::class.java, "pua.db").build()
    }
}
