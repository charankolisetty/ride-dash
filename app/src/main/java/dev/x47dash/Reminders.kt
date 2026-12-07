package dev.x47dash

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

/** A check that repeats every [everyKm] or every [everyMonths], whichever comes first. Distance is what this app recorded. */
data class Reminder(
    val id: Long,
    val name: String,
    val everyKm: Int?,
    val everyMonths: Int?,
    val doneAtMillis: Long,
    val doneAtKm: Double,
)

data class ReminderStatus(val reminder: Reminder, val progress: Float, val detail: String) {
    val isDue get() = progress >= 1f
}

object Reminders {
    private const val MONTH_MILLIS = 30.44 * 24 * 3_600_000.0

    private val SUGGESTIONS = listOf(
        Triple("Tyre pressure check", null, 1),
        Triple("Brake check", 3_000, 6),
        Triple("Chain or belt clean and adjust", 500, null),
        Triple("Periodic service", 5_000, 12),
    )

    private fun file(context: Context) = File(context.filesDir, "reminders.json")

    fun loadAll(context: Context): List<Reminder> = runCatching {
        val array = JSONArray(file(context).readText())
        (0 until array.length()).map { index ->
            val entry = array.getJSONObject(index)
            Reminder(
                id = entry.getLong("id"),
                name = entry.getString("name"),
                everyKm = if (entry.has("everyKm")) entry.getInt("everyKm") else null,
                everyMonths = if (entry.has("everyMonths")) entry.getInt("everyMonths") else null,
                doneAtMillis = entry.getLong("doneAtMillis"),
                doneAtKm = entry.getDouble("doneAtKm"),
            )
        }
    }.getOrDefault(emptyList())

    fun save(context: Context, reminders: List<Reminder>) {
        val array = JSONArray()
        reminders.forEach { reminder ->
            array.put(
                JSONObject()
                    .put("id", reminder.id)
                    .put("name", reminder.name)
                    .put("doneAtMillis", reminder.doneAtMillis)
                    .put("doneAtKm", reminder.doneAtKm)
                    .apply {
                        reminder.everyKm?.let { km -> put("everyKm", km) }
                        reminder.everyMonths?.let { months -> put("everyMonths", months) }
                    }
            )
        }
        file(context).writeText(array.toString())
    }

    fun odometerKm(context: Context) = RideStore.loadAll(context).sumOf { ride -> ride.distanceMeters } / 1000

    fun status(reminder: Reminder, odometerKm: Double, nowMillis: Long, units: Units): ReminderStatus {
        val kmSince = (odometerKm - reminder.doneAtKm).coerceAtLeast(0.0)
        val monthsSince = (nowMillis - reminder.doneAtMillis) / MONTH_MILLIS
        val byDistance = reminder.everyKm?.let { km -> (kmSince / km).toFloat() } ?: 0f
        val byTime = reminder.everyMonths?.let { months -> (monthsSince / months).toFloat() } ?: 0f
        val parts = listOfNotNull(
            reminder.everyKm?.let { km -> "${units.distance(kmSince)} of ${units.distance(km.toDouble())}" },
            reminder.everyMonths?.let { months -> "${monthsSince.roundToInt()} of $months ${if (months == 1) "month" else "months"}" },
        )
        return ReminderStatus(reminder, maxOf(byDistance, byTime), parts.joinToString(", "))
    }

    fun due(context: Context): List<ReminderStatus> {
        val odometer = odometerKm(context)
        val now = System.currentTimeMillis()
        val units = Units.of(context)
        return loadAll(context).map { reminder -> status(reminder, odometer, now, units) }.filter { status -> status.isDue }
    }

    fun suggestions() = SUGGESTIONS
}

