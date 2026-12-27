package mg.bendev.pr_auto.pr_auto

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

class FenetreFlottanteService : Service() {

    private var gestionnaire: WindowManager? = null
    private var vue: View? = null
    private var texteLogs: TextView? = null
    private var texteCompteur: TextView? = null
    private var boutonPlayIcon: TextView? = null   
    private val lignes = mutableListOf<String>()

    companion object {
        private var instance: FenetreFlottanteService? = null
        fun ajouterLog(message: String) { instance?.afficherLog(message) }
        
        fun mettreAJourCompteur(taches: Int, gains: Double) {
            instance?.texteCompteur?.post {
                instance?.texteCompteur?.text = "Tâches: $taches | \$${"%.4f".format(gains)}"
            }
        }     
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        instance = this
        if (vue == null) afficherFenetre()
        return START_STICKY
    }

    private fun afficherFenetre() {
        gestionnaire = getSystemService(WINDOW_SERVICE) as WindowManager
        val metrics = resources.displayMetrics
        val density = metrics.density

        // ← FIX : réduire la taille
        val largeur = (metrics.widthPixels / 2).toInt()   // ← garder 1/2 largeur
        val hauteur = (largeur * 0.7).toInt()             // ← réduire la HAUTEUR (70% de la largeur)   

        val titre = TextView(this).apply {
            text = "⚡ Auto"
            setTextColor(Color.WHITE)
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, (3 * density).toInt())
        }

        val compteur = TextView(this).apply {
            text = "Tâches: ${ServiceAccessibilite.compteur}"
            setTextColor(0xFF00E676.toInt())
            textSize = 10f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, (4 * density).toInt())
        }
        texteCompteur = compteur

        val logs = TextView(this).apply {
            text = "Prêt…"
            setTextColor(0xFFBBBBBB.toInt())
            textSize = 9f
            setPadding((3 * density).toInt(), (3 * density).toInt(), (3 * density).toInt(), (3 * density).toInt())
        }
        texteLogs = logs

        val defilement = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
            isVerticalScrollBarEnabled = true
            addView(logs)
        }

        // ← FIX : boutons plus petits
        val tailleBtn = (32 * density).toInt()   // ← 32 au lieu de 40
        val espacement = (8 * density).toInt()   // ← 8 au lieu de 10

        val btnPlay = creerBoutonRonde("▶", 0xFF00C853.toInt(), tailleBtn) {
            ServiceAccessibilite.lancerSequenceAutomatisee()
            boutonPlayIcon?.text = "⏸"
        }
        boutonPlayIcon = (btnPlay as FrameLayout).getChildAt(0) as TextView

        val btnStop = creerBoutonRonde("⏹", 0xFFE53935.toInt(), tailleBtn) {
            ServiceAccessibilite.arreterSequenceAutomatisee()
            boutonPlayIcon?.text = "▶"
        }

        val btnInspecter = creerBoutonRonde("🔍", 0xFF1E88E5.toInt(), tailleBtn) {
            ServiceAccessibilite.inspecterEcranActuel()
        }

        val btnFermer = creerBoutonRonde("✕", 0xFF616161.toInt(), tailleBtn) {
            stopSelf()
        }

        val rangeeBoutons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, (6 * density).toInt(), 0, 0)  // ← 6 au lieu de 10
            addView(btnPlay, LinearLayout.LayoutParams(tailleBtn, tailleBtn).apply { marginEnd = espacement })
            addView(btnStop, LinearLayout.LayoutParams(tailleBtn, tailleBtn).apply { marginEnd = espacement })
            addView(btnInspecter, LinearLayout.LayoutParams(tailleBtn, tailleBtn).apply { marginEnd = espacement })
            addView(btnFermer, LinearLayout.LayoutParams(tailleBtn, tailleBtn))
        }

        val fond = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(0xF01A1A2E.toInt())
            cornerRadius = 16f * density  // ← 16 au lieu de 20
            setStroke(1, 0xFF7C4DFF.toInt())
        }

        val contenu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = fond
            setPadding(
                (10 * density).toInt(),  // ← 10 au lieu de 12
                (10 * density).toInt(),
                (10 * density).toInt(),
                (10 * density).toInt()
            )
            addView(titre)
            addView(compteur)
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

        var departX = 0; var departY = 0; var toucheX = 0f; var toucheY = 0f
        contenu.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    departX = parametres.x; departY = parametres.y
                    toucheX = ev.rawX; toucheY = ev.rawY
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
    }

    /**
     * Crée un bouton : FrameLayout (fond rond coloré) + TextView (icône centrée).
     */
    private fun creerBoutonRonde(icone: String, couleur: Int, taille: Int, onClick: (View) -> Unit): View {
        val btn = FrameLayout(this).apply {
            // Fond circulaire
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
        lignes.add(message)
        if (lignes.size > 500) lignes.removeAt(0)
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
        texteCompteur = null
        boutonPlayIcon = null
        super.onDestroy()
    }
}   