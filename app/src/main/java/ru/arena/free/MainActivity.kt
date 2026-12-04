package ru.arena.free

import android.os.Bundle
import android.util.Log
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.googleapis.json.GoogleJsonResponseException
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.client.util.DateTime
import com.google.api.services.calendar.Calendar
import com.google.api.services.calendar.model.Event
import com.google.api.services.calendar.model.EventDateTime
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar as JCalendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {

    private val CALENDAR_SCOPE = "https://www.googleapis.com/auth/calendar"
    private val HORIZON_DAYS = 365

    private val accountState = mutableStateOf<GoogleSignInAccount?>(null)
    private val daysBusy = mutableStateOf<Map<Long, Boolean>>(emptyMap())
    private val loading = mutableStateOf(false)
    private val selectedDay = mutableStateOf<Long?>(null)

    // час -> названия событий, попадающих в этот час
    private val busyHours = mutableStateOf<Map<Int, String>>(emptyMap())

    // строки расписания выбранного дня: «18:00–19:00 — Название»
    private val daySchedule = mutableStateOf<List<String>>(emptyList())

    private val nameState = mutableStateOf("")
    private val bookingTick = mutableStateOf(0L)
    private val errorState = mutableStateOf<String?>(null)
    private val statusState = mutableStateOf<String?>(null)

    private lateinit var signInClient: GoogleSignInClient

    // Действие, которое повторяем после согласия пользователя
    private var pendingAfterConsent: (() -> Unit)? = null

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

    private val consentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { _ ->
        val action = pendingAfterConsent
        pendingAfterConsent = null
        action?.invoke()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Любая ошибка сохраняется в файл — на следующем запуске покажем её на экране
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                File(filesDir, "last_crash.txt").writeText(Log.getStackTraceString(error))
            } catch (_: Exception) {
            }
            previousHandler?.uncaughtException(thread, error)
        }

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
        val crashState = remember {
            mutableStateOf(
                runCatching {
                    File(filesDir, "last_crash.txt").takeIf { it.exists() }?.readText()
                }.getOrNull()
            )
        }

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
            Text("сборка v14", fontSize = 11.sp, color = Color(0xFF757575))
            Spacer(Modifier.height(16.dp))

            crashState.value?.let { crash ->
                Text(
                    "Ошибка прошлого запуска:",
                    color = Color(0xFFB00020),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    crash.take(1200),
                    color = Color(0xFFB00020),
                    fontSize = 10.sp,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(onClick = {
                    runCatching { File(filesDir, "last_crash.txt").delete() }
                    crashState.value = null
                }) { Text("Убрать") }
                Spacer(Modifier.height(16.dp))
            }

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
                        errorState.value = null
                        statusState.value = null
                    }) { Text("Выйти") }
                }

                Spacer(Modifier.height(8.dp))

                // Ошибка висит на экране, пока не исчезнет — её невозможно пропустить
                errorState.value?.let { message ->
                    Text(
                        message,
                        color = Color(0xFFB00020),
                        fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                }

                // Отчёт об успешном обновлении: видно, что запрос реально дошёл до Google
                statusState.value?.let { message ->
                    Text(
                        message,
                        color = Color(0xFF1B5E20),
                        fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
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
        val days = remember(bookingTick.value) { nextDays(HORIZON_DAYS) }
        val busyMap = daysBusy.value

        Column {
            var lastMonth = ""
            for (week in days.chunked(7)) {
                val weekMonth = SimpleDateFormat("MMMM yyyy", Locale("ru")).format(Date(week[0].startOfDay))
                if (weekMonth != lastMonth) {
                    lastMonth = weekMonth
                    Text(
                        weekMonth.replaceFirstChar { it.uppercase(Locale("ru")) },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (day in week) {
                        val busy = busyMap[day.startOfDay]
                        val selected = selectedDay.value == day.startOfDay
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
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
                                // Теперь нажимаются ВСЕ дни — и красные тоже:
                                // в красном откроется расписание с названиями мероприятий
                                .clickable { selectedDay.value = day.startOfDay },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(day.label, fontSize = 11.sp)
                                Text(
                                    if (busy == true) "занято" else if (busy == false) "свободно" else "…",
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
        val dayFmt = SimpleDateFormat("d MMMM (EEEE)", Locale.getDefault())

        Text(dayFmt.format(Date(day)), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))

        // При выборе дня подгружаем события и считаем занятые часы
        LaunchedEffect(day, bookingTick.value) {
            loadBusyHours(account, day)
        }

        // Расписание дня: время и названия мероприятий
        val schedule = daySchedule.value
        if (schedule.isNotEmpty()) {
            Text("События дня:", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            for (line in schedule) {
                Text(line, fontSize = 13.sp, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(12.dp))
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
                val title = busy[hour]
                val isBusy = title != null
                Button(
                    enabled = !isBusy && nameState.value.isNotBlank() && !loading.value,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isBusy) Color(0x55E53935)
                        else MaterialTheme.colorScheme.primary
                    ),
                    onClick = { book(account, day, hour) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (isBusy) "$hour:00 — $title" else "$hour:00 — забронировать",
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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

    private fun buildCalendar(account: GoogleSignInAccount): Calendar {
        val acc = account.account
            ?: throw IllegalStateException("Google-аккаунт не привязан — выйдите из приложения и войдите заново")
        val credential = GoogleAccountCredential.usingOAuth2(this, listOf(CALENDAR_SCOPE))
        credential.selectedAccount = acc
        val transport = NetHttpTransport()
        return Calendar.Builder(transport, GsonFactory(), credential)
            .setApplicationName("ArenaFree")
            .build()
    }

    /** Единая обёртка: гоняет запрос в фоне, ошибки показывает на экране,
     *  а при требовании согласия — открывает экран Google и повторяет запрос. */
    private fun calendarCall(account: GoogleSignInAccount, tag: String, body: (Calendar) -> Unit) {
        loading.value = true
        errorState.value = null
        Thread {
            try {
                body(buildCalendar(account))
            } catch (e: UserRecoverableAuthException) {
                val intent = e.intent
                runOnUiThread {
                    pendingAfterConsent = { calendarCall(account, tag, body) }
                    if (intent != null) consentLauncher.launch(intent)
                    else errorState.value =
                        "$tag: нужно повторно разрешить доступ к календарю — выйдите из приложения и войдите заново"
                }
            } catch (e: Exception) {
                runOnUiThread { errorState.value = "$tag: ${describe(e)}" }
            } finally {
                loading.value = false
            }
        }.start()
    }

    /** Подробный текст ошибки: для ответов Google добавляем код и тело ответа. */
    private fun describe(e: Exception): String {
        return if (e is GoogleJsonResponseException) {
            val detail = e.details?.message ?: e.content
            "HTTP ${e.statusCode}: ${detail ?: e.message ?: e.javaClass.simpleName}"
        } else {
            e.localizedMessage ?: e.javaClass.simpleName
        }
    }

    /** Список ID календарей, где у нас права владельца или редактора. */
    private fun usableCalendarIds(calendar: Calendar): List<String> {
        val list = calendar.calendarList().list().execute().items ?: emptyList()
        return list
            .filter { it.accessRole == "owner" || it.accessRole == "writer" }
            .mapNotNull { it.id }
    }

    private fun refreshBusyDays(account: GoogleSignInAccount) {
        calendarCall(account, "Не удалось загрузить занятость") { calendar ->
            val ids = usableCalendarIds(calendar)

            if (ids.isEmpty()) {
                runOnUiThread {
                    statusState.value = "Не найдено ни одного календаря с правами на запись — проверьте аккаунт"
                }
                daysBusy.value = nextDays(HORIZON_DAYS).associate { it.startOfDay to false }
                return@calendarCall
            }

            // Границы окна: сегодня + 365 дней
            val cal = JCalendar.getInstance()
            cal.set(JCalendar.HOUR_OF_DAY, 0)
            cal.set(JCalendar.MINUTE, 0)
            cal.set(JCalendar.SECOND, 0)
            cal.set(JCalendar.MILLISECOND, 0)
            val from = cal.timeInMillis
            cal.add(JCalendar.DAY_OF_YEAR, HORIZON_DAYS)
            val to = cal.timeInMillis

            // Собираем события всех календарей (owner/writer)
            val events = mutableListOf<Event>()
            var skipped = 0
            for (id in ids) {
                try {
                    var pageToken: String? = null
                    do {
                        val page = calendar.events().list(id)
                            .setTimeMin(DateTime(from))
                            .setTimeMax(DateTime(to))
                            .setSingleEvents(true)
                            .setOrderBy("startTime")
                            .setPageToken(pageToken)
                            .execute()
                        events.addAll(page.items ?: emptyList())
                        pageToken = page.nextPageToken
                    } while (pageToken != null)
                } catch (_: Exception) {
                    skipped++
                }
            }

            // День занят, если в нём есть хоть одно событие «Занят»
            // (события «Свободен» пропускаем)
            val map = mutableMapOf<Long, Boolean>()
            for (cell in nextDays(HORIZON_DAYS)) {
                val dayStart = cell.startOfDay
                val dayEnd = dayStart + TimeUnit.DAYS.toMillis(1)
                map[dayStart] = events.any { event ->
                    if (event.transparency == "transparent") return@any false
                    val s: Long
                    val e: Long
                    val startDt = event.start?.dateTime
                    if (startDt != null) {
                        s = startDt.value
                        e = event.end?.dateTime?.value ?: (s + 3600_000L)
                    } else {
                        // Событие на весь день
                        s = event.start?.date?.value ?: return@any false
                        e = event.end?.date?.value ?: (s + TimeUnit.DAYS.toMillis(1))
                    }
                    s < dayEnd && e > dayStart
                }
            }
            val busyDays = map.values.count { it }

            runOnUiThread {
                statusState.value = buildString {
                    append("События загружены: календарей учтено: ${ids.size}")
                    if (skipped > 0) append(", пропущено: $skipped")
                    append(", событий: ${events.size}, занятых дней: $busyDays")
                }
            }
            daysBusy.value = map
        }
    }

    private fun loadBusyHours(account: GoogleSignInAccount, day: Long) {
        calendarCall(account, "Не удалось загрузить расписание") { calendar ->
            val dayEnd = day + TimeUnit.DAYS.toMillis(1)
            val ids = usableCalendarIds(calendar)
            val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())

            // час -> список названий событий этого часа
            val byHour = mutableMapOf<Int, MutableList<String>>()
            // все события дня: (начало, конец, название) для расписания
            val dayEvents = mutableListOf<Triple<Long, Long, String>>()

            for (id in ids) {
                val events = try {
                    calendar.events().list(id)
                        .setTimeMin(DateTime(day))
                        .setTimeMax(DateTime(dayEnd))
                        .setSingleEvents(true)
                        .setOrderBy("startTime")
                        .execute()
                        .items ?: emptyList()
                } catch (_: Exception) {
                    emptyList() // сбойный календарь не мешает остальным
                }
                for (event in events) {
                    if (event.transparency == "transparent") continue // «Свободен» — пропускаем
                    val title = event.summary?.takeIf { it.isNotBlank() } ?: "(без названия)"

                    val startDt = event.start?.dateTime
                    if (startDt != null) {
                        // Обычное событие со временем
                        val s = startDt.value
                        val e = event.end?.dateTime?.value ?: (s + 3600_000L)
                        if (s < dayEnd && e > day) {
                            dayEvents.add(Triple(maxOf(s, day), minOf(e, dayEnd), title))
                        }
                        for (hour in 10..21) {
                            val hs = day + hour * 3600_000L
                            val he = hs + 3600_000L
                            if (s < he && e > hs) {
                                byHour.getOrPut(hour) { mutableListOf() }.add(title)
                            }
                        }
                    } else {
                        // Событие на весь день — занимает все часы
                        val dateVal = event.start?.date?.value ?: continue
                        val endVal = event.end?.date?.value ?: (dateVal + TimeUnit.DAYS.toMillis(1))
                        if (dateVal < dayEnd && endVal > day) {
                            dayEvents.add(Triple(day, dayEnd, title))
                            for (hour in 10..21) {
                                byHour.getOrPut(hour) { mutableListOf() }.add(title)
                            }
                        }
                    }
                }
            }

            // Склеиваем несколько названий в одном часе и обрезаем слишком длинные
            val result = byHour.entries.associate { (hour, titles) ->
                hour to titles.distinct().joinToString(", ").let { if (it.length > 40) it.take(37) + "…" else it }
            }
            busyHours.value = result

            // Расписание дня сортируем по времени начала
            val schedule = dayEvents.sortedBy { it.first }.map { (s, e, title) ->
                val allDay = s <= day && e >= dayEnd
                if (allDay) "Весь день — $title"
                else "${timeFmt.format(Date(s))}–${timeFmt.format(Date(e))} — $title"
            }.distinct()
            daySchedule.value = schedule
        }
    }

    private fun book(account: GoogleSignInAccount, day: Long, hour: Int) {
        val name = nameState.value.trim()
        if (name.isBlank()) return
        val start = day + hour * 3600_000L
        val end = start + 3600_000L
        val tz = TimeZone.getDefault().id

        calendarCall(account, "Не удалось забронировать") { calendar ->
            val event = Event()
                .setSummary("Бронирование: $name")
                .setStart(EventDateTime().setDateTime(DateTime(start)).setTimeZone(tz))
                .setEnd(EventDateTime().setDateTime(DateTime(end)).setTimeZone(tz))
            calendar.events().insert("primary", event).execute()

            runOnUiThread {
                Toast.makeText(
                    this,
                    "Забронировано! $name, " + SimpleDateFormat(
                        "d MMM HH:00",
                        Locale.getDefault()
                    ).format(Date(start)),
                    Toast.LENGTH_LONG
                ).show()
            }
            busyHours.value = busyHours.value + (hour to "Бронирование: $name")
            refreshBusyDays(account)
        }
    }
}
