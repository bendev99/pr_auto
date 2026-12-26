package mg.bendev.pr_auto.pr_auto

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log

class SequenceAutomatisee(private val service: ServiceAccessibilite) {

    // ==================== CONFIGURATION ====================
    private val lienBrave = "https://pr.social/tasks"

    private val nomBoutonEtape2 = "Abonnement sur Instagram*"
    private val nomBoutonEtape3 = "Commencer*"
    private val nomBoutonEtape4Principal = "www.instagram.com/*"
    private val nomBoutonEtape4Secours = "Tâche suivante*"
    private val nomBoutonAutreApp = "Suivre"
    private val nomBoutonVerification = "Suivi(e)"
    private val nomBoutonRetourBrave = "Vérifier mon abonnement*"
    private val nomBoutonFinal = "Tâche suivante*"

    // ==================== ÉTATS ====================
    private enum class Etat {
        OUVRIR_LIEN,
        ETAPe_2,
        ETAPe_3,
        ETAPe_4,
        VERIFIER_RETOUR,
        ISSU_1_APP,
        ISSU_1_VERIF_APP,
        ISSU_1_RETOUR,
        ISSU_1_VERIF,
        ISSU_1_FINAL
    }

    private var etat = Etat.OUVRIR_LIEN
    private var essais = 0
    private var pasAbsentAvant = 0L

    private val minuteur = Handler(Looper.getMainLooper())
    private val executeur = Runnable { avancer() }

    // ==================== VITESSES ====================
    private val delaiChargement = 1200L
    private val intervalleRecherche = 200L
    private val delaiMaximum = 6000L
    private val delaiVerification = 5000L    // ← FIX : 5 secondes
    private val delaiAppui = 600L
    private val delaiVerifPopup = 1000L
    private val delaiRetourBrave = 800L      // ← FIX : retour Brave plus rapide

    // ==================== LANCEMENT ====================
    fun lancer() {
        etat = Etat.OUVRIR_LIEN
        essais = 0
        pasAbsentAvant = 0L
        minuteur.post(executeur)
        log("Séquence démarrée")
    }

    fun arreter() {
        minuteur.removeCallbacks(executeur)
        log("Séquence arrêtée")
    }

    // ==================== CŒUR ====================
    private fun avancer() {
        when (etat) {
            Etat.OUVRIR_LIEN -> ouvrirLien()
            Etat.ETAPe_2 -> etape2()
            Etat.ETAPe_3 -> etape3()
            Etat.ETAPe_4 -> etape4()
            Etat.VERIFIER_RETOUR -> verifierRetour()
            Etat.ISSU_1_APP -> issue1AutreApp()
            Etat.ISSU_1_VERIF_APP -> issue1VerifierNom()
            Etat.ISSU_1_RETOUR -> issue1RetourBrave()
            Etat.ISSU_1_VERIF -> issue1Verification()
            Etat.ISSU_1_FINAL -> issue1Final()
        }
    }

    // --- ÉTAPE 1 ---
    private fun ouvrirLien() {
        service.ouvrirLienDirect(lienBrave)
        etat = Etat.ETAPe_2
        essais = 0
        pasAbsentAvant = SystemClock.uptimeMillis() + delaiChargement
        log("Étape 1 : ouverture de $lienBrave")
        planifier(delaiChargement)
    }

    // --- ÉTAPE 2 ---
    private fun etape2() {
        val trouves = service.chercherExterne(nomBoutonEtape2, "")
        val absent = trouves.isEmpty() &&
            essais >= delaiMaximum / intervalleRecherche &&
            SystemClock.uptimeMillis() >= pasAbsentAvant

        when {
            absent -> {
                service.actualiserExterne()
                essais = 0
                pasAbsentAvant = SystemClock.uptimeMillis() + delaiChargement
                log("Étape 2 : absent, actualisation")
                planifier(delaiChargement)
            }
            trouves.isEmpty() -> {
                essais++
                if (essais > delaiMaximum / intervalleRecherche) {
                    arreter(); return
                }
                planifier(intervalleRecherche)
            }
            else -> {
                if (service.cliquerExterne(trouves[0])) {
                    log("Étape 2 : appui « $nomBoutonEtape2 »")
                    etat = Etat.ETAPe_3
                    essais = 0
                    planifier(delaiAppui)
                } else {
                    arreter()
                }
            }
        }
    }

    // --- ÉTAPE 3 (popup) ---
    private fun etape3() {
        val trouves = service.chercherExterne(nomBoutonEtape3, "")
        when {
            trouves.isEmpty() -> {
                essais++
                if (essais > delaiMaximum / intervalleRecherche) {
                    arreter(); return
                }
                planifier(intervalleRecherche)
            }
            else -> {
                if (service.cliquerExterne(trouves[0])) {
                    log("Étape 3 : appui « $nomBoutonEtape3 »")
                    etat = Etat.ETAPe_4
                    essais = 0
                    planifier(delaiAppui)
                } else {
                    arreter()
                }
            }
        }
    }

    // --- ÉTAPE 4 (popup) ---
    private fun etape4() {
        val principal = service.chercherExterne(nomBoutonEtape4Principal, "")
        when {
            principal.isNotEmpty() -> {
                if (service.cliquerExterne(principal[0])) {
                    log("Étape 4 : appui « $nomBoutonEtape4Principal » (issue 1)")
                    etat = Etat.ISSU_1_APP
                    essais = 0
                    planifier(delaiChargement)
                } else {
                    arreter()
                }
            }
            else -> {
                val secours = service.chercherExterne(nomBoutonEtape4Secours, "")
                if (secours.isEmpty()) {
                    essais++
                    if (essais > delaiMaximum / intervalleRecherche) {
                        arreter(); return
                    }
                    planifier(intervalleRecherche)
                    return
                }
                if (service.cliquerExterne(secours[0])) {
                    log("Étape 4 : appui « $nomBoutonEtape4Secours » (issue 2)")
                    etat = Etat.VERIFIER_RETOUR
                    essais = 0
                    planifier(delaiVerifPopup)
                } else {
                    arreter()
                }
            }
        }
    }

