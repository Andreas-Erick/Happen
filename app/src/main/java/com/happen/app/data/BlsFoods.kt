package com.happen.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.happen.app.domain.Amounts
import com.happen.app.domain.SearchName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import java.io.File

data class NutrientInfo(val position: Int, val nameDe: String, val nameEn: String, val unit: String, val groupDe: String, val groupEn: String, val nameRo: String = "", val groupRo: String = "")

class BlsName(val code: String, val name: SearchName)

/** Read-only access to the bundled BLS 4.0 data. Names are kept in memory for search. */
class BlsFoods(context: Context, scope: CoroutineScope) {
    private val db = scope.async(Dispatchers.IO) {
        val file = File(context.noBackupFilesDir, "bls-4.0.db") // a rebuilt bls.db needs a new name, or installed apps keep the old one
        if (file.length() == 0L) { // missing, or left empty by a phone that went off before the copy was on disk
            val partial = File(file.path + ".partial")
            context.assets.open("bls.db").use { input -> partial.outputStream().use { input.copyTo(it); it.fd.sync() } }
            check(partial.renameTo(file)) { "Could not install the BLS data" }
        }
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
    }
    /** Romanian names from Wikidata by BLS code: the name to show, then more words to find it by. See tools/build_names_ro.py. */
    private val romanian = scope.async(Dispatchers.IO, CoroutineStart.LAZY) {
        context.assets.open("names_ro.tsv").bufferedReader().useLines { lines -> lines.map { it.split('\t') }.associate { it[0] to it.drop(1) } }
    }
    /** Only read when somebody searches, since the widget also starts the app. */
    private val names = scope.async(Dispatchers.IO, CoroutineStart.LAZY) {
        val ro = romanian.await()
        db.await().rawQuery("SELECT code, de, en FROM food", null).use { c ->
            List(c.count) {
                c.moveToNext()
                val names = ro[c.getString(0)].orEmpty()
                BlsName(c.getString(0), SearchName(c.getString(1), c.getString(2), names.firstOrNull().orEmpty(), names.drop(1)))
            }
        }
    }
    private val infos = scope.async(Dispatchers.IO) {
        // nutrients by position, groups by their English name
        val ro = context.assets.open("nutrients_ro.tsv").bufferedReader().useLines { lines -> lines.map { it.split('\t') }.associate { it[0] to it[1] } }
        db.await().rawQuery("SELECT pos, de, en, unit, group_de, group_en FROM component ORDER BY pos", null).use { c ->
            List(c.count) {
                c.moveToNext()
                val groupEn = c.getString(5)
                NutrientInfo(
                    c.getInt(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), groupEn,
                    ro[c.getString(0)].orEmpty(), ro[groupEn.substringAfterLast("; ")].orEmpty(),
                )
            }
        }
    }

    suspend fun nutrients(): List<NutrientInfo> = infos.await()

    suspend fun names(): List<BlsName> = names.await()

    suspend fun romanianName(code: String): String? = romanian.await()[code]?.first()

    suspend fun load(name: BlsName): Food {
        val amounts = db.await().rawQuery("SELECT amounts FROM food WHERE code = ?", arrayOf(name.code)).use { c ->
            check(c.moveToFirst()) { "Unknown BLS code ${name.code}" }
            Amounts.fromBytes(c.getBlob(0))
        }
        return Food(source = Source.BLS, externalId = name.code, nameDe = name.name.de, nameEn = name.name.en, per100 = amounts, nameRo = name.name.ro)
    }
}
