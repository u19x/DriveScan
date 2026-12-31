package sa.drivescan.app

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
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

    fun writePdfReport(r: ScanReport, out: OutputStream) {
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // A4 portrait
        val page = doc.startPage(pageInfo)
        val c = page.canvas

        val bgPaint = Paint().apply { color = Color.parseColor("#0B1018") }
        c.drawRect(0f, 0f, 595f, 842f, bgPaint)

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#131C2B") }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
            color = Color.parseColor("#38BDF8")
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38BDF8")
            textSize = 22f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 12f
        }
        val h2Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E2E8F0")
            textSize = 12.5f
        }
        val okPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#34D399")
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val warnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F87171")
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }

        // Header Card
        c.drawRoundRect(30f, 30f, 565f, 128f, 14f, 14f, cardPaint)
        c.drawRoundRect(30f, 30f, 565f, 128f, 14f, 14f, borderPaint)
        c.drawText("DriveScan — Diagnostic Report", 48f, 64f, titlePaint)
        c.drawText("Vehicle: ${r.vehicleTitle.ifBlank { "OBD-II Vehicle" }}", 48f, 88f, bodyPaint)
        c.drawText("Date: ${r.timestampText}  |  Adapter: ${r.deviceName} (${r.elmVersion})", 48f, 108f, subPaint)

        // Telemetry Summary Card
        c.drawRoundRect(30f, 146f, 565f, 266f, 14f, 14f, cardPaint)
        c.drawText("Vehicle & Live Telemetry Summary", 48f, 174f, h2Paint)
        val voltStr = r.batteryVoltage?.let { String.format(Locale.US, "%.1f V", it) } ?: "N/A"
        val coolStr = r.coolantC?.let { "$it C" } ?: "N/A"
        val rpmStr = r.rpm?.let { "$it RPM" } ?: "N/A"
        val vinStr = r.vin.ifBlank { "N/A" }
        c.drawText("VIN: $vinStr    |    Protocol: ${r.protocol.ifBlank { "AUTO" }}", 48f, 202f, bodyPaint)
        c.drawText("Battery Voltage: $voltStr    |    Coolant Temp: $coolStr    |    RPM: $rpmStr", 48f, 226f, bodyPaint)
        c.drawText("Check Engine Light (MIL): ${if (r.milOn) "ON" else "OFF"}    |    Fault Codes Found: ${r.dtcs.size}", 48f, 250f, bodyPaint)

        // DTCs Card
        c.drawRoundRect(30f, 284f, 565f, 770f, 14f, 14f, cardPaint)
        c.drawText("Diagnostic Trouble Codes (DTCs)", 48f, 314f, h2Paint)
        var y = 346f
        if (r.dtcs.isEmpty()) {
            c.drawText("Engine Status: Healthy — No Fault Codes Detected (0 DTCs)", 48f, y, okPaint)
        } else {
            for (d in r.dtcs) {
                if (y > 740f) break
                c.drawText("${d.code} [${d.category.uppercase()}] — ${d.titleEn}", 48f, y, warnPaint)
                y += 18f
                c.drawText(d.titleAr, 48f, y, subPaint)
                y += 26f
            }
        }

        // Footer
        c.drawText("Generated by DriveScan (Open-Source Solo Project)  |  X: @u199g  |  github.com/u19x/DriveScan", 48f, 812f, subPaint)

        doc.finishPage(page)
        doc.writeTo(out)
        doc.close()
    }
}
