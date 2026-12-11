package hu.gluko.teszt

/** Texts of the step, weight and blood pressure modules, one instance per language. */
class Tx3(
    val pageSteps: String, val pageWeight: String, val pageBp: String,
    val steps: String, val today: String, val goal: (Int) -> String, val goalReached: String, val stepsLeft: (Int) -> String,
    val avg7: String, val avg30: String, val goalDays: String, val days30: String, val goalLabel: String,
    val stepsNoPerm: String, val allow: String, val noStepSensor: String, val stepsStart: String,
    val add: String, val latest: String, val change: String, val bmi: String, val average: String,
    val heightAsk: String, val height: String, val noWeight: String, val inRange: String,
    val ranges: List<String>, val systolic: String, val diastolic: String, val pulse: String, val pulseAvg: String,
    val under140: String, val noBp: String, val time: String, val note: String, val save: String, val delete: String,
    val history: String, val secModules: String, val modulesText: String, val stepsShort: (Int) -> String,
    val badValue: String, val now: String,
    val reportHealth: String, val firstLast: String, val count: String, val stepsAvg: String,
    val kmNote: String,
)

val I18n.h: Tx3 get() = when (current) { Lang.HU -> HealthTexts.HU; Lang.EN -> HealthTexts.EN; Lang.DE -> HealthTexts.DE; Lang.CS -> HealthTexts.CS }

private fun n(v: Int) = I18n.num0(v)

object HealthTexts {
    val HU = Tx3(
        pageSteps = "Lépésszám", pageWeight = "Testsúly", pageBp = "Vérnyomás",
        steps = "lépés", today = "Ma", goal = { "Napi cél: ${n(it)}" }, goalReached = "Napi cél teljesítve",
        stepsLeft = { "Még ${n(it)} lépés a célig" },
        avg7 = "7 napos átlag", avg30 = "30 napos átlag", goalDays = "Cél teljesítve", days30 = "az utóbbi 30 napban",
        goalLabel = "Napi minimum",
        stepsNoPerm = "A lépésszámláláshoz engedély kell (fizikai aktivitás).", allow = "Engedélyezés",
        noStepSensor = "Ebben a telefonban nincs lépésszámláló.",
        stepsStart = "A számlálás az engedélyezés pillanatától indul, korábbi napokat a telefon nem őriz.",
        add = "+ Bevitel", latest = "Utolsó", change = "Változás", bmi = "BMI", average = "Átlag",
        heightAsk = "Add meg a magasságod a BMI-hez", height = "Magasság (cm)",
        noWeight = "Még nincs bejegyzés. Az első súlyt a Bevitel gombbal adhatod meg.", inRange = "az időszakban",
        ranges = listOf("1 hó", "3 hó", "1 év", "Mind"),
        systolic = "Szisztolés", diastolic = "Diasztolés", pulse = "Pulzus", pulseAvg = "Pulzus átlag",
        under140 = "140/90 alatt", noBp = "Még nincs mérés. Az elsőt a Bevitel gombbal adhatod meg.",
        time = "Időpont", note = "Megjegyzés", save = "Mentés", delete = "Törlés", history = "Előzmények",
        secModules = "Modulok", modulesText = "Kikapcsolva az oldal eltűnik, a korábbi adatok megmaradnak.",
        stepsShort = { "${n(it)} lépés" }, badValue = "Ellenőrizd az értéket.", now = "Most",
        reportHealth = "Testsúly, vérnyomás, mozgás", firstLast = "Első → utolsó", count = "Mérések", stepsAvg = "Napi átlag", kmNote = "A km becslés: lépésszám × lépéshossz (a magasságodból, ha megadtad).",
    )

    val EN = Tx3(
        pageSteps = "Steps", pageWeight = "Weight", pageBp = "Blood pressure",
        steps = "steps", today = "Today", goal = { "Daily goal: ${n(it)}" }, goalReached = "Daily goal reached",
        stepsLeft = { "${n(it)} steps to go" },
        avg7 = "7-day average", avg30 = "30-day average", goalDays = "Goal reached", days30 = "in the last 30 days",
        goalLabel = "Daily minimum",
        stepsNoPerm = "Step counting needs permission (physical activity).", allow = "Allow",
        noStepSensor = "This phone has no step counter.",
        stepsStart = "Counting starts when you allow it; the phone keeps no earlier days.",
        add = "+ Add", latest = "Latest", change = "Change", bmi = "BMI", average = "Average",
        heightAsk = "Enter your height for the BMI", height = "Height (cm)",
        noWeight = "No entries yet. Add your first weight with the Add button.", inRange = "in this period",
        ranges = listOf("1 mo", "3 mo", "1 yr", "All"),
        systolic = "Systolic", diastolic = "Diastolic", pulse = "Pulse", pulseAvg = "Pulse average",
        under140 = "Below 140/90", noBp = "No readings yet. Add the first one with the Add button.",
        time = "Time", note = "Note", save = "Save", delete = "Delete", history = "History",
        secModules = "Modules", modulesText = "Switched off, the page is hidden; earlier data is kept.",
        stepsShort = { "${n(it)} steps" }, badValue = "Please check the value.", now = "Now",
        reportHealth = "Weight, blood pressure, activity", firstLast = "First → last", count = "Readings", stepsAvg = "Daily average", kmNote = "Distance is an estimate: steps × stride length (from your height, if set).",
    )

