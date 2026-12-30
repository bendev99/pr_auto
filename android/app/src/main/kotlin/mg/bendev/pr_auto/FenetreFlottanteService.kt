package mg.bendev.pr_auto

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.core.app.NotificationCompat

class FenetreFlottanteService : Service() {

    private var gestionnaire: WindowManager? = null
    private var vue: View? = null
    private var texteLogs: TextView? = null
    private var texteGains: TextView? = null
    private var texteLikes: TextView? = null
    private var texteFollows: TextView? = null
    private var boutonPlayIcon: TextView? = null
    private var pastilleStatut: View? = null
    private val lignes = mutableListOf<String>()
    private var baselineValides = 0
    private var baselineTotal = 0
    private var baselineGains = 0.0
    private var baselineLikes = 0
    private var baselineFollows = 0
    private val formatHeure = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    companion object {
        private var instance: FenetreFlottanteService? = null

        fun ajouterLog(message: String) {
            instance?.afficherLog(message)
            JournalFichier.log(message)
        }

        fun mettreAJourStats() {
            instance?.rafraichirStats()
        }

        fun synchroniserEtatExterne() {
            instance?.synchroniserEtat()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        instance = this
        demarrerForeground()
        if (vue == null) {
            afficherFenetre()
            synchroniserEtat()
        }
        return START_STICKY
    }

    private fun demarrerForeground() {
        val CHANNEL_ID = "pr_auto_foreground"
        val NOTIF_ID = 1234

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "PR AUTO",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Automatisation en cours"
            }
            val mgr = getSystemService(NotificationManager::class.java)
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                mgr.createNotificationChannel(channel)
            }
        }

        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("PR AUTO")
            .setContentText("Automatisation en cours")
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .setOngoing(true)
            .build()

        startForeground(NOTIF_ID, notif)
    }

    private fun afficherFenetre() {
        gestionnaire = getSystemService(WINDOW_SERVICE) as WindowManager
        val metrics = resources.displayMetrics
        val density = metrics.density

        val largeur = (metrics.widthPixels / 2).toInt()
        val hauteur = (largeur * 0.75).toInt()

        // --- Pastille ---
        val pastille = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFFE53935.toInt())
            }
            layoutParams = LinearLayout.LayoutParams(
                (10 * density).toInt(),
                (10 * density).toInt()
            ).apply {
                gravity = Gravity.CENTER_VERTICAL
                marginEnd = (6 * density).toInt()
            }
        }
        pastilleStatut = pastille

        val titre = TextView(this).apply {
            text = "PR AUTO"
            setTextColor(Color.WHITE)
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
        }

        val gains = TextView(this).apply {
            text = "Taches : \$0.0000"
            setTextColor(0xFF00E676.toInt())
            textSize = 10f
            setTypeface(typeface, Typeface.BOLD)
        }
        texteGains = gains

        val ligne1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(pastille)
            addView(titre)
            addView(View(this@FenetreFlottanteService), LinearLayout.LayoutParams(0, 1).apply { weight = 1f })
            addView(gains)
        }

        // --- Ligne 2 : ❤ N   👤 M ---
        val likes = creerCelluleIcone("❤️", 0xFFE91E63.toInt(), "0")
        val follows = creerCelluleIcone("👤", 0xFF2196F3.toInt(), "0")
        texteLikes = likes.second
        texteFollows = follows.second

        val ligne2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, (4 * density).toInt(), 0, (4 * density).toInt())
            addView(likes.first, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(follows.first, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }

        // --- Logs ---
        val logs = TextView(this).apply {
            text = "Prêt…"
            setTextColor(0xFFBBBBBB.toInt())
            textSize = 8.5f
            setLineSpacing(0f, 1.1f)
            setPadding(
                (3 * density).toInt(),
                (3 * density).toInt(),
                (3 * density).toInt(),
                (3 * density).toInt()
            )
        }
        texteLogs = logs

        val defilement = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
            isVerticalScrollBarEnabled = true
            addView(logs)
        }

        // --- Boutons ---
        val tailleBtn = (32 * density).toInt()
        val espacement = (8 * density).toInt()

        val btnToggle = creerBoutonRonde("▶", 0xFF00C853.toInt(), tailleBtn) {
            if (SequenceAutomatisee.estEnCours) {
                ServiceAccessibilite.arreterSequenceAutomatisee()
            } else {
                val ok = ServiceAccessibilite.lancerSequenceAutomatisee()
                if (!ok) {
                    lignes.add("[${formatHeure.format(Date())}] ⚠️ Service d'accessibilité déconnecté")
                    texteLogs?.post { texteLogs?.text = lignes.joinToString("\n") }
                }
            }
            synchroniserEtat()
        }
        boutonPlayIcon = (btnToggle as FrameLayout).getChildAt(0) as TextView

        val btnInspecter = creerBoutonRonde("🔍", 0xFF1E88E5.toInt(), tailleBtn) {
            ServiceAccessibilite.inspecterEcranActuel()
        }

        val btnVider = creerBoutonRonde("🗑", 0xFFFF9800.toInt(), tailleBtn) {
            lignes.clear()
            texteLogs?.post {
                texteLogs?.text = "(logs vidés — compteur fenêtre remis à zéro)"
            }
            resetBaseline()
            rafraichirStats()
        }

        val btnFermer = creerBoutonRonde("✕", 0xFF616161.toInt(), tailleBtn) {
            stopSelf()
        }

        val rangeeBoutons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, (6 * density).toInt(), 0, 0)
            addView(btnToggle, LinearLayout.LayoutParams(tailleBtn, tailleBtn).apply { marginEnd = espacement })
            addView(btnInspecter, LinearLayout.LayoutParams(tailleBtn, tailleBtn).apply { marginEnd = espacement })
            addView(btnVider, LinearLayout.LayoutParams(tailleBtn, tailleBtn).apply { marginEnd = espacement })
            addView(btnFermer, LinearLayout.LayoutParams(tailleBtn, tailleBtn))
        }

        val fond = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(0xF01A1A2E.toInt())
            cornerRadius = 16f * density
            setStroke(1, 0xFF7C4DFF.toInt())
        }

        val contenu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = fond
            setPadding(
                (10 * density).toInt(),
                (8 * density).toInt(),
                (10 * density).toInt(),
                (10 * density).toInt()
            )
            addView(ligne1)
            addView(ligne2)
            addView(defilement)
            addView(rangeeBoutons)
        }

        val parametres = WindowManager.LayoutParams(
            largeur,
            hauteur,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 16
            y = 100
        }

        var departX = 0
        var departY = 0
        var toucheX = 0f
        var toucheY = 0f

        contenu.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    departX = parametres.x
                    departY = parametres.y
                    toucheX = ev.rawX
                    toucheY = ev.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    parametres.x = departX + (ev.rawX - toucheX).toInt()
                    parametres.y = departY + (ev.rawY - toucheY).toInt()
                    gestionnaire?.updateViewLayout(contenu, parametres)
                    true
                }
                else -> false
            }
        }

        vue = contenu
        gestionnaire?.addView(contenu, parametres)

        rafraichirStats()
    }

    private fun creerCelluleIcone(icone: String, couleurIcone: Int, valeurInitiale: String): Pair<View, TextView> {
        val iconeView = TextView(this).apply {
            text = icone
            setTextColor(couleurIcone)
            textSize = 14f
        }
        val valeurView = TextView(this).apply {
            text = valeurInitiale
            setTextColor(Color.WHITE)
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            setPadding((4 * resources.displayMetrics.density).toInt(), 0, 0, 0)
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            addView(iconeView)
            addView(valeurView)
        }
        return box to valeurView
    }

    private fun rafraichirStats() {
        val s = Statistiques.lireAujourdhui()
        val dTotal = (s.total - baselineTotal).coerceAtLeast(0)
        val dGains = (s.gains - baselineGains).coerceAtLeast(0.0)
        val dLikes = (s.likes - baselineLikes).coerceAtLeast(0)
        val dFollows = (s.follows - baselineFollows).coerceAtLeast(0)
        texteGains?.text = "Taches $dTotal : \$${"%.4f".format(dGains)}"
        texteLikes?.text = dLikes.toString()
        texteFollows?.text = dFollows.toString()
    }

    private fun resetBaseline() {
        val s = Statistiques.lireAujourdhui()
        baselineValides = s.valides
        baselineTotal = s.total
        baselineGains = s.gains
        baselineLikes = s.likes
        baselineFollows = s.follows
    }

    private fun synchroniserEtat() {
        val enCours = SequenceAutomatisee.estEnCours
        boutonPlayIcon?.text = if (enCours) "⏸" else "▶"
        (pastilleStatut?.background as? GradientDrawable)?.setColor(
            if (enCours) 0xFF00C853.toInt() else 0xFFE53935.toInt()
        )
    }

    private fun creerBoutonRonde(
        icone: String,
        couleur: Int,
        taille: Int,
        onClick: (View) -> Unit
    ): View {
        val btn = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(couleur)
            }
            isClickable = true
            setOnClickListener { onClick(this) }
        }

        val iconeView = TextView(this).apply {
            text = icone
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        btn.addView(iconeView)
        return btn
    }

    private fun afficherLog(message: String) {
        val horodate = "[${formatHeure.format(Date())}] $message"
        lignes.add(horodate)
        if (lignes.size > 200) lignes.removeAt(0)
        texteLogs?.post {
            texteLogs?.text = lignes.joinToString("\n")
            val defilement = texteLogs?.parent as? ScrollView
            defilement?.post { defilement.fullScroll(View.FOCUS_DOWN) }
        }
    }

    override fun onDestroy() {
        vue?.let { gestionnaire?.removeView(it) }
        vue = null
        if (instance == this) instance = null
        texteLogs = null
        texteGains = null
        texteLikes = null
        texteFollows = null
        boutonPlayIcon = null
        pastilleStatut = null
        super.onDestroy()
    }
}