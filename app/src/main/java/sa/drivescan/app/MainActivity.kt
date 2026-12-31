package sa.drivescan.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : AppCompatActivity() {

    companion object {
        private const val REQ_BT_PERMS = 301
        private const val REQ_EXPORT_HTML = 302
        private const val REQ_ENABLE_BT = 303
        private const val REQ_EXPORT_PDF = 304
    }

    private val elm = Elm327Manager()

    private var activeTab = 0
    private var lastTelemetry = LiveTelemetry()
    private var lastReadiness = ReadinessStatus()
    private var lastDtcs: List<DtcInfo> = emptyList()
    private var dtcScannedOnce = false
    private var activeVehicle: VehicleProfile? = null
    private var pendingExportReport: ScanReport? = null

    private var minVolt: Double? = null
    private var maxVolt: Double? = null

    // Bluetooth & BLE discovery state inside Connect Dialog
    private var discoveryReceiver: BroadcastReceiver? = null
    private var bleScanCallback: ScanCallback? = null
    private val discoveredDevices = LinkedHashMap<String, BluetoothDevice>()
    private var nearbyListContainer: LinearLayout? = null
    private var connectDialogRef: AlertDialog? = null

    // Top bar & alert views
    private lateinit var vehicleBadgeTv: TextView
    private lateinit var statusPill: TextView
    private lateinit var connectBtn: Button
    private lateinit var safetyAlertBanner: TextView
    private val tabButtons = mutableListOf<Button>()

    // Tab content containers
    private lateinit var contentHost: FrameLayout
    private lateinit var gaugesTabView: View
    private lateinit var dtcsTabView: View
    private lateinit var readinessTabView: View
    private lateinit var reportsTabView: View

    // Live gauge & metric views
    private lateinit var rpmGauge: ArcGaugeView
    private lateinit var speedGauge: ArcGaugeView
    private lateinit var tvCoolant: TextView
    private lateinit var tvBattery: TextView
    private lateinit var tvBatterySub: TextView
    private lateinit var tvLoad: TextView
    private lateinit var tvFuelTrim: TextView
    private lateinit var tvThrottle: TextView
    private lateinit var tvIat: TextView
    private lateinit var tvHealthBadge: TextView
    private lateinit var tvEngineStatus: TextView

    // Dynamic tab lists
    private lateinit var dtcListContainer: LinearLayout
    private lateinit var readinessListContainer: LinearLayout
    private lateinit var prePurchaseBanner: TextView
    private lateinit var adapterInfoText: TextView
    private lateinit var milStatusText: TextView
    private lateinit var reportsListContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeVehicle = DriveScanPrefs.getActiveVehicleProfile(this)
        setContentView(buildRootLayout())
        selectTab(0)
        refreshConnectionUi()
        refreshReportsUi()

        if (!DriveScanPrefs.isWelcomeSeen(this)) {
            contentHost.post { showWelcomeDialog(firstLaunch = true) }
        } else {
            attemptAutoReconnectIfEnabled()
        }
    }

    override fun onDestroy() {
        unregisterDiscoveryReceiver()
        elm.disconnect()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        setContentView(buildRootLayout())
        selectTab(activeTab)
        refreshConnectionUi()
        updateTelemetryUi(lastTelemetry)
        refreshDtcUi()
        refreshReadinessUi()
        refreshReportsUi()
    }

    private fun dp(v: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            v.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    private fun isAr(): Boolean = resources.configuration.locales[0].language == "ar"

    private fun isLight(): Boolean = DriveScanPrefs.isLightTheme(this)
    private fun bgColor(): Int = if (isLight()) Color.parseColor("#E8EFF6") else Color.parseColor("#0B1018")
    private fun primaryInk(): Int = if (isLight()) Color.parseColor("#0F172A") else Color.WHITE
    private fun mutedInk(): Int = if (isLight()) Color.parseColor("#475569") else Color.parseColor("#94A3B8")
    private fun tabIdleFill(): Int = if (isLight()) Color.parseColor("#DBE6F2") else Color.parseColor("#182334")
    private fun glassCard(radiusDp: Int, accent: Int = Color.parseColor("#38BDF8"), hi: Boolean = false) =
        GlassCardDrawable(dp(radiusDp).toFloat(), resources.displayMetrics.density, accent, hi, isLight())

    private fun isLandscape(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun pillDrawable(fill: Int, stroke: Int = Color.TRANSPARENT): GradientDrawable {
        return GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(12).toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke)
        }
    }

    private fun copyToClipboard(label: String, text: String, toastMsg: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(this, toastMsg, Toast.LENGTH_SHORT).show()
    }

    // ==================== FIRST-LAUNCH 3D LIQUID GLASS WELCOME SCREEN ====================
    private fun showWelcomeDialog(firstLaunch: Boolean) {
        val density = resources.displayMetrics.density
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GlassCardDrawable(dp(20).toFloat(), density, Color.parseColor("#38BDF8"), highlighted = true)
            setPadding(dp(20), dp(18), dp(20), dp(16))
        }

        card.addView(TextView(this).apply {
            text = getString(R.string.welcome_title)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        })

        val feats = listOf(
            "◉  " + getString(R.string.welcome_feat1),
            "◉  " + getString(R.string.welcome_feat2),
            "◉  " + getString(R.string.welcome_feat3)
        )
        for (f in feats) {
            card.addView(TextView(this).apply {
                text = f
                setTextColor(Color.parseColor("#E2E8F0"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                background = pillDrawable(Color.parseColor("#141E2E"), Color.parseColor("#26354D"))
                setPadding(dp(14), dp(8), dp(14), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(7) }
            })
        }

        // Independent creator badge with X @u199g + Copy button
        val creatorRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pillDrawable(Color.parseColor("#0F1A2A"), Color.parseColor("#38BDF8"))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4); bottomMargin = dp(14) }
        }
        creatorRow.addView(TextView(this).apply {
            text = "${getString(R.string.welcome_creator)}   𝕏  @u199g"
            setTextColor(Color.parseColor("#E0F2FE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        creatorRow.addView(Button(this).apply {
            text = getString(R.string.welcome_copy)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            minHeight = 0
            minimumHeight = 0
            background = pillDrawable(Color.parseColor("#1E293B"), Color.parseColor("#475569"))
            setPadding(dp(12), dp(5), dp(12), dp(5))
            setOnClickListener {
                copyToClipboard("X Account", "@u199g", getString(R.string.welcome_copied))
            }
        })
        card.addView(creatorRow)

        val dialog = AlertDialog.Builder(this)
            .setView(card)
            .setCancelable(!firstLaunch)
            .create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        card.addView(Button(this).apply {
            text = getString(R.string.welcome_start)
            setTextColor(Color.parseColor("#0B1018"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = pillDrawable(Color.parseColor("#38BDF8"))
            setPadding(dp(20), dp(10), dp(20), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
            setOnClickListener {
                DriveScanPrefs.setWelcomeSeen(this@MainActivity, true)
                dialog.dismiss()
                if (firstLaunch) {
                    attemptAutoReconnectIfEnabled()
                }
            }
        })

        card.addView(TextView(this).apply {
            text = getString(R.string.welcome_safety)
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            gravity = Gravity.CENTER
        })

        dialog.show()
    }

    // ==================== MAIN LAYOUT ====================
    private fun buildRootLayout(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgColor())
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }

        // Top Navigation Bar
        val topBar = LinearLayout(this).apply {
            orientation = if (isLandscape()) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            background = glassCard(14)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }

        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                if (isLandscape()) LinearLayout.LayoutParams.WRAP_CONTENT else LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val brandCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                if (isLandscape()) LinearLayout.LayoutParams.WRAP_CONTENT else 0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                if (isLandscape()) 0f else 1f
            ).apply { marginEnd = dp(10) }
        }
        brandCol.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            maxLines = 1
        })
        vehicleBadgeTv = TextView(this).apply {
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            maxLines = 1
            visibility = View.GONE
        }
        brandCol.addView(vehicleBadgeTv)

        statusPill = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            maxLines = 1
            setPadding(dp(10), dp(5), dp(10), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) }
        }

        connectBtn = Button(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            isSingleLine = true
            minHeight = 0
            minimumHeight = 0
            setPadding(dp(12), dp(6), dp(12), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) }
            setOnClickListener {
                if (elm.isConnected()) {
                    elm.disconnect()
                    refreshConnectionUi()
                } else {
                    openConnectFlow()
                }
            }
        }

        val themeBtn = Button(this).apply {
            text = if (isLight()) "☾" else "☀"
            setTextColor(if (isLight()) Color.parseColor("#0F172A") else Color.parseColor("#FBBF24"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            background = pillDrawable(tabIdleFill(), Color.parseColor("#334155"))
            setPadding(dp(9), dp(4), dp(9), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) }
            setOnClickListener {
                DriveScanPrefs.setLightTheme(this@MainActivity, !isLight())
                setContentView(buildRootLayout())
                selectTab(activeTab)
                refreshConnectionUi()
                updateTelemetryUi(lastTelemetry)
                refreshDtcUi()
                refreshReadinessUi()
                refreshReportsUi()
            }
        }

        val aboutBtn = Button(this).apply {
            text = "ⓘ"
            setTextColor(mutedInk())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            background = pillDrawable(tabIdleFill(), Color.parseColor("#334155"))
            setPadding(dp(9), dp(4), dp(9), dp(4))
            setOnClickListener { showWelcomeDialog(firstLaunch = false) }
        }

        if (isLandscape()) {
            brandRow.addView(brandCol)
            brandRow.addView(statusPill)
            brandRow.addView(connectBtn)
            brandRow.addView(themeBtn)
            brandRow.addView(aboutBtn)
            topBar.addView(brandRow)
        } else {
            // Portrait: Row 1 = Brand + Theme + About, Row 2 = Status + Connect button
            brandRow.addView(brandCol)
            brandRow.addView(themeBtn)
            brandRow.addView(aboutBtn)
            topBar.addView(brandRow)

            val connRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            }
            connRow.addView(statusPill)
            connRow.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
            connRow.addView(connectBtn)
            topBar.addView(connRow)
        }

        val tabsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                if (isLandscape()) 0 else LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                if (isLandscape()) 1f else 0f
            ).apply {
                if (isLandscape()) marginStart = dp(10) else topMargin = dp(8)
            }
        }

        tabButtons.clear()
        val tabTitles = listOf(
            getString(R.string.tab_gauges),
            getString(R.string.tab_dtcs),
            if (isLandscape()) getString(R.string.tab_readiness) else getString(R.string.tab_readiness_short),
            getString(R.string.tab_reports)
        )
        tabTitles.forEachIndexed { idx, title ->
            val btn = Button(this).apply {
                text = title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isLandscape()) 12.5f else 11.5f)
                maxLines = 1
                isSingleLine = true
                minWidth = 0
                minimumWidth = 0
                minHeight = 0
                minimumHeight = 0
                setPadding(dp(if (isLandscape()) 8 else 4), dp(7), dp(if (isLandscape()) 8 else 4), dp(7))
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply { if (idx < tabTitles.lastIndex) marginEnd = dp(5) }
                setOnClickListener { selectTab(idx) }
            }
            tabButtons.add(btn)
            tabsRow.addView(btn)
        }

        topBar.addView(tabsRow)
        root.addView(topBar)

        // Early Driving Safety Alert Banner (hidden unless triggered)
        safetyAlertBanner = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            background = pillDrawable(Color.parseColor("#B91C1C"), Color.parseColor("#FCA5A5"))
            setPadding(dp(12), dp(7), dp(12), dp(7))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        root.addView(safetyAlertBanner)

        // Main content host
        contentHost = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        gaugesTabView = buildGaugesTab()
        dtcsTabView = buildDtcsTab()
        readinessTabView = buildReadinessTab()
        reportsTabView = buildReportsTab()

        contentHost.addView(gaugesTabView)
        contentHost.addView(dtcsTabView)
        contentHost.addView(readinessTabView)
        contentHost.addView(reportsTabView)
        root.addView(contentHost)

        return root
    }

    private fun buildGaugesTab(): View {
        val density = resources.displayMetrics.density
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val mainScroll = ScrollView(this).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        val body = LinearLayout(this).apply {
            orientation = if (isLandscape()) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val gaugesCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = glassCard(16, Color.parseColor("#38BDF8"))
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = if (isLandscape()) {
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.15f).apply {
                    marginEnd = dp(10)
                }
            } else {
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(215)).apply {
                    bottomMargin = dp(10)
                }
            }
        }

        rpmGauge = ArcGaugeView(
            this, getString(R.string.gauge_rpm), "RPM", 8000f, Color.parseColor("#38BDF8"), isLight()
        ).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        speedGauge = ArcGaugeView(
            this, getString(R.string.gauge_speed), "km/h", 220f, Color.parseColor("#34D399"), isLight()
        ).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }
        gaugesCard.addView(rpmGauge)
        gaugesCard.addView(speedGauge)

        val metricsCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = if (isLandscape()) {
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            } else {
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            }
        }

        val rowParams: () -> LinearLayout.LayoutParams = {
            if (isLandscape()) {
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            } else {
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(88))
            }
        }

        val r1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = rowParams().apply { bottomMargin = dp(8) }
        }
        val (cCool, vCool, _) = buildMetricCard(getString(R.string.metric_coolant), "#38BDF8", withSubtitle = false)
        val (cBat, vBat, sBat) = buildMetricCard(getString(R.string.metric_battery), "#34D399", withSubtitle = true)
        tvCoolant = vCool
        tvBattery = vBat
        tvBatterySub = sBat!!
        r1.addView(cCool, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8) })
        r1.addView(cBat, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))

        val r2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = rowParams().apply { bottomMargin = dp(8) }
        }
        val (cLoad, vLoad, _) = buildMetricCard(getString(R.string.metric_load), "#60A5FA", withSubtitle = false)
        val (cTrim, vTrim, _) = buildMetricCard(getString(R.string.metric_fuel_trim), "#34D399", withSubtitle = false)
        tvLoad = vLoad
        tvFuelTrim = vTrim
        r2.addView(cLoad, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8) })
        r2.addView(cTrim, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))

        val r3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = rowParams()
        }
        val (cThr, vThr, _) = buildMetricCard(getString(R.string.metric_throttle), "#FBBF24", withSubtitle = false)
        val (cIat, vIat, _) = buildMetricCard(getString(R.string.metric_iat), "#A78BFA", withSubtitle = false)
        tvThrottle = vThr
        tvIat = vIat
        r3.addView(cThr, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8) })
        r3.addView(cIat, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))

        metricsCol.addView(r1)
        metricsCol.addView(r2)
        metricsCol.addView(r3)

        body.addView(gaugesCard)
        body.addView(metricsCol)
        mainScroll.addView(body)
        wrapper.addView(mainScroll)

        // Bottom Quick-Action + Health Score Footer (responsive: 1 row in landscape, 2 clean rows in portrait)
        val footer = LinearLayout(this).apply {
            orientation = if (isLandscape()) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            background = glassCard(14)
            setPadding(dp(12), dp(8), dp(if (isLandscape()) 84 else 12), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }

        tvHealthBadge = TextView(this).apply {
            text = "${getString(R.string.health_score_label)}: --"
            setTextColor(Color.parseColor("#34D399"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = pillDrawable(Color.parseColor("#0F2D25"), Color.parseColor("#34D399"))
            setPadding(dp(10), dp(5), dp(10), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) }
        }

        tvEngineStatus = TextView(this).apply {
            text = getString(R.string.engine_unknown)
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val scanNowBtn = Button(this).apply {
            text = getString(R.string.btn_scan_dtc)
            setTextColor(Color.parseColor("#0B1018"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = pillDrawable(Color.parseColor("#38BDF8"))
            minHeight = 0
            minimumHeight = 0
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener {
                selectTab(1)
                runDtcScan()
            }
        }

        val saveBtn = Button(this).apply {
            text = getString(R.string.btn_save_report)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            background = pillDrawable(Color.parseColor("#1E293B"), Color.parseColor("#334155"))
            minHeight = 0
            minimumHeight = 0
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { saveCurrentReportAndOpenTab() }
        }

        if (isLandscape()) {
            footer.addView(tvHealthBadge)
            footer.addView(tvEngineStatus)
            footer.addView(scanNowBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) })
            footer.addView(saveBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        } else {
            val statusRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
            }
            statusRow.addView(tvHealthBadge)
            statusRow.addView(tvEngineStatus)

            val btnsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            btnsRow.addView(scanNowBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
            btnsRow.addView(saveBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            footer.addView(statusRow)
            footer.addView(btnsRow)
        }
        wrapper.addView(footer)

        return wrapper
    }

    private fun buildMetricCard(
        title: String,
        accentHex: String,
        withSubtitle: Boolean
    ): Triple<LinearLayout, TextView, TextView?> {
        val density = resources.displayMetrics.density
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            background = glassCard(14, Color.parseColor(accentHex))
            setPadding(dp(14), dp(8), dp(14), dp(8))
            minimumHeight = dp(74)
        }
        val titleTv = TextView(this).apply {
            text = title
            setTextColor(mutedInk())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        val valueTv = TextView(this).apply {
            text = getString(R.string.not_available)
            setTextColor(primaryInk())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            textDirection = View.TEXT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(2) }
        }
        card.addView(titleTv)
        card.addView(valueTv)

        var subTv: TextView? = null
        if (withSubtitle) {
            subTv = TextView(this).apply {
                text = ""
                setTextColor(Color.parseColor("#34D399"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            }
            card.addView(subTv)
        }
        return Triple(card, valueTv, subTv)
    }

    private fun buildDtcsTab(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }

        val scanBtn = Button(this).apply {
            text = getString(R.string.btn_scan_dtc)
            setTextColor(Color.parseColor("#0B1018"))
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = pillDrawable(Color.parseColor("#38BDF8"))
            setPadding(dp(18), dp(10), dp(18), dp(10))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(10)
            }
            setOnClickListener { runDtcScan() }
        }

        val clearBtn = Button(this).apply {
            text = getString(R.string.btn_clear_dtc)
            setTextColor(Color.parseColor("#FCA5A5"))
            background = pillDrawable(Color.parseColor("#2A151B"), Color.parseColor("#EF4444"))
            setPadding(dp(18), dp(10), dp(18), dp(10))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { confirmAndClearDtcs() }
        }

        actionsRow.addView(scanBtn)
        actionsRow.addView(clearBtn)
        root.addView(actionsRow)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        dtcListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(dtcListContainer)
        root.addView(scroll)
        return root
    }

    private fun buildReadinessTab(): View {
        val density = resources.displayMetrics.density
        val scroll = ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // Vehicle Profile + Adapter Card
        val infoCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassCardDrawable(dp(14).toFloat(), density, Color.parseColor("#38BDF8"))
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }

        val infoHdrRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        infoHdrRow.addView(TextView(this).apply {
            text = getString(R.string.adapter_info_title)
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        infoHdrRow.addView(Button(this).apply {
            text = getString(R.string.btn_manual_vin)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            minHeight = 0; minimumHeight = 0
            background = pillDrawable(Color.parseColor("#1E293B"), Color.parseColor("#38BDF8"))
            setPadding(dp(10), dp(5), dp(10), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) }
            setOnClickListener { showManualVinDialog() }
        })
        infoHdrRow.addView(Button(this).apply {
            text = getString(R.string.btn_copy_profile)
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            minHeight = 0; minimumHeight = 0
            background = pillDrawable(Color.parseColor("#182334"), Color.parseColor("#334155"))
            setPadding(dp(10), dp(5), dp(10), dp(5))
            setOnClickListener {
                val txt = activeVehicle?.formattedSummary(isAr()).orEmpty().ifBlank { adapterInfoText.text.toString() }
                copyToClipboard("Vehicle Profile", txt, getString(R.string.profile_copied))
            }
        })
        infoCard.addView(infoHdrRow)

        adapterInfoText = TextView(this).apply {
            text = getString(R.string.connect_first)
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        infoCard.addView(adapterInfoText)
        col.addView(infoCard)

        // Pre-Purchase Check & I/M Readiness Card
        val readinessCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassCardDrawable(dp(14).toFloat(), density)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        readinessCard.addView(TextView(this).apply {
            text = getString(R.string.readiness_title)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })

        prePurchaseBanner = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8); bottomMargin = dp(6) }
        }
        readinessCard.addView(prePurchaseBanner)

        milStatusText = TextView(this).apply {
            text = ""
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4); bottomMargin = dp(8) }
        }
        readinessCard.addView(milStatusText)

        readinessListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        readinessCard.addView(readinessListContainer)
        col.addView(readinessCard)

        scroll.addView(col)
        return scroll
    }

    private fun buildReportsTab(): View {
        val scroll = ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        reportsListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(reportsListContainer)
        return scroll
    }

    private fun selectTab(idx: Int) {
        activeTab = idx
        gaugesTabView.visibility = if (idx == 0) View.VISIBLE else View.GONE
        dtcsTabView.visibility = if (idx == 1) View.VISIBLE else View.GONE
        readinessTabView.visibility = if (idx == 2) View.VISIBLE else View.GONE
        reportsTabView.visibility = if (idx == 3) View.VISIBLE else View.GONE

        tabButtons.forEachIndexed { i, btn ->
            val sel = i == idx
            btn.setTextColor(if (sel) Color.parseColor("#0B1018") else primaryInk())
            btn.background = pillDrawable(if (sel) Color.parseColor("#38BDF8") else tabIdleFill())
        }

        if (idx == 2 && elm.isConnected()) {
            refreshReadinessFromEcu()
        } else if (idx == 3) {
            refreshReportsUi()
        }
    }

    // ==================== IN-APP ADAPTER DISCOVERY, PAIRING & AUTO-RECONNECT ====================
    private fun attemptAutoReconnectIfEnabled() {
        if (!DriveScanPrefs.isAutoReconnect(this) || elm.isConnected()) return
        val last = DriveScanPrefs.getLastAdapter(this) ?: return
        if (last.type == "WIFI") {
            val parts = last.address.split(":")
            val host = parts.getOrNull(0) ?: return
            val port = parts.getOrNull(1)?.toIntOrNull() ?: 35000
            connectToWifi(host, port)
        } else {
            if (!hasBluetoothPermissions()) return
            @Suppress("DEPRECATION")
            val bt = BluetoothAdapter.getDefaultAdapter() ?: return
            if (!bt.isEnabled) return
            try {
                val dev = bt.getRemoteDevice(last.address)
                if (last.type == "BLE") connectToBleDevice(dev) else connectToBtDevice(dev)
            } catch (_: Exception) {
            }
        }
    }

    private fun hasBluetoothPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun openConnectFlow() {
        if (!hasBluetoothPermissions()) {
            val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
            } else {
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            ActivityCompat.requestPermissions(this, perms, REQ_BT_PERMS)
            return
        }

        @Suppress("DEPRECATION")
        val bt = BluetoothAdapter.getDefaultAdapter()
        if (bt != null && !bt.isEnabled) {
            Toast.makeText(this, getString(R.string.bt_disabled), Toast.LENGTH_SHORT).show()
            try {
                @SuppressLint("MissingPermission")
                val enableIntent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
                @Suppress("DEPRECATION")
                startActivityForResult(enableIntent, REQ_ENABLE_BT)
                return
            } catch (_: Exception) {
            }
        }
        showConnectAndPairDialog()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_BT_PERMS && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            openConnectFlow()
        }
    }

    @SuppressLint("MissingPermission")
    private fun showConnectAndPairDialog() {
        unregisterDiscoveryReceiver()
        discoveredDevices.clear()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(dp(16), dp(14), dp(16), dp(12))
        }

        // Settings switches inside Connect dialog
        val autoSwitch = Switch(this).apply {
            text = getString(R.string.auto_reconnect_lbl)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            isChecked = DriveScanPrefs.isAutoReconnect(this@MainActivity)
            setOnCheckedChangeListener { _, checked -> DriveScanPrefs.setAutoReconnect(this@MainActivity, checked) }
        }
        val vinSwitch = Switch(this).apply {
            text = getString(R.string.online_vin_lbl)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            isChecked = DriveScanPrefs.isOnlineVinEnabled(this@MainActivity)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
            setOnCheckedChangeListener { _, checked -> DriveScanPrefs.setOnlineVinEnabled(this@MainActivity, checked) }
        }
        root.addView(autoSwitch)
        root.addView(vinSwitch)

        // Action row: Scan Nearby + Wi-Fi OBD2 + System BT Settings
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        val scanBtn = Button(this).apply {
            text = getString(R.string.btn_scan_nearby)
            setTextColor(Color.parseColor("#0B1018"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            background = pillDrawable(Color.parseColor("#38BDF8"))
            minHeight = 0; minimumHeight = 0
            setPadding(dp(10), dp(7), dp(10), dp(7))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
            setOnClickListener { startNearbyBtDiscovery() }
        }
        val scanBleBtn = Button(this).apply {
            text = getString(R.string.btn_scan_ble)
            setTextColor(Color.parseColor("#0B1018"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            background = pillDrawable(Color.parseColor("#34D399"))
            minHeight = 0; minimumHeight = 0
            setPadding(dp(8), dp(7), dp(8), dp(7))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(5) }
            setOnClickListener { startNearbyBleScan() }
        }
        val wifiBtn = Button(this).apply {
            text = getString(R.string.btn_wifi_connect)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            background = pillDrawable(Color.parseColor("#1E293B"), Color.parseColor("#34D399"))
            minHeight = 0; minimumHeight = 0
            setPadding(dp(8), dp(7), dp(8), dp(7))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(5) }
            setOnClickListener {
                connectDialogRef?.dismiss()
                showWifiConnectDialog()
            }
        }
        val btSettingsBtn = Button(this).apply {
            text = getString(R.string.btn_bt_settings)
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            background = pillDrawable(Color.parseColor("#182334"), Color.parseColor("#334155"))
            minHeight = 0; minimumHeight = 0
            setPadding(dp(8), dp(7), dp(8), dp(7))
            setOnClickListener {
                try { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } catch (_: Exception) {}
            }
        }
        btnRow.addView(scanBtn)
        btnRow.addView(scanBleBtn)
        btnRow.addView(wifiBtn)
        btnRow.addView(btSettingsBtn)
        root.addView(btnRow)

        root.addView(TextView(this).apply {
            text = getString(R.string.pin_hint)
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        })

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(250))
        }
        val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // Saved & Paired Adapters
        listCol.addView(TextView(this).apply {
            text = getString(R.string.saved_devices_hdr)
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) }
        })

        val saved = DriveScanPrefs.getSavedAdapters(this)
        val shownAddrs = mutableSetOf<String>()
        for (sa in saved) {
            shownAddrs.add(sa.address)
            val iconTag = when (sa.type) {
                "WIFI" -> "📶 [Wi-Fi OBD]"
                "BLE" -> "⚡ [BLE 4/5 OBD]"
                else -> "★ [OBD]"
            }
            listCol.addView(buildDeviceRow("$iconTag  ${sa.name}", sa.address, highlighted = true) {
                connectDialogRef?.dismiss()
                when (sa.type) {
                    "WIFI" -> {
                        val p = sa.address.split(":")
                        connectToWifi(p[0], p.getOrNull(1)?.toIntOrNull() ?: 35000)
                    }
                    "BLE" -> {
                        @Suppress("DEPRECATION")
                        val dev = BluetoothAdapter.getDefaultAdapter()?.getRemoteDevice(sa.address)
                        if (dev != null) connectToBleDevice(dev)
                    }
                    else -> {
                        @Suppress("DEPRECATION")
                        val dev = BluetoothAdapter.getDefaultAdapter()?.getRemoteDevice(sa.address)
                        if (dev != null) connectToBtDevice(dev)
                    }
                }
            })
        }

        @Suppress("DEPRECATION")
        val bonded = BluetoothAdapter.getDefaultAdapter()?.bondedDevices?.toList().orEmpty().sortedByDescending {
            val n = (it.name ?: "").uppercase()
            if (isLikelyObdName(n)) 1 else 0
        }
        for (dev in bonded) {
            if (shownAddrs.contains(dev.address)) continue
            val isObd = isLikelyObdName((dev.name ?: "").uppercase())
            val prefix = if (isObd) "🔌 [OBD] " else "ᛒ "
            listCol.addView(buildDeviceRow("$prefix${dev.name ?: "Bluetooth"}", dev.address, highlighted = isObd) {
                connectDialogRef?.dismiss()
                connectToBtDevice(dev)
            })
        }

        // Discovered Nearby Section
        listCol.addView(TextView(this).apply {
            text = getString(R.string.nearby_devices_hdr)
            setTextColor(Color.parseColor("#34D399"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10); bottomMargin = dp(6) }
        })
        nearbyListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listCol.addView(nearbyListContainer)

        scroll.addView(listCol)
        root.addView(scroll)

        val dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.connect_dialog_title))
            .setView(root)
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .create()
        dialog.setOnDismissListener { unregisterDiscoveryReceiver() }
        connectDialogRef = dialog
        dialog.show()
    }

    private fun isLikelyObdName(upper: String): Boolean {
        return upper.contains("OBD") || upper.contains("ELM") || upper.contains("V-LINK") ||
            upper.contains("VLINKER") || upper.contains("VGATE") || upper.contains("VEEPEAK") ||
            upper.contains("KONNWEI") || upper.contains("CARISTA") || upper.contains("TOPDON") ||
            upper.contains("TOPSCAN") || upper.contains("OBDLINK") || upper.contains("SCAN")
    }

    private fun buildDeviceRow(title: String, sub: String, highlighted: Boolean, onClick: () -> Unit): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = pillDrawable(
                if (highlighted) Color.parseColor("#16263A") else Color.parseColor("#141C2B"),
                if (highlighted) Color.parseColor("#38BDF8") else Color.parseColor("#26354D")
            )
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
            addView(TextView(this@MainActivity).apply {
                text = title
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            addView(TextView(this@MainActivity).apply {
                text = sub
                setTextColor(Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            })
            setOnClickListener { onClick() }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startNearbyBtDiscovery() {
        @Suppress("DEPRECATION")
        val bt = BluetoothAdapter.getDefaultAdapter() ?: return
        unregisterDiscoveryReceiver()
        discoveredDevices.clear()
        nearbyListContainer?.removeAllViews()

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == BluetoothDevice.ACTION_FOUND) {
                    @Suppress("DEPRECATION")
                    val dev = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
                    if (!discoveredDevices.containsKey(dev.address)) {
                        discoveredDevices[dev.address] = dev
                        val name = dev.name ?: "OBD / BT Device"
                        val isObd = isLikelyObdName(name.uppercase())
                        val tag = if (isObd) "🔌 [OBD] " else "ᛒ "
                        nearbyListContainer?.addView(buildDeviceRow("$tag$name", dev.address, highlighted = isObd) {
                            bt.cancelDiscovery()
                            if (dev.bondState != BluetoothDevice.BOND_BONDED) {
                                try { dev.createBond() } catch (_: Exception) {}
                                Toast.makeText(this@MainActivity, getString(R.string.pin_hint), Toast.LENGTH_LONG).show()
                            } else {
                                connectDialogRef?.dismiss()
                                connectToBtDevice(dev)
                            }
                        })
                    }
                }
            }
        }
        discoveryReceiver = receiver
        registerReceiver(receiver, IntentFilter(BluetoothDevice.ACTION_FOUND))
        if (bt.isDiscovering) bt.cancelDiscovery()
        bt.startDiscovery()
        Toast.makeText(this, getString(R.string.btn_scan_nearby) + "...", Toast.LENGTH_SHORT).show()
    }

    @SuppressLint("MissingPermission")
    private fun startNearbyBleScan() {
        @Suppress("DEPRECATION")
        val bt = BluetoothAdapter.getDefaultAdapter() ?: return
        val scanner = bt.bluetoothLeScanner ?: run {
            Toast.makeText(this, getString(R.string.not_available), Toast.LENGTH_SHORT).show()
            return
        }
        unregisterDiscoveryReceiver()
        discoveredDevices.clear()
        nearbyListContainer?.removeAllViews()

        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val dev = result.device ?: return
                val name = dev.name ?: result.scanRecord?.deviceName ?: return
                if (!discoveredDevices.containsKey("BLE:${dev.address}")) {
                    discoveredDevices["BLE:${dev.address}"] = dev
                    val isObd = isLikelyObdName(name.uppercase())
                    val tag = if (isObd) "⚡ [BLE OBD] " else "⚡ [BLE] "
                    runOnUiThread {
                        nearbyListContainer?.addView(buildDeviceRow("$tag$name", dev.address, highlighted = isObd) {
                            unregisterDiscoveryReceiver()
                            connectDialogRef?.dismiss()
                            connectToBleDevice(dev)
                        })
                    }
                }
            }
        }
        bleScanCallback = cb
        try {
            scanner.startScan(cb)
            Toast.makeText(this, getString(R.string.btn_scan_ble) + "...", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    private fun unregisterDiscoveryReceiver() {
        discoveryReceiver?.let {
            try { unregisterReceiver(it) } catch (_: Exception) {}
        }
        discoveryReceiver = null
        bleScanCallback?.let { cb ->
            try {
                @Suppress("DEPRECATION")
                BluetoothAdapter.getDefaultAdapter()?.bluetoothLeScanner?.stopScan(cb)
            } catch (_: Exception) {}
        }
        bleScanCallback = null
        try {
            @Suppress("DEPRECATION")
            BluetoothAdapter.getDefaultAdapter()?.cancelDiscovery()
        } catch (_: Exception) {}
    }

    private fun showWifiConnectDialog() {
        val input = EditText(this).apply {
            setText("192.168.0.10:35000")
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.btn_wifi_connect))
            .setView(input)
            .setPositiveButton(getString(R.string.btn_connect)) { _, _ ->
                val parts = input.text.toString().trim().split(":")
                val host = parts.getOrNull(0) ?: "192.168.0.10"
                val port = parts.getOrNull(1)?.toIntOrNull() ?: 35000
                connectToWifi(host, port)
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun showManualVinDialog() {
        val input = EditText(this).apply {
            hint = "1HGCR2F3..."
            setText(activeVehicle?.vin ?: elm.adapterInfo.vin)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#94A3B8"))
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.btn_manual_vin))
            .setView(input)
            .setPositiveButton(getString(R.string.welcome_start)) { _, _ ->
                val vin = input.text.toString().trim()
                if (vin.length >= 11) {
                    decodeVehicleInBackground(vin)
                }
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    @SuppressLint("MissingPermission")
    private fun connectToBtDevice(device: BluetoothDevice) {
        statusPill.text = getString(R.string.status_connecting)
        statusPill.setTextColor(Color.parseColor("#FBBF24"))
        connectBtn.isEnabled = false
        minVolt = null; maxVolt = null

        Thread {
            val res = elm.connect(device)
            runOnUiThread {
                connectBtn.isEnabled = true
                if (res.isSuccess) {
                    DriveScanPrefs.saveAdapter(
                        this,
                        SavedAdapter(device.name ?: "ELM327", device.address, "BT")
                    )
                    onAdapterConnected(res.getOrNull()!!)
                } else {
                    refreshConnectionUi()
                    Toast.makeText(this, res.exceptionOrNull()?.message ?: getString(R.string.status_disconnected), Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    @SuppressLint("MissingPermission")
    private fun connectToBleDevice(device: BluetoothDevice) {
        statusPill.text = getString(R.string.status_connecting)
        statusPill.setTextColor(Color.parseColor("#FBBF24"))
        connectBtn.isEnabled = false
        minVolt = null; maxVolt = null

        Thread {
            val res = elm.connectBle(this, device)
            runOnUiThread {
                connectBtn.isEnabled = true
                if (res.isSuccess) {
                    DriveScanPrefs.saveAdapter(
                        this,
                        SavedAdapter(device.name ?: "BLE OBD", device.address, "BLE")
                    )
                    onAdapterConnected(res.getOrNull()!!)
                } else {
                    refreshConnectionUi()
                    Toast.makeText(this, res.exceptionOrNull()?.message ?: getString(R.string.status_disconnected), Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun connectToWifi(host: String, port: Int) {
        statusPill.text = getString(R.string.status_connecting)
        statusPill.setTextColor(Color.parseColor("#FBBF24"))
        connectBtn.isEnabled = false
        minVolt = null; maxVolt = null

        Thread {
            val res = elm.connectWifi(host, port)
            runOnUiThread {
                connectBtn.isEnabled = true
                if (res.isSuccess) {
                    DriveScanPrefs.saveAdapter(this, SavedAdapter("Wi-Fi OBD", "$host:$port", "WIFI"))
                    onAdapterConnected(res.getOrNull()!!)
                } else {
                    refreshConnectionUi()
                    Toast.makeText(this, res.exceptionOrNull()?.message ?: getString(R.string.status_disconnected), Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun onAdapterConnected(info: AdapterProbeInfo) {
        refreshConnectionUi()
        if (info.vin.isNotBlank()) {
            decodeVehicleInBackground(info.vin)
        }
        elm.startPolling(
            onUpdate = { t -> runOnUiThread { updateTelemetryUi(t) } },
            onDisconnected = { runOnUiThread { refreshConnectionUi() } }
        )
        refreshReadinessFromEcu()
    }

    private fun decodeVehicleInBackground(vin: String) {
        val allowOnline = DriveScanPrefs.isOnlineVinEnabled(this)
        Thread {
            val profile = VehicleVinDecoder.decode(this, vin, allowOnline)
            runOnUiThread {
                activeVehicle = profile
                refreshConnectionUi()
                refreshReadinessUi()
            }
        }.start()
    }

    private fun refreshConnectionUi() {
        val vehTitle = activeVehicle?.displayTitle().orEmpty()
        if (vehTitle.isNotBlank()) {
            vehicleBadgeTv.text = vehTitle
            vehicleBadgeTv.visibility = View.VISIBLE
        } else {
            vehicleBadgeTv.visibility = View.GONE
        }

        if (elm.isConnected()) {
            statusPill.text = getString(R.string.status_connected, elm.adapterInfo.deviceName.ifBlank { "ELM327" })
            statusPill.setTextColor(Color.parseColor("#34D399"))
            statusPill.background = pillDrawable(Color.parseColor("#0F2D25"), Color.parseColor("#34D399"))
            connectBtn.text = getString(R.string.btn_disconnect)
            connectBtn.setTextColor(Color.parseColor("#FCA5A5"))
            connectBtn.background = pillDrawable(Color.parseColor("#2A151B"), Color.parseColor("#EF4444"))
        } else {
            statusPill.text = getString(R.string.status_disconnected)
            statusPill.setTextColor(Color.parseColor("#94A3B8"))
            statusPill.background = pillDrawable(Color.parseColor("#182334"), Color.parseColor("#334155"))
            connectBtn.text = getString(R.string.btn_connect)
            connectBtn.setTextColor(Color.parseColor("#0B1018"))
            connectBtn.background = pillDrawable(Color.parseColor("#38BDF8"))
            safetyAlertBanner.visibility = View.GONE
        }
        refreshReadinessUi()
    }

    private fun updateTelemetryUi(t: LiveTelemetry) {
        lastTelemetry = t
        val na = getString(R.string.not_available)
        rpmGauge.setValue(t.rpm?.toFloat())
        speedGauge.setValue(t.speedKmh?.toFloat())
        tvCoolant.text = t.coolantC?.let { "$it °C" } ?: na
        tvBattery.text = t.batteryVoltage?.let { String.format(Locale.US, "%.1f V", it) } ?: na
        tvLoad.text = t.engineLoadPct?.let { "$it %" } ?: na
        tvFuelTrim.text = t.shortFuelTrimPct?.let {
            val sign = if (it >= 0) "+" else ""
            String.format(Locale.US, "%s%.1f %%", sign, it)
        } ?: na
        tvThrottle.text = t.throttlePct?.let { "$it %" } ?: na
        tvIat.text = t.intakeAirC?.let { "$it °C" } ?: na

        // Track min/max voltage for Battery & Alternator test
        t.batteryVoltage?.let { v ->
            minVolt = if (minVolt == null) v else minOf(minVolt!!, v)
            maxVolt = if (maxVolt == null) v else maxOf(maxVolt!!, v)
        }

        // Evaluate Health Score + Battery/Alternator Verdict + Early Driving Safety Alerts
        val health = HealthEvaluator.evaluate(t, lastReadiness, lastDtcs, minVolt, maxVolt)
        tvBatterySub.text = if (isAr()) health.batteryVerdictAr else health.batteryVerdictEn
        tvHealthBadge.text = "${getString(R.string.health_score_label)}: ${health.score}%"
        tvHealthBadge.setTextColor(health.color)
        tvHealthBadge.background = pillDrawable(Color.parseColor("#131C2B"), health.color)

        val alert = if (isAr()) health.safetyAlertAr else health.safetyAlertEn
        if (alert != null) {
            safetyAlertBanner.text = "⚠  $alert"
            safetyAlertBanner.visibility = View.VISIBLE
        } else {
            safetyAlertBanner.visibility = View.GONE
        }
    }

    // ==================== DTC SCAN & CLEAR ====================
    private fun runDtcScan() {
        if (!elm.isConnected()) {
            Toast.makeText(this, getString(R.string.connect_first), Toast.LENGTH_SHORT).show()
            return
        }
        elm.stopPolling()
        Toast.makeText(this, getString(R.string.btn_scan_dtc) + "...", Toast.LENGTH_SHORT).show()
        Thread {
            val codes = try { elm.readAllDtcs() } catch (_: Exception) { emptyList() }
            val readiness = try { elm.readReadiness() } catch (_: Exception) { lastReadiness }
            runOnUiThread {
                lastDtcs = codes
                lastReadiness = readiness
                dtcScannedOnce = true
                refreshDtcUi()
                refreshReadinessUi()
                if (elm.isConnected()) {
                    elm.startPolling(
                        onUpdate = { t -> runOnUiThread { updateTelemetryUi(t) } },
                        onDisconnected = { runOnUiThread { refreshConnectionUi() } }
                    )
                }
            }
        }.start()
    }

    private fun confirmAndClearDtcs() {
        if (!elm.isConnected()) {
            Toast.makeText(this, getString(R.string.connect_first), Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.clear_confirm_title))
            .setMessage(getString(R.string.clear_confirm_msg))
            .setPositiveButton(getString(R.string.btn_confirm)) { _, _ ->
                elm.stopPolling()
                Thread {
                    val ok = try { elm.clearDtcs() } catch (_: Exception) { false }
                    runOnUiThread {
                        if (ok) {
                            lastDtcs = emptyList()
                            dtcScannedOnce = true
                            refreshDtcUi()
                            Toast.makeText(this, getString(R.string.dtc_cleared), Toast.LENGTH_SHORT).show()
                        }
                        if (elm.isConnected()) {
                            elm.startPolling(
                                onUpdate = { t -> runOnUiThread { updateTelemetryUi(t) } },
                                onDisconnected = { runOnUiThread { refreshConnectionUi() } }
                            )
                        }
                    }
                }.start()
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun refreshDtcUi() {
        val density = resources.displayMetrics.density
        if (!dtcScannedOnce) {
            tvEngineStatus.text = getString(R.string.engine_unknown)
            tvEngineStatus.setTextColor(Color.parseColor("#94A3B8"))
        } else if (lastDtcs.isEmpty()) {
            tvEngineStatus.text = getString(R.string.engine_ok)
            tvEngineStatus.setTextColor(Color.parseColor("#34D399"))
        } else {
            tvEngineStatus.text = getString(R.string.engine_dtcs, lastDtcs.size)
            tvEngineStatus.setTextColor(Color.parseColor("#F87171"))
        }

        dtcListContainer.removeAllViews()
        if (!dtcScannedOnce || lastDtcs.isEmpty()) {
            dtcListContainer.addView(TextView(this).apply {
                text = if (!dtcScannedOnce) getString(R.string.engine_unknown) else getString(R.string.engine_ok)
                setTextColor(if (!dtcScannedOnce) Color.parseColor("#94A3B8") else Color.parseColor("#34D399"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(36), dp(16), dp(36))
            })
            return
        }

        for (d in lastDtcs) {
            val accent = when (d.severity) {
                "high" -> Color.parseColor("#EF4444")
                "medium" -> Color.parseColor("#F59E0B")
                else -> Color.parseColor("#38BDF8")
            }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = GlassCardDrawable(dp(14).toFloat(), density, accent, highlighted = true)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }
            card.addView(TextView(this).apply {
                text = "${d.code}  •  ${d.category.uppercase()}"
                setTextColor(accent)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            card.addView(TextView(this).apply {
                text = if (isAr()) d.titleAr else d.titleEn
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) }
            })
            if (isAr()) {
                card.addView(TextView(this).apply {
                    text = d.titleEn
                    setTextColor(Color.parseColor("#94A3B8"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                })
            }
            dtcListContainer.addView(card)
        }
    }

    // ==================== PRE-PURCHASE & READINESS ====================
    private fun refreshReadinessFromEcu() {
        if (!elm.isConnected()) return
        Thread {
            val r = try { elm.readReadiness() } catch (_: Exception) { return@Thread }
            runOnUiThread {
                lastReadiness = r
                refreshReadinessUi()
            }
        }.start()
    }

    private fun refreshReadinessUi() {
        val sb = StringBuilder()
        activeVehicle?.formattedSummary(isAr())?.takeIf { it.isNotBlank() }?.let {
            sb.append(it).append("\n\n")
        }
        if (elm.isConnected()) {
            val info = elm.adapterInfo
            sb.append("ELM: ${info.elmVersion}  |  Protocol: ${info.protocol}\n")
            sb.append("Supported PIDs: ${info.supportedPids.size}")
            lastReadiness.distanceSinceClearedKm?.let { dist ->
                sb.append("\n").append(getString(R.string.dist_cleared_lbl, dist))
            }
        } else if (sb.isEmpty()) {
            sb.append(getString(R.string.connect_first))
        }
        adapterInfoText.text = sb.toString().trim()

        if (!elm.isConnected()) {
            prePurchaseBanner.visibility = View.GONE
            milStatusText.text = ""
            readinessListContainer.removeAllViews()
            return
        }

        // Pre-purchase recent-clear detection banner
        val dist = lastReadiness.distanceSinceClearedKm
        if (HealthEvaluator.isSuspiciousRecentClear(lastReadiness) && dist != null) {
            prePurchaseBanner.text = "⚠  " + getString(R.string.prepurchase_warn, dist)
            prePurchaseBanner.setTextColor(Color.parseColor("#FEF3C7"))
            prePurchaseBanner.background = pillDrawable(Color.parseColor("#78350F"), Color.parseColor("#F59E0B"))
            prePurchaseBanner.visibility = View.VISIBLE
        } else if (lastReadiness.monitors.isNotEmpty()) {
            prePurchaseBanner.text = "✓  " + getString(R.string.prepurchase_ok)
            prePurchaseBanner.setTextColor(Color.parseColor("#D1FAE5"))
            prePurchaseBanner.background = pillDrawable(Color.parseColor("#064E3B"), Color.parseColor("#34D399"))
            prePurchaseBanner.visibility = View.VISIBLE
        } else {
            prePurchaseBanner.visibility = View.GONE
        }

        milStatusText.text = if (lastReadiness.milOn) getString(R.string.mil_on) else getString(R.string.mil_off)
        milStatusText.setTextColor(if (lastReadiness.milOn) Color.parseColor("#F87171") else Color.parseColor("#34D399"))

        readinessListContainer.removeAllViews()
        for (m in lastReadiness.monitors) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(7), dp(8), dp(7))
            }
            row.addView(TextView(this).apply {
                text = if (isAr()) m.nameAr else m.nameEn
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(this).apply {
                text = if (m.ready) getString(R.string.ready_ok) else getString(R.string.ready_not)
                setTextColor(if (m.ready) Color.parseColor("#34D399") else Color.parseColor("#FBBF24"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            readinessListContainer.addView(row)
        }
    }

    // ==================== REPORTS ====================
    private fun saveCurrentReportAndOpenTab() {
        ReportManager.saveReport(this, elm.adapterInfo, activeVehicle, lastTelemetry, lastReadiness, lastDtcs)
        Toast.makeText(this, getString(R.string.report_saved), Toast.LENGTH_SHORT).show()
        selectTab(3)
        refreshReportsUi()
    }

    private fun refreshReportsUi() {
        val density = resources.displayMetrics.density
        val reports = ReportManager.getReports(this)
        reportsListContainer.removeAllViews()
        if (reports.isEmpty()) {
            reportsListContainer.addView(TextView(this).apply {
                text = getString(R.string.no_reports)
                setTextColor(Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(36), dp(16), dp(36))
            })
            return
        }

        for (r in reports) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GlassCardDrawable(dp(14).toFloat(), density)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }

            val infoCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val titleLine = if (r.vehicleTitle.isNotBlank()) "${r.vehicleTitle}  •  ${r.timestampText}" else "${r.timestampText}  •  ${r.deviceName}"
            infoCol.addView(TextView(this).apply {
                text = titleLine
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            val volt = r.batteryVoltage?.let { String.format(Locale.US, "%.1fV", it) } ?: "--"
            val cool = r.coolantC?.let { "$it°C" } ?: "--"
            infoCol.addView(TextView(this).apply {
                text = "DTC: ${r.dtcs.size}  |  $volt  |  $cool  |  ${r.protocol.ifBlank { "OBD-II" }}"
                setTextColor(Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            })

            val exportPdfBtn = Button(this).apply {
                text = getString(R.string.btn_export_pdf)
                setTextColor(Color.parseColor("#0B1018"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                background = pillDrawable(Color.parseColor("#34D399"))
                minHeight = 0; minimumHeight = 0
                setPadding(dp(11), dp(6), dp(11), dp(6))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) }
                setOnClickListener {
                    pendingExportReport = r
                    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_TITLE, "DriveScan-Report-${r.id}.pdf")
                    }
                    try {
                        @Suppress("DEPRECATION")
                        startActivityForResult(intent, REQ_EXPORT_PDF)
                    } catch (_: Exception) {
                        Toast.makeText(this@MainActivity, getString(R.string.not_available), Toast.LENGTH_SHORT).show()
                    }
                }
            }

            val exportBtn = Button(this).apply {
                text = getString(R.string.btn_export_html)
                setTextColor(Color.parseColor("#0B1018"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                background = pillDrawable(Color.parseColor("#38BDF8"))
                minHeight = 0; minimumHeight = 0
                setPadding(dp(11), dp(6), dp(11), dp(6))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) }
                setOnClickListener {
                    pendingExportReport = r
                    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "text/html"
                        putExtra(Intent.EXTRA_TITLE, "DriveScan-Report-${r.id}.html")
                    }
                    try {
                        @Suppress("DEPRECATION")
                        startActivityForResult(intent, REQ_EXPORT_HTML)
                    } catch (_: Exception) {
                        Toast.makeText(this@MainActivity, getString(R.string.not_available), Toast.LENGTH_SHORT).show()
                    }
                }
            }

            val delBtn = Button(this).apply {
                text = getString(R.string.btn_delete)
                setTextColor(Color.parseColor("#FCA5A5"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                background = pillDrawable(Color.parseColor("#2A151B"), Color.parseColor("#EF4444"))
                minHeight = 0; minimumHeight = 0
                setPadding(dp(10), dp(6), dp(10), dp(6))
                setOnClickListener {
                    ReportManager.deleteReport(this@MainActivity, r.id)
                    refreshReportsUi()
                }
            }

            card.addView(infoCol)
            card.addView(exportPdfBtn)
            card.addView(exportBtn)
            card.addView(delBtn)
            reportsListContainer.addView(card)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_ENABLE_BT && resultCode == Activity.RESULT_OK) {
            showConnectAndPairDialog()
        } else if (requestCode == REQ_EXPORT_HTML && resultCode == Activity.RESULT_OK) {
            val uri = data?.data ?: return
            val report = pendingExportReport ?: return
            try {
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(ReportManager.buildHtmlReport(report).toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, getString(R.string.report_saved), Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
            }
        } else if (requestCode == REQ_EXPORT_PDF && resultCode == Activity.RESULT_OK) {
            val uri = data?.data ?: return
            val report = pendingExportReport ?: return
            try {
                contentResolver.openOutputStream(uri)?.use { out ->
                    ReportManager.writePdfReport(report, out)
                }
                Toast.makeText(this, getString(R.string.report_saved), Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
            }
        }
    }
}
