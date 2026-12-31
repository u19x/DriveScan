package sa.drivescan.app

data class DtcInfo(
    val code: String,
    val category: String, // "stored", "pending", "permanent"
    val titleAr: String,
    val titleEn: String,
    val severity: String // "high", "medium", "low"
)

object DtcDictionary {
    private data class Entry(val ar: String, val en: String, val sev: String)

    private val CODES = mapOf(
        "P0100" to Entry("عطل دائرة حساس تدفق الهواء MAF", "Mass Air Flow (MAF) Circuit Malfunction", "medium"),
        "P0101" to Entry("قراءة غير طبيعية في حساس تدفق الهواء MAF", "MAF Circuit Range/Performance", "medium"),
        "P0102" to Entry("انخفاض اشارة حساس تدفق الهواء MAF", "MAF Circuit Low Input", "medium"),
        "P0106" to Entry("خلل في نطاق حساس ضغط المانيفولد MAP", "MAP Sensor Range/Performance", "medium"),
        "P0107" to Entry("انخفاض اشارة حساس ضغط المانيفولد MAP", "MAP Sensor Circuit Low", "medium"),
        "P0108" to Entry("ارتفاع اشارة حساس ضغط المانيفولد MAP", "MAP Sensor Circuit High", "medium"),
        "P0113" to Entry("ارتفاع اشارة حساس حرارة الهواء الداخل IAT", "Intake Air Temp Sensor High", "low"),
        "P0115" to Entry("عطل دائرة حساس حرارة سائل التبريد ECT", "Engine Coolant Temp Circuit", "high"),
        "P0117" to Entry("انخفاض جهد حساس حرارة المحرك", "Coolant Temp Circuit Low", "high"),
        "P0118" to Entry("ارتفاع جهد حساس حرارة المحرك", "Coolant Temp Circuit High", "high"),
        "P0122" to Entry("انخفاض اشارة حساس دعسة البنزين / الثروتل TPS", "Throttle Position Sensor Low", "high"),
        "P0123" to Entry("ارتفاع اشارة حساس الثروتل TPS", "Throttle Position Sensor High", "high"),
        "P0128" to Entry("حرارة سائل التبريد اقل من الطبيعي (بلف الحرارة الثرموستات)", "Coolant Thermostat Below Regulating Temp", "medium"),
        "P0130" to Entry("عطل حساس الاكسجين الامامي البنك 1", "O2 Sensor Circuit Bank 1 Sensor 1", "medium"),
        "P0131" to Entry("انخفاض جهد حساس الاكسجين الامامي البنك 1", "O2 Sensor Low Voltage B1S1", "medium"),
        "P0133" to Entry("بطء استجابة حساس الاكسجين البنك 1", "O2 Sensor Slow Response B1S1", "medium"),
        "P0134" to Entry("عدم وجود نشاط في حساس الاكسجين البنك 1", "O2 Sensor No Activity Detected B1S1", "medium"),
        "P0135" to Entry("عطل سخان حساس الاكسجين البنك 1", "O2 Sensor Heater Circuit B1S1", "medium"),
        "P0137" to Entry("انخفاض جهد حساس الاكسجين الخلفي البنك 1", "O2 Sensor Low Voltage B1S2", "low"),
        "P0138" to Entry("ارتفاع جهد حساس الاكسجين الخلفي البنك 1", "O2 Sensor High Voltage B1S2", "low"),
        "P0141" to Entry("عطل سخان حساس الاكسجين الخلفي البنك 1", "O2 Sensor Heater Circuit B1S2", "low"),
        "P0171" to Entry("خليط الوقود فقير (هواء زائد او تسريب هواء / ضعف طرمبة)", "System Too Lean Bank 1", "medium"),
        "P0172" to Entry("خليط الوقود غني (وقود زائد في الاحتراق)", "System Too Rich Bank 1", "medium"),
        "P0174" to Entry("خليط الوقود فقير البنك 2", "System Too Lean Bank 2", "medium"),
        "P0175" to Entry("خليط الوقود غني البنك 2", "System Too Rich Bank 2", "medium"),
        "P0201" to Entry("عطل دائرة بخاخ الوقود الاسطوانة 1", "Injector Circuit Cylinder 1", "high"),
        "P0202" to Entry("عطل دائرة بخاخ الوقود الاسطوانة 2", "Injector Circuit Cylinder 2", "high"),
        "P0203" to Entry("عطل دائرة بخاخ الوقود الاسطوانة 3", "Injector Circuit Cylinder 3", "high"),
        "P0204" to Entry("عطل دائرة بخاخ الوقود الاسطوانة 4", "Injector Circuit Cylinder 4", "high"),
        "P0300" to Entry("تفتفة عشوائية في عدة اسطوانات (بواجي / كويلات / وقود)", "Random/Multiple Cylinder Misfire", "high"),
        "P0301" to Entry("تفتفة وضعف احتراق في الاسطوانة 1", "Cylinder 1 Misfire Detected", "high"),
        "P0302" to Entry("تفتفة وضعف احتراق في الاسطوانة 2", "Cylinder 2 Misfire Detected", "high"),
        "P0303" to Entry("تفتفة وضعف احتراق في الاسطوانة 3", "Cylinder 3 Misfire Detected", "high"),
        "P0304" to Entry("تفتفة وضعف احتراق في الاسطوانة 4", "Cylinder 4 Misfire Detected", "high"),
        "P0305" to Entry("تفتفة وضعف احتراق في الاسطوانة 5", "Cylinder 5 Misfire Detected", "high"),
        "P0306" to Entry("تفتفة وضعف احتراق في الاسطوانة 6", "Cylinder 6 Misfire Detected", "high"),
        "P0325" to Entry("عطل حساس الطرق (النوك سنسر)", "Knock Sensor 1 Circuit", "medium"),
        "P0335" to Entry("عطل حساس الكرنك (عمود المرفق)", "Crankshaft Position Sensor Circuit", "high"),
        "P0340" to Entry("عطل حساس الكامات (عمود الكامشافت)", "Camshaft Position Sensor Circuit", "high"),
        "P0341" to Entry("خلل في توقيت او اشارة حساس الكامات", "Camshaft Position Sensor Range/Performance", "high"),
        "P0401" to Entry("ضعف تدفق نظام اعادة تدوير العادم EGR", "EGR Flow Insufficient", "low"),
        "P0420" to Entry("انخفاض كفاءة دبة التلوث (الكتلايزر) البنك 1", "Catalyst System Efficiency Below Threshold B1", "medium"),
        "P0430" to Entry("انخفاض كفاءة دبة التلوث (الكتلايزر) البنك 2", "Catalyst System Efficiency Below Threshold B2", "medium"),
        "P0440" to Entry("خلل عام في نظام تبخير الوقود EVAP", "EVAP Emission Control System Malfunction", "low"),
        "P0442" to Entry("تسريب صغير في نظام تبخير الوقود EVAP (غطاء التانكي)", "EVAP Small Leak Detected", "low"),
        "P0443" to Entry("عطل صمام تصريف بخار الوقود EVAP", "EVAP Purge Control Valve Circuit", "low"),
        "P0455" to Entry("تسريب كبير في نظام تبخير الوقود EVAP", "EVAP Gross Leak Detected", "low"),
        "P0456" to Entry("تسريب دقيق جدا في نظام تبخير الوقود EVAP", "EVAP Very Small Leak Detected", "low"),
        "P0500" to Entry("عطل حساس سرعة المركبة VSS", "Vehicle Speed Sensor Malfunction", "medium"),
        "P0505" to Entry("خلل في نظام ضبط سرعة الخمول (السلانسيه)", "Idle Air Control System", "medium"),
        "P0507" to Entry("ارتفاع دورات الخمول RPM اعلى من الطبيعي", "Idle Control System RPM Higher Than Expected", "low"),
        "P0562" to Entry("انخفاض جهد كهرباء النظام (البطارية او الدينمو)", "System Voltage Low", "high"),
        "P0563" to Entry("ارتفاع جهد كهرباء النظام (منظم الدينمو)", "System Voltage High", "high"),
        "P0606" to Entry("خلل في معالج كمبيوتر المحرك ECM/PCM", "ECM/PCM Processor Fault", "high"),
        "P0700" to Entry("تنبيه عام بوجود عطل في نظام القير (ناقل الحركة)", "Transmission Control System (MIL Request)", "high"),
        "P0715" to Entry("عطل حساس سرعة عمود الدخول في القير", "Input/Turbine Speed Sensor Circuit", "high"),
        "P0720" to Entry("عطل حساس سرعة عمود الخروج في القير", "Output Speed Sensor Circuit", "high"),
        "P0730" to Entry("نسبة تعشيق غير صحيحة في القير", "Incorrect Gear Ratio", "high"),
        "P0741" to Entry("خلل في اداء كلتش البطيخة (محول العزم)", "Torque Converter Clutch Solenoid Stuck Off", "high"),
        "P0750" to Entry("عطل حساس / سولينويد تبديل القير A", "Shift Solenoid A Malfunction", "high"),
        "P2135" to Entry("تعارض اشارة حساس الثروتل / دعسة البنزين", "Throttle/Pedal Position Sensor Correlation", "high"),
        "P2195" to Entry("حساس الاكسجين عالق على قراءة خليط فقير", "O2 Sensor Signal Biased/Stuck Lean B1S1", "medium"),
        "P2646" to Entry("خلل في نظام ضغط زيت VTEC (هوندا)", "Rocker Arm Actuator System Performance (VTEC)", "medium"),
        "U0100" to Entry("فقدان الاتصال بكمبيوتر المحرك ECM/PCM", "Lost Communication With ECM/PCM", "high"),
        "U0101" to Entry("فقدان الاتصال بكمبيوتر القير TCM", "Lost Communication With TCM", "high"),
        "U0121" to Entry("فقدان الاتصال بنظام الفرامل ABS", "Lost Communication With ABS Module", "high"),
        "U0155" to Entry("فقدان الاتصال بلوحة العدادات الطبلون", "Lost Communication With Instrument Cluster", "medium")
    )

