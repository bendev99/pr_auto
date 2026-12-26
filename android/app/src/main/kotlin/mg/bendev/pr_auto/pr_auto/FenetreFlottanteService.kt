package mg.bendev.pr_auto.pr_auto

import android.app.Service
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class FenetreFlottanteService : Service() {

    private var gestionnaire: WindowManager? = null
    private var vue: View? = null
    private var texteLogs: TextView? = null
    private var boutonPlayPause: Button? = null
    private val lignes = mutableListOf<String>()

    companion object {
        private var instance: FenetreFlottanteService? = null

        fun ajouterLog(message: String) {
            instance?.afficherLog(message)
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
        val largeur = (metrics.widthPixels / 2).toInt()  // 1/2 largeur écran
        val hauteur = largeur                            // hauteur = largeur

        val titre = TextView(this).apply {
            text = "⚡ Auto"
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, 8)
        }

        val logs = TextView(this).apply {
            text = "Prêt…"
            setTextColor(0xFFCCCCCC.toInt())
            textSize = 11f
        }
        texteLogs = logs

        val defilement = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
            addView(logs)
        }

        // 3 boutons avec icônes
        val boutonPlay = Button(this).apply {
            text = "▶"
            textSize = 18f
            setPadding(8, 0, 8, 0)
            backgroundTintList = ColorStateList.valueOf(0xFF00C853.toInt())
            setTextColor(Color.WHITE)
            setOnClickListener {
                ServiceAccessibilite.lancerSequenceAutomatisee()
                text = "⏸"
            }
        }
        boutonPlayPause = boutonPlay

        val boutonStop = Button(this).apply {
            text = "⏹"
            textSize = 18f
            setPadding(8, 0, 8, 0)
            backgroundTintList = ColorStateList.valueOf(0xFFD50000.toInt())
            setTextColor(Color.WHITE)
            setOnClickListener {
                ServiceAccessibilite.arreterSequenceAutomatisee()
                boutonPlayPause?.text = "▶"
            }
        }

        val boutonFermer = Button(this).apply {
            text = "✕"
            textSize = 18f
            setPadding(8, 0, 8, 0)
            backgroundTintList = ColorStateList.valueOf(0xFF757575.toInt())
            setTextColor(Color.WHITE)
            setOnClickListener { stopSelf() }
        }

        val rangeeBoutons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(boutonPlay, LinearLayout.LayoutParams(0, 48, 1f))
            addView(boutonStop, LinearLayout.LayoutParams(0, 48, 1f))
            addView(boutonFermer, LinearLayout.LayoutParams(0, 48, 1f))
        }

        val fond = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(0xE61E1E2E.toInt())
            cornerRadius = 20f
            setStroke(1, 0xFF7C4DFF.toInt())
        }

        val contenu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = fond
            setPadding(16, 16, 16, 16)
            addView(titre)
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

        contenu.setOnTouchListener { _, evenement ->
            when (evenement.action) {
                MotionEvent.ACTION_DOWN -> {
                    departX = parametres.x
                    departY = parametres.y
                    toucheX = evenement.rawX
                    toucheY = evenement.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    parametres.x = departX + (evenement.rawX - toucheX).toInt()
                    parametres.y = departY + (evenement.rawY - toucheY).toInt()
                    gestionnaire?.updateViewLayout(contenu, parametres)
                    true
                }
                else -> false
            }
        }

        vue = contenu
        gestionnaire?.addView(contenu, parametres)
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
        boutonPlayPause = null
        super.onDestroy()
    }
}   