@Composable
fun RemindersScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val reminders = remember(version) { Reminders.loadAll(context) }
    val odometer = remember { Reminders.odometerKm(context) }
    val units = remember { Units.of(context) }
    val now = remember(version) { System.currentTimeMillis() }
    var showAdd by remember { mutableStateOf(false) }

    fun update(changed: List<Reminder>) {
        Reminders.save(context, changed)
        version++
    }

    if (showAdd) {
        AddReminderDialog(units, onDismiss = { showAdd = false }) { name, everyKm, everyMonths ->
            update(reminders + Reminder(System.currentTimeMillis(), name, everyKm, everyMonths, System.currentTimeMillis(), odometer))
            showAdd = false
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeader("Service reminders", onBack)
        Text(
            "Distance counts the rides this app recorded, so it can run behind the bike's own odometer.",
            color = Palette.Fog,
            fontSize = 13.sp,
        )
        if (reminders.isEmpty()) {
            Text("No reminders yet. Add one, or start from a suggestion.", color = Palette.Paper, fontSize = 15.sp)
            Reminders.suggestions().forEach { (name, everyKm, everyMonths) ->
                NavRow(Icons.Filled.Build, name, listOfNotNull(everyKm?.let { km -> "every ${units.distance(km.toDouble())}" }, everyMonths?.let { months -> "every $months ${if (months == 1) "month" else "months"}" }).joinToString(" or ")) {
                    update(reminders + Reminder(System.currentTimeMillis(), name, everyKm, everyMonths, System.currentTimeMillis(), odometer))
                }
            }
        }
        reminders.forEach { reminder ->
            val status = Reminders.status(reminder, odometer, now, units)
            ReminderCard(
                status = status,
                onDone = { update(reminders.map { existing -> if (existing.id == reminder.id) existing.copy(doneAtMillis = System.currentTimeMillis(), doneAtKm = odometer) else existing }) },
                onDelete = { update(reminders.filterNot { existing -> existing.id == reminder.id }) },
            )
        }
        ActionPill("Add reminder", { showAdd = true }, Modifier.fillMaxWidth(), PillStyle.Accent)
    }
}

@Composable
private fun ReminderCard(status: ReminderStatus, onDone: () -> Unit, onDelete: () -> Unit) {
    val accent = LocalAccent.current
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete this reminder?",
            text = "\"${status.reminder.name}\" and when it was last done are removed. This can't be undone.",
            confirmLabel = "Delete",
            onConfirm = onDelete,
            onDismiss = { confirmDelete = false },
        )
    }
    Section(status.reminder.name, Icons.Filled.Build, trailing = { RoundIconButton(Icons.Filled.Close, "Delete reminder", { confirmDelete = true }, diameter = 40.dp, onCard = true) }) {
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Palette.Raised)) {
            Box(
                Modifier
                    .fillMaxWidth(status.progress.coerceIn(0.02f, 1f))
                    .fillMaxHeight()
                    .background(if (status.isDue) SolidColor(Palette.Signal) else accent.brush()),
            )
        }
        Text(
            (if (status.isDue) "Due now. " else "") + status.detail + ". Last done ${formatTime("d MMM yyyy", status.reminder.doneAtMillis)}.",
            color = if (status.isDue) Palette.Signal else Palette.Fog,
            fontSize = 13.sp,
        )
        ActionPill("Done today", onDone, Modifier.fillMaxWidth())
    }
}

@Composable
private fun AddReminderDialog(units: Units, onDismiss: () -> Unit, onSave: (String, Int?, Int?) -> Unit) {
    var name by remember { mutableStateOf("") }
    var distanceText by remember { mutableStateOf("") }
    var monthsText by remember { mutableStateOf("") }
    val everyKm = distanceText.toIntOrNull()?.takeIf { value -> value > 0 }?.let { value -> units.toKm(value.toDouble()).roundToInt() }
    val everyMonths = monthsText.toIntOrNull()?.takeIf { value -> value > 0 }
    val canSave = name.isNotBlank() && (everyKm != null || everyMonths != null)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.Graphite,
        title = { Text("New reminder", color = Palette.Paper) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { typed -> name = typed.take(40) }, label = { Text("What to check") }, singleLine = true, colors = fieldColors(), modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NumberField(distanceText, { typed -> distanceText = typed }, "Every, ${units.distanceUnit}", Modifier.weight(1f))
                    NumberField(monthsText, { typed -> monthsText = typed }, "Every, months", Modifier.weight(1f))
                }
                Text("Fill in one or both. It is due at whichever comes first.", color = Palette.Fog, fontSize = 13.sp)
            }
        },
        confirmButton = {
            TextButton(enabled = canSave, onClick = { onSave(name.trim(), everyKm, everyMonths) }) {
                Text("Save", color = if (canSave) LocalAccent.current.end else Palette.Fog)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Palette.Paper) } },
    )
}

@Composable
fun DueRemindersRow(onOpen: () -> Unit) {
    val context = LocalContext.current
    val due = remember { Reminders.due(context) }
    if (due.isEmpty()) return
    NavRow(Icons.Filled.Build, "Service due", due.joinToString(", ") { status -> status.reminder.name }, onOpen)
    Spacer(Modifier.height(0.dp))
}
