package hu.gluko.teszt

import android.content.Context
import android.net.Uri
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** CSV export for spreadsheets, and a full backup / restore of everything the app stores. */
object Backup {
    private val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)
    private val csvTime get() = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

    fun csvName() = "gluko_export_${stamp.format(Date())}.csv"
    fun backupName() = "gluko_mentes_${stamp.format(Date())}.zip"

    private fun num(v: Double, decimals: Int = 1) = String.format(I18n.t.locale, "%.${decimals}f", v)
    private fun clean(s: String) = s.replace(';', ',').replace('\n', ' ').replace('"', '\'')

    /**
     * One table, semicolon separated with decimal commas so Hungarian Excel / LibreOffice open it directly:
     * Időpont; Típus; Érték; Mértékegység; Részlet; Megjegyzés
     */
    fun exportCsv(context: Context, uri: Uri): String {
        val values = History.get(context).all()
        val entries = Entries.get(context).all()
        data class Row(val time: Long, val text: String)
        val rows = ArrayList<Row>(values.size + entries.size)
        for (p in values) {
            val kind = if (p.source == 'N') I18n.t.csvSensor15 else I18n.t.csvSensor
            rows += Row(p.time, "${csvTime.format(Date(p.time))};$kind;${num(p.mmol)};mmol/L;${p.mgdl} mg/dL;")
        }
        for (e in entries) {
            val t = I18n.t
            val unit = when (e.type) {
                EntryType.INSULIN -> t.unitInsulin; EntryType.CARBS -> "g"; EntryType.GLUCOSE -> "mmol/L"
                EntryType.SPORT -> t.minutes; EntryType.NOTE -> ""
                EntryType.ALARM -> if (e.kind == "loss") t.minutes else "mmol/L"
            }
            val v = e.value?.let { num(it, if (e.type == EntryType.GLUCOSE || e.type == EntryType.ALARM && e.kind != "loss") 1 else 0) } ?: ""
            val detail = if (e.type == EntryType.ALARM) e.summary() else Kinds.label(e.type, e.kind)
            rows += Row(e.time, "${csvTime.format(Date(e.time))};${e.type.title};$v;$unit;${clean(detail)};${clean(e.note)}")
        }
        rows.sortBy { it.time }
        context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { w ->
            w.write("﻿") // BOM, so Excel reads the accents correctly
            w.write(I18n.t.csvHeader + "\n")
            rows.forEach { w.write(it.text); w.write("\n") }
        } ?: return I18n.t.openFail
        AppLog.i("Export: ${values.size} érték, ${entries.size} bejegyzés")
        return I18n.t.exported(values.size, entries.size)
    }

    private fun sources(context: Context): List<Pair<String, File>> {
        val files = context.filesDir.listFiles()?.filter { it.isFile }?.map { "files/${it.name}" to it } ?: emptyList()
        val prefsDir = File(context.applicationInfo.dataDir, "shared_prefs")
        val prefs = prefsDir.listFiles()?.filter { it.isFile }?.map { "shared_prefs/${it.name}" to it } ?: emptyList()
        return files + prefs
    }

    /** Zip of all app files and settings: values, entries, sensor state, log, preferences. */
    fun backup(context: Context, uri: Uri): String {
        val list = sources(context)
        context.contentResolver.openOutputStream(uri)?.use { out ->
            ZipOutputStream(out).use { zip ->
                for ((name, f) in list) {
                    zip.putNextEntry(ZipEntry(name))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        } ?: return I18n.t.openFail
        AppLog.i("Teljes mentés: ${list.size} fájl")
        return I18n.t.backedUp(list.size)
    }

    /**
     * Restore a backup made by [backup]. Overwrites the current data; the app must be restarted after it.
     * Returns null on success, or an error message.
     */
    fun restore(context: Context, uri: Uri): String? {
        val dataDir = File(context.applicationInfo.dataDir)
        val tmp = File(context.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        var count = 0
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(input).use { zip ->
                    while (true) {
                        val e = zip.nextEntry ?: break
                        val name = e.name
                        val ok = !e.isDirectory && !name.contains("..") &&
                            (name.startsWith("files/") || name.startsWith("shared_prefs/")) && name.count { it == '/' } == 1
                        if (ok) {
                            val f = File(tmp, name)
                            f.parentFile?.mkdirs()
                            f.outputStream().use { zip.copyTo(it) }
                            count++
                        }
                    }
                }
            } ?: return I18n.t.openFail
            if (count == 0 || !File(tmp, "shared_prefs").exists()) return I18n.t.notBackup
            for (dir in listOf("files", "shared_prefs")) {
                File(tmp, dir).listFiles()?.forEach { f ->
                    val target = File(if (dir == "files") context.filesDir else File(dataDir, "shared_prefs"), f.name)
                    target.parentFile?.mkdirs()
                    f.copyTo(target, overwrite = true)
                }
            }
            return null
        } catch (e: Exception) {
            AppLog.e("visszaállítás", e)
            return I18n.t.restoreError(e.message ?: "")
        } finally {
            tmp.deleteRecursively()
        }
    }
}
