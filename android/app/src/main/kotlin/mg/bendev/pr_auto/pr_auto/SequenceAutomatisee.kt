package mg.bendev.pr_auto.pr_auto

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import kotlin.math.abs

class SequenceAutomatisee(private val service: ServiceAccessibilite) {

    // ==================== CONFIGURATION ====================
    private val lienBrave = "https://pr.social/tasks"

    private val prefixeCommencer = "Commencer"
    private val nomTacheSuivante = "Tâche suivante"
    private val prefixeLienInsta = "www.instagram.com/"
    private val nomOuvrirInsta = "Ouvrir Instagram"
    private val nomSuivre = "Suivre"
    private val nomSuivi = "Suivi(e)"
    private val nomVerificationLike = "❤"

    // Tâches qu'on ne traite pas
    private val prefixesAIgnorer = listOf(
        "Commentaire sur Instagram",
        "Commenter sur Instagram",
        "Partage sur Instagram",
        "Repost sur Instagram"
    )
    private val prefixesTache = listOf(
        "Abonnement sur Instagram",
        "J'aime sur Instagram"
    )
    private val nomsVerifier = listOf(
        "Vérifier mon abonnement",
        "Vérifier mon J'aime"
    )

    // Marqueurs qui signalent qu'un popup de tâche est ouvert
    private val marqueursPopup = listOf(
        "Commencer",
        nomTacheSuivante,
        "Copier le lien",
        "Annuler la tâche",
        "Le lien ne fonctionne pas",
        "Ouvrir Instagram",       // ← NOUVEAU : visible uniquement dans le popup
        "www.instagram.com",      // ← NOUVEAU : lien visible uniquement dans le popup
        "Fermer"
    )

    // ==================== ÉTATS ====================
    private enum class Etat {
        OUVRIR_LIEN,
        CHERCHER_TACHE,
        POPUP_TACHE,
        CHOISIR_LIEN,
        ANNULER_COMMENTAIRE,
        CONFIRMER_ANNULATION,
        INSTAGRAM,
        VERIF_INSTAGRAM,
        RETOUR_BRAVE,
        VERIFIER_ABONNEMENT,
        APRES_VERIF,
        VERIFIER_RETOUR
    }

    private var etat = Etat.OUVRIR_LIEN
    private var essais = 0
    private var pasAbsentAvant = 0L
    private var estJaima = false
    private var prixTache = 0.0

    private var totalGains = 0.0
    private var totalTaches = 0

    private val minuteur = Handler(Looper.getMainLooper())
    private val executeur = Runnable { avancer() }

    private var derniereVerifierRatioX: Float? = null
    private var derniereVerifierRatioY: Float? = null

    // ==================== VITESSES ====================
    private val delaiChargement = 800L
    private val intervalleRecherche = 200L
    private val delaiMaximum = 4000L
    private val delaiVerification = 5000L
    private val delaiAppui = 400L
    private val delaiVerifPopup = 800L
    private val delaiOuvertureApp = 2500L

    // ==================== LANCEMENT ====================
    fun lancer() {
        estEnCours = true
        FenetreFlottanteService.synchroniserEtatExterne() 
        etat = Etat.OUVRIR_LIEN
        essais = 0
        pasAbsentAvant = 0L
        estJaima = false
        prixTache = 0.0
        totalGains = 0.0
        totalTaches = 0
        derniereVerifierRatioX = null
        derniereVerifierRatioY = null
        minuteur.post(executeur)
        log("Séquence démarrée")
    }

    fun arreter() {
        estEnCours = false
        FenetreFlottanteService.synchroniserEtatExterne()
        minuteur.removeCallbacks(executeur)
        log("Séquence arrêtée [état=$etat, essais=$essais] — Tâches: $totalTaches, Gains: \$${"%.4f".format(totalGains)}")
    }

    companion object {
        @Volatile
        var estEnCours = false
            private set
    }

