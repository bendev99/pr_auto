package mg.bendev.pr_auto.pr_auto

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import kotlin.math.abs

class SequenceAutomatisee(private val service: ServiceAccessibilite) {

    // ==================== CONFIGURATION ====================
    private val lienBrave = "https://pr.social/tasks"

    private val prefixeTache = "Abonnement sur Instagram"
    private val prefixeCommencer = "Commencer"
    private val nomTacheSuivante = "Tâche suivante"
    private val prefixeLienInsta = "www.instagram.com/"
    private val nomOuvrirInsta = "Ouvrir Instagram"
    private val nomSuivre = "Suivre"
    private val nomSuivi = "Suivi(e)"
    private val nomVerifierAbonnement = "Vérifier mon abonnement"
    private val nomVerificationLike = "❤"

    // ==================== ÉTATS ====================
    private enum class Etat {
        OUVRIR_LIEN,
        CHERCHER_TACHE,
        POPUP_TACHE,
        CHOISIR_LIEN,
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

    // Compteur de gains
    private var totalGains = 0.0
    private var totalTaches = 0

    private val minuteur = Handler(Looper.getMainLooper())
    private val executeur = Runnable { avancer() }

    // ==================== VITESSES ====================
    private val delaiChargement = 1200L
    private val intervalleRecherche = 200L
    private val delaiMaximum = 6000L
    private val delaiVerification = 5000L
    private val delaiAppui = 600L
    private val delaiVerifPopup = 1000L
    private val delaiRetourBrave = 800L

    // ==================== LANCEMENT ====================
    fun lancer() {
        etat = Etat.OUVRIR_LIEN
        essais = 0
        pasAbsentAvant = 0L
        estJaima = false
        prixTache = 0.0
        totalGains = 0.0
        totalTaches = 0
        minuteur.post(executeur)
        log("Séquence démarrée")
    }

    fun arreter() {
        minuteur.removeCallbacks(executeur)
        log("Séquence arrêtée — Tâches: $totalTaches, Gains: \$${"%.4f".format(totalGains)}")
    }

    // ==================== CŒUR ====================
    private fun avancer() {
        when (etat) {
            Etat.OUVRIR_LIEN -> ouvrirLien()
            Etat.CHERCHER_TACHE -> chercherTache()
            Etat.POPUP_TACHE -> popupTache()
            Etat.CHOISIR_LIEN -> choisirLien()
            Etat.INSTAGRAM -> instagram()
            Etat.VERIF_INSTAGRAM -> verifInstagram()
            Etat.RETOUR_BRAVE -> retourBrave()
            Etat.VERIFIER_ABONNEMENT -> verifierAbonnement()
            Etat.APRES_VERIF -> apresVerif()
            Etat.VERIFIER_RETOUR -> verifierRetour()
        }
    }

    // --- ÉTAPE 1 : Ouvrir Brave ---
    private fun ouvrirLien() {
        service.ouvrirLienDirect(lienBrave)
        etat = Etat.CHERCHER_TACHE
        essais = 0
        pasAbsentAvant = SystemClock.uptimeMillis() + delaiChargement
        log("Étape 1 : ouverture de $lienBrave")
        planifier(delaiChargement)
    }

