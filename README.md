<div align="center">

# DriveScan

### افحص مركبتك بوضوح وثقة — فحص وتشخيص ذكي للمركبات عبر OBD-II (ELM327)
**Smart, Ad-Free, Open-Source OBD-II Car Diagnostics for Android Head Units, Android Phones & Huawei (No GMS)**

![DriveScan Bilingual Infographic](screenshots/infographic-bilingual.jpg)

[![Release](https://img.shields.io/github/v/release/u19x/DriveScan?color=38BDF8&label=Latest%20APK)](https://github.com/u19x/DriveScan/releases/latest)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20%7C%20Huawei%20No--GMS-34D399)](https://github.com/u19x/DriveScan/releases/latest)
[![Zero Ads](https://img.shields.io/badge/Ads%20%26%20Subscriptions-Zero%20%7C%20100%25%20Free-0EA5E9)](#)
[![License: MIT](https://img.shields.io/badge/License-MIT-slate.svg)](LICENSE)

**مشروع فردي مستقل — Independent Solo Project**  
X (Twitter): **[@u199g](https://x.com/u199g)** • GitHub: **[@u19x](https://github.com/u19x)**

</div>

---

## التصميم الدعائي | Automotive Dashboard Showcase

![DriveScan Arabic Dashboard Promo](screenshots/hero-banner.jpg)

---

## صور حقيقية من التجربة الفعلية | Real In-Car & Smartphone Photos

> تم اختبار التطبيق فعلياً مع قطعة **ELM327 v2.1 Bluetooth** على شاشة سيارة **X-ALL (Allwinner A133 — Android 10)** في هوندا أكورد 2014، وعلى هاتف **Huawei Mate 20 Lite** (بدون خدمات جوجل).

| العدادات الحية على شاشة السيارة | فحص ما قبل الشراء والفحص الدوري (`5,897 كم`) |
| :---: | :---: |
| ![DriveScan Live Gauges](screenshots/real-car-gauges.jpg) | ![DriveScan Pre-Purchase Check](screenshots/real-car-inspection.jpg) |

| الواجهة الطولية على هاتف هواوي (Huawei) | قطعة الفحص المختبرة (ELM327 Bluetooth) |
| :---: | :---: |
| <img src="screenshots/real-huawei-portrait.jpg" width="280" alt="DriveScan Huawei Portrait" /> | <img src="screenshots/real-elm327-adapter.jpg" width="320" alt="ELM327 Adapter" /> |

---

## القطع والأجهزة المدعومة | Supported OBD-II Adapters

يدعم **DriveScan v1.2.0** جميع قطع الفحص القياسية بدءاً من **القطع الاقتصادية الرخيصة** وحتى **القطع الاستهلاكية والمتقدمة**:

| الفئة | نوع الاتصال | أبرز القطع المدعومة |
| :--- | :--- | :--- |
| **القطع الاقتصادية الرخيصة (الأكثر انتشاراً)** | Bluetooth Classic (SPP) | `ELM327 v2.1` و `ELM327 v1.5` (مع تصفية ذكية لبايتات الحشو `0x55/0xAA`) |
| **القطع الاستهلاكية والمتقدمة** | **Bluetooth BLE 4.0 / 5.0** | `Vgate iCar Pro BLE`، `Vgate vLinker`، `Veepeak OBDCheck BLE`، `OBDLink CX`، `Carista`، `KONNWEI BLE`، وقطع `TOPDON` المتوافقة مع ELM/OBD |
| **قطع الواي فاي** | **Wi-Fi OBD2 (TCP)** | جميع قطع `ELM327 Wi-Fi` (`192.168.0.10:35000` أو أي عنوان مخصص) |

*(ملاحظة تقنية: يعمل مع جميع القطع المتوافقة مع معيار `OBD-II / ELM327 AT`، أما القطع المشفّرة المغلقة الخاصة ببعض الشركات فلا تتيح اتصال التطبيقات الخارجية).*

---

## المميزات الرئيسية (العربية)

* **افحص مركبتك بنفسك بواجهة سهلة ومريحة:** يتضمن الخيارات الأساسية المعتادة مع تحسينات عملية مصممة للمبتدئ والمحترف، بواجهة **3D Liquid Glass** مع **زر تبديل فوري بين الوضع الليلي والنهاري (`☀ / ☾`)** وتجاوب تلقائي بين شاشات السيارات الأفقية والهواتف الطولية.
* **مؤشر صحة المركبة الذكي (`0–100%`):** تقييم فوري واضح يجمع حالة الحرارة والبطارية والدينمو وتصحيح الوقود والأعطال في نتيجة واحدة مفهومة.
* **فحص ما قبل شراء سيارة مستعملة (كشف مسح الأعطال):** يقرأ **المسافة منذ آخر مسح للأعطال (`PID 0131`)** وحساسات الفحص الدوري (`I/M Readiness`) والأكواد الدائمة (`Mode 0A`) لينبّه المشتري إذا تم تصفير الكمبيوتر مؤخراً قبل البيع.
* **فحص البطارية والدينمو السريع (`ATRV`):** يعرض الجهد الحقيقي (الأدنى / الحالي / الأعلى) مع حكم فوري على سلامة البطارية وكفاءة شحن الدينمو.
* **تنبيهات الحماية المبكرة أثناء القيادة:** تنبيه فوري واضح عند ارتفاع حرارة المحرك (`>= 103°C`) أو هبوط جهد الدينمو تحت `12.5V`.
* **قراءة ومسح الأعطال (`DTC`) بشرح عربي وإنجليزي مدمج:** متوافق مع قطع **`ELM327 v1.5` و `v2.1`** مع تصفية ذكية لبايتات حشو CAN (`0x55/0xAA`).
* **التعرّف التلقائي على المركبة وحفظ ملفها التعريفي:** يقرأ `VIN` تلقائياً ويجلب المواصفات مجاناً عبر NHTSA (مع فك شفرة WMI أوفلاين + خيار الإدخال اليدوي للسيارات القديمة ونسخ الملف التعريفي).
* **البحث والاقتران والاتصال التلقائي من داخل التطبيق:** يدعم **Bluetooth Classic** و **Wi-Fi OBD2** (`192.168.0.10:35000`) وحفظ الأجهزة والاتصال التلقائي عند الفتح.
* **حفظ السجلات وتصدير تقارير PDF و HTML مباشرة:** تصدير ملف **PDF** جاهز للطباعة أو المشاركة مع الميكانيكي، أو ملف **HTML** أنيق بضغطة واحدة.
* **مجاني ونظيف 100%:** بدون إعلانات، بدون اشتراكات، وبدون خدمات جوجل (**يعمل على هواتف هواوي وشاشات السيارات كافة**).

---

## Key Features (English)

* **Responsive 3D Liquid Glass UI:** Automatically adapts between landscape Android car head units and portrait smartphones (including **Huawei / HarmonyOS** with **zero Google Play Services**).
* **Vehicle Health Score (`0–100%`):** Instant, beginner-friendly overall health rating combining coolant temperature, battery/alternator voltage, fuel trim, MIL, and DTCs.
* **Pre-Purchase Used-Car Inspection:** Reads **Distance Since Codes Cleared (`PID 0131`)**, **I/M Readiness monitors (`PID 0101`)**, and **Permanent DTCs (`Mode 0A`)** to flag recently wiped fault codes before buying a used car.
* **Battery & Alternator Health Check (`ATRV`):** Tracks real-time min/current/max voltage with instant battery and charging verdicts.
* **Early Driving Safety Alerts:** Immediate visual warning if coolant temperature exceeds `103°C` or running voltage drops below `12.5V`.
* **Built-In Offline DTC Dictionary (Arabic & English):** Scans `Mode 03 / 07 / 0A` and clears DTCs (`Mode 04`) with safety confirmation, plus smart CAN padding filtering (`0x55 / 0xAA`) for `ELM327 v2.1` adapters.
* **Auto Vehicle Recognition (`VIN`):** Reads `Mode 09 PID 02`, decodes via free NHTSA vPIC API + offline WMI fallback, caches the vehicle profile locally, and supports manual VIN entry for older pre-2005 cars.
* **In-App Discovery, Pairing & Auto-Reconnect:** Supports **Bluetooth Classic SPP**, **Bluetooth Low Energy (BLE 4.0 / 5.0)** (`Vgate`, `Veepeak`, `OBDLink`, `vLinker`, `Carista`, `KONNWEI`, `TOPDON` ELM-compatible), and **Wi-Fi OBD2** (`192.168.0.10:35000`) with saved adapter auto-reconnect.
* **Day / Night Mode (`☀ / ☾`) & Direct PDF + HTML Report Export:** One-tap Day/Night theme switching and native A4 **PDF** + styled **HTML** diagnostic report export via Android SAF.

---

## التحميل والتثبيت | Download & Installation

1. حمّل أحدث نسخة موقّعة من صفحة الإصدارات الرسمية:  
   👉 **[Download Latest Signed APK (Releases)](https://github.com/u19x/DriveScan/releases/latest)**
2. ثبّت `DriveScan-v1.2.0-signed.apk` على شاشة السيارة أو هاتفك (أندرويد / هواوي).
3. وصّل قطعة `ELM327` (أو أي قطعة BLE / Wi-Fi مدعومة) في منفذ OBD-II، افتح **DriveScan**، واضغط **«اتصال واقتران»**.

### التحقق من سلامة الملف | Checksum Verification (`v1.2.0`)
* **File:** `DriveScan-v1.2.0-signed.apk`
* **APK SHA-256:** `79dabda19f5f9a75ced87b76dda188abe48a265dde9034dda3ba51edd715c02c`
* **Signing Certificate SHA-256:** `a119481b731cb246411c12a979b7bbedf98b03c29e22745c7eb3e171b1cd60ba`

---

> **تنبيه سلامة:** يرجى الاقتران والفحص ومسح الأعطال والمركبة متوقفة تماماً، وفصل قطعة `ELM327` بعد انتهاء الفحص للحفاظ على بطارية المركبة.
