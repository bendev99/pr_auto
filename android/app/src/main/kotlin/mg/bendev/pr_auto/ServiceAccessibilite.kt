package mg.bendev.pr_auto

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Spanned
import android.text.style.ClickableSpan
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

data class Element(
    val type: String,
    val libelle: String,
    val idVue: String,
    val zone: Rect
) {
    var noeud: AccessibilityNodeInfo? = null

    fun decrire() = "$type : $libelle [${zone.centerX()}, ${zone.centerY()}]"
}

class ServiceAccessibilite : AccessibilityService() {

    companion object {
        private var instance: ServiceAccessibilite? = null

        @Volatile
        private var surveillanceActive = false

        fun surveillanceEstActive(): Boolean = surveillanceActive

        fun definirSurveillance(active: Boolean) {
            surveillanceActive = active
            if (active) instance?.inspecterEcran()
        }

        @Volatile
        private var filtreNom = ""

        @Volatile
        private var filtreVoisin = ""

        @Volatile
        private var filtreAuDessus = ""

        fun definirFiltre(nom: String, voisin: String, auDessus: String) {
            filtreAuDessus = auDessus.trim()
            filtreNom = nom.trim()
            filtreVoisin = voisin.trim()
            instance?.signaturesCibles = emptySet()
            instance?.cible = null
        }

        private var sequence = listOf<String>()

        fun definirSequence(texte: String) {
            sequence = texte.lines().map { it.trim() }.filter { it.isNotEmpty() }
        }

        fun lancerSequence() {
            instance?.lancer()
        }

        fun arreterSequence() {
            instance?.arreter("Séquence arrêtée")
        }

        fun choisirCibleSuivante() {
            instance?.cibleSuivante()
        }

        fun appuyerSurCible() {
            instance?.appuyer()
        }

        fun inspecterEcranActuel(): Boolean {
            val service = instance ?: return false
            service.inspecterEcran()
            return true
        }

        fun lancerSequenceAutomatisee() {
            instance?.lancerSeqAuto()
        }

        fun arreterSequenceAutomatisee() {
            instance?.arreterSeqAuto()
        }  
        
        @Volatile
        var compteur = 0

        @Volatile
        var gains = 0.0

        fun mettreAJourStats(taches: Int, totalGains: Double) {
            compteur = taches
            gains = totalGains
            FenetreFlottanteService.mettreAJourCompteur(taches, totalGains)
        }     
    }

    private val minuteur = Handler(Looper.getMainLooper())
    private var analysePlanifiee = false
    private var precedents = listOf<Element>()
    private var applicationPrecedente = ""
    private var cible: Element? = null
    private var indexCible = -1
    private var signaturesCibles = setOf<String>()

    private val diagnostic = false

    private val analyse = Runnable {
        analysePlanifiee = false
        if (surveillanceActive) comparerEcran()
    }

    // ===================== RÉGLAGES DE VITESSE =====================
    private val pauseApresAppui = 300L
    private val intervalleRecherche = 300L
    private val pauseChargement = 400L
    private val delaiAbsent = 1500L
    private val delaiMaximum = 15000L
    private val pauseRetour = 1200L
    private val graceChargement = 5000L
    private val maxRetours = 30

    // ===================== MÉMOIRE DE LA SÉQUENCE =====================
    private var etapes = listOf<String>()
    private var numero = 0
    private var essais = 0
    private var actualisations = 0
    private var retours = 0
    private val historique = mutableListOf<String>()
    private var cibleRetour = ""
    private var pasAbsentAvant = 0L
    private var boucleInfinie = true
    private val executeur = Runnable { avancer() }

    // ===================== SÉQUENCE AUTOMATISÉE =====================
    private var seqAuto: SequenceAutomatisee? = null

    fun lancerSeqAuto() {
        arreterSeqAuto()
        seqAuto = SequenceAutomatisee(this)
        seqAuto?.lancer()
    }

    fun arreterSeqAuto() {
        seqAuto?.arreter()
        seqAuto = null
    }

