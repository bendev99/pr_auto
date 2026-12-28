package mg.bendev.pr_auto

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Écrit tous les logs dans /Android/data/<package>/files/logs/.
 * Rotation automatique : 1 fichier par jour, suppression > 7 jours.
 * Aucune permission requise (dossier app).
 */
object JournalFichier {
    private var dossier: File? = null
    private var fichierCourant: File? = null
    private var dateCourante: String = ""
    private val formatDate = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val formatHeure = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    fun initialiser(context: Context) {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        val d = File(base, "logs").apply { if (!exists()) mkdirs() }
        dossier = d

        // Nettoyage : supprimer fichiers > 7 jours
        try {
            val cutoff = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
            d.listFiles()?.forEach { f ->
                if (f.name.startsWith("pr_auto_") &&
                    f.name.endsWith(".log") &&
                    f.lastModified() < cutoff
                ) f.delete()
            }
        } catch (_: Exception) {}

        Log.d("pr_auto", "[Journal] Dossier: ${d.absolutePath}")
    }

    @Synchronized
    fun log(message: String) {
        val d = dossier ?: return
        try {
            val aujourd = formatDate.format(Date())
            if (aujourd != dateCourante) {
                dateCourante = aujourd
                fichierCourant = File(d, "pr_auto_$aujourd.log")
            }
            fichierCourant?.appendText("[${formatHeure.format(Date())}] $message\n")
        } catch (e: Exception) {
            Log.e("pr_auto", "[Journal] Erreur écriture: ${e.message}")
        }
    }

    fun chemin(): String = dossier?.absolutePath ?: "(non initialisé)"

    fun fichierActuel(): File? = fichierCourant
}