    // ==================== CŒUR ====================
    private fun avancer() {
        try {
            when (etat) {
                Etat.OUVRIR_LIEN -> ouvrirLien()
                Etat.CHERCHER_TACHE -> chercherTache()
                Etat.POPUP_TACHE -> popupTache()
                Etat.CHOISIR_LIEN -> choisirLien()
                Etat.ANNULER_COMMENTAIRE -> annulerCommentaire()
                Etat.CONFIRMER_ANNULATION -> confirmerAnnulation() 
                Etat.INSTAGRAM -> instagram()
                Etat.VERIF_INSTAGRAM -> verifInstagram()
                Etat.RETOUR_BRAVE -> retourBrave()
                Etat.VERIFIER_ABONNEMENT -> verifierAbonnement()
                Etat.APRES_VERIF -> apresVerif()
                Etat.VERIFIER_RETOUR -> verifierRetour()
            }
        } catch (e: Exception) {
            log("ERREUR dans $etat : ${e.message} → reset")
            etat = Etat.OUVRIR_LIEN
            essais = 0
            planifier(delaiChargement * 2)
        }
    }

    // --- ÉTAPE 1 ---
    private fun ouvrirLien() {
        service.ouvrirLienDirect(lienBrave)
        etat = Etat.CHERCHER_TACHE
        essais = 0
        pasAbsentAvant = SystemClock.uptimeMillis() + delaiChargement
        log("Étape 1 : ouverture de $lienBrave")
        planifier(delaiChargement)
    }

    // --- ÉTAPE 2 ---
    private fun chercherTache() {
        val trouves = prefixesTache.flatMap { service.chercherParPrefixe(it) }
            .sortedWith(compareBy({ it.zone.centerY() }, { it.zone.centerX() }))

        when {
            trouves.isEmpty() -> {
                essais++
                if (essais == 1) {
                    val ignorees = prefixesAIgnorer.flatMap { service.chercherParPrefixe(it) }
                    if (ignorees.isNotEmpty()) {
                        log("Étape 2 : uniquement des tâches ignorées (${ignorees.size}) → skip")
                    }
                }
                if (essais > 5) {
                    if (popupOuvert()) {
                        log("Étape 2 : aucune tâche mais popup ouvert → traiter popup")
                        etat = Etat.POPUP_TACHE
                        essais = 0
                        planifier(intervalleRecherche)
                        return
                    }
                    log("Aucune tâche visible → actualiser")
                    service.actualiserExterne()
                    essais = 0
                    pasAbsentAvant = SystemClock.uptimeMillis() + delaiChargement
                    planifier(delaiChargement)
                } else {
                    planifier(intervalleRecherche)
                }
            }
            else -> {
                if (service.cliquerExterne(trouves[0])) {
                    log("Étape 2 : appui « ${trouves[0].libelle} »")
                    etat = Etat.POPUP_TACHE
                    essais = 0
                    planifier(delaiAppui)
                } else {
                    arreter()
                }
            }
        }
    }

    // --- ÉTAPE 3 : Popup ---
    private fun popupTache() {
        val (_, elements) = service.lireEcranExterne()

        val commencer = elements.firstOrNull {
            service.normaliserExterne(it.libelle).startsWith(prefixeCommencer, ignoreCase = true)
        }
        val tacheSuivante = elements.firstOrNull {
            service.normaliserExterne(it.libelle).startsWith(nomTacheSuivante, ignoreCase = true)
        }

        // ← FIX BUG 2 : suppression de la branche `listeVisible`.
        // Les tâches restent visibles dans l'arbre d'accessibilité DERRIÈRE le popup,
        // donc `listeVisible` était toujours vrai et déclenchait un retour prématuré.

        when {
            commencer != null -> {
                val prix = extrairePrix(commencer.libelle)

                // Les commentaires coûtent ≥ $0.0035 (souvent ~$0.0057).
                // Les abonnements/likes observés : $0.001 à $0.0043.
                if (prix >= 0.005) {
                    log("Étape 3 : prix \$${"%.4f".format(prix)} → commentaire → annulation")
                    if (service.cliquerExterne(commencer)) {
                        etat = Etat.ANNULER_COMMENTAIRE
                        essais = 0
                        planifier(delaiAppui)
                    } else {
                        arreter()
                    }
                    return
                }

                prixTache = prix
                log("Étape 3 : « ${commencer.libelle} » (prix: \$${"%.4f".format(prixTache)})")
                if (service.cliquerExterne(commencer)) {
                    etat = Etat.CHOISIR_LIEN
                    essais = 0
                    planifier(delaiAppui)
                } else {
                    arreter()
                }
            }
            tacheSuivante != null -> {
                log("Étape 3 : place prise → « $nomTacheSuivante »")
                if (service.cliquerExterne(tacheSuivante)) {
                    etat = Etat.CHERCHER_TACHE
                    essais = 0
                    planifier(400L)
                } else {
                    arreter()
                }
            }
            else -> {
                essais++
                if (essais > 15) {
                    log("Étape 3 : popup toujours fermée → retour liste")
                    etat = Etat.CHERCHER_TACHE
                    essais = 0
                    planifier(delaiChargement)
                } else {
                    planifier(intervalleRecherche)
                }
            }
        }
    }

