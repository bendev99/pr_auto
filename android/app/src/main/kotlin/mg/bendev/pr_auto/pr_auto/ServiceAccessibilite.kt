package mg.bendev.pr_auto.pr_auto

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class ServiceAccessibilite : AccessibilityService() {

    companion object {
        private var instance: ServiceAccessibilite? = null

        @Volatile
        private var surveillanceActive = false

        fun surveillanceEstActive(): Boolean = surveillanceActive

        fun definirSurveillance(active: Boolean) {
            surveillanceActive = active
            if (active) {
                instance?.inspecterEcran()
            }
        }

        fun inspecterEcranActuel(): Boolean {
            val service = instance ?: return false
            service.inspecterEcran()
            return true
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.d("pr_auto", "Service d'accessibilité connecté")
    }

    override fun onAccessibilityEvent(evenement: AccessibilityEvent?) {
        if (!surveillanceActive) return
        if (evenement == null) return

        val message = when (evenement.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED ->
                "Appui : ${libelleDe(evenement.source)}"
            AccessibilityEvent.TYPE_VIEW_FOCUSED ->
                "Focus : ${libelleDe(evenement.source)}"
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val paquet = evenement.packageName?.toString()
                if (paquet.isNullOrBlank()) return
                "Écran : $paquet"
            }
            else -> return
        }

        journaliser(message)
    }

    override fun onInterrupt() {
    }

    override fun onDestroy() {
        if (instance == this) {
            instance = null
        }
        super.onDestroy()
    }

    private fun journaliser(message: String) {
        Log.d("pr_auto", message)
        FenetreFlottanteService.ajouterLog(message)
    }

    private fun libelleDe(noeud: AccessibilityNodeInfo?): String {
        return when {
            noeud == null -> "élément inconnu"
            noeud.isPassword -> "champ mot de passe"
            !noeud.text.isNullOrBlank() ->
                noeud.text.toString().take(40)
            !noeud.contentDescription.isNullOrBlank() ->
                noeud.contentDescription.toString().take(40)
            else ->
                noeud.className?.toString()
                    ?.substringAfterLast('.')
                    ?: "élément sans libellé"
        }
    }

    private fun inspecterEcran() {
        val racine = rootInActiveWindow
        if (racine == null) {
            journaliser("Inspection : écran inaccessible")
            return
        }

        val trouves = mutableListOf<String>()
        explorerArbre(racine, 0, trouves)

        journaliser("--- Inspection de l'écran ---")
        if (trouves.isEmpty()) {
            journaliser("Aucun élément cliquable trouvé")
        } else {
            trouves.forEach { journaliser(it) }
        }
    }

    private fun explorerArbre(
        noeud: AccessibilityNodeInfo,
        profondeur: Int,
        trouves: MutableList<String>
    ) {
        if (profondeur > 12 || trouves.size >= 10) return

        if (noeud.isClickable) {
            val limites = Rect()
            noeud.getBoundsInScreen(limites)
            val ligne = "Cliquable : ${libelleDe(noeud)} " +
                "[${limites.centerX()}, ${limites.centerY()}]"
            if (ligne !in trouves) {
                trouves.add(ligne)
            }
        }

        for (i in 0 until noeud.childCount) {
            val enfant = noeud.getChild(i) ?: continue
            explorerArbre(enfant, profondeur + 1, trouves)
        }
    }
}