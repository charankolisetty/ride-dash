package dev.x47dash

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

const val APP_NAME = "Ride Dash"
const val NOT_AFFILIATED =
    "$APP_NAME is an independent, open source project made by a rider. It is not made, approved or supported by Ultraviolette Automotive, and it does not connect to the bike or the Ultraviolette app. Model names are used only to say which bikes it suits."

private val OTHER_BIKE = BikeModel(Bikes.CUSTOM_ID, "Other bike", 0.0, 0.0, emptyList())

/** Model, then variant, or a custom bike with its battery size. Reports the choice, or null while it is incomplete. */
@Composable
fun BikePicker(initial: BikeChoice?, onChange: (BikeChoice?) -> Unit) {
    val context = LocalContext.current
    val catalog = remember { Bikes.catalog(context) }
    val models = remember { catalog.models + OTHER_BIKE }
    var model by remember { mutableStateOf(models.firstOrNull { candidate -> candidate.id == initial?.modelId }) }
    var variant by remember { mutableStateOf(model?.variants?.firstOrNull { candidate -> candidate.id == initial?.variantId }) }
    var customName by remember { mutableStateOf(initial?.customName ?: "") }
    var customKwhText by remember { mutableStateOf(initial?.customKwh?.toString() ?: "") }

    fun report() {
        val chosen = model
        onChange(
            when {
                chosen == null -> null
                chosen.id == Bikes.CUSTOM_ID -> customKwhText.toDoubleOrNull()?.takeIf { kwh -> kwh in 0.5..50.0 }?.let { kwh ->
                    BikeChoice(Bikes.CUSTOM_ID, null, customName.trim(), kwh)
                }
                else -> variant?.let { chosenVariant -> BikeChoice(chosen.id, chosenVariant.id) }
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Model", color = Palette.Fog, fontSize = 13.sp)
        OptionPills(models, model, { option -> option?.name ?: "" }) { chosen ->
            model = chosen
            variant = chosen?.variants?.singleOrNull()
            report()
        }
        val chosenModel = model
        if (chosenModel != null && chosenModel.id != Bikes.CUSTOM_ID && chosenModel.variants.size > 1) {
            Text("Variant", color = Palette.Fog, fontSize = 13.sp)
            OptionPills(chosenModel.variants, variant, { option -> option?.name ?: "" }) { chosen ->
                variant = chosen
                report()
            }
        }
        if (chosenModel?.id == Bikes.CUSTOM_ID) {
            NumberField(customKwhText, { typed -> customKwhText = typed; report() }, "Battery size, kWh", Modifier.fillMaxWidth(), decimal = true)
            androidx.compose.material3.OutlinedTextField(
                value = customName,
                onValueChange = { typed -> customName = typed.take(30); report() },
                label = { Text("Bike name") },
                singleLine = true,
                colors = fieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        val chosenVariant = variant
        if (chosenModel != null && chosenModel.id != Bikes.CUSTOM_ID && chosenVariant != null) {
            val bike = Bikes.build(catalog, BikeChoice(chosenModel.id, chosenVariant.id))
            if (bike != null) {
                Text(
                    "${"%.1f".format(bike.batteryKwh)} kWh battery. Chargers: ${bike.chargers.joinToString(", ") { charger -> charger.name }}.",
                    color = Palette.Paper,
                    fontSize = 14.sp,
                )
            }
        }
    }
}

@Composable
fun BikeDialog(onDismiss: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    var choice by remember { mutableStateOf(Bikes.choice(context)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.Graphite,
        title = { Text("Your bike", color = Palette.Paper) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                BikePicker(choice) { picked -> choice = picked }
            }
        },
        confirmButton = {
            val picked = choice
            TextButton(enabled = picked != null, onClick = {
                if (picked != null) {
                    Prefs.setBikeChoice(context, picked)
                    Bikes.apply(context)
                    onSaved()
                }
            }) { Text("Save", color = if (picked != null) LocalAccent.current.end else Palette.Fog) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Palette.Paper) } },
    )
}

private enum class Step { Welcome, Bike, Permissions, Holder }

/** First run: what the app is, which bike, the permissions one at a time, and whether the phone is mounted. */
@Composable
fun OnboardingScreen(activity: MainActivity, onDone: () -> Unit) {
    var step by remember { mutableStateOf(Step.Welcome) }
    var choice by remember { mutableStateOf(Bikes.choice(activity)) }
    var refreshKey by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshKey++ }
    val checks = remember(refreshKey) { setupChecks(activity).filter { check -> check.isDone != null } }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Step.entries.forEach { entry ->
                Box(
                    Modifier
                        .size(width = 28.dp, height = 6.dp)
                        .clip(CircleShape)
                        .background(if (entry.ordinal <= step.ordinal) LocalAccent.current.end else Palette.Raised)
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        AnimatedContent(
            targetState = step,
            transitionSpec = { (slideInHorizontally { width -> width / 4 } + fadeIn()) togetherWith (slideOutHorizontally { width -> -width / 4 } + fadeOut()) },
            modifier = Modifier.weight(1f),
            label = "onboarding",
        ) { shown ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                when (shown) {
                    Step.Welcome -> {
                        IconBadge(Icons.Filled.TwoWheeler, diameter = 64)
                        Text("Welcome to $APP_NAME", color = Palette.Paper, fontSize = 30.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "A dashboard for your electric bike: speed, lean, the next turn from Google Maps, battery estimates that learn from your riding, and a log of every ride. Everything stays on this phone.",
                            color = Palette.Paper,
                            fontSize = 16.sp,
                        )
                        Text(NOT_AFFILIATED, color = Palette.Fog, fontSize = 13.sp)
                    }
                    Step.Bike -> {
                        Text("Which bike do you ride?", color = Palette.Paper, fontSize = 26.sp, fontWeight = FontWeight.Medium)
                        Text("Sets the battery size and chargers. You can change it later in Settings.", color = Palette.Fog, fontSize = 14.sp)
                        BikePicker(choice) { picked -> choice = picked }
                    }
                    Step.Permissions -> {
                        Text("A few permissions", color = Palette.Paper, fontSize = 26.sp, fontWeight = FontWeight.Medium)
                        Text("Each one says what it is for. Only Location is needed to record rides.", color = Palette.Fog, fontSize = 14.sp)
                        checks.forEach { check -> SetupRow(check) }
                    }
                    Step.Holder -> {
                        Text("Is the phone in a holder?", color = Palette.Paper, fontSize = 26.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "Lean angle and cornering G come from the phone's motion sensors, so they only mean something when the phone is fixed to the bike. Speed, distance and battery work either way.",
                            color = Palette.Fog,
                            fontSize = 14.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ActionPill("Yes, mounted", { Prefs.setPhoneInHolder(activity, true); finish(activity, onDone) }, Modifier.weight(1f), PillStyle.Accent)
                            ActionPill("Not yet", { Prefs.setPhoneInHolder(activity, false); finish(activity, onDone) }, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        if (step != Step.Holder) {
            val canContinue = step != Step.Bike || choice != null
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (step != Step.Welcome) ActionPill("Back", { step = Step.entries[step.ordinal - 1] }, Modifier.weight(1f))
                ActionPill(
                    if (step == Step.Bike && choice == null) "Pick a bike" else "Continue",
                    {
                        if (canContinue) {
                            if (step == Step.Bike) choice?.let { picked -> Prefs.setBikeChoice(activity, picked); Bikes.apply(activity) }
                            step = Step.entries[step.ordinal + 1]
                        }
                    },
                    Modifier.weight(2f),
                    if (canContinue) PillStyle.Accent else PillStyle.Plain,
                )
            }
        }
    }
}

private fun finish(activity: MainActivity, onDone: () -> Unit) {
    Prefs.setOnboarded(activity)
    onDone()
}

@Composable
fun AboutSection() {
    val context = LocalContext.current
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "" }
    Section("About", Icons.Filled.TwoWheeler) {
        Text("$APP_NAME $version", color = Palette.Paper, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Text(NOT_AFFILIATED, color = Palette.Fog, fontSize = 13.sp)
        Text("Free and open source under the GNU GPL v3. Your rides, battery logs and settings stay on this phone. Nothing is uploaded.", color = Palette.Fog, fontSize = 13.sp)
        Text("Map data © OpenStreetMap contributors. Weather from Open-Meteo.", color = Palette.Fog, fontSize = 13.sp)
    }
}