    // Méthodes publiques pour la séquence automatisée
    fun ouvrirLienDirect(lien: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(lien))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        intent.setPackage("com.brave.browser")
        startActivity(intent)
    }

    fun chercherExterne(nom: String, repere: String): List<Element> {
        return chercher(nom, repere)
    }

    fun chercherParPrefixe(prefixe: String): List<Element> {
        val voulu = normaliser(prefixe)
        if (voulu.isEmpty()) return emptyList()
        val tous = lireEcran().second
        return tous
            .filter { normaliser(it.libelle).startsWith(voulu, ignoreCase = true) }
            .sortedWith(
                compareBy<Element>({ it.zone.centerY() }, { it.zone.centerX() })
            )
    }

    fun cliquerExterne(element: Element): Boolean {
        return cliquer(element)
    }

    fun actualiserExterne() {
        actualiser()
    }

    fun paquetActuelExterne(): String {
        return paquetDuDessus()
    }  

    fun lireEcranExterne(): Pair<String, List<Element>> {
        return lireEcran()
    }

    fun normaliserExterne(texte: String): String {
        return normaliser(texte)
    }

    fun performGlobalActionBack() {
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    fun texteVisibleExterne(texte: String): Boolean {
        if (Build.VERSION.SDK_INT >= 33) clearCache()
        val racine = windows
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .maxByOrNull { it.layer }?.root ?: return false
        racine.refresh()
        return texteVisible(racine, texte, 0)
    }

    fun ouvrirBraveDirect() {
        val intent = packageManager.getLaunchIntentForPackage("com.brave.browser")
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            startActivity(intent)
            journaliser("Retour direct sur Brave")
        } else {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
    }   

    /**
     * Lit TOUS les textes visibles sur l'écran (pas seulement les boutons cliquables).
     * Utile pour vérifier le titre d'un popup, une alerte, etc.
    */
    fun lireTousTextesExterne(): List<String> {
        if (Build.VERSION.SDK_INT >= 33) clearCache()
        val resultats = mutableListOf<String>()
        for (fenetre in windows.sortedByDescending { it.layer }) {
            if (fenetre.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            if (Build.VERSION.SDK_INT >= 26 && fenetre.isInPictureInPictureMode) continue
            val racine = fenetre.root ?: continue
            racine.refresh()
            collecterTextes(racine, 0, resultats)
            break
        }
        return resultats
    }

    /**
     * Double tap au centre de l'écran (pour liker un reel).
     */
    fun doubleTapCentre() {
        val ecran = resources.displayMetrics
        val x = (ecran.widthPixels / 2).toFloat()
        val y = (ecran.heightPixels / 2).toFloat()

        // Premier tap
        val chemin1 = Path().apply { moveTo(x, y) }
        val geste1 = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(chemin1, 0, 50))
            .build()
        dispatchGesture(geste1, null, null)

        // Second tap (200ms après)
        Handler(Looper.getMainLooper()).postDelayed({
            val chemin2 = Path().apply { moveTo(x, y) }
            val geste2 = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(chemin2, 0, 50))
                .build()
            dispatchGesture(geste2, null, null)
            journaliser("Double tap effectué [$x.toInt(), $y.toInt()]")
        }, 200)
    }  
    
    fun ratioX(px: Int): Float {
        val w = resources.displayMetrics.widthPixels
        return if (w > 0) px.toFloat() / w else 0f
    }

    fun ratioY(px: Int): Float {
        val h = resources.displayMetrics.heightPixels
        return if (h > 0) px.toFloat() / h else 0f
    }

    fun pixelDepuisRatioX(ratio: Float): Int {
        return (ratio * resources.displayMetrics.widthPixels).toInt()
    }

    fun pixelDepuisRatioY(ratio: Float): Int {
        return (ratio * resources.displayMetrics.heightPixels).toInt()
    }

    // ===================== SÉQUENCE MANUELLE =====================
    private fun lancer() {
        minuteur.removeCallbacks(executeur)
        if (sequence.isEmpty()) {
            journaliser("Aucune étape définie")
            return
        }
        etapes = sequence
        numero = 0
        retours = 0
        essais = 0
        actualisations = 0
        historique.clear()
        noterApplication()
        minuteur.post(executeur)
    }

    private fun arreter(raison: String) {
        minuteur.removeCallbacks(executeur)
        etapes = emptyList()
        journaliser(raison)
    }

    private fun collecterTextes(noeud: AccessibilityNodeInfo, profondeur: Int, resultats: MutableList<String>) {
        if (profondeur > 60) return
        if (noeud.isVisibleToUser) {
            val texte = noeud.text?.toString()?.takeIf { it.isNotBlank() }
            if (texte != null) resultats.add(normaliser(texte))
            val desc = noeud.contentDescription?.toString()?.takeIf { it.isNotBlank() }
            if (desc != null) resultats.add(normaliser(desc))
        }
        for (i in 0 until noeud.childCount) {
            val enfant = noeud.getChild(i) ?: continue
            collecterTextes(enfant, profondeur + 1, resultats)
        }
    }

    private fun avancer() {
        if (numero >= etapes.size) {
            if (boucleInfinie) {
                numero = 0
                essais = 0
                actualisations = 0
                retours = 0
                historique.clear()
                noterApplication()
                journaliser("Nouveau tour — retour à l'étape 1")
                minuteur.postDelayed(executeur, pauseChargement)
                return
            } else {
                arreter("Séquence terminée")
                return
            }
        }

        val etape = etapes[numero]
        noterApplication()

        if (etape.startsWith("@")) {
            suivante(0)
        } else if (etape.substringBefore(" ").lowercase() in
            listOf("retour", "revenir")
        ) {
            revenir(etape.substringAfter(" ", "").trim())
        } else if (etape.equals("actualiser", ignoreCase = true)) {
            actualiser()
            suivante(pauseChargement)
        } else if (etape.startsWith("ouvrir ", ignoreCase = true)) {
            ouvrirLien(etape.substring(7).trim())
        } else if (etape.startsWith("vérifier ", ignoreCase = true) ||
            etape.startsWith("verifier ", ignoreCase = true)
        ) {
            val voulu = etape.substringAfter(" ").trim()
            val racine = windows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .maxByOrNull { it.layer }?.root
            if (Build.VERSION.SDK_INT >= 33) clearCache()
            racine?.refresh()
            if (racine != null && texteVisible(racine, voulu, 0)) {
                journaliser("Vérifié : $voulu")
                suivante(intervalleRecherche)
            } else {
                patienter()
            }
        } else if (etape.startsWith("attendre ", ignoreCase = true)) {
            val mot = etape.substring(9).trim()
            if (paquetDuDessus().contains(mot, ignoreCase = true)) {
                suivante(intervalleRecherche)
            } else {
                patienter()
            }
        } else {
            val principal = etape.substringBefore(" sinon ").trim()
            val secours = etape.substringAfter(" sinon ", "").trim()
            val facultatif = principal.endsWith("?")
            val reessayer = principal.endsWith("!")
            val corps = principal.removeSuffix("?").removeSuffix("!").trim()
            val nom = corps.substringBefore("<").trim()
            val repere = corps.substringAfter("<", "").trim()

            val trouves = chercher(nom, repere)
            val absent = trouves.isEmpty() &&
                essais >= delaiAbsent / intervalleRecherche &&
                SystemClock.uptimeMillis() >= pasAbsentAvant

            if (absent && (secours.isNotEmpty() || facultatif || reessayer)) {
                montrerElementsVus(nom)
            }

            when {
                absent && secours.isNotEmpty() -> appliquerSecours(secours)
                absent && facultatif -> {
                    journaliser("Ignoré : $nom")
                    suivante(intervalleRecherche)
                }
                absent && reessayer -> {
                    if (actualisations < 3) {
                        actualisations++
                        essais = 0
                        actualiser()
                        minuteur.postDelayed(executeur, pauseChargement)
                    } else {
                        arreter("Arrêt : « $nom » toujours indisponible")
                    }
                }
                trouves.isEmpty() -> patienter()
                trouves.size > 1 ->
                    arreter("Arrêt : plusieurs « $nom », précisez un repère")
                cliquer(trouves[0]) -> {
                    journaliser("Étape ${numero + 1} : $nom")
                    suivante(pauseApresAppui)
                }
                else -> arreter("Arrêt : appui impossible sur « $nom »")
            }
        }
    }

    private fun appliquerSecours(secours: String) {
        val action = secours.substringBefore(",").trim()
        val repere = secours.substringAfter("@", "").trim()

        if (action.equals("actualiser", ignoreCase = true)) {
            actualiser()
        } else {
            val autre = chercher(action, "")
            if (autre.size != 1 || !cliquer(autre[0])) {
                arreter("Arrêt : « $action » indisponible ou en double")
                return
            }
            journaliser("Sinon : $action")
        }
        allerA(repere, pauseChargement)
    }

    private fun allerA(repere: String, delai: Long) {
        if (repere.isEmpty()) {
            suivante(delai)
            return
        }
        val index = etapes.indexOfFirst { it.equals("@$repere", ignoreCase = true) }
        if (index < 0 || index > numero ||
            etapes.subList(index, numero).any {
                it.startsWith("ouvrir ", ignoreCase = true) ||
                    it.substringBefore(" ").lowercase() in
                    listOf("retour", "revenir")
            }
        ) {
            arreter("Arrêt : repère @$repere non valable")
            return
        }
        retours++
        if (retours > maxRetours) {
            arreter("Arrêt : toujours indisponible après $maxRetours essais")
            return
        }
        numero = index
        essais = 0
        minuteur.postDelayed(executeur, delai)
    }

    private fun actualiser() {
        pasAbsentAvant = SystemClock.uptimeMillis() + graceChargement
        val ecran = resources.displayMetrics
        val x = ecran.widthPixels * 0.85f
        val chemin = Path().apply {
            moveTo(x, ecran.heightPixels * 0.35f)
            lineTo(x, ecran.heightPixels * 0.85f)
        }
        val geste = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(chemin, 0, 400))
            .build()
        dispatchGesture(geste, null, null)
        journaliser("Actualisation de la page")
    }

    private fun texteVisible(
        noeud: AccessibilityNodeInfo,
        voulu: String,
        profondeur: Int
    ): Boolean {
        if (noeud.isVisibleToUser &&
            texteDirect(noeud)?.equals(voulu, ignoreCase = true) == true
        ) return true
        if (profondeur > 60) return false

        for (i in 0 until noeud.childCount) {
            val enfant = noeud.getChild(i) ?: continue
            if (texteVisible(enfant, voulu, profondeur + 1)) return true
        }
        return false
    }

    private fun ouvrirLien(argument: String) {
        val mots = argument.split(" ").filter { it.isNotEmpty() }
        var lien = mots.last()
        if (!lien.contains("://")) lien = "https://$lien"

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(lien))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (mots.size > 1) {
            when (mots.first().lowercase()) {
                "brave" -> intent.setPackage("com.brave.browser")
                "chrome" -> intent.setPackage("com.android.chrome")
            }
        }
        try {
            pasAbsentAvant = SystemClock.uptimeMillis() + graceChargement
            startActivity(intent)
            journaliser("Étape ${numero + 1} : ouverture de $lien")
            suivante(pauseChargement)
        } catch (e: ActivityNotFoundException) {
            arreter("Arrêt : impossible d'ouvrir $lien")
        }
    }

    private fun chercher(nom: String, repere: String): List<Element> {
        val parDebut = nom.endsWith("*")
        val voulu = nom.removeSuffix("*").trim()
        if (voulu.isEmpty()) return emptyList()

        val tous = lireEcran().second
        val cherche = normaliser(voulu)
        var trouves = tous.filter {
            val vu = normaliser(it.libelle)
            if (parDebut) {
                vu.startsWith(cherche, ignoreCase = true)
            } else {
                vu.equals(cherche, ignoreCase = true) ||
                    (it.libelle.length >= 40 &&
                        cherche.startsWith(vu, ignoreCase = true))
            }
        }
        val limite = tous
            .filter { it.libelle.equals(repere, ignoreCase = true) }
            .minOfOrNull { it.zone.top }
        if (limite != null) {
            trouves = trouves.filter { it.zone.centerY() < limite }
        }
        if (!parDebut) return trouves

        return trouves
            .sortedWith(
                compareBy<Element>({ it.zone.centerY() }, { it.zone.centerX() })
            )
            .take(1)
    }

    private fun cliquer(element: Element): Boolean {
        val noeud = element.noeud ?: return false
        if (!noeud.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            toucher(element.zone.centerX(), element.zone.centerY())
        }
        return true
    }

    private fun normaliser(texte: String): String {
        return texte
            .replace('\u2019', '\'')  // apostrophe typographique → droite
            .replace('\u2018', '\'')  // idem (variante)
            .replace('\u00A0', ' ')   // espace insécable → normal
            .replace('\u202F', ' ')   // espace fine insécable → normal
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun montrerElementsVus(nom: String) {
        val (application, elements) = lireEcran()
        journaliser("« $nom » absent. Vu dans $application :")
        elements.forEach { journaliser("  " + it.decrire()) }
    }

    private fun suivante(delai: Long) {
        numero++
        essais = 0
        actualisations = 0
        val retourEnsuite = etapes.getOrNull(numero)
            ?.substringBefore(" ")?.lowercase() in listOf("retour", "revenir")
        minuteur.postDelayed(
            executeur,
            if (retourEnsuite) maxOf(delai, 2000L) else delai
        )
    }

    private fun patienter() {
        essais++
        if (essais > delaiMaximum / intervalleRecherche) {
            montrerElementsVus(etapes[numero])
            arreter("Arrêt : « ${etapes[numero]} » introuvable")
        } else {
            minuteur.postDelayed(executeur, intervalleRecherche)
        }
    }

    private fun paquetDuDessus(): String {
        return windows
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .maxByOrNull { it.layer }
            ?.root?.packageName?.toString() ?: ""
    }

    private fun noterApplication() {
        val paquet = paquetDuDessus()
        if (paquet.isEmpty()) return
        val index = historique.indexOf(paquet)
        if (index < 0) {
            historique.add(paquet)
        } else {
            while (historique.size > index + 1) {
                historique.removeAt(historique.lastIndex)
            }
        }
    }

    private fun revenir(mot: String) {
        if (essais == 0) {
            cibleRetour = if (mot.isEmpty()) {
                historique.getOrNull(historique.size - 2) ?: ""
            } else {
                historique.lastOrNull { it.contains(mot, ignoreCase = true) } ?: ""
            }
        }
        if (cibleRetour.isEmpty()) {
            arreter("Arrêt : application de retour inconnue")
            return
        }
        if (paquetDuDessus() == cibleRetour) {
            journaliser("Retour : $cibleRetour")
            pasAbsentAvant = SystemClock.uptimeMillis() + graceChargement
            suivante(pauseChargement)
            return
        }
        essais++
        if (essais > 4) {
            arreter("Arrêt : retour impossible")
            return
        }
        if (essais == 1) {
            packageManager.getLaunchIntentForPackage(cibleRetour)?.let {
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(it)
            }
        } else {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
        minuteur.postDelayed(executeur, pauseRetour)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        JournalFichier.initialiser(applicationContext)
        Log.d("pr_auto", "Service d'accessibilité connecté")
    }

    override fun onAccessibilityEvent(evenement: AccessibilityEvent?) {
        if (!surveillanceActive || evenement == null) return
        if (evenement.packageName?.toString() == packageName) return

        if (evenement.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            evenement.source?.let { journaliser("Appui : ${libelleDe(it)}") }
        }
        if (!analysePlanifiee) {
            analysePlanifiee = true
            minuteur.postDelayed(analyse, 500)
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        minuteur.removeCallbacks(analyse)
        minuteur.removeCallbacks(executeur)
        seqAuto?.arreter()
        seqAuto = null
        if (instance == this) instance = null
        super.onDestroy()
    }

    private fun journaliser(message: String) {
        Log.d("pr_auto", message)
        FenetreFlottanteService.ajouterLog(message)
    }

    private fun lireEcran(): Pair<String, List<Element>> {
        if (Build.VERSION.SDK_INT >= 33) clearCache()

        // 1. rootInActiveWindow en premier — souvent plus frais que windows list
        try {
            val racine = rootInActiveWindow
            if (racine != null && racine.packageName?.toString() != packageName) {
                racine.refresh()
                val trouves = mutableListOf<Element>()
                explorer(racine, 0, trouves)
                if (trouves.isNotEmpty()) {
                    return (racine.packageName?.toString() ?: "") to trouves.distinct()
                }
            }
        } catch (_: Exception) {}

        // 2. Fallback : itération windows (code actuel)
        for (fenetre in windows.sortedByDescending { it.layer }) {
            if (fenetre.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            if (Build.VERSION.SDK_INT >= 26 && fenetre.isInPictureInPictureMode) continue
            val racine = fenetre.root ?: continue
            racine.refresh()
            val trouves = mutableListOf<Element>()
            explorer(racine, 0, trouves)
            if (trouves.isNotEmpty()) {
                return (racine.packageName?.toString() ?: "") to trouves.distinct()
            }
        }
        return "" to emptyList()
    }

    private fun explorer(
        noeud: AccessibilityNodeInfo,
        profondeur: Int,
        trouves: MutableList<Element>
    ) {
        if (profondeur > 60 || trouves.size >= 150) return

        if (noeud.isVisibleToUser) {
            val zone = Rect()
            noeud.getBoundsInScreen(zone)
            val idVue = noeud.viewIdResourceName ?: ""

            val nom = texteDirect(noeud)
            if (diagnostic && (nom != null || noeud.isClickable)) {
                Log.d("pr_diag", "${noeud.className} clic=${noeud.isClickable} " +
                    "nom=$nom id=$idVue $zone")
            }

            val texte = noeud.text
            if (texte is Spanned && !noeud.isEditable) {
                texte.getSpans(0, texte.length, ClickableSpan::class.java)
                    .forEach {
                        val mot = texte.substring(
                            texte.getSpanStart(it), texte.getSpanEnd(it)
                        )
                        trouves.add(Element("Lien", mot.take(40), idVue, zone))
                    }
            }

            val cliquable = noeud.isClickable || noeud.actionList.contains(
                AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK
            )
            if (cliquable && noeud.isEnabled) {
                var type = typeDe(noeud)
                if (type == "Cliquable" && ressembleAUnBouton(noeud, zone)) {
                    type = "Bouton"
                }
                if (type == "Bouton" || type == "Lien") {
                    val element = Element(type, libelleDe(noeud), idVue, zone)
                    element.noeud = noeud
                    trouves.add(element)
                }
            }
        }

        for (i in 0 until noeud.childCount) {
            val enfant = noeud.getChild(i) ?: continue
            explorer(enfant, profondeur + 1, trouves)
        }
    }

    private fun ressembleAUnBouton(
        noeud: AccessibilityNodeInfo,
        zone: Rect
    ): Boolean {
        val hauteurMax = 72 * resources.displayMetrics.density
        if (zone.height() > hauteurMax) return false

        var nom = texteDirect(noeud)
        if (nom == null) {
            val textes = mutableListOf<String>()
            textesEnfants(noeud, 0, textes)
            nom = textes.joinToString(" ")
        }
        return nom.isNotBlank() && nom.length <= 40
    }

    private fun typeDe(noeud: AccessibilityNodeInfo): String {
        val role = noeud.extras
            .getCharSequence("AccessibilityNodeInfo.chromeRole")?.toString()
        val classe = noeud.className?.toString() ?: ""
        val texte = noeud.text?.toString() ?: ""
        return when {
            noeud.isEditable -> "Champ"
            role == "link" || texte.startsWith("http") ||
                texte.startsWith("www.") -> "Lien"
            noeud.isCheckable -> "Case"
            role == "button" || classe.contains("Button") -> "Bouton"
            else -> "Cliquable"
        }
    }

    private fun texteDirect(noeud: AccessibilityNodeInfo): String? {
        val texte = if (noeud.isEditable) {
            if (Build.VERSION.SDK_INT >= 26) noeud.hintText else null
        } else {
            noeud.text
        }
        return texte?.toString()?.takeIf { it.isNotBlank() }
            ?: noeud.contentDescription?.toString()?.takeIf { it.isNotBlank() }
    }

    private fun textesEnfants(
        noeud: AccessibilityNodeInfo,
        profondeur: Int,
        textes: MutableList<String>
    ) {
        if (profondeur > 5) return
        for (i in 0 until noeud.childCount) {
            val enfant = noeud.getChild(i) ?: continue
            if (enfant.isClickable || enfant.isPassword) continue
            val texte = texteDirect(enfant)
            if (texte != null) textes.add(texte)
            else textesEnfants(enfant, profondeur + 1, textes)
        }
    }

    private fun libelleDe(noeud: AccessibilityNodeInfo): String {
        if (noeud.isPassword) return "champ mot de passe"
        texteDirect(noeud)?.let { return it.take(40) }

        val textes = mutableListOf<String>()
        textesEnfants(noeud, 0, textes)
        if (textes.isNotEmpty()) return textes.joinToString(" · ").take(60)

        return noeud.viewIdResourceName?.substringAfter("/")
            ?: noeud.className?.toString()?.substringAfterLast('.')
            ?: "élément sans libellé"
    }

    private fun signature(e: Element) = "${e.type}|${e.libelle}"

    private fun filtrer(tous: List<Element>): List<Element> {
        val resultat = tous
            .sortedWith(
                compareBy<Element>({ it.zone.centerY() }, { it.zone.centerX() })
            )
            .filter { e ->
                (filtreNom.isEmpty() ||
                    e.libelle.equals(filtreNom, ignoreCase = true)) &&
                (filtreVoisin.isEmpty() || tous.any { v ->
                    v.libelle.equals(filtreVoisin, ignoreCase = true) &&
                        v.zone.centerY() > e.zone.top &&
                        v.zone.centerY() < e.zone.bottom
                })
            }
        if (filtreAuDessus.isEmpty()) return resultat

        val limite = tous
            .filter { it.libelle.equals(filtreAuDessus, ignoreCase = true) }
            .minOfOrNull { it.zone.top }
        if (limite != null) {
            return resultat.filter { it.zone.centerY() < limite }
        }
        return if (resultat.size == 1) resultat else emptyList()
    }

    private fun cibleSuivante() {
        val elements = filtrer(lireEcran().second)
        if (elements.isEmpty()) {
            cible = null
            journaliser("Aucune cible ne correspond")
            return
        }
        val signatures = elements.map { signature(it) }.toSet()
        if (signatures != signaturesCibles) {
            signaturesCibles = signatures
            indexCible = -1
        }
        indexCible = (indexCible + 1) % elements.size
        val choisie = elements[indexCible]
        cible = choisie
        journaliser("Cible ${indexCible + 1}/${elements.size} → ${choisie.decrire()}")
    }

    private fun appuyer() {
        val voulue = cible
        if (voulue == null) {
            journaliser("Choisissez d'abord une cible")
            return
        }
        val actuelle = lireEcran().second
            .let { filtrer(it) }
            .firstOrNull {
                it.type == voulue.type && it.libelle == voulue.libelle &&
                    it.zone.contains(voulue.zone.centerX(), voulue.zone.centerY())
            }
        cible = null
        if (actuelle == null) {
            journaliser("La cible n'est plus à l'écran")
            return
        }
        val noeud = actuelle.noeud
        if (noeud == null) {
            journaliser("Lien au milieu d'un texte : appui non pris en charge")
            return
        }
        if (noeud.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            journaliser("Appui effectué : ${actuelle.libelle}")
        } else {
            toucher(actuelle.zone.centerX(), actuelle.zone.centerY())
        }
    }

    private fun toucher(x: Int, y: Int) {
        val chemin = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val geste = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(chemin, 0, 50))
            .build()
        val envoye = dispatchGesture(geste, null, null)
        journaliser(if (envoye) "Geste envoyé [$x, $y]" else "Geste refusé")
    }

    fun toucherPoint(x: Int, y: Int) {
        toucher(x, y)
    }

    private fun inspecterEcran() {
        val (application, elements) = lireEcran()
        applicationPrecedente = application
        precedents = elements

        journaliser("--- ${elements.size} élément(s) : $application ---")
        elements.forEach { journaliser(it.decrire()) }
    }

    private fun comparerEcran() {
        val (application, actuels) = lireEcran()
        if (application != applicationPrecedente) {
            inspecterEcran()
            return
        }

        val anciens = precedents.toMutableList()
        val restants = actuels.filter { nouveau ->
            val i = anciens.indexOfFirst {
                it.type == nouveau.type && it.libelle == nouveau.libelle
            }
            if (i >= 0) anciens.removeAt(i)
            i < 0
        }

        for (nouveau in restants) {
            val i = anciens.indexOfFirst {
                it.type == nouveau.type && it.idVue == nouveau.idVue &&
                    it.zone.contains(nouveau.zone.centerX(), nouveau.zone.centerY())
            }
            if (i >= 0) {
                val ancien = anciens.removeAt(i)
                journaliser("Renommé : ${ancien.libelle} → ${nouveau.libelle}")
            } else {
                journaliser("Apparu : ${nouveau.decrire()}")
            }
        }
        anciens.forEach { journaliser("Disparu : ${it.libelle}") }
        precedents = actuels
    }   
    
    
}   