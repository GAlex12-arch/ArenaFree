package ru.arena.free

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.calendar.Calendar
import com.google.api.services.calendar.CalendarScopes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class MainActivity : AppCompatActivity() {

    private val RC_SIGN_IN = 1001
    private val PREFS_NAME = "arena_bookings"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // ... твой код: setContent { ... } и остальное
    }

    // ---------- Вход через Google ----------

    private fun startGoogleSignIn() {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestScopes(CalendarScopes.CALENDAR_READONLY)
            .build()
        startActivityForResult(GoogleSignIn.getClient(this, gso).signInIntent, RC_SIGN_IN)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == RC_SIGN_IN) {
            try {
                val account = GoogleSignIn.getSignedInAccountFromIntent(data)
                    .getResult(ApiException::class.java)
                Toast.makeText(this, "Вошли как ${account.email}", Toast.LENGTH_SHORT).show()
            } catch (e: ApiException) {
                Toast.makeText(this, "Ошибка входа: ${e.statusCode}", Toast.LENGTH_LONG).show()
            }
        }
    }

    // ---------- Загрузка занятых дней из Google Календаря ----------

    private fun loadCalendarEvents(onLoaded: (Set<String>) -> Unit) {
        val account = GoogleSignIn.getLastSignedInAccount(this)
        if (account?.account == null) {
            Toast.makeText(this, "Сначала войдите в Google", Toast.LENGTH_SHORT).show()
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val credential = GoogleAccountCredential.usingOAuth2(
                    this@MainActivity,
                    listOf(CalendarScopes.CALENDAR_READONLY)
                ).apply { selectedAccount = account.account }

                val service = Calendar.Builder(
                    NetHttpTransport(),
                    GsonFactory.getDefaultInstance(),
                    credential
                ).setApplicationName("ArenaFree").build()

                val now = YearMonth.now()
                val timeMin = now.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant()
                val timeMax = now.plusMonths(1).atEndOfMonth()
                    .atTime(23, 59).atZone(ZoneId.systemDefault()).toInstant()

                val events = service.events().list("primary")
                    .setTimeMin(com.google.api.client.util.DateTime(timeMin.toEpochMilli()))
                    .setTimeMax(com.google.api.client.util.DateTime(timeMax.toEpochMilli()))
                    .setSingleEvents(true)
                    .setOrderBy("startTime")
                    .setMaxResults(250)
                    .execute()

                val busyDays = mutableSetOf<String>()
                for (event in events.items) {
                    event.start?.let { start ->
                        val dateTime = start.dateTime ?: start.date
                        if (dateTime != null) {
                            val day = Instant.ofEpochMilli(dateTime.value)
                                .atZone(ZoneId.systemDefault())
                                .toLocalDate()
                                .toString()
                            busyDays.add(day)
                        }
                    }
                }

                withContext(Dispatchers.Main) { onLoaded(busyDays) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Ошибка календаря: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}


    // ---------- Загрузка занятых дней из Google Календаря ----------

       private fun startGoogleSignIn() {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestScopes(CalendarScopes.CALENDAR_READONLY)
            .build()
        startActivityForResult(GoogleSignIn.getClient(this, gso).signInIntent, RC_SIGN_IN)
    }


        CoroutineScope(Dispatchers.IO).launch {
            try {
                val credential = GoogleAccountCredential.usingOAuth2(
                    this@MainActivity,
                    listOf(CalendarScopes.CALENDAR_READONLY)
                ).apply { selectedAccount = account.account }

                val service = Calendar.Builder(
                    NetHttpTransport(),
                    GsonFactory.getDefaultInstance(),
                    credential
                ).setApplicationName("ArenaFree").build()

                val now = YearMonth.now()
                val timeMin = now.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant()
                val timeMax = now.plusMonths(1).atEndOfMonth()
                    .atTime(23, 59).atZone(ZoneId.systemDefault()).toInstant()

                val events = service.events().list("primary")
                    .setTimeMin(com.google.api.client.util.DateTime(timeMin.toEpochMilli()))
                    .setTimeMax(com.google.api.client.util.DateTime(timeMax.toEpochMilli()))
                    .setSingleEvents(true)
                    .setOrderBy("startTime")
                    .setMaxResults(250)
                    .execute()

                val busyDays = mutableSetOf<String>()
                for (event in events.items) {
                    event.start?.let { start ->
                        val dateTime = start.dateTime ?: start.date
                        if (dateTime != null) {
                            val day = Instant.ofEpochMilli(dateTime.value)
                                .atZone(ZoneId.systemDefault())
                                .toLocalDate()
                                .toString()
                            busyDays.add(day)
                        }
                    }
                }

                withContext(Dispatchers.Main) { onLoaded(busyDays) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Ошибка календаря: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}

// ---------- UI ----------

@Composable
fun ArenaApp(
    onLoginClick: () -> Unit,
    loadBusyDays: (onLoaded: (Set<String>) -> Unit) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("arena_bookings", 0) }

    var month by remember { mutableStateOf(YearMonth.now()) }
    var busyDays by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedDay by remember { mutableStateOf<LocalDate?>(null) }

    fun dayKey(date: LocalDate) = date.toString()

    fun isBooked(date: LocalDate, hour: Int) =
        prefs.getString("${dayKey(date)}|$hour", null) != null

    fun isBusy(date: LocalDate) =
        busyDays.contains(dayKey(date)) || (0..23).any { isBooked(date, it) }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Заголовок месяца
        Text(
            text = month.format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy")
                .java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale("ru")).let { "" }
                .let { "" } + ""),
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )

        // Кнопки месяца и входа
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            OutlinedButton(onClick = { month = month.minusMonths(1) }) { Text("←") }
            OutlinedButton(onClick = { loadBusyDays { busyDays = it } }) { Text("Обновить") }
            OutlinedButton(onClick = { month = month.plusMonths(1) }) { Text("→") }
        }

        OutlinedButton(onClick = onLoginClick, modifier = Modifier.fillMaxWidth()) {
            Text("Войти в Google Календарь")
        }

        // Дни недели
        Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
            listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс").forEach {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(it, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Сетка дней
        val firstWeekday = month.atDay(1).dayOfWeek.value - 1 // Пн = 0
        val daysInMonth = month.lengthOfMonth()

        val cells = (0 until firstWeekday).map { null as LocalDate? } +
                (1..daysInMonth).map { month.atDay(it) }

        cells.chunked(7).forEach { week ->
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                week.forEach { day ->
                    Box(
                        modifier = Modifier.weight(1f).padding(2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (day != null) {
                            val dateStr = dayKey(day)
                            val busy = busyDays.contains(dateStr) ||
                                    (9..21).any { isBooked(day, it) }
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .background(
                                        color = when {
                                            busy -> Color(0xFFE53935)     // красный — занято
                                            else -> Color(0xFF43A047)     // зелёный — свободно
                                        },
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable { selectedDay = day },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(day.dayOfMonth.toString(), color = Color.White, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    // Окно выбора часа и брони
    selectedDay?.let { day ->
        val bookedHours = (9..21).filter { isBooked(day, it) }
        var chosenHour by remember(day) { mutableStateOf<Int?>(null) }
        var name by remember(day) { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { selectedDay = null },
            title = { Text("День: ${day.toString()}") },
            text = {
                Column {
                    if (bookedHours.size == (9..21).count()) {
                        Text("На этот день всё занято")
                    } else {
                        (9..21).chunked(4).forEach { rowHours ->
                            Row(modifier = Modifier.fillMaxWidth()) {
                                rowHours.forEach { hour ->
                                    OutlinedButton(
                                        onClick = { chosenHour = hour },
                                        enabled = !isBooked(day, hour),
                                        modifier = Modifier.weight(1f).padding(2.dp)
                                    ) {
                                        Text("$hour:00", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                    if (chosenHour != null) {
                        Text("Выбрано: $chosenHour:00", fontWeight = FontWeight.Bold)
                        TextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Ваше имя") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = chosenHour != null && name.isNotBlank(),
                    onClick = {
                        prefs.edit()
                            .putString("${day}|$chosenHour", name.trim())
                            .apply()
                        chosenHour = null
                        name = ""
                        selectedDay = null
                    }
                ) { Text("Забронировать") }
            },
            dismissButton = {
                OutlinedButton(onClick = { selectedDay = null }) { Text("Закрыть") }
            }
        )
    }
}

