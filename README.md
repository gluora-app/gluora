# Gluora DiaTrack

**English** · [Magyar](#magyar)

A free, ad-free Android app for the **FreeStyle Libre 2** sensor (EU Libre 2 and Libre 2 Plus), with no account and no cloud. The phone reads the sensor directly over NFC and Bluetooth. Available in English, Hungarian, German and Czech.

## Features

- **Live value** every minute over Bluetooth. After a signal loss it backfills the missing data from the sensor, up to 8 hours.
- **Alarms:** low, high, urgent low, predicted low and signal loss. Sound, through headphones, or vibration only. Snooze and separate night limits.
- **Chart** with 1, 3, 6, 12 and 24-hour views, also in landscape.
- **Diary:** carbs, insulin, finger-prick values, exercise and notes, color-coded.
- **Statistics** for 7, 14, 30 and 90 days: TIR, mean, GMI, CV. **PDF report** for your doctor in English, Hungarian, German or Czech.
- **Widget**, value on the lock screen and in the status bar, **smartwatch notifications**.
- **Family following with a QR code:** a family member sees the values on their own phone and gets alarms too. Data is end-to-end encrypted; the key is only in the QR code.
- Backup, restore and CSV export.

## Install

1. Download the latest `Gluora-DiaTrack-x.y.apk` from [Releases](../../releases).
2. Open it on the phone. If asked, allow installing from unknown sources.
3. On first start choose whether you have your own sensor, only follow someone, or both.
4. Scan the sensor by touching it to the back of the phone. The Bluetooth connection then starts by itself.

Tip: for reliable background running, turn off battery optimization for Gluora and don't swipe the app away from recent apps.

## Important

Gluora is **not a medical device** and does not replace the official FreeStyle Libre app or reader. Values and alarms are for information only and may be wrong. Before a treatment decision, or if a value does not match your symptoms, check with a finger-prick test. Use the app at your own risk.

FreeStyle Libre and related names are trademarks of Abbott. Gluora is independent and not affiliated with Abbott.

## License and thanks

The sensor part (`app/src/main/cpp/libre2`) comes from [Juggluco](https://github.com/j-kaltes/Juggluco) (Jaap Korthals Altes, GPL-3.0), so Gluora is licensed under **GPL-3.0** as well, see [LICENSE](LICENSE). Other open-source parts: AndroidX / Jetpack Compose, ZXing and zxing-android-embedded (Apache-2.0).

Privacy: [gluora-app.github.io/adatvedelem](https://gluora-app.github.io/adatvedelem/#en) · Contact: gluora.app@outlook.hu

---

<a name="magyar"></a>
# Magyar

Ingyenes, reklám nélküli Android-app a **FreeStyle Libre 2** szenzorhoz (EU-s Libre 2 és Libre 2 Plus), regisztráció és felhő nélkül. A szenzort a telefon közvetlenül olvassa, NFC-n és Bluetooth-on. Magyar, angol, német és cseh nyelven.

## Mit tud

- **Élő érték** percenként Bluetooth-on. Kiesés után a hiányzó adatokat a szenzorról visszatölti, akár 8 órára visszamenőleg.
- **Riasztások:** alacsony, magas, sürgős alacsony, előrejelzett alacsony és jelvesztés esetén. Szólhat hanggal, fülhallgatón át, vagy csak rezeghet. Van szundi és külön éjszakai határ is.
- **Grafikon** 1, 3, 6, 12 és 24 órás nézettel, fekvő módban is.
- **Napló:** szénhidrát, inzulin, ujjbegyes mérés, sport és megjegyzés, színkódokkal.
- **Statisztika** 7, 14, 30 és 90 napra: TIR, átlag, GMI, CV. **PDF-jelentés** az orvosnak magyarul, angolul, németül vagy csehül.
- **Widget**, érték a lezárt képernyőn és az állapotsorban, **okosóra-értesítés**.
- **Családi követés QR-kóddal:** a családtag a saját telefonján látja az értékeket, és ő is kap riasztást. Az adatok végponttól végpontig titkosítva utaznak, a kulcs csak a QR-kódban van.
- Mentés, visszaállítás és CSV-export.

## Telepítés

1. A [Releases](../../releases) oldalról töltsd le a legfrissebb `Gluora-DiaTrack-x.y.apk` fájlt.
2. Nyisd meg a telefonon. Ha kéri, engedélyezd az „ismeretlen forrásból” történő telepítést.
3. Első indításkor válaszd ki, hogy saját szenzorod van, csak követsz valakit, vagy mindkettő.
4. A szenzort a telefon hátuljához érintve olvasd be. Utána a Bluetooth-kapcsolat magától létrejön.

Tipp: a megbízható háttérfutáshoz az akkumulátor-optimalizálást kapcsold ki a Gluorára, és ne söpörd ki az appot a legutóbbi alkalmazások közül.

## Fontos

A Gluora **nem orvostechnikai eszköz**, és nem helyettesíti a FreeStyle Libre hivatalos alkalmazását vagy olvasóját. Az értékek és a riasztások tájékoztató jellegűek, és tévedhetnek. Kezelési döntés előtt, vagy ha az érték nem illik a tüneteidhez, mérj ujjbegyből. Az appot mindenki a saját felelősségére használja.

A FreeStyle Libre és a kapcsolódó nevek az Abbott védjegyei. A Gluora független fejlesztés, nem áll kapcsolatban az Abbott-tal.

## Licenc és köszönet

A szenzorkezelő rész (`app/src/main/cpp/libre2`) a [Juggluco](https://github.com/j-kaltes/Juggluco) projektből származik (Jaap Korthals Altes, GPL-3.0). Ezért a Gluora is **GPL-3.0** licencű, lásd: [LICENSE](LICENSE).

További nyílt forrású összetevők: AndroidX / Jetpack Compose, ZXing és zxing-android-embedded (Apache-2.0).

Adatkezelés: [gluora-app.github.io/adatvedelem](https://gluora-app.github.io/adatvedelem/) · Kapcsolat: gluora.app@outlook.hu

## Fordítás

A GitHub Actions minden feltöltésnél lefordítja az APK-t. Saját gépen Android Studióval: *Build → Build APK(s)*. Ha nincs megadva aláírókulcs, a fordítás a szokásos debug kulccsal készül.
