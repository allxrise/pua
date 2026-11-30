package app.pua.data

import androidx.room.TypeConverter
import java.time.LocalDate

/** Shared Room converters. Dates are stored as ISO strings so they sort and read naturally. */
class Converters {
    @TypeConverter fun dateToString(d: LocalDate?): String? = d?.toString()
    @TypeConverter fun stringToDate(s: String?): LocalDate? = s?.let(LocalDate::parse)
}