    val DE = Tx3(
        pageSteps = "Schritte", pageWeight = "Gewicht", pageBp = "Blutdruck",
        steps = "Schritte", today = "Heute", goal = { "Tagesziel: ${n(it)}" }, goalReached = "Tagesziel erreicht",
        stepsLeft = { "Noch ${n(it)} Schritte bis zum Ziel" },
        avg7 = "7-Tage-Schnitt", avg30 = "30-Tage-Schnitt", goalDays = "Ziel erreicht", days30 = "in den letzten 30 Tagen",
        goalLabel = "Tägliches Minimum",
        stepsNoPerm = "Für das Schrittzählen ist eine Berechtigung nötig (körperliche Aktivität).", allow = "Erlauben",
        noStepSensor = "Dieses Handy hat keinen Schrittzähler.",
        stepsStart = "Gezählt wird ab der Erlaubnis; frühere Tage speichert das Handy nicht.",
        add = "+ Eintragen", latest = "Zuletzt", change = "Änderung", bmi = "BMI", average = "Schnitt",
        heightAsk = "Gib deine Größe für den BMI an", height = "Größe (cm)",
        noWeight = "Noch keine Einträge. Das erste Gewicht trägst du mit „Eintragen“ ein.", inRange = "im Zeitraum",
        ranges = listOf("1 Mon.", "3 Mon.", "1 Jahr", "Alle"),
        systolic = "Systolisch", diastolic = "Diastolisch", pulse = "Puls", pulseAvg = "Puls-Schnitt",
        under140 = "Unter 140/90", noBp = "Noch keine Messung. Die erste trägst du mit „Eintragen“ ein.",
        time = "Zeitpunkt", note = "Notiz", save = "Speichern", delete = "Löschen", history = "Verlauf",
        secModules = "Module", modulesText = "Ausgeschaltet wird die Seite ausgeblendet; frühere Daten bleiben erhalten.",
        stepsShort = { "${n(it)} Schritte" }, badValue = "Bitte den Wert prüfen.", now = "Jetzt",
        reportHealth = "Gewicht, Blutdruck, Bewegung", firstLast = "Erste → letzte", count = "Messungen", stepsAvg = "Tagesdurchschnitt", kmNote = "Die Strecke ist geschätzt: Schritte × Schrittlänge (aus deiner Größe, falls angegeben).",
    )

    val CS = Tx3(
        pageSteps = "Kroky", pageWeight = "Hmotnost", pageBp = "Krevní tlak",
        steps = "kroků", today = "Dnes", goal = { "Denní cíl: ${n(it)}" }, goalReached = "Denní cíl splněn",
        stepsLeft = { "Ještě ${n(it)} kroků do cíle" },
        avg7 = "Průměr 7 dní", avg30 = "Průměr 30 dní", goalDays = "Cíl splněn", days30 = "za posledních 30 dní",
        goalLabel = "Denní minimum",
        stepsNoPerm = "Počítání kroků potřebuje oprávnění (fyzická aktivita).", allow = "Povolit",
        noStepSensor = "Tento telefon nemá krokoměr.",
        stepsStart = "Počítání začne od povolení; starší dny telefon neuchovává.",
        add = "+ Zadat", latest = "Poslední", change = "Změna", bmi = "BMI", average = "Průměr",
        heightAsk = "Zadej svou výšku pro BMI", height = "Výška (cm)",
        noWeight = "Zatím žádný záznam. První hmotnost zadáš tlačítkem Zadat.", inRange = "za období",
        ranges = listOf("1 měs.", "3 měs.", "1 rok", "Vše"),
        systolic = "Systolický", diastolic = "Diastolický", pulse = "Tep", pulseAvg = "Průměr tepu",
        under140 = "Pod 140/90", noBp = "Zatím žádné měření. První zadáš tlačítkem Zadat.",
        time = "Čas", note = "Poznámka", save = "Uložit", delete = "Smazat", history = "Historie",
        secModules = "Moduly", modulesText = "Vypnutá stránka se skryje, dřívější data zůstanou.",
        stepsShort = { "${n(it)} kroků" }, badValue = "Zkontroluj hodnotu.", now = "Teď",
        reportHealth = "Hmotnost, krevní tlak, pohyb", firstLast = "První → poslední", count = "Měření", stepsAvg = "Denní průměr", kmNote = "Vzdálenost je odhad: kroky × délka kroku (z tvé výšky, pokud je zadaná).",
    )
}
