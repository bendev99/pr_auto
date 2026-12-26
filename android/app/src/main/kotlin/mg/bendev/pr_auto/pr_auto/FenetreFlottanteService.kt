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
        if (vue == null) {
            afficherFenetre()
        }
        return START_STICKY
    }

    private fun afficherFenetre() {
        gestionnaire = getSystemService(WINDOW_SERVICE) as WindowManager

        val titre = TextView(this).apply {
            text = "Assistant semi-automatique"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
        }

        val logs = TextView(this).apply {
            text = "En attente d'événements..."
            setTextColor(0xFFCCCCCC.toInt())
            textSize = 13f
            width = 560
        }
        texteLogs = logs

        // Journal défilable, de hauteur fixe
        val defilement = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(560, 400)
            addView(logs)
        }

        val boutonSurveillance = Button(this).apply {
            text = if (ServiceAccessibilite.surveillanceEstActive())
                "⏸ Pause" else "▶ Démarrer"
            backgroundTintList = ColorStateList.valueOf(0xFF7C4DFF.toInt())
            setTextColor(Color.WHITE)
            setOnClickListener {
                val nouvelEtat =
                    !ServiceAccessibilite.surveillanceEstActive()
                ServiceAccessibilite.definirSurveillance(nouvelEtat)
                text = if (nouvelEtat) "⏸ Pause" else "▶ Démarrer"
                ajouterLog(
                    if (nouvelEtat) "Surveillance activée"
                    else "Surveillance en pause"
                )
            }
        }

        val boutonInspecter = Button(this).apply {
            text = "Inspecter l'écran"
            backgroundTintList = ColorStateList.valueOf(0xFF7C4DFF.toInt())
            setTextColor(Color.WHITE)
            setOnClickListener {
                val lance = ServiceAccessibilite.inspecterEcranActuel()
                if (!lance) {
                    ajouterLog("Service d'accessibilité non actif")
                }
            }
        }

        val boutonCible = Button(this).apply {
            text = "Cible suivante"
            backgroundTintList = ColorStateList.valueOf(0xFF7C4DFF.toInt())
            setTextColor(Color.WHITE)
            setOnClickListener { ServiceAccessibilite.choisirCibleSuivante() }
        }

        val boutonAppuyer = Button(this).apply {
            text = "Appuyer"
            backgroundTintList = ColorStateList.valueOf(0xFF7C4DFF.toInt())
            setTextColor(Color.WHITE)
            setOnClickListener { ServiceAccessibilite.appuyerSurCible() }
        }

        val rangeeCible = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(boutonCible)
            addView(boutonAppuyer)
        }

        val rangeeSequence = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(Button(context).apply {
                text = "Lancer"
                setOnClickListener { ServiceAccessibilite.lancerSequence() }
            })
            addView(Button(context).apply {
                text = "Stop"
                setOnClickListener { ServiceAccessibilite.arreterSequence() }
            })
        }

        val boutonFermer = Button(this).apply {
            text = "Fermer"
            backgroundTintList = ColorStateList.valueOf(0xFF7C4DFF.toInt())
            setTextColor(Color.WHITE)
            setOnClickListener { stopSelf() }
        }

        val fond = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(0xE61E1E2E.toInt())
            cornerRadius = 28f
            setStroke(2, 0xFF7C4DFF.toInt())
        }

        val contenu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = fond
            setPadding(32, 32, 32, 32)
            addView(titre)
            addView(defilement)
            addView(boutonSurveillance)
            addView(boutonInspecter)
            addView(rangeeCible)
            addView(rangeeSequence)
            addView(boutonFermer)
        }

        val parametres = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 120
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
        if (lignes.size > 200) {
            lignes.removeAt(0)
        }
        val texteAAfficher = lignes.joinToString("\n")
        texteLogs?.post {
            texteLogs?.text = texteAAfficher
            // Descend automatiquement sur la dernière ligne
            val defilement = texteLogs?.parent as? ScrollView
            defilement?.post { defilement.fullScroll(View.FOCUS_DOWN) }
        }
    }

    override fun onDestroy() {
        vue?.let { gestionnaire?.removeView(it) }
        vue = null
        if (instance == this) instance = null
        texteLogs = null
        super.onDestroy()
    }
}