    // --- VÉRIFICATION DU RETOUR (après secours OU après final) ---
    private fun verifierRetour() {
        val (paquet, elements) = service.lireEcranExterne()
        val normalise2 = service.normaliserExterne(nomBoutonEtape2.removeSuffix("*"))
        val normalise3 = service.normaliserExterne(nomBoutonEtape3.removeSuffix("*"))

        // "Commencer" visible = le bon popup est là
        val popupOK = elements.any {
            service.normaliserExterne(it.libelle).startsWith(normalise3, ignoreCase = true)
        }

        // "Abonnement sur Instagram" visible = on est à l'étape 2
        val etape2Visible = elements.any {
            service.normaliserExterne(it.libelle).startsWith(normalise2, ignoreCase = true)
        }

        when {
            popupOK -> {
                log("Vérif : popup « $nomBoutonEtape3 » visible → étape 3")
                etat = Etat.ETAPe_3
                essais = 0
                planifier(delaiAppui)
            }
            etape2Visible -> {
                log("Vérif : étape 2 visible → étape 2")
                etat = Etat.ETAPe_2
                essais = 0
                planifier(delaiAppui)
            }
            else -> {
                // Ni popup "Commencer" ni "Abonnement sur Instagram"
                // → soit mauvais popup, soit page pas chargée
                log("Vérif : rien reconnu → actualiser + étape 2")
                service.actualiserExterne()
                etat = Etat.ETAPe_2
                essais = 0
                pasAbsentAvant = SystemClock.uptimeMillis() + delaiChargement
                planifier(delaiChargement)
            }
        }
    }      
    
    // --- FERMER LA POPUP (quand le titre n'est pas le bon) ---
    private fun fermerPopup() {
        // Essayer les boutons de fermeture classiques
        val boutonsFermeture = listOf("Annuler", "Fermer", "Close", "Cancel", "X", "✕")
        for (bouton in boutonsFermeture) {
            val trouves = service.chercherExterne(bouton, "")
            if (trouves.isNotEmpty()) {
                if (service.cliquerExterne(trouves[0])) {
                    log("Popup fermée via « $bouton »")
                    return
                }
            }
        }
        // Sinon : retour arrière
        log("Popup fermée via BACK")
        service.performGlobalActionBack()
    }   

    // --- ISSUE 1 : autre app, cliquer ---
    private fun issue1AutreApp() {
        val trouves = service.chercherExterne(nomBoutonAutreApp, "")
        when {
            trouves.isEmpty() -> {
                essais++
                if (essais > delaiMaximum / intervalleRecherche) {
                    arreter(); return
                }
                planifier(intervalleRecherche)
            }
            else -> {
                if (service.cliquerExterne(trouves[0])) {
                    log("Issue 1 : appui « $nomBoutonAutreApp »")
                    etat = Etat.ISSU_1_VERIF_APP
                    essais = 0
                    planifier(800L)
                } else {
                    arreter()
                }
            }
        }
    }

    // --- ISSUE 1 : vérifier nom changé ---
    private fun issue1VerifierNom() {
        val trouves = service.chercherExterne(nomBoutonVerification, "")
        when {
            trouves.isNotEmpty() -> {
                log("Issue 1 : « $nomBoutonVerification » confirmé")
                etat = Etat.ISSU_1_RETOUR
                essais = 0
                planifier(500L)
            }
            else -> {
                essais++
                if (essais > 5) {
                    arreter(); return
                }
                planifier(intervalleRecherche)
            }
        }
    }

    // --- ISSUE 1 : revenir sur Brave ---
    private fun issue1RetourBrave() {
        val paquet = service.paquetActuelExterne()
        if (paquet.contains("brave", ignoreCase = true)) {
            log("Issue 1 : déjà sur Brave")
            etat = Etat.ISSU_1_VERIF
            essais = 0
            // ✅ FIX : délai augmenté pour laisser la page se charger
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

    // --- ISSUE 1 : cliquer nomBoutonRetourBrave ---
    private fun issue1Verification() {
        val trouves = service.chercherExterne(nomBoutonRetourBrave, "")
        when {
            trouves.isEmpty() -> {
                essais++
                if (essais > delaiMaximum / intervalleRecherche) {
                    arreter(); return
                }
                planifier(intervalleRecherche)
            }
            else -> {
                if (service.cliquerExterne(trouves[0])) {
                    log("Issue 1 : appui « $nomBoutonRetourBrave »")
                    etat = Etat.ISSU_1_FINAL
                    essais = 0
                    planifier(delaiVerification)  // ← 5 secondes
                } else {
                    arreter()
                }
            }
        }
    }

    // --- ISSUE 1 : cliquer nomBoutonFinal (après 5s) ---
    private fun issue1Final() {
        val trouves = service.chercherExterne(nomBoutonFinal, "")
        when {
            trouves.isNotEmpty() -> {
                if (service.cliquerExterne(trouves[0])) {
                    log("Issue 1 : appui « $nomBoutonFinal »")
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
                    arreter(); return
                }
                planifier(intervalleRecherche)
            }
        }
    }

    // ==================== UTILITAIRES ====================
    private fun planifier(delai: Long) {
        minuteur.postDelayed(executeur, delai)
    }

    private fun log(msg: String) {
        Log.d("pr_auto", "[SeqAuto] $msg")
        FenetreFlottanteService.ajouterLog("[SeqAuto] $msg")
    }
}   