package sa.drivescan.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class SavedAdapter(
    val name: String,
    val address: String, // MAC address for BT, or "ip:port" for WIFI
    val type: String     // "BT" or "WIFI"
)

data class VehicleProfile(
    val vin: String = "",
    val make: String = "",
    val model: String = "",
    val year: String = "",
    val engine: String = "",
    val fuelType: String = "",
    val country: String = "",
    val bodyClass: String = "",
    val source: String = "" // "online", "offline", "manual"
) {
    fun displayTitle(): String {
        val parts = listOf(make, model, year).filter { it.isNotBlank() }
        val base = parts.joinToString(" ")
        return if (engine.isNotBlank() && base.isNotBlank()) "$base • $engine" else base
    }

    fun formattedSummary(isAr: Boolean): String {
        val sb = StringBuilder()
        if (isAr) {
            if (displayTitle().isNotBlank()) sb.append("المركبة: ${displayTitle()}\n")
            if (vin.isNotBlank()) sb.append("رقم الشاصي (VIN): $vin\n")
            if (fuelType.isNotBlank()) sb.append("الوقود: $fuelType\n")
            if (bodyClass.isNotBlank()) sb.append("الهيكل: $bodyClass\n")
            if (country.isNotBlank()) sb.append("بلد الصنع: $country")
        } else {
            if (displayTitle().isNotBlank()) sb.append("Vehicle: ${displayTitle()}\n")
            if (vin.isNotBlank()) sb.append("VIN: $vin\n")
            if (fuelType.isNotBlank()) sb.append("Fuel: $fuelType\n")
            if (bodyClass.isNotBlank()) sb.append("Body: $bodyClass\n")
            if (country.isNotBlank()) sb.append("Plant Country: $country")
        }
        return sb.toString().trim()
    }
}

object DriveScanPrefs {
    private const val PREF = "drivescan_prefs_v2"
    private const val KEY_WELCOME_SEEN = "welcome_seen"
    private const val KEY_AUTO_RECONNECT = "auto_reconnect"
    private const val KEY_ONLINE_VIN = "online_vin"
    private const val KEY_SAVED_ADAPTERS = "saved_adapters"
    private const val KEY_LAST_ADAPTER = "last_adapter"
    private const val KEY_VEHICLE_PROFILES = "vehicle_profiles"
    private const val KEY_ACTIVE_VEHICLE = "active_vehicle"
    private const val KEY_LIGHT_THEME = "light_theme"

    private fun p(context: Context) = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun isLightTheme(context: Context) = p(context).getBoolean(KEY_LIGHT_THEME, false)
    fun setLightTheme(context: Context, light: Boolean) = p(context).edit().putBoolean(KEY_LIGHT_THEME, light).apply()

    fun isWelcomeSeen(context: Context) = p(context).getBoolean(KEY_WELCOME_SEEN, false)
    fun setWelcomeSeen(context: Context, seen: Boolean) = p(context).edit().putBoolean(KEY_WELCOME_SEEN, seen).apply()

    fun isAutoReconnect(context: Context) = p(context).getBoolean(KEY_AUTO_RECONNECT, true)
    fun setAutoReconnect(context: Context, v: Boolean) = p(context).edit().putBoolean(KEY_AUTO_RECONNECT, v).apply()

    fun isOnlineVinEnabled(context: Context) = p(context).getBoolean(KEY_ONLINE_VIN, true)
    fun setOnlineVinEnabled(context: Context, v: Boolean) = p(context).edit().putBoolean(KEY_ONLINE_VIN, v).apply()

    fun saveAdapter(context: Context, adapter: SavedAdapter) {
        val list = getSavedAdapters(context).filterNot { it.address == adapter.address }.toMutableList()
        list.add(0, adapter)
        val arr = JSONArray()
        for (a in list.take(10)) {
            arr.put(JSONObject().apply {
                put("name", a.name)
                put("addr", a.address)
                put("type", a.type)
            })
        }
        val lastJson = JSONObject().apply {
            put("name", adapter.name)
            put("addr", adapter.address)
            put("type", adapter.type)
        }
        p(context).edit()
            .putString(KEY_SAVED_ADAPTERS, arr.toString())
            .putString(KEY_LAST_ADAPTER, lastJson.toString())
            .apply()
    }