    // --- ÉTAPE 2 : Chercher une tâche dans la liste ---
    private fun chercherTache() {
        val trouves = service.chercherParPrefixe(prefixeTache)
        when {
            trouves.isEmpty() -> {
                essais++
                if (essais > delaiMaximum / intervalleRecherche) {
                    // Liste vide → actualiser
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

    // --- ÉTAPE 3 : Popup après choix de la tâche ---
    // Cas A : "Tâche suivante" seul (place prise) → skip
    // Cas B : "Commencer · $X" visible → extraire le prix, cliquer
    private fun popupTache() {
        val (paquet, elements) = service.lireEcranExterne()

        // Chercher "Tâche suivante" (place prise)
        val tacheSuivante = elements.any {
            service.normaliserExterne(it.libelle).startsWith(nomTacheSuivante, ignoreCase = true)
        }

        // Chercher "Commencer · $X"
        val commencer = elements.firstOrNull {
            service.normaliserExterne(it.libelle).startsWith(prefixeCommencer, ignoreCase = true)
        }

        when {
            commencer != null -> {
                // Extraire le prix : "Commencer · $0.0019"
                prixTache = extrairePrix(commencer.libelle)
                log("Étape 3 : « ${commencer.libelle} » (prix: \$${"%.4f".format(prixTache)})")
                if (service.cliquerExterne(commencer)) {
                    etat = Etat.CHOISIR_LIEN
                    essais = 0
                    planifier(delaiAppui)
                } else {
                    arreter()
                }
            }
            tacheSuivante -> {
                // Place prise → skip
                log("Étape 3 : place prise → « $nomTacheSuivante »")
                val btn = elements.first {
                    service.normaliserExterne(it.libelle).startsWith(nomTacheSuivante, ignoreCase = true)
                }
                if (service.cliquerExterne(btn)) {
                    etat = Etat.CHERCHER_TACHE
                    essais = 0
                    planifier(delaiAppui)
                } else {
                    arreter()
                }
            }
            else -> {
                essais++
                if (essais > delaiMaximum / intervalleRecherche) {
                    log("Étape 3 : rien reconnu → actualiser")
                    service.actualiserExterne()
                    essais = 0
                    pasAbsentAvant = SystemClock.uptimeMillis() + delaiChargement
                    planifier(delaiChargement)
                } else {
                    planifier(intervalleRecherche)
                }
            }
        }
    }

    // --- ÉTAPE 4 : Choisir le lien Instagram ---
    // Le lien "www.instagram.com/..." est visible dans le popup
    private fun choisirLien() {
        val (paquet, elements) = service.lireEcranExterne()

        // Chercher le lien Instagram
        val lienInsta = elements.firstOrNull {
            it.libelle.startsWith(prefixeLienInsta, ignoreCase = true)
        }

        // Vérifier si c'est un reel
        estJaima = lienInsta?.libelle?.contains("/reel/", ignoreCase = true) == true

        when {
            lienInsta != null -> {
                log("Étape 4 : lien = ${lienInsta.libelle} (${if (estJaima) "J'aime" else "Abonnement"})")
                if (service.cliquerExterne(lienInsta)) {
                    etat = Etat.INSTAGRAM
                    essais = 0
                    planifier(delaiChargement)
                } else {
                    // Essayer "Ouvrir Instagram"
                    val ouvrir = elements.firstOrNull {
                        service.normaliserExterne(it.libelle).startsWith(nomOuvrirInsta, ignoreCase = true)
                    }
                    if (ouvrir != null && service.cliquerExterne(ouvrir)) {
                        etat = Etat.INSTAGRAM
                        essais = 0
                        planifier(delaiChargement)
                    } else {
                        arreter()
                    }
                }
            }
            // "Tâche suivante" visible (tâche déjà faite)
            else -> {
                val tacheSuivante = elements.any {
                    service.normaliserExterne(it.libelle).startsWith(nomTacheSuivante, ignoreCase = true)
                }
                if (tacheSuivante) {
                    log("Étape 4 : « $nomTacheSuivante » → skip")
                    val btn = elements.first {
                        service.normaliserExterne(it.libelle).startsWith(nomTacheSuivante, ignoreCase = true)
                    }
                    if (service.cliquerExterne(btn)) {
                        etat = Etat.CHERCHER_TACHE
                        essais = 0
                        planifier(delaiAppui)
                    } else {
                        arreter()
                    }
                } else {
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
            }
        }
    }

    // --- ÉTAPE 5 : Sur Instagram, cliquer "Suivre" ou double tap ---
    private fun instagram() {
        if (estJaima) {
            service.doubleTapCentre()
            log("Étape 5 : double tap (like)")
            etat = Etat.VERIF_INSTAGRAM
            essais = 0
            planifier(1500L)
            return
        }

        val trouves = service.chercherExterne(nomSuivre, "")
        when {
            trouves.isEmpty() -> {
                essais++
                if (essais > delaiMaximum / intervalleRecherche) {
                    // Peut-être déjà suivi ?
                    val dejaSuivi = service.chercherExterne(nomSuivi, "")
                    if (dejaSuivi.isNotEmpty()) {
                        log("Étape 5 : déjà « $nomSuivi » → passer la suite")
                        etat = Etat.RETOUR_BRAVE
                        essais = 0
                        planifier(500L)
                    } else {
                        arreter()
                    }
                } else {
                    planifier(intervalleRecherche)
                }
            }
            else -> {
                if (service.cliquerExterne(trouves[0])) {
                    log("Étape 5 : appui « $nomSuivre »")
                    etat = Etat.VERIF_INSTAGRAM
                    essais = 0
                    planifier(800L)
                } else {
                    arreter()
                }
            }
        }
    }

    // --- ÉTAPE 6 : Vérifier "Suivi(e)" ou cœur ---
    private fun verifInstagram() {
        if (estJaima) {
            val tousTextes = service.lireTousTextesExterne()
            val coeurVisible = tousTextes.any {
                it.contains("❤", ignoreCase = true) ||
                    it.contains("like", ignoreCase = true) ||
                    it.contains("liked", ignoreCase = true)
            }
            if (coeurVisible) {
                log("Étape 6 : cœur confirmé (like)")
            } else {
                // Fallback : on suppose que c'est bon
                log("Étape 6 : cœur non détecté, on continue")
            }
            etat = Etat.RETOUR_BRAVE
            essais = 0
            planifier(500L)
            return
        }

        val trouves = service.chercherExterne(nomSuivi, "")
        when {
            trouves.isNotEmpty() -> {
                log("Étape 6 : « $nomSuivi » confirmé")
                etat = Etat.RETOUR_BRAVE
                essais = 0
                planifier(500L)
            }
            else -> {
                essais++
                if (essais > 5) {
                    log("Étape 6 : « $nomSuivi » non vu, on continue quand même")
                    etat = Etat.RETOUR_BRAVE
                    essais = 0
                    planifier(500L)
                } else {
                    planifier(intervalleRecherche)
                }
            }
        }
    }

    // --- ÉTAPE 7 : Retour sur Brave ---
    private fun retourBrave() {
        val paquet = service.paquetActuelExterne()
        if (paquet.contains("brave", ignoreCase = true)) {
            log("Étape 7 : déjà sur Brave")
            etat = Etat.VERIFIER_ABONNEMENT
            essais = 0
            planifier(800L)
        } else {
            service.ouvrirBraveDirect()
            essais++
            if (essais > 5) {
                arreter(); return
            }
            planifier(delaiRetourBrave)
        }
    }

    // --- ÉTAPE 8 : Cliquer "Vérifier mon abonnement" ---
    private fun verifierAbonnement() {
        val trouves = service.chercherExterne(nomVerifierAbonnement, "")
        when {
            trouves.isEmpty() -> {
                essais++
                if (essais > delaiMaximum / intervalleRecherche) {
                    log("Étape 8 : « $nomVerifierAbonnement » absent → actualiser")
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
                    log("Étape 8 : appui « $nomVerifierAbonnement »")
                    // Mettre à jour le compteur + gains
                    totalTaches++
                    totalGains += prixTache
                    ServiceAccessibilite.mettreAJourStats(totalTaches, totalGains)
                    etat = Etat.APRES_VERIF
                    essais = 0
                    planifier(delaiVerification)
                } else {
                    arreter()
                }
            }
        }
    }

    // --- ÉTAPE 9 : Après 5s, cliquer "Tâche suivante" ---
    private fun apresVerif() {
        val trouves = service.chercherExterne(nomTacheSuivante, "")
        when {
            trouves.isNotEmpty() -> {
                if (service.cliquerExterne(trouves[0])) {
                    log("Étape 9 : appui « $nomTacheSuivante »")
                    etat = Etat.VERIFIER_RETOUR
                    essais = 0
                    planifier(delaiVerifPopup)
                } else {
                    arreter()
                }
            }
            else -> {
                essais++
                if (essais > 5) {
                    log("Étape 9 : « $nomTacheSuivante » absent → actualiser")
                    service.actualiserExterne()
                    etat = Etat.CHERCHER_TACHE
                    essais = 0
                    pasAbsentAvant = SystemClock.uptimeMillis() + delaiChargement
                    planifier(delaiChargement)
                } else {
                    planifier(intervalleRecherche)
                }
            }
        }
    }

    // --- ÉTAPE 10 : Vérifier où on atterrit après "Tâche suivante" ---
    private fun verifierRetour() {
        val (paquet, elements) = service.lireEcranExterne()

        // "Commencer · $X" visible → nouvelle tâche dans le popup
        val nouveauPopup = elements.any {
            service.normaliserExterne(it.libelle).startsWith(prefixeCommencer, ignoreCase = true)
        }

        // "Abonnement sur Instagram*" visible → liste de tâches
        val listeVisible = elements.any {
            service.normaliserExterne(it.libelle).startsWith(prefixeTache, ignoreCase = true)
        }

        when {
            nouveauPopup -> {
                log("Vérif : nouveau popup → étape popup")
                etat = Etat.POPUP_TACHE
                essais = 0
                planifier(delaiAppui)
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
     * Extrait le prix de "Commencer · $0.0019" → 0.0019
     */
    private fun extrairePrix(texte: String): Double {
        val regex = Regex("\\$([0-9]+\\.?[0-9]*)")
        val match = regex.find(texte)
        return match?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
    }

    private fun planifier(delai: Long) {
        minuteur.postDelayed(executeur, delai)
    }

    private fun log(msg: String) {
        Log.d("pr_auto", "[SeqAuto] $msg")
        FenetreFlottanteService.ajouterLog("[SeqAuto] $msg")
    }
}   