package mg.bendev.pr_auto.pr_auto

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
    // Hors du constructeur : ne compte pas dans les comparaisons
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

        fun definirBoucle(active: Boolean) {
            instance?.boucleInfinie = active
        }   
    }

    private val minuteur = Handler(Looper.getMainLooper())
    private var analysePlanifiee = false
    private var precedents = listOf<Element>()
    private var applicationPrecedente = ""
    private var cible: Element? = null
    private var indexCible = -1
    private var signaturesCibles = setOf<String>()

    // Mettre à true pour voir dans logcat (pr_diag) tout ce qu'Android expose
    private val diagnostic = false

    // Regroupe les rafales d'événements : au plus une analyse toutes les 500 ms
    private val analyse = Runnable {
        analysePlanifiee = false
        if (surveillanceActive) comparerEcran()
    }

    // ===================== RÉGLAGES DE VITESSE =====================
    // En millisecondes (1000 = 1 seconde). Le « L » veut dire « Long »,
    // le type de nombre qu'Android attend pour les durées.
    private val pauseApresAppui = 300L      // repos après un appui
    private val intervalleRecherche = 300L  // écart entre deux recherches
    private val pauseChargement = 400L      // après « ouvrir » ou « actualiser »
    private val delaiAbsent = 1500L         // avant ?, ! ou « sinon »
    private val delaiMaximum = 15000L       // avant d'abandonner
    private val pauseRetour = 1200L         // entre deux essais de retour
    private val graceChargement = 5000L     // temps laissé à une page pour charger
    private val maxRetours = 30             // retours @ autorisés par passage

    // ===================== MÉMOIRE DE LA SÉQUENCE =====================
    private var etapes = listOf<String>()   // les lignes à exécuter
    private var numero = 0                  // ligne en cours (0 = première)
    private var essais = 0                  // recherches faites sur cette ligne
    private var actualisations = 0          // actualisations faites par « ! »
    private var retours = 0                 // retours vers un repère @
    private val historique = mutableListOf<String>() // applications visitées
    private var cibleRetour = ""            // application visée par « retour »
    private var pasAbsentAvant = 0L         // avant cette heure, rien n'est « absent »
    private var boucleInfinie = true        // true = tourne en boucle

    // « executeur » est la tâche que le minuteur relance : elle appelle avancer()
    private val executeur = Runnable { avancer() }

    // Appelé par le bouton « Lancer »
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
        journaliser("Boucle active : les étapes se répéteront indéfiniment")
        minuteur.post(executeur)
    }   

    // Appelé par « Stop » ou en cas de problème
    private fun arreter(raison: String) {
        minuteur.removeCallbacks(executeur) // plus rien n'est programmé
        etapes = emptyList()
        journaliser(raison)
    }

    // LE CŒUR : traite UNE ligne, puis programme la suite avec le minuteur
    private fun avancer() {
        if (numero >= etapes.size) {
            if (boucleInfinie) {
                numero = 0
                essais = 0
                actualisations = 0
                retours = 0
                historique.clear()
                noterApplication()
                journaliser("☀️ Nouveau tour — retour à l'étape 1")
                minuteur.postDelayed(executeur, pauseChargement)
                return
            } else {
                arreter("Séquence terminée")
                return
            }
        }
        val etape = etapes[numero]
        noterApplication()

        // --- Repère @ : rien à faire, ligne suivante ---
        if (etape.startsWith("@")) {
            suivante(0)

        // --- « retour » ou « retour brave » ---
        } else if (etape.substringBefore(" ").lowercase() in
            listOf("retour", "revenir")
        ) {
            revenir(etape.substringAfter(" ", "").trim())

        // --- Actualiser la page ---
        } else if (etape.equals("actualiser", ignoreCase = true)) {
            actualiser()
            suivante(pauseChargement)

        // --- Ouvrir un lien ---
        } else if (etape.startsWith("ouvrir ", ignoreCase = true)) {
            ouvrirLien(etape.substring(7).trim())

        // --- Vérifier qu'un texte est affiché ---
        } else if (etape.startsWith("vérifier ", ignoreCase = true) ||
            etape.startsWith("verifier ", ignoreCase = true)
        ) {
            val voulu = etape.substringAfter(" ").trim()
            // Prend la fenêtre d'application la plus haute
            val racine = windows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .maxByOrNull { it.layer }?.root
            // Oublie l'ancien contenu pour lire l'écran actuel
            if (Build.VERSION.SDK_INT >= 33) clearCache()
            racine?.refresh()
            if (racine != null && texteVisible(racine, voulu, 0)) {
                journaliser("Vérifié : $voulu")
                suivante(intervalleRecherche)
            } else {
                patienter()
            }

        // --- Attendre qu'une application soit ouverte ---
        } else if (etape.startsWith("attendre ", ignoreCase = true)) {
            val mot = etape.substring(9).trim()
            if (paquetDuDessus().contains(mot, ignoreCase = true)) {
                suivante(intervalleRecherche)
            } else {
                patienter()
            }

        // --- Sinon, la ligne est le nom d'un bouton ou d'un lien ---
        } else {
            // Découpe « Nom < Repère? sinon action, @r » en morceaux
            val principal = etape.substringBefore(" sinon ").trim()
            val secours = etape.substringAfter(" sinon ", "").trim()
            val facultatif = principal.endsWith("?")
            val reessayer = principal.endsWith("!")
            val corps = principal.removeSuffix("?").removeSuffix("!").trim()
            val nom = corps.substringBefore("<").trim()
            val repere = corps.substringAfter("<", "").trim()

            // Cherche le bouton à l'écran
            val trouves = chercher(nom, repere)
            // Vrai quand on a assez attendu pour le déclarer absent
            // Il faut aussi que le délai de chargement soit passé
            val absent = trouves.isEmpty() &&
                essais >= delaiAbsent / intervalleRecherche &&
                SystemClock.uptimeMillis() >= pasAbsentAvant

            if (absent && (secours.isNotEmpty() || facultatif || reessayer)) {
                montrerElementsVus(nom)
            }

            when {
                // Absent, avec « sinon » : on fait l'action de secours
                absent && secours.isNotEmpty() -> appliquerSecours(secours)

                // Absent, avec « ? » : on passe à la ligne suivante
                absent && facultatif -> {
                    journaliser("Ignoré : $nom")
                    suivante(intervalleRecherche)
                }

                // Absent, avec « ! » : on actualise, 3 fois au plus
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

                // Pas encore là : on réessaie un peu plus tard
                trouves.isEmpty() -> patienter()

                // Plusieurs boutons du même nom : on ne devine pas
                trouves.size > 1 ->
                    arreter("Arrêt : plusieurs « $nom », précisez un repère")

                // Un seul : on appuie, puis on passe à la suite
                cliquer(trouves[0]) -> {
                    journaliser("Étape ${numero + 1} : $nom")
                    suivante(pauseApresAppui)
                }

                else -> arreter("Arrêt : appui impossible sur « $nom »")
            }
        }
    }

    // Forme : « actualiser, @debut » ou « Autre bouton, @debut »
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
        // Le retour reste sur la même page : jamais avant un « ouvrir »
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

    // Tire la page vers le bas, à droite pour éviter la fenêtre flottante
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

    // Cherche le texte exact, même sur un bouton devenu désactivé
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

    // « ouvrir lien », « ouvrir brave lien » ou « ouvrir chrome lien »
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
            // La page va charger : on lui laisse du temps
            pasAbsentAvant = SystemClock.uptimeMillis() + graceChargement
            startActivity(intent)
            journaliser("Étape ${numero + 1} : ouverture de $lien")
            suivante(pauseChargement)
        } catch (e: ActivityNotFoundException) {
            arreter("Arrêt : impossible d'ouvrir $lien")
        }
    }

    // « Nom » : nom exact. « Début* » : le premier, en partant du haut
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
                // Les noms affichés sont coupés à partir de 40 caractères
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

    // Remplace les espaces insécables et les retours à la ligne par un espace
    private fun normaliser(texte: String): String {
        return texte.replace(Regex("[\\s\\u00A0\\u202F]+"), " ").trim()
    }

    // Aide au dépannage : liste ce que le service voit à cet instant
    private fun montrerElementsVus(nom: String) {
        val (application, elements) = lireEcran()
        journaliser("« $nom » absent. Vu dans $application :")
        elements.forEach { journaliser("  " + it.decrire()) }
    }

    // Passe à la ligne suivante après « delai » millisecondes
    private fun suivante(delai: Long) {
        numero++
        essais = 0
        actualisations = 0
        // Avant un « retour », on laisse au moins 2 s à l'autre application
        // pour s'ouvrir, sinon on reviendrait au mauvais endroit
        val retourEnsuite = etapes.getOrNull(numero)
            ?.substringBefore(" ")?.lowercase() in listOf("retour", "revenir")
        minuteur.postDelayed(
            executeur,
            if (retourEnsuite) maxOf(delai, 2000L) else delai
        )
    }

    // La cible n'est pas là : on relance la même ligne un peu plus tard
    private fun patienter() {
        essais++
        if (essais > delaiMaximum / intervalleRecherche) {
            montrerElementsVus(etapes[numero])
            arreter("Arrêt : « ${etapes[numero]} » introuvable")
        } else {
            minuteur.postDelayed(executeur, intervalleRecherche)
        }
    }

    // Donne seulement l'application du dessus, sans lire tous les boutons
    private fun paquetDuDessus(): String {
        return windows
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .maxByOrNull { it.layer }
            ?.root?.packageName?.toString() ?: ""
    }

    // Retient l'ordre dans lequel les applications ont été ouvertes
    private fun noterApplication() {
        val paquet = paquetDuDessus()
        if (paquet.isEmpty()) return
        val index = historique.indexOf(paquet)
        if (index < 0) {
            historique.add(paquet)  // nouvelle application
        } else {
            // On est revenu en arrière : on efface ce qui venait après
            while (historique.size > index + 1) {
                historique.removeAt(historique.lastIndex)
            }
        }
    }

    private fun revenir(mot: String) {
        // La destination est choisie une seule fois, au premier essai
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
            // La page revient à l'écran : on lui laisse le temps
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
        Log.d("pr_auto", "Service d'accessibilité connecté")
    }

    override fun onAccessibilityEvent(evenement: AccessibilityEvent?) {
        if (!surveillanceActive || evenement == null) return
        // Ignore notre propre journal, sinon il se déclencherait lui-même
        if (evenement.packageName?.toString() == packageName) return

        if (evenement.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            evenement.source?.let { journaliser("Appui : ${libelleDe(it)}") }
        }
        if (!analysePlanifiee) {
            analysePlanifiee = true
            minuteur.postDelayed(analyse, 500)
        }
    }

    override fun onInterrupt() {
    }

    override fun onDestroy() {
        minuteur.removeCallbacks(analyse)
        minuteur.removeCallbacks(executeur)
        if (instance == this) instance = null
        super.onDestroy()
    }

    private fun journaliser(message: String) {
        Log.d("pr_auto", message)
        FenetreFlottanteService.ajouterLog(message)
    }

    // Lit uniquement la fenêtre d'application située au-dessus des autres
    private fun lireEcran(): Pair<String, List<Element>> {
        // Android 13+ : on oublie l'ancien contenu gardé en mémoire
        if (Build.VERSION.SDK_INT >= 33) clearCache()

        for (fenetre in windows.sortedByDescending { it.layer }) {
            // Écarte bulles, superpositions, clavier et barres système
            if (fenetre.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            // Écarte la mini-vidéo flottante
            if (Build.VERSION.SDK_INT >= 26 &&
                fenetre.isInPictureInPictureMode
            ) continue
            val racine = fenetre.root ?: continue
            racine.refresh() // demande le contenu à jour

            val trouves = mutableListOf<Element>()
            explorer(racine, 0, trouves)
            return (racine.packageName?.toString() ?: "") to trouves.distinct()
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

            // Liens placés à l'intérieur d'un texte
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

    // Bouton personnalisé : cliquable, peu haut et avec un nom court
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
        // Rôle web fourni par Chrome et les WebView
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
        // Pour un champ de saisie, on ne lit jamais ce qui a été tapé
        val texte = if (noeud.isEditable) {
            if (Build.VERSION.SDK_INT >= 26) noeud.hintText else null
        } else {
            noeud.text
        }
        return texte?.toString()?.takeIf { it.isNotBlank() }
            ?: noeud.contentDescription?.toString()?.takeIf { it.isNotBlank() }
    }

    // Quand le bouton n'a pas de texte, on le cherche dans ses enfants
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

    // Trie de haut en bas puis applique le nom et le voisin demandés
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

        // Ne garde que ce qui est plus haut que le repère
        val limite = tous
            .filter { it.libelle.equals(filtreAuDessus, ignoreCase = true) }
            .minOfOrNull { it.zone.top }
        if (limite != null) {
            return resultat.filter { it.zone.centerY() < limite }
        }
        // Repère absent : on n'accepte qu'une cible sans ambiguïté
        return if (resultat.size == 1) resultat else emptyList()
    }

    private fun cibleSuivante() {
        val elements = filtrer(lireEcran().second)
        if (elements.isEmpty()) {
            cible = null
            journaliser("Aucune cible ne correspond")
            return
        }
        // La liste a changé : on repart du début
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
        // Relit l'écran : on n'appuie que si la cible est toujours là
        val actuelle = lireEcran().second
            .let { filtrer(it) }
            // Même nom ET même emplacement, pour ne pas viser un homonyme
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

    // Solution de secours : simule un doigt aux coordonnées
    private fun toucher(x: Int, y: Int) {
        val chemin = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val geste = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(chemin, 0, 50))
            .build()
        val envoye = dispatchGesture(geste, null, null)
        journaliser(if (envoye) "Geste envoyé [$x, $y]" else "Geste refusé")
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

        // 1. Même type et même nom : inchangé, même après un défilement
        val anciens = precedents.toMutableList()
        val restants = actuels.filter { nouveau ->
            val i = anciens.indexOfFirst {
                it.type == nouveau.type && it.libelle == nouveau.libelle
            }
            if (i >= 0) anciens.removeAt(i)
            i < 0
        }

        // 2. Même emplacement mais autre nom : renommé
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