import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.calendar.Calendar
import com.google.api.services.calendar.model.Events
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
package ru.arena.free

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

data class Booking(val date: String, val hour: Int, val name: String)

class BookingStore(context: Context) {
    private val prefs = context.getSharedPreferences("arena", Context.MODE_PRIVATE)

    fun load(): MutableList<Booking> {
        val raw = prefs.getString("bookings", null) ?: return mutableListOf()
        val arr = JSONArray(raw)
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Booking(o.getString("date"), o.getInt("hour"), o.optString("name", ""))
        }.toMutableList()
    }

    fun save(bookings: List<Booking>) {
        val arr = JSONArray()
        bookings.forEach {
            arr.put(JSONObject().put("date", it.date).put("hour", it.hour).put("name", it.name))
        }
        prefs.edit().putString("bookings", arr.toString()).apply()
    }
}

val WORK_HOURS = 10..21
val SLOT_PRICE = 1500
private val DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE
private val MONTHS_RU = listOf("Январь","Февраль","Март","Апрель","Май","Июнь",
    "Июль","Август","Сентябрь","Октябрь","Ноябрь","Декабрь")

fun freeSlotsFor(date: LocalDate, bookings: List<Booking>): List<Int> {
    val busy = bookings.filter { it.date == date.format(DATE_FMT) }.map { it.hour }.toSet()
    return WORK_HOURS.filter { it !in busy }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = BookingStore(this)
        setContent { MaterialTheme { ArenaScreen(store) } }
    }
}

@Composable
fun ArenaScreen(store: BookingStore) {
    var month by remember { mutableStateOf(YearMonth.now()) }
    var bookings by remember { mutableStateOf(store.load()) }
    var selectedDate by remember { mutableStateOf<LocalDate?>(null) }
    var bookingHour by remember { mutableStateOf<Int?>(null) }

    val today = LocalDate.now()
    val daysInMonth = (1..month.lengthOfMonth()).map { month.atDay(it) }
    val firstWeekday = month.atDay(1).dayOfWeek.value % 7

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { month = month.minusMonths(1) }) { Text("←") }
            Text("${MONTHS_RU[month.monthValue - 1]} ${month.year}",
                fontSize = 20.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = { month = month.plusMonths(1) }) { Text("→") }
        }

        LazyVerticalGrid(columns = GridCells.Fixed(7),
            modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
            gridItems(listOf("Пн","Вт","Ср","Чт","Пт","Сб","Вс")) { d ->
                Box(Modifier.padding(4.dp), contentAlignment = Alignment.Center) {
                    Text(d, fontSize = 12.sp, color = Color.Gray)
                }
            }
            gridItems((0 until firstWeekday).map { null }) { }
            gridItems(daysInMonth) { date ->
                val free = freeSlotsFor(date, bookings)
                val isPast = date.isBefore(today)
                val color = when {
                    isPast -> Color.LightGray
                    free.isEmpty() -> Color(0xFFFFCDD2)
                    else -> Color(0xFFC8E6C9)
                }
                Box(Modifier
                    .padding(4.dp)
                    .aspectRatio(1f)
                    .background(color, MaterialTheme.shapes.small)
                    .clickable(enabled = !isPast) { selectedDate = date },
                    contentAlignment = Alignment.Center) {
                    Text("${date.dayOfMonth}", fontSize = 14.sp)
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        selectedDate?.let { date ->
            val free = freeSlotsFor(date, bookings)
            Text("Свободные часы на ${date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))}: " +
                    if (free.isEmpty()) "всё занято" else free.joinToString { "$it:00" },
                fontSize = 15.sp)
            Spacer(Modifier.height(8.dp))
            Column(Modifier.verticalScroll(rememberScrollState()).weight(1f)) {
                WORK_HOURS.forEach { h ->
                    val isFree = h in free
                    Row(Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .background(if (isFree) Color(0xFFE8F5E9) else Color(0xFFF5F5F5),
                            MaterialTheme.shapes.small)
                        .clickable(enabled = isFree) { bookingHour = h }
                        .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("$h:00 – ${h + 1}:00")
                        Text(if (isFree) "свободно • $SLOT_PRICE ₽" else "занято",
                            color = if (isFree) Color(0xFF2E7D32) else Color.Gray)
                    }
                }
            }
        }
    }

    bookingHour?.let { hour ->
        val date = selectedDate!!
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { bookingHour = null },
            title = { Text("Бронь ${date.dayOfMonth}.${date.monthValue} в $hour:00") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it },
                    label = { Text("Ваше имя") }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    bookings = (bookings + Booking(date.format(DATE_FMT), hour, name)).toMutableList()
                    store.save(bookings)
                    bookingHour = null
                }) { Text("Забронировать") }
            },
            dismissButton = { TextButton(onClick = { bookingHour = null }) { Text("Отмена") } }
        )
    }
}