    fun getSavedAdapters(context: Context): List<SavedAdapter> {
        val raw = p(context).getString(KEY_SAVED_ADAPTERS, null) ?: return emptyList()
        val out = mutableListOf<SavedAdapter>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(SavedAdapter(o.optString("name"), o.optString("addr"), o.optString("type", "BT")))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun getLastAdapter(context: Context): SavedAdapter? {
        val raw = p(context).getString(KEY_LAST_ADAPTER, null) ?: return null
        return try {
            val o = JSONObject(raw)
            SavedAdapter(o.optString("name"), o.optString("addr"), o.optString("type", "BT"))
        } catch (_: Exception) {
            null
        }
    }

    fun saveVehicleProfile(context: Context, profile: VehicleProfile) {
        val obj = profileToJson(profile)
        val mapRaw = p(context).getString(KEY_VEHICLE_PROFILES, "{}") ?: "{}"
        val mapObj = try { JSONObject(mapRaw) } catch (_: Exception) { JSONObject() }
        if (profile.vin.isNotBlank()) {
            mapObj.put(profile.vin.uppercase(), obj)
        }
        p(context).edit()
            .putString(KEY_VEHICLE_PROFILES, mapObj.toString())
            .putString(KEY_ACTIVE_VEHICLE, obj.toString())
            .apply()
    }

    fun getCachedVehicleByVin(context: Context, vin: String): VehicleProfile? {
        if (vin.isBlank()) return null
        val mapRaw = p(context).getString(KEY_VEHICLE_PROFILES, null) ?: return null
        return try {
            val mapObj = JSONObject(mapRaw)
            val o = mapObj.optJSONObject(vin.uppercase()) ?: return null
            jsonToProfile(o)
        } catch (_: Exception) {
            null
        }
    }

    fun getActiveVehicleProfile(context: Context): VehicleProfile? {
        val raw = p(context).getString(KEY_ACTIVE_VEHICLE, null) ?: return null
        return try {
            jsonToProfile(JSONObject(raw))
        } catch (_: Exception) {
            null
        }
    }

    private fun profileToJson(v: VehicleProfile) = JSONObject().apply {
        put("vin", v.vin)
        put("make", v.make)
        put("model", v.model)
        put("year", v.year)
        put("engine", v.engine)
        put("fuel", v.fuelType)
        put("country", v.country)
        put("body", v.bodyClass)
        put("src", v.source)
    }

    private fun jsonToProfile(o: JSONObject) = VehicleProfile(
        vin = o.optString("vin"),
        make = o.optString("make"),
        model = o.optString("model"),
        year = o.optString("year"),
        engine = o.optString("engine"),
        fuelType = o.optString("fuel"),
        country = o.optString("country"),
        bodyClass = o.optString("body"),
        source = o.optString("src")
    )
}

object VehicleVinDecoder {

    private val WMI_MAKES = mapOf(
        "1HG" to ("Honda" to "USA"), "2HG" to ("Honda" to "Canada"), "JHM" to ("Honda" to "Japan"), "SHH" to ("Honda" to "UK"),
        "JTD" to ("Toyota" to "Japan"), "JT2" to ("Toyota" to "Japan"), "JT3" to ("Toyota" to "Japan"),
        "4T1" to ("Toyota" to "USA"), "5TD" to ("Toyota" to "USA"), "2T1" to ("Toyota" to "Canada"),
        "JTH" to ("Lexus" to "Japan"), "JTJ" to ("Lexus" to "Japan"),
        "JN1" to ("Nissan" to "Japan"), "JN8" to ("Nissan" to "Japan"), "1N4" to ("Nissan" to "USA"), "5N1" to ("Nissan" to "USA"),
        "KMH" to ("Hyundai" to "South Korea"), "5NP" to ("Hyundai" to "USA"),
        "KNA" to ("Kia" to "South Korea"), "KND" to ("Kia" to "South Korea"), "5XY" to ("Kia" to "USA"),
        "JM1" to ("Mazda" to "Japan"), "JM3" to ("Mazda" to "Japan"),
        "JA3" to ("Mitsubishi" to "Japan"), "JA4" to ("Mitsubishi" to "Japan"),
        "1FA" to ("Ford" to "USA"), "1FT" to ("Ford" to "USA"), "1FM" to ("Ford" to "USA"),
        "1G1" to ("Chevrolet" to "USA"), "1GC" to ("Chevrolet" to "USA"), "1GT" to ("GMC" to "USA"), "1GK" to ("GMC" to "USA"),
        "1C4" to ("Jeep / Chrysler" to "USA"), "2C3" to ("Dodge / Chrysler" to "Canada"),
        "WBA" to ("BMW" to "Germany"), "WBS" to ("BMW M" to "Germany"),
        "WDB" to ("Mercedes-Benz" to "Germany"), "WDD" to ("Mercedes-Benz" to "Germany"), "W1K" to ("Mercedes-Benz" to "Germany"),
        "WAU" to ("Audi" to "Germany"), "WVW" to ("Volkswagen" to "Germany"), "WP0" to ("Porsche" to "Germany"),
        "SAL" to ("Land Rover" to "UK"), "JF1" to ("Subaru" to "Japan"), "JF2" to ("Subaru" to "Japan"),
        "LSG" to ("SAIC / MG" to "China"), "LGB" to ("Dongfeng" to "China"), "LGW" to ("Great Wall / Haval" to "China"),
        "LVV" to ("Chery" to "China"), "L6T" to ("Geely" to "China"), "LS5" to ("Changan" to "China")
    )

