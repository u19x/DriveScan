package sa.drivescan.app

import android.graphics.Color
import java.util.Locale

data class HealthSummary(
    val score: Int,
    val color: Int,
    val verdictAr: String,
    val verdictEn: String,
    val batteryVerdictAr: String,
    val batteryVerdictEn: String,
    val safetyAlertAr: String?,
    val safetyAlertEn: String?
)

object HealthEvaluator {

    fun evaluate(
        telemetry: LiveTelemetry,
        readiness: ReadinessStatus,
        dtcs: List<DtcInfo>,
        minVolt: Double?,
        maxVolt: Double?
    ): HealthSummary {
        var score = 100
        var alertAr: String? = null
        var alertEn: String? = null

        // Coolant Temperature check
        val coolant = telemetry.coolantC
        if (coolant != null) {
            if (coolant >= 103) {
                score -= 35
                alertAr = "تنبيه حماية: ارتفاع حرارة المحرك ($coolant °C)!"
                alertEn = "Safety Alert: High Coolant Temp ($coolant °C)!"
            } else if (coolant >= 99) {
                score -= 10
            }
        }

        // Battery & Alternator check
        val volt = telemetry.batteryVoltage
        val running = (telemetry.rpm ?: 0) > 350
        val (batAr, batEn) = when {
            volt == null -> "غير متاح" to "N/A"
            running && volt < 12.5 -> {
                score -= 25
                if (alertAr == null) {
                    alertAr = String.format(Locale.US, "تنبيه حماية: ضعف شحن الدينمو او البطارية (%.1f V)!", volt)
                    alertEn = String.format(Locale.US, "Safety Alert: Low Alternator/Battery Voltage (%.1f V)!", volt)
                }
                "شحن الدينمو ضعيف" to "Alternator Low"
            }
            running && volt > 15.0 -> {
                score -= 20
                "شحن زائد (منظم الدينمو)" to "Overcharging"
            }
            running -> "الدينمو سليم (يشحن)" to "Alternator Healthy"
            volt < 11.8 -> {
                score -= 20
                "البطارية ضعيفة" to "Battery Weak"
            }
            volt < 12.2 -> {
                score -= 8
                "البطارية متوسطة" to "Battery Fair"
            }
            else -> "البطارية سليمة" to "Battery Healthy"
        }

        // Fuel trim check
        val trim = telemetry.shortFuelTrimPct
        if (trim != null && kotlin.math.abs(trim) > 12.0) {
            score -= 12
        }

        // DTCs & MIL check
        if (readiness.milOn) score -= 20
        score -= (dtcs.size * 12).coerceAtMost(40)

        val finalScore = score.coerceIn(0, 100)
        val color = when {
            finalScore >= 85 -> Color.parseColor("#34D399")
            finalScore >= 60 -> Color.parseColor("#FBBF24")
            else -> Color.parseColor("#EF4444")
        }
        val (vAr, vEn) = when {
            finalScore >= 85 -> "ممتاز — المركبة بحالة سليمة" to "Excellent — Vehicle Healthy"
            finalScore >= 60 -> "جيد — توجد ملاحظات تحتاج متابعة" to "Fair — Needs Attention"
            else -> "تنبيه — يرجى فحص المركبة" to "Warning — Inspection Needed"
        }

        val minMaxSuffix = if (minVolt != null && maxVolt != null) {
            String.format(Locale.US, " (%.1f–%.1fV)", minVolt, maxVolt)
        } else ""

        return HealthSummary(
            score = finalScore,
            color = color,
            verdictAr = vAr,
            verdictEn = vEn,
            batteryVerdictAr = batAr + minMaxSuffix,
            batteryVerdictEn = batEn + minMaxSuffix,
            safetyAlertAr = alertAr,
            safetyAlertEn = alertEn
        )
    }

    fun isSuspiciousRecentClear(readiness: ReadinessStatus): Boolean {
        val dist = readiness.distanceSinceClearedKm ?: return false
        val incompleteCount = readiness.monitors.count { !it.ready }
        return dist < 100 && incompleteCount >= 2
    }
}
