package dev.x47dash

import android.content.Context
import org.json.JSONObject
import java.io.File
import kotlin.math.roundToInt

/** [minutesFor20To80] is already scaled to the bike's pack. Supernova stations are not paid per unit. */
data class Charger(
    val id: String,
    val name: String,
    val minutesFor20To80: Int,
    val note: String,
    val isEstimate: Boolean = false,
    val paidPerUnit: Boolean = true,
)

data class BikeVariant(val id: String, val name: String, val batteryKwh: Double, val chargerIds: List<String>)

data class BikeModel(val id: String, val name: String, val massKg: Double, val dragArea: Double, val variants: List<BikeVariant>)

data class ChargerSpec(val name: String, val minutes20To80: Int, val note: String, val isEstimate: Boolean, val paidPerUnit: Boolean)

data class BikeCatalog(val referencePackKwh: Double, val chargers: Map<String, ChargerSpec>, val models: List<BikeModel>)

/** The rider's bike, everything the battery model and charging screens need. */
data class Bike(val name: String, val batteryKwh: Double, val massKg: Double, val dragArea: Double, val chargers: List<Charger>)

data class BikeChoice(val modelId: String, val variantId: String?, val customName: String? = null, val customKwh: Double? = null)

object Bikes {
    const val CUSTOM_ID = "custom"
    private const val RIDER_KG = 75.0
    private const val CUSTOM_MASS_KG = 200.0
    private const val CUSTOM_DRAG_AREA = 0.55
    private val CUSTOM_CHARGERS = listOf("home")
    private val EXISTING_RIDER_CHOICE = BikeChoice("x47", "recon-plus")

    @Volatile
    private var cachedCatalog: BikeCatalog? = null

    fun parse(json: String): BikeCatalog {
        val root = JSONObject(json)
        val chargerJson = root.getJSONObject("chargers")
        val chargers = chargerJson.keys().asSequence().associateWith { id ->
            val entry = chargerJson.getJSONObject(id)
            ChargerSpec(
                name = entry.getString("name"),
                minutes20To80 = entry.getInt("minutes20To80"),
                note = entry.getString("note"),
                isEstimate = entry.optBoolean("estimate", false),
                paidPerUnit = entry.optBoolean("paidPerUnit", true),
            )
        }
        val modelArray = root.getJSONArray("models")
        val models = (0 until modelArray.length()).map { modelIndex ->
            val model = modelArray.getJSONObject(modelIndex)
            val variantArray = model.getJSONArray("variants")
            BikeModel(
                id = model.getString("id"),
                name = model.getString("name"),
                massKg = model.getDouble("massKg"),
                dragArea = model.getDouble("dragArea"),
                variants = (0 until variantArray.length()).map { variantIndex ->
                    val variant = variantArray.getJSONObject(variantIndex)
                    val chargerIds = variant.getJSONArray("chargers")
                    BikeVariant(
                        id = variant.getString("id"),
                        name = variant.getString("name"),
                        batteryKwh = variant.getDouble("batteryKwh"),
                        chargerIds = (0 until chargerIds.length()).map { chargerIndex -> chargerIds.getString(chargerIndex) },
                    )
                },
            )
        }
        return BikeCatalog(root.getDouble("referencePackKwh"), chargers, models)
    }

    fun catalog(context: Context): BikeCatalog =
        cachedCatalog ?: parse(context.assets.open("bikes.json").bufferedReader().use { reader -> reader.readText() })
            .also { loaded -> cachedCatalog = loaded }

    fun build(catalog: BikeCatalog, choice: BikeChoice): Bike? {
        if (choice.modelId == CUSTOM_ID) {
            val kwh = choice.customKwh ?: return null
            return Bike(choice.customName?.ifBlank { null } ?: "My bike", kwh, CUSTOM_MASS_KG + RIDER_KG, CUSTOM_DRAG_AREA, chargers(catalog, CUSTOM_CHARGERS, kwh))
        }
        val model = catalog.models.firstOrNull { candidate -> candidate.id == choice.modelId } ?: return null
        val variant = model.variants.firstOrNull { candidate -> candidate.id == choice.variantId } ?: return null
        val name = if (model.variants.size == 1) model.name else "${model.name} ${variant.name}"
        return Bike(name, variant.batteryKwh, model.massKg + RIDER_KG, model.dragArea, chargers(catalog, variant.chargerIds, variant.batteryKwh))
    }

    private fun chargers(catalog: BikeCatalog, ids: List<String>, batteryKwh: Double) = ids.mapNotNull { id ->
        catalog.chargers[id]?.let { spec ->
            Charger(
                id = id,
                name = spec.name,
                minutesFor20To80 = (spec.minutes20To80 * batteryKwh / catalog.referencePackKwh).roundToInt(),
                note = spec.note,
                isEstimate = spec.isEstimate,
                paidPerUnit = spec.paidPerUnit,
            )
        }
    }

    /** The saved choice. Installs from before bike profiles had rides from an X47 Recon+, so they keep it. */
    fun choice(context: Context): BikeChoice? {
        Prefs.bikeChoice(context)?.let { saved -> return saved }
        val hasOldRides = File(context.filesDir, "rides").list()?.isNotEmpty() == true
        return if (hasOldRides) EXISTING_RIDER_CHOICE.also { choice -> Prefs.setBikeChoice(context, choice) } else null
    }

    fun current(context: Context): Bike? = choice(context)?.let { choice -> build(catalog(context), choice) }

    fun apply(context: Context) {
        current(context)?.let(BatteryTracker::useBike)
    }
}