    private val YEAR_CODES = mapOf(
        'Y' to "2000", '1' to "2001", '2' to "2002", '3' to "2003", '4' to "2004",
        '5' to "2005", '6' to "2006", '7' to "2007", '8' to "2008", '9' to "2009",
        'A' to "2010", 'B' to "2011", 'C' to "2012", 'D' to "2013", 'E' to "2014",
        'F' to "2015", 'G' to "2016", 'H' to "2017", 'J' to "2018", 'K' to "2019",
        'L' to "2020", 'M' to "2021", 'N' to "2022", 'P' to "2023", 'R' to "2024",
        'S' to "2025", 'T' to "2026", 'V' to "2027"
    )

    fun decodeOffline(vinRaw: String): VehicleProfile {
        val vin = vinRaw.uppercase().trim()
        val wmi = if (vin.length >= 3) vin.substring(0, 3) else ""
        val pair = WMI_MAKES[wmi]
        val year = if (vin.length >= 10) YEAR_CODES[vin[9]] ?: "" else ""
        return VehicleProfile(
            vin = vin,
            make = pair?.first ?: "",
            model = "",
            year = year,
            country = pair?.second ?: "",
            source = "offline"
        )
    }

    fun decode(context: Context, vinRaw: String, allowOnline: Boolean): VehicleProfile {
        val vin = vinRaw.uppercase().trim().replace(Regex("[^A-HJ-NPR-Z0-9]"), "")
        if (vin.length < 11) return decodeOffline(vin)

        DriveScanPrefs.getCachedVehicleByVin(context, vin)?.let { cached ->
            if (cached.make.isNotBlank()) return cached
        }

        val offline = decodeOffline(vin)
        if (!allowOnline) {
            if (offline.make.isNotBlank() || offline.year.isNotBlank()) {
                DriveScanPrefs.saveVehicleProfile(context, offline)
            }
            return offline
        }

        val online = fetchFromNhtsa(vin)
        val merged = if (online != null && online.make.isNotBlank()) {
            online.copy(
                year = online.year.ifBlank { offline.year },
                country = online.country.ifBlank { offline.country }
            )
        } else {
            offline
        }
        if (merged.make.isNotBlank() || merged.year.isNotBlank() || merged.vin.isNotBlank()) {
            DriveScanPrefs.saveVehicleProfile(context, merged)
        }
        return merged
    }

    private fun fetchFromNhtsa(vin: String): VehicleProfile? {
        return try {
            val url = URL("https://vpic.nhtsa.dot.gov/api/vehicles/DecodeVinValues/$vin?format=json")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
            }
            if (conn.responseCode != 200) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(body)
            val results = root.optJSONArray("Results") ?: return null
            if (results.length() == 0) return null
            val r = results.getJSONObject(0)

            val make = r.optString("Make").trim()
            val model = r.optString("Model").trim()
            val year = r.optString("ModelYear").trim()
            val disp = r.optString("DisplacementL").trim().let {
                if (it.isNotBlank()) "${it.take(3)}L" else ""
            }
            val cyl = r.optString("EngineCylinders").trim().let {
                if (it.isNotBlank()) "${it}Cyl" else ""
            }
            val engine = listOf(disp, cyl).filter { it.isNotBlank() }.joinToString(" ")
            val fuel = r.optString("FuelTypePrimary").trim()
            val country = r.optString("PlantCountry").trim()
            val bodyClass = r.optString("BodyClass").trim()

            VehicleProfile(
                vin = vin,
                make = make,
                model = model,
                year = year,
                engine = engine,
                fuelType = fuel,
                country = country,
                bodyClass = bodyClass,
                source = "online"
            )
        } catch (_: Exception) {
            null
        }
    }
}