    fun lookup(code: String, category: String): DtcInfo {
        val norm = code.uppercase().trim()
        val exact = CODES[norm]
        if (exact != null) {
            return DtcInfo(norm, category, exact.ar, exact.en, exact.sev)
        }
        val fallback = when {
            norm.startsWith("P01") || norm.startsWith("P02") ->
                Entry("عطل في نظام قياس الوقود والهواء", "Fuel and Air Metering System Fault", "medium")
            norm.startsWith("P03") ->
                Entry("عطل في نظام الاشعال او الاحتراق", "Ignition System or Misfire Fault", "high")
            norm.startsWith("P04") ->
                Entry("عطل في نظام الانبعاثات والكتلايزر او EVAP", "Auxiliary Emission Controls Fault", "low")
            norm.startsWith("P05") ->
                Entry("عطل في نظام السرعة والخمول او الكهرباء", "Vehicle Speed / Idle / Voltage Control Fault", "medium")
            norm.startsWith("P06") ->
                Entry("عطل في دوائر كمبيوتر المحرك", "Computer and Auxiliary Output Circuit Fault", "high")
            norm.startsWith("P07") || norm.startsWith("P08") ->
                Entry("عطل في نظام ناقل الحركة (القير)", "Transmission Control Fault", "high")
            norm.startsWith("P1") || norm.startsWith("P2") ->
                Entry("كود خاص بالشركة المصنعة لنظام المحرك", "Manufacturer-Specific Powertrain Code", "medium")
            norm.startsWith("C") ->
                Entry("عطل في نظام الهيكل او الفرامل ABS / التوازن", "Chassis / ABS / Stability System Code", "high")
            norm.startsWith("B") ->
                Entry("عطل في انظمة هيكل المقصورة والكهرباء الداخلية", "Body Electrical System Code", "low")
            norm.startsWith("U") ->
                Entry("عطل في شبكة الاتصال بين كمبيوترات المركبة CAN", "Network Communication (CAN Bus) Code", "medium")
            else ->
                Entry("كود تشخيصي عام للمركبة", "Generic OBD-II Diagnostic Code", "medium")
        }
        return DtcInfo(norm, category, fallback.ar, fallback.en, fallback.sev)
    }
}
