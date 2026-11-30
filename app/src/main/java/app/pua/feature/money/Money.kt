package app.pua.feature.money

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import app.pua.feature.reminders.Recurrence
import app.pua.feature.reminders.Reminder
import app.pua.feature.reminders.RemindersRepository
import app.pua.feature.reminders.Repeat
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Currency
import java.util.Locale

val CATEGORIES = listOf("Food", "Groceries", "Transport", "Shopping", "Bills", "Health", "Fun", "Gym", "Other")

/** Amounts are stored in minor units (kuruş/cents) to avoid floating point errors. */
@Entity(tableName = "expenses", indices = [Index("date")])
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountMinor: Long,
    val currency: String,
    val category: String,
    val note: String = "",
    val date: LocalDate,
    val subscriptionId: Long? = null,
)

enum class Period { MONTHLY, YEARLY }

@Entity(tableName = "subscriptions")
data class Subscription(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val amountMinor: Long,
    val currency: String,
    val period: Period = Period.MONTHLY,
    val nextRenewal: LocalDate,
    val remindDaysBefore: Int = 2,
    val reminderId: Long? = null,
) {
    val monthlyMinor get() = if (period == Period.MONTHLY) amountMinor else amountMinor / 12
}

@Dao
interface MoneyDao {
    @Query("SELECT * FROM expenses WHERE date >= :from AND date < :to ORDER BY date DESC, id DESC")
    fun expenses(from: LocalDate, to: LocalDate): Flow<List<Expense>>
    @Upsert suspend fun upsertExpense(e: Expense): Long
    @Delete suspend fun deleteExpense(e: Expense)
    @Query("SELECT * FROM subscriptions ORDER BY nextRenewal") fun subscriptions(): Flow<List<Subscription>>
    @Upsert suspend fun upsertSubscription(s: Subscription): Long
    @Delete suspend fun deleteSubscription(s: Subscription)
}

object MoneyFormat {
    private val HOME_LOCALES = mapOf("TRY" to Locale.forLanguageTag("tr-TR"))

    fun format(minor: Long, currency: String): String {
        val cur = runCatching { Currency.getInstance(currency) }.getOrNull()
        val digits = cur?.defaultFractionDigits?.coerceAtLeast(0) ?: 2
        // Use the currency's home formatting when the device locale would only print its code (e.g. "TRY0.00").
        val locale = HOME_LOCALES[currency] ?: Locale.getDefault()
        val nf = NumberFormat.getCurrencyInstance(locale).apply { cur?.let { this.currency = it } }
        return nf.format(BigDecimal.valueOf(minor, digits))
    }

    /** Parses "12,50" / "12.5" / "1200" into minor units. */
    fun parse(text: String, currency: String): Long? {
        val digits = runCatching { Currency.getInstance(currency).defaultFractionDigits }.getOrDefault(2).coerceAtLeast(0)
        val clean = text.trim().replace(" ", "").replace(',', '.')
        val value = clean.toBigDecimalOrNull() ?: return null
        if (value.signum() <= 0) return null
        return value.movePointRight(digits).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
    }

    /** Sensible default currency for this device. */
    fun defaultCurrency(): String =
        if (java.util.TimeZone.getDefault().id == "Europe/Istanbul") "TRY"
        else runCatching { Currency.getInstance(Locale.getDefault()).currencyCode }.getOrDefault("USD")
}

class MoneyRepository(private val dao: MoneyDao, private val reminders: RemindersRepository) {
    fun month(firstDay: LocalDate) = dao.expenses(firstDay, firstDay.plusMonths(1))
    val subscriptions = dao.subscriptions()

    suspend fun save(e: Expense) = dao.upsertExpense(e)
    suspend fun delete(e: Expense) = dao.deleteExpense(e)

    /** Saves a subscription and its repeating "renews soon" reminder. */
    suspend fun save(s: Subscription): Long {
        val remindOn = s.nextRenewal.minusDays(s.remindDaysBefore.toLong())
        val r = (s.reminderId?.let { reminders.get(it) } ?: Reminder(title = "", dueAt = 0)).copy(
            title = "${s.name} renews ${if (s.remindDaysBefore == 0) "today" else "in ${s.remindDaysBefore} days"}",
            details = MoneyFormat.format(s.amountMinor, s.currency),
            dueAt = Recurrence.toEpoch(remindOn.atTime(10, 0)),
            repeat = if (s.period == Period.MONTHLY) Repeat.MONTHLY else Repeat.YEARLY,
            done = false,
        )
        val withReminder = s.copy(reminderId = reminders.save(r))
        return if (s.id == 0L) dao.upsertSubscription(withReminder) else s.id.also { dao.upsertSubscription(withReminder) }
    }

    suspend fun delete(s: Subscription) {
        s.reminderId?.let { reminders.get(it) }?.let { reminders.delete(it) }
        dao.deleteSubscription(s)
    }

    /** Logs this renewal as an expense and moves the renewal date forward. */
    suspend fun markPaid(s: Subscription) {
        dao.upsertExpense(Expense(amountMinor = s.amountMinor, currency = s.currency, category = "Bills", note = s.name, date = LocalDate.now(), subscriptionId = s.id))
        val next = if (s.period == Period.MONTHLY) s.nextRenewal.plusMonths(1) else s.nextRenewal.plusYears(1)
        dao.upsertSubscription(s.copy(nextRenewal = next))
    }
}
