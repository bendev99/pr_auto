package mg.bendev.pr_auto

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Statistiques persistantes par jour calendaire.
 * Stockage : SharedPreferences. Clés préfixées par date (YYYY-MM-DD).
 * Rotation auto : supprime les entrées > 7 jours.
 */
object Statistiques {
    private const val PREFS_NAME = "pr_auto_stats"
    private const val JOURS_CONSERVATION = 30
    private var prefs: SharedPreferences? = null
    private val formatDate = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun initialiser(context: Context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        nettoyerAnciennes()
    }

    private fun aujourdhui(): String = formatDate.format(Date())

    private fun nettoyerAnciennes() {
        val p = prefs ?: return
        val cutoff = System.currentTimeMillis() - JOURS_CONSERVATION.toLong() * 24 * 60 * 60 * 1000
        val dates = p.all.keys
            .filter { it.startsWith("date_") }
            .map { it.removePrefix("date_") }
        for (d in dates) {
            try {
                val date = formatDate.parse(d) ?: continue
                if (date.time < cutoff) {
                    val ed = p.edit()
                    p.all.keys.filter { it.endsWith("_$d") }.forEach { ed.remove(it) }
                    ed.remove("date_$d")
                    ed.apply()
                }
            } catch (_: Exception) {}
        }
    }

    private fun getInt(key: String): Int = prefs?.getInt(key, 0) ?: 0
    private fun getFloat(key: String): Float = prefs?.getFloat(key, 0f) ?: 0f

    private fun incrementerInt(key: String, delta: Int = 1) {
        prefs?.edit()?.putInt(key, getInt(key) + delta)?.apply()
    }

    private fun ajouterFloat(key: String, delta: Float) {
        prefs?.edit()?.putFloat(key, getFloat(key) + delta)?.apply()
    }

    /** Ajoute une tâche validée (TASK_NEXT_POPUP confirmé après Vérifier). */
    fun ajouterValide(estLike: Boolean, prix: Double) {
        val d = aujourdhui()
        incrementerInt("valides_$d")
        incrementerInt("total_$d")
        ajouterFloat("gains_$d", prix.toFloat())
        if (estLike) {
            incrementerInt("likes_$d")
            ajouterFloat("likes_gains_$d", prix.toFloat())
        } else {
            incrementerInt("follows_$d")
            ajouterFloat("follows_gains_$d", prix.toFloat())
        }
        prefs?.edit()?.putBoolean("date_$d", true)?.apply()
    }

    /** Ajoute une tâche rejetée (timeout Vérifier, place prise, commentaire annulé, changement écran). */
    fun ajouterRejet() {
        val d = aujourdhui()
        incrementerInt("rejetes_$d")
        incrementerInt("total_$d")
        prefs?.edit()?.putBoolean("date_$d", true)?.apply()
    }

    data class StatsJour(
        val valides: Int,
        val rejetes: Int,
        val total: Int,
        val gains: Double,
        val likes: Int,
        val likesGains: Double,
        val follows: Int,
        val followsGains: Double
    )

    fun lireAujourdhui(): StatsJour {
        val d = aujourdhui()
        return StatsJour(
            valides = getInt("valides_$d"),
            rejetes = getInt("rejetes_$d"),
            total = getInt("total_$d"),
            gains = getFloat("gains_$d").toDouble(),
            likes = getInt("likes_$d"),
            likesGains = getFloat("likes_gains_$d").toDouble(),
            follows = getInt("follows_$d"),
            followsGains = getFloat("follows_gains_$d").toDouble()
        )
    }

    fun toMap(): Map<String, Any> {
        val s = lireAujourdhui()
        return mapOf(
            "valides" to s.valides,
            "rejetes" to s.rejetes,
            "total" to s.total,
            "gains" to s.gains,
            "likes" to s.likes,
            "likesGains" to s.likesGains,
            "follows" to s.follows,
            "followsGains" to s.followsGains
        )
    }

    fun lireHistorique(): List<Map<String, Any>> {
        val p = prefs ?: return emptyList()
        val dates = p.all.keys
            .filter { it.startsWith("date_") }
            .map { it.removePrefix("date_") }
            .sortedDescending()

        return dates.map { d ->
            mapOf(
                "date" to d,
                "valides" to getInt("valides_$d"),
                "rejetes" to getInt("rejetes_$d"),
                "total" to getInt("total_$d"),
                "gains" to getFloat("gains_$d").toDouble(),
                "likes" to getInt("likes_$d"),
                "likesGains" to getFloat("likes_gains_$d").toDouble(),
                "follows" to getInt("follows_$d"),
                "followsGains" to getFloat("follows_gains_$d").toDouble()
            )
        }
    }

    fun lireTotalCumule(): Map<String, Any> {
        val hist = lireHistorique()
        var gains = 0.0
        var total = 0
        var likes = 0
        var follows = 0
        for (h in hist) {
            gains += (h["gains"] as? Number)?.toDouble() ?: 0.0
            total += (h["total"] as? Number)?.toInt() ?: 0
            likes += (h["likes"] as? Number)?.toInt() ?: 0
            follows += (h["follows"] as? Number)?.toInt() ?: 0
        }
        return mapOf(
            "gains" to gains,
            "total" to total,
            "likes" to likes,
            "follows" to follows
        )
    }
}