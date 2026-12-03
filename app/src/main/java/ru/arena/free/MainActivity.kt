package ru.arena.free

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.client.util.DateTime
import com.google.api.services.calendar.Calendar
import com.google.api.services.calendar.model.Event
import com.google.api.services.calendar.model.EventDateTime
import com.google.api.services.calendar.model.FreeBusyRequest
import com.google.api.services.calendar.model.FreeBusyRequestItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar as JCalendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {

    private val CALENDAR_SCOPE = "https://www.googleapis.com/auth/calendar"

    private val accountState = mutableStateOf<GoogleSignInAccount?>(null)
    private val daysBusy = mutableStateOf<Map<Long, Boolean>>(emptyMap())
    private val loading = mutableStateOf(false)
    private val selectedDay = mutableStateOf<Long?>(null)
    private val busyHours = mutableStateOf<Set<Int>>(emptySet())
    private val nameState = mutableStateOf("")
    private val bookingTick = mutableStateOf(0L)

    private lateinit var signInClient: GoogleSignInClient

    private val signInLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        try {
            val account = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                .getResult(ApiException::class.java)
            accountState.value = account
            Toast.makeText(this, "Вошли как ${account.email ?: "неизвестно"}", Toast.LENGTH_LONG).show()
            refreshBusyDays(account)
        } catch (e: Exception) {
            accountState.value = null
            Toast.makeText(this, "Ошибка входа: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(CALENDAR_SCOPE))
            .build()
        signInClient = GoogleSignIn.getClient(this, gso)

        accountState.value = GoogleSignIn.getLastSignedInAccount(this)

        setContent {
            MaterialTheme {
                BookingScreen()
            }
        }
    }

    // ---------- ЭКРАН ----------

    @Composable
    private fun BookingScreen() {
        // Раз в минуту «тикаем», чтобы сетка дней обновлялась сама
        LaunchedEffect(Unit) {
            while (true) {
                delay(60_000)
                bookingTick.value = System.currentTimeMillis()
            }
        }

        // Если вход уже был сохранён — сразу грузим занятость
        LaunchedEffect(accountState.value) {
            val acc = accountState.value ?: return@LaunchedEffect
            if (daysBusy.value.isEmpty()) refreshBusyDays(acc)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Arena Free", fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))

            val account = accountState.value
            if (account == null) {
                Button(onClick = { signInLauncher.launch(signInClient.signInIntent) }) {
                    Text("Войти в Google Календарь")
                }
            } else {
                Text("Вошли как ${account.email ?: ""}", fontSize = 14.sp)
                Spacer(Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !loading.value, onClick = { refreshBusyDays(account) }) {
                        Text(if (loading.value) "Загрузка…" else "Обновить")
                    }
                    OutlinedButton(onClick = {
                        signInClient.signOut()
                        accountState.value = null
                        daysBusy.value = emptyMap()
                        selectedDay.value = null
                    }) { Text("Выйти") }
                }

                val tick = bookingTick.value
                Text(
                    "Обновлено: " + SimpleDateFormat(
                        "HH:mm",
                        Locale.getDefault()
                    ).format(Date(if (tick > 0) tick else System.currentTimeMillis())),
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(16.dp))

                DaysGrid()
                selectedDay.value?.let { day ->
                    Spacer(Modifier.height(16.dp))
                    DayEditor(account, day)
                }
            }
        }
    }

    @Composable
    private fun DaysGrid() {
        val days = remember(bookingTick.value) { nextDays(14) }
        val busyMap = daysBusy.value

        Column {
            for (week in days.chunked(7)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (day in week) {
                        val busy = busyMap[day.startOfDay]
                        val free = busy == false
                        val selected = selectedDay.value == day.startOfDay
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(64.dp)
                                .background(
                                    when {
                                        busy == true -> Color(0x33E53935)
                                        selected -> Color(0x3356D91F)
                                        else -> Color.Transparent
                                    }
                                )
                                .border(
                                    1.dp,
                                    if (busy == true) Color(0xFFE53935) else Color(0xFF9E9E9E)
                                )
                                .clickable(enabled = free) { selectedDay.value = day.startOfDay },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(day.label, fontSize = 11.sp)
                                Text(
                                    if (busy == true) "занято" else if (free) "свободно" else "…",
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                    repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    @Composable
    private fun DayEditor(account: GoogleSignInAccount, day: Long) {
        val scope = rememberCoroutineScope()
        val dayFmt = SimpleDateFormat("d MMMM (EEEE)", Locale.getDefault())

        Text(dayFmt.format(Date(day)), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))

        // При выборе дня подгружаем события и считаем занятые часы
        LaunchedEffect(day, bookingTick.value) {
            loadBusyHours(account, day)
        }

        OutlinedTextField(
            value = nameState.value,
            onValueChange = { nameState.value = it },
            label = { Text("Ваше имя") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))

        val busy = busyHours.value
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (hour in 10..21) {
                val isBusy = busy.contains(hour)
                Button(
                    enabled = !isBusy && nameState.value.isNotBlank() && !loading.value,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isBusy) Color(0x55E53935)
                        else MaterialTheme.colorScheme.primary
                    ),
                    onClick = { scope.launch { book(account, day, hour) } },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isBusy) "$hour:00 — занято" else "$hour:00 — забронировать")
                }
            }
        }
    }

    // ---------- ДАННЫЕ ----------

    private data class DayCell(val startOfDay: Long, val label: String)

    private fun nextDays(count: Int): List<DayCell> {
        val fmt = SimpleDateFormat("d MMM EEE", Locale.getDefault())
        val cal = JCalendar.getInstance()
        return (0 until count).map { offset ->
            val c = cal.clone() as JCalendar
            c.add(JCalendar.DAY_OF_YEAR, offset)
            c.set(JCalendar.HOUR_OF_DAY, 0)
            c.set(JCalendar.MINUTE, 0)
            c.set(JCalendar.SECOND, 0)
            c.set(JCalendar.MILLISECOND, 0)
            DayCell(c.timeInMillis, fmt.format(c.time))
        }
    }

    private fun buildCalendar(context: android.content.Context, account: GoogleSignInAccount): Calendar {
        val credential = GoogleAccountCredential.usingOAuth2(context, listOf(CALENDAR_SCOPE))
        credential.selectedAccount = account.account
        return Calendar.Builder(NetHttpTransport(), GsonFactory(), credential)
            .setApplicationName("ArenaFree")
            .build()
    }

    private fun refreshBusyDays(account: GoogleSignInAccount) {
        loading.value = true
        val context = this
        Thread {
            try {
                val calendar = buildCalendar(context, account)
                val cal = JCalendar.getInstance()
                cal.set(JCalendar.HOUR_OF_DAY, 0)
                cal.set(JCalendar.MINUTE, 0)
                cal.set(JCalendar.SECOND, 0)
                cal.set(JCalendar.MILLISECOND, 0)
                val from = cal.timeInMillis
                cal.add(JCalendar.DAY_OF_YEAR, 14)
                val to = cal.timeInMillis

                val request = FreeBusyRequest()
                    .setTimeMin(DateTime(from))
                    .setTimeMax(DateTime(to))
                    .setItems(listOf(FreeBusyRequestItem().setId("primary")))
                val response = calendar.freebusy().query(request).execute()

                val busyList = response.calendars?.get("primary")?.busy ?: emptyList()
                val map = mutableMapOf<Long, Boolean>()
                for (cell in nextDays(14)) {
                    val dayStart = cell.startOfDay
                    val dayEnd = dayStart + TimeUnit.DAYS.toMillis(1)
                    map[dayStart] = busyList.any { interval ->
                        val s = interval.start?.value ?: 0L
                        val e = interval.end?.value ?: 0L
                        s < dayEnd && e > dayStart
                    }
                }
                daysBusy.value = map
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        context,
                        "Не удалось загрузить занятость: ${e.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                loading.value = false
            }
        }.start()
    }

    private fun loadBusyHours(account: GoogleSignInAccount, day: Long) {
        loading.value = true
        val context = this
        Thread {
            try {
                val calendar = buildCalendar(context, account)
                val dayEnd = day + TimeUnit.DAYS.toMillis(1)
                val events = calendar.events().list("primary")
                    .setTimeMin(DateTime(day))
                    .setTimeMax(DateTime(dayEnd))
                    .setSingleEvents(true)
                    .setOrderBy("startTime")
                    .execute()
                    .items ?: emptyList()

                val busy = mutableSetOf<Int>()
                for (event in events) {
                    val s = event.start?.dateTime?.value ?: continue
                    val e = event.end?.dateTime?.value ?: continue
                    for (hour in 10..21) {
                        val hs = day + hour * 3600_000L
                        val he = hs + 3600_000L
                        if (s < he && e > hs) busy.add(hour)
                    }
                }
                busyHours.value = busy
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        context,
                        "Не удалось загрузить расписание: ${e.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                loading.value = false
            }
        }.start()
    }

    private suspend fun book(account: GoogleSignInAccount, day: Long, hour: Int) {
        val context = this
        loading.value = true
        try {
            val name = nameState.value.trim()
            val start = day + hour * 3600_000L
            val end = start + 3600_000L
            val tz = TimeZone.getDefault().id

            val calendar = withContext(Dispatchers.IO) { buildCalendar(context, account) }
            val event = Event()
                .setSummary("Бронирование: $name")
                .setStart(EventDateTime().setDateTime(DateTime(start)).setTimeZone(tz))
                .setEnd(EventDateTime().setDateTime(DateTime(end)).setTimeZone(tz))
            withContext(Dispatchers.IO) {
                calendar.events().insert("primary", event).execute()
            }

            Toast.makeText(
                context,
                "Забронировано! $name, " + SimpleDateFormat(
                    "d MMM HH:00",
                    Locale.getDefault()
                ).format(Date(start)),
                Toast.LENGTH_LONG
            ).show()

            busyHours.value = busyHours.value + hour
            loadBusyHours(account, day)
            refreshBusyDays(account)
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    context,
                    "Не удалось забронировать: ${e.localizedMessage}",
                    Toast.LENGTH_LONG
                ).show()
            }
        } finally {
            loading.value = false
        }
    }
}