    // --- ÉTAPE 4 ---
    private fun choisirLien() {
        val (_, elements) = service.lireEcranExterne()
        if (estTacheCommentaire(elements)) {
            log("Étape 4 : commentaire détecté (marqueurs) → annulation")
            annulerCommentaire()
            return
        }

        val ouvrir = elements.firstOrNull {
            service.normaliserExterne(it.libelle).startsWith(nomOuvrirInsta, ignoreCase = true)
        }
        val lienInsta = elements.firstOrNull {
            it.libelle.startsWith(prefixeLienInsta, ignoreCase = true)
        }

        // Calcul AVANT le log
        val url = lienInsta?.libelle?.lowercase() ?: ""
        estJaima = url.contains("/reel/") ||
                url.contains("/p/") ||
                url.contains("/reels/") ||
                url.contains("/tv/")

        when {
            ouvrir != null -> {
                log("Étape 4 : appui « $nomOuvrirInsta » (${if (estJaima) "J'aime" else "Abonnement"})")
                if (service.cliquerExterne(ouvrir)) {
                    etat = Etat.INSTAGRAM
                    essais = 0
                    planifier(delaiOuvertureApp)
                    return
                }
            }
        }

        // Fallback : cliquer directement le lien
        if (lienInsta != null) {
            log("Étape 4 : lien = ${lienInsta.libelle} (${if (estJaima) "J'aime" else "Abonnement"})")
            if (service.cliquerExterne(lienInsta)) {
                etat = Etat.INSTAGRAM
                essais = 0
                planifier(delaiOuvertureApp)
                return
            }
        }

        // Fallback : "Tâche suivante"
        val tacheSuivante = elements.firstOrNull {
            service.normaliserExterne(it.libelle).startsWith(nomTacheSuivante, ignoreCase = true)
        }
        if (tacheSuivante != null) {
            log("Étape 4 : « $nomTacheSuivante » → skip")
            if (service.cliquerExterne(tacheSuivante)) {
                etat = Etat.CHERCHER_TACHE
                essais = 0
                planifier(delaiAppui)
                return
            }
        }

        // Rien reconnu
        essais++
        if (essais > delaiMaximum / intervalleRecherche) {
            log("Étape 4 : rien reconnu → actualiser")
            service.actualiserExterne()
            essais = 0
            pasAbsentAvant = SystemClock.uptimeMillis() + delaiChargement
            planifier(delaiChargement)
        } else {
            planifier(intervalleRecherche)
        }
    }

    // --- ÉTAPE 5 : Instagram ---
    private fun instagram() {
        val paquet = service.paquetActuelExterne()
        if (!paquet.contains("instagram", ignoreCase = true)) {

            // ← FIX BUG 1 : gérer le cas où le lien a ouvert Instagram en WEB dans Brave
            if (paquet.contains("brave", ignoreCase = true)) {
                // Cas 1a : popup toujours visible → re-cliquer "Ouvrir Instagram"
                val ouvrir = service.chercherExterne(nomOuvrirInsta, "")
                if (ouvrir.isNotEmpty()) {
                    log("Étape 5 : popup encore visible → re-clic « $nomOuvrirInsta »")
                    service.cliquerExterne(ouvrir[0])
                    essais = 0
                    planifier(delaiOuvertureApp)
                    return
                }

                // Cas 1b : page Instagram web détectée (Suivre/Suivi(e) visible sans être dans l'app)
                val surIgWeb = service.chercherExterne(nomSuivre, "").isNotEmpty() ||
                               service.chercherExterne(nomSuivi, "").isNotEmpty()
                if (surIgWeb) {
                    when {
                        essais == 0 -> {
                            log("Étape 5 : Instagram web dans Brave → bouton back")
                            service.performGlobalActionBack()
                            essais = 1
                            planifier(1000L)
                            return
                        }
                        essais >= 3 -> {
                            log("Étape 5 : back inefficace → recharger page tâches")
                            service.ouvrirLienDirect(lienBrave)
                            etat = Etat.CHERCHER_TACHE
                            essais = 0
                            pasAbsentAvant = SystemClock.uptimeMillis() + delaiChargement
                            planifier(delaiChargement * 2)
                            return
                        }
                    }
                }
            }

            essais++
            // ← FIX BUG 1 : plus patient (20 × 500ms = 10s pour le démarrage app)
            if (essais > 12) {
                log("Étape 5 : Instagram pas ouvert après 10s → retour liste")
                service.ouvrirBraveDirect()
                etat = Etat.CHERCHER_TACHE
                essais = 0
                planifier(delaiChargement)
                return
            }
            planifier(500L)
            return
        }

        if (estJaima) {
            service.doubleTapCentre()
            log("Étape 5 : double tap (like)")
            etat = Etat.VERIF_INSTAGRAM
            essais = 0
            planifier(1500L)
            return
        }

        val suivre = service.chercherExterne(nomSuivre, "")
        val dejaSuivi = service.chercherExterne(nomSuivi, "")

        when {
            suivre.isNotEmpty() -> {
                if (service.cliquerExterne(suivre[0])) {
                    log("Étape 5 : appui « $nomSuivre »")
                    etat = Etat.VERIF_INSTAGRAM
                    essais = 0
                    planifier(2500L)
                } else {
                    arreter()
                }
            }
            dejaSuivi.isNotEmpty() -> {
                essais++
                if (essais >= 3) {
                    log("Étape 5 : déjà « $nomSuivi » → vérifier")
                    etat = Etat.VERIF_INSTAGRAM
                    essais = 0
                    planifier(500L)
                } else {
                    planifier(1000L)
                }
            }
            else -> {
                // ← FIX BUG 1 : 40 × 500ms = 20s pour laisser la page charger
                essais++
                if (essais > 40) {
                    log("Étape 5 : ni Suivre ni Suivi(e) après 20s → retour liste")
                    service.ouvrirBraveDirect()
                    etat = Etat.CHERCHER_TACHE
                    essais = 0
                    planifier(delaiChargement)
                } else {
                    planifier(500L)
                }
            }
        }
    }

    // --- ÉTAPE 6 ---
    private fun verifInstagram() {
        if (estJaima) {
            // Le double tap a déjà été fait dans instagram().
            // L'icône cœur n'a pas de texte accessible (juste le compte "2.7 K"),
            // donc impossible de vérifier. On suppose le like effectué.
            log("Étape 6 : like effectué → retour Brave")
            etat = Etat.RETOUR_BRAVE
            essais = 0
            planifier(500L)
            return
        }

        val trouves = service.chercherExterne(nomSuivi, "")
        when {
            trouves.isNotEmpty() -> {
                log("Étape 6 : « $nomSuivi » confirmé → retour Brave")
                etat = Etat.RETOUR_BRAVE
                essais = 0
                planifier(500L)
            }
            else -> {
                essais++
                if (essais > 10) {
                    val suivreToujours = service.chercherExterne(nomSuivre, "")
                    if (suivreToujours.isNotEmpty()) {
                        log("Étape 6 : « $nomSuivre » toujours visible → réessayer")
                        if (service.cliquerExterne(suivreToujours[0])) {
                            essais = 0
                            planifier(2500L)
                            return
                        }
                        log("Étape 6 : re-clic impossible")
                    }
                    log("Étape 6 : « $nomSuivi » non vu → forcer retour")
                    etat = Etat.RETOUR_BRAVE
                    essais = 0
                    planifier(500L)
                } else {
                    planifier(500L)
                }
            }
        }
    }

    // --- ÉTAPE 7 ---
    private fun retourBrave() {
        val paquet = service.paquetActuelExterne()
        if (paquet.contains("brave", ignoreCase = true)) {
            log("Étape 7 : déjà sur Brave")
            etat = Etat.VERIFIER_ABONNEMENT
            essais = 0
            planifier(500L)   // ← revient à 500ms
            return
        }

        essais++
        if (essais > 5) {
            log("Étape 7 : impossible de revenir sur Brave")
            arreter()
            return
        }

        if (essais == 1) {
            log("Étape 7 : retour direct sur Brave")
            service.ouvrirBraveDirect()
            planifier(2000L)
        } else {
            log("Étape 7 : 2ᵉ tentative via launch Brave")
            service.ouvrirBraveDirect()
            planifier(2000L)
        }
    }

    // --- ÉTAPE 8 ---
    private fun verifierAbonnement() {
        val elements = service.lireEcranExterne().second
        val paquet = service.paquetActuelExterne()

        if (!paquet.contains("brave", ignoreCase = true)) {
            essais++
            if (essais > 5) {
                log("Étape 8 : pas sur Brave → retour Brave")
                etat = Etat.RETOUR_BRAVE
                essais = 0
            }
            planifier(500L)
            return
        }

        // --- 1) Détection normale ---
        val verifier = elements.firstOrNull { e ->
            val lib = service.normaliserExterne(e.libelle)
            nomsVerifier.any { nom -> lib.startsWith(nom, ignoreCase = true) }
        }
        if (verifier != null) {
            derniereVerifierRatioX = service.ratioX(verifier.zone.centerX())
            derniereVerifierRatioY = service.ratioY(verifier.zone.centerY())

            if (service.cliquerExterne(verifier)) {
                log("Étape 8 : appui « ${verifier.libelle} » (normal, ratio=${"%.3f".format(derniereVerifierRatioX!!)}×${"%.3f".format(derniereVerifierRatioY!!)})")
                totalTaches++
                totalGains += prixTache
                ServiceAccessibilite.mettreAJourStats(totalTaches, totalGains)
                etat = Etat.APRES_VERIF
                essais = 0
                planifier(delaiVerification)
            } else {
                arreter()
            }
            return
        }

        // --- 2) Fallback clic à l'aveugle via ratios ---
        essais++
        val chromeSeul = elements.size < 15
        val ratioValide = derniereVerifierRatioX != null &&
                        derniereVerifierRatioY != null &&
                        derniereVerifierRatioY!! in 0.75f..0.92f &&
                        derniereVerifierRatioX!! in 0.40f..0.60f

        if (chromeSeul && essais == 3 && ratioValide) {
            val x = service.pixelDepuisRatioX(derniereVerifierRatioX!!)
            val y = service.pixelDepuisRatioY(derniereVerifierRatioY!!)
            log("Étape 8 : clic à l'aveugle [$x, $y] (ratio ${"%.3f".format(derniereVerifierRatioX!!)}×${"%.3f".format(derniereVerifierRatioY!!)})")
            service.toucherPoint(x, y)
            totalTaches++
            totalGains += prixTache
            ServiceAccessibilite.mettreAJourStats(totalTaches, totalGains)
            etat = Etat.APRES_VERIF
            essais = 0
            planifier(delaiVerification)
            return
        }

        if (essais % 10 == 0) {
            log("Étape 8 : essai $essais (${elements.size} él.)")
        }

        if (essais > 40) {
            log("Étape 8 : timeout → recharger")
            service.ouvrirLienDirect(lienBrave)
            etat = Etat.CHERCHER_TACHE
            essais = 0
            pasAbsentAvant = SystemClock.uptimeMillis() + delaiChargement
            planifier(delaiChargement * 2)
        } else {
            planifier(500L)
        }
    }

    // --- ÉTAPE 9 ---
    private fun apresVerif() {
        val trouves = service.chercherExterne(nomTacheSuivante, "")
        when {
            trouves.isNotEmpty() -> {
                if (service.cliquerExterne(trouves[0])) {
                    log("Étape 9 : appui « $nomTacheSuivante »")
                    etat = Etat.VERIFIER_RETOUR
                    essais = 0
                    planifier(500L)
                } else {
                    arreter()
                }
            }
            else -> {
            essais++
            if (essais > 20) {
                if (derniereVerifierRatioX != null) {
                    log("Étape 9 : timeout → reset ratios")
                    derniereVerifierRatioX = null
                    derniereVerifierRatioY = null
                }
                log("Étape 9 : « $nomTacheSuivante » absent → retour liste")
                etat = Etat.CHERCHER_TACHE
                essais = 0
                planifier(delaiChargement)
            } else {
                planifier(300L)
            }
        }
        }
    }

    // --- ÉTAPE 10 ---
    private fun verifierRetour() {
        val (_, elements) = service.lireEcranExterne()

        val nouveauPopup = elements.any {
            service.normaliserExterne(it.libelle).startsWith(prefixeCommencer, ignoreCase = true)
        }
        val listeVisible = elements.any { e ->
            val lib = service.normaliserExterne(e.libelle)
            prefixesTache.any { p -> lib.startsWith(p, ignoreCase = true) }
        }

        when {
            nouveauPopup -> {
                log("Vérif : nouveau popup → étape popup")
                etat = Etat.POPUP_TACHE
                essais = 0
                planifier(500L)
            }
            listeVisible -> {
                log("Vérif : liste de tâches → chercher nouvelle tâche")
                etat = Etat.CHERCHER_TACHE
                essais = 0
                planifier(delaiAppui)
            }
            else -> {
                log("Vérif : rien reconnu → actualiser + chercher")
                service.actualiserExterne()
                etat = Etat.CHERCHER_TACHE
                essais = 0
                pasAbsentAvant = SystemClock.uptimeMillis() + delaiChargement
                planifier(delaiChargement)
            }
        }
    }

    // ==================== UTILITAIRES ====================

    /**
     * Détecte si un popup de tâche est ouvert en cherchant un marqueur typique
     * (Commencer / Tâche suivante / Copier le lien / Annuler la tâche / ...).
     */
    private fun popupOuvert(): Boolean {
        return popupOuvertDans(service.lireEcranExterne().second)
    }

    private fun popupOuvertDans(elements: List<Element>): Boolean {
        return elements.any { e ->
            val lib = service.normaliserExterne(e.libelle)
            marqueursPopup.any { m -> lib.startsWith(m, ignoreCase = true) }
        }
    }

    private fun extrairePrix(texte: String): Double {
        val regex = Regex("\\$([0-9]+\\.?[0-9]*)")
        val match = regex.find(texte)
        return match?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
    }

    /** Détecte un popup commentaire via ses marqueurs uniques. */
    private fun estTacheCommentaire(elements: List<Element>): Boolean {
        val marqueurs = listOf(
            "ajouter la capture",
            "ajouter capture",
            "ajouter une capture",
            "vérifier mon commentaire",
            "verifier mon commentaire",
            "copier le commentaire",
            "copier le texte"
        )
        return elements.any { e ->
            val lib = service.normaliserExterne(e.libelle).lowercase()
            marqueurs.any { m -> lib.contains(m) }
        }
    }

    /** Clique « Annuler la tâche » puis attend la confirmation. */
    private fun annulerCommentaire() {
        val elements = service.lireEcranExterne().second
        val annuler = elements.firstOrNull {
            service.normaliserExterne(it.libelle).startsWith("Annuler la tâche", ignoreCase = true)
        }
        if (annuler != null) {
            if (service.cliquerExterne(annuler)) {
                log("Étape 3bis : clic « Annuler la tâche »")
                etat = Etat.CONFIRMER_ANNULATION
                essais = 0
                planifier(700L)
                return
            }
        }
        essais++
        if (essais > 12) {
            log("Étape 3bis : « Annuler la tâche » introuvable → back")
            service.performGlobalActionBack()
            etat = Etat.CHERCHER_TACHE
            essais = 0
            planifier(delaiChargement)
            return
        }
        planifier(300L)
    }

    /** Confirme l'annulation via « Oui, annuler ». */
    private fun confirmerAnnulation() {
        val elements = service.lireEcranExterne().second
        val oui = elements.firstOrNull { e ->
            val lib = service.normaliserExterne(e.libelle).lowercase()
            lib.startsWith("oui, annuler") ||
            lib.startsWith("oui annuler") ||
            lib == "oui" ||
            lib.startsWith("confirmer l'annulation") ||
            lib.startsWith("confirmer la tâche") ||
            lib == "confirmer"
        }
        if (oui != null) {
            if (service.cliquerExterne(oui)) {
                log("Étape 3bis : clic « ${oui.libelle} » → annulation confirmée")
                etat = Etat.CHERCHER_TACHE
                essais = 0
                planifier(delaiChargement)
                return
            }
        }
        essais++
        if (essais > 12) {
            log("Étape 3bis : confirmation introuvable → retour liste")
            etat = Etat.CHERCHER_TACHE
            essais = 0
            planifier(delaiChargement)
            return
        }
        planifier(300L)
    }

    private fun planifier(delai: Long) {
        minuteur.postDelayed(executeur, delai)
    }

    private fun log(msg: String) {
        Log.d("pr_auto", "[SeqAuto] $msg")
        FenetreFlottanteService.ajouterLog("[SeqAuto] $msg")
    }
}