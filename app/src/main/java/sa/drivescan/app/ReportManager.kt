package sa.drivescan.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ScanReport(
    val id: Long,
    val timestampText: String,
    val deviceName: String,
    val vehicleTitle: String = "",
    val elmVersion: String,
    val protocol: String,
    val vin: String,
    val batteryVoltage: Double?,
    val coolantC: Int?,
    val rpm: Int?,
    val milOn: Boolean,
    val dtcs: List<DtcInfo>
)

object ReportManager {
    private const val PREF = "drivescan_reports_v1"
    private const val KEY_LIST = "reports_json"

    fun saveReport(
        context: Context,
        info: AdapterProbeInfo,
        vehicle: VehicleProfile?,
        telemetry: LiveTelemetry,
        readiness: ReadinessStatus,
        dtcs: List<DtcInfo>
    ): ScanReport {
        val now = System.currentTimeMillis()
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val report = ScanReport(
            id = now,
            timestampText = fmt.format(Date(now)),
            deviceName = info.deviceName.ifBlank { "ELM327" },
            vehicleTitle = vehicle?.displayTitle().orEmpty(),
            elmVersion = info.elmVersion,
            protocol = info.protocol,
            vin = vehicle?.vin?.ifBlank { info.vin } ?: info.vin,
            batteryVoltage = telemetry.batteryVoltage,
            coolantC = telemetry.coolantC,
            rpm = telemetry.rpm,
            milOn = readiness.milOn,
            dtcs = dtcs
        )

        val current = getReports(context).toMutableList()
        current.add(0, report)
        persist(context, current.take(40))
        return report
    }

    fun deleteReport(context: Context, id: Long) {
        val filtered = getReports(context).filterNot { it.id == id }
        persist(context, filtered)
    }

    fun getReports(context: Context): List<ScanReport> {
        val raw = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_LIST, null) ?: return emptyList()
        val list = mutableListOf<ScanReport>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val dtcArr = o.optJSONArray("dtcs") ?: JSONArray()
                val dtcs = mutableListOf<DtcInfo>()
                for (j in 0 until dtcArr.length()) {
                    val d = dtcArr.getJSONObject(j)
                    dtcs.add(
                        DtcInfo(
                            code = d.optString("code"),
                            category = d.optString("cat", "stored"),
                            titleAr = d.optString("ar"),
                            titleEn = d.optString("en"),
                            severity = d.optString("sev", "medium")
                        )
                    )
                }
                list.add(
                    ScanReport(
                        id = o.optLong("id"),
                        timestampText = o.optString("ts"),
                        deviceName = o.optString("dev"),
                        vehicleTitle = o.optString("veh", ""),
                        elmVersion = o.optString("ver"),
                        protocol = o.optString("proto"),
                        vin = o.optString("vin"),
                        batteryVoltage = if (o.has("volt")) o.optDouble("volt") else null,
                        coolantC = if (o.has("coolant")) o.optInt("coolant") else null,
                        rpm = if (o.has("rpm")) o.optInt("rpm") else null,
                        milOn = o.optBoolean("mil", false),
                        dtcs = dtcs
                    )
                )
            }
        } catch (_: Exception) {
        }
        return list
    }

    private fun persist(context: Context, reports: List<ScanReport>) {
        val arr = JSONArray()
        for (r in reports) {
            val o = JSONObject().apply {
                put("id", r.id)
                put("ts", r.timestampText)
                put("dev", r.deviceName)
                put("veh", r.vehicleTitle)
                put("ver", r.elmVersion)
                put("proto", r.protocol)
                put("vin", r.vin)
                if (r.batteryVoltage != null) put("volt", r.batteryVoltage)
                if (r.coolantC != null) put("coolant", r.coolantC)
                if (r.rpm != null) put("rpm", r.rpm)
                put("mil", r.milOn)
                val dtcArr = JSONArray()
                for (d in r.dtcs) {
                    dtcArr.put(JSONObject().apply {
                        put("code", d.code)
                        put("cat", d.category)
                        put("ar", d.titleAr)
                        put("en", d.titleEn)
                        put("sev", d.severity)
                    })
                }
                put("dtcs", dtcArr)
            }
            arr.put(o)
        }
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LIST, arr.toString())
            .apply()
    }

    fun buildHtmlReport(r: ScanReport): String {
        val dtcRows = if (r.dtcs.isEmpty()) {
            "<p style='color:#10B981;font-weight:bold'>حالة المحرك سليمة — لا توجد اعطال مسجلة (0 DTC)</p>"
        } else {
            val sb = StringBuilder("<table><tr><th>الكود</th><th>النوع</th><th>الشرح بالعربية</th><th>Description</th></tr>")
            for (d in r.dtcs) {
                sb.append("<tr><td><b>${d.code}</b></td><td>${d.category}</td><td>${d.titleAr}</td><td>${d.titleEn}</td></tr>")
            }
            sb.append("</table>")
            sb.toString()
        }

        val voltStr = r.batteryVoltage?.let { String.format(Locale.US, "%.1f V", it) } ?: "غير متاح"
        val coolStr = r.coolantC?.let { "$it °C" } ?: "غير متاح"
        val rpmStr = r.rpm?.let { "$it RPM" } ?: "غير متاح"
        val vinStr = r.vin.ifBlank { "غير متاح" }

        return """
            <!DOCTYPE html>
            <html lang="ar" dir="rtl">
            <head>
              <meta charset="UTF-8" />
              <title>DriveScan Diagnostic Report - ${r.timestampText}</title>
              <style>
                body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif; background:#0B1018; color:#F8FAFC; padding:24px; }
                .card { background:#131C2B; border:1px solid #26354D; border-radius:14px; padding:18px; margin-bottom:16px; }
                h1 { color:#38BDF8; margin:0 0 6px 0; }
                .grid { display:grid; grid-template-columns:repeat(auto-fit, minmax(180px, 1fr)); gap:12px; }
                .box { background:#0F172A; padding:12px; border-radius:10px; border:1px solid #1E293B; }
                .lbl { color:#94A3B8; font-size:12px; }
                .val { font-size:18px; font-weight:bold; margin-top:4px; }
                table { width:100%; border-collapse:collapse; margin-top:10px; }
                th, td { border:1px solid #26354D; padding:10px; text-align:right; }
                th { background:#0F172A; color:#38BDF8; }
              </style>
            </head>
            <body>
              <div class="card">
                <h1>DriveScan — تقرير فحص المركبة</h1>
                <div style='color:#E2E8F0;font-size:15px;margin-bottom:4px'>${r.vehicleTitle.ifBlank { "مركبة OBD-II" }}</div>
                <div>التاريخ: ${r.timestampText} | القطعة: ${r.deviceName} (${r.elmVersion}) | البروتوكول: ${r.protocol}</div>
                <div style='color:#64748B;font-size:12px;margin-top:4px'>مشروع فردي مستقل • X: @u199g</div>
              </div>
              <div class="card">
                <div class="grid">
                  <div class="box"><div class="lbl">رقم الشاصي (VIN)</div><div class="val">$vinStr</div></div>
                  <div class="box"><div class="lbl">جهد البطارية</div><div class="val">$voltStr</div></div>
                  <div class="box"><div class="lbl">حرارة المحرك</div><div class="val">$coolStr</div></div>
                  <div class="box"><div class="lbl">دورات المحرك</div><div class="val">$rpmStr</div></div>
                </div>
              </div>
              <div class="card">
                <h2>نتائج فحص الاعطال (DTCs)</h2>
                $dtcRows
              </div>
            </body>
            </html>
        """.trimIndent()
    }
}
