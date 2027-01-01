package de.lehner.albgaenger

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Anschluss für den Assistenten auf diesem Handy: liest nur die Schritte von heute und das Tagesziel. Andere Apps kommen nicht hinein. */
class Assistent : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (callingPackage != "de.lehner.assistent") throw SecurityException("Nur der Assistent")
        if (method != "schritte") return null
        val c = context?.applicationContext ?: return null
        val ruf = Binder.clearCallingIdentity()
        try {
            val store = Store(c); val heute = LocalDate.now()
            val b = Bundle().apply { putInt("schritte", store.stepsOn(heute).toInt()); putInt("ziel", store.goalOn(heute)) }
            // Nebenbei auffrischen, damit die nächste Abfrage den neuesten Stand hat
            val jetzt = System.currentTimeMillis()
            if (jetzt - zuletzt > 5 * 60_000L) { zuletzt = jetzt; CoroutineScope(Dispatchers.IO).launch { try { Health(c, store).syncToday() } catch (_: Exception) { } } }
            return b
        } finally { Binder.restoreCallingIdentity(ruf) }
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0

    private companion object { @Volatile var zuletzt = 0L }
}
