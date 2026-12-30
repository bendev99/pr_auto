package mg.bendev.pr_auto

import android.os.Handler
import android.os.Looper
import android.util.Log

class SequenceAutomatisee(private val service: ServiceAccessibilite) {

    // ==================== CONFIGURATION ====================
    private val lienBrave = "https://pr.social/tasks"

    private val prefixeCommencer = "Commencer"
    private val nomTacheSuivante = "Tâche suivante"
    private val prefixeLienInsta = "www.instagram.com/"
    private val nomOuvrirInsta = "Ouvrir Instagram"
    private val nomSuivre = "Suivre"
    private val nomSuivi = "Suivi(e)"

    private val prefixesTache = listOf(
        "Abonnement sur Instagram",
        "J'aime sur Instagram"
    )
    private val nomsVerifier = listOf(
        "Vérifier mon abonnement",
        "Vérifier mon J'aime"
    )
    private val prefixesAIgnorer = listOf(
        "Commentaire sur Instagram",
        "Commenter sur Instagram",
        "Partage sur Instagram",
        "Repost sur Instagram"
    )
    private val marqueursCommentaire = listOf(
        "ajouter la capture",
        "ajouter capture",
        "ajouter une capture",
        "vérifier mon commentaire",
        "verifier mon commentaire",
        "copier le commentaire",
        "copier le texte"
    )
    private val marqueursAnnulation = listOf(
        "oui, annuler",
        "oui annuler",
        "confirmer l'annulation"
    )

    // ==================== ÉCRANS ====================
    private enum class Ecran {
        TASK_LIST,
        TASK_POPUP,
        TASK_NEXT_POPUP,
        LINK_POPUP,
        VERIF_POPUP,
        COMMENTAIRE_POPUP,
        CONFIRM_ANNULATION,
        TACHE_EN_COURS,
        MAUVAIS_ONGLET,
        INSTAGRAM_PROFILE,
        INSTAGRAM_POST,
        UNKNOWN
    }

    // ==================== SESSION ====================
    private var prixTache = 0.0
    private var estJaima = false
    private var profilCible: String? = null
    private var actionInstagramFaite = false

    private var derniereVerifierRatioX: Float? = null
    private var derniereVerifierRatioY: Float? = null

    private var essais = 0
    private var commencerTentatives = 0
    private var tacheEnCoursLabel: String? = null
    private var tacheSkipLabel: String? = null
    private var tacheSkipExpire: Long = 0L
    private var enAttenteDeVerif = false
    private var dernierEcran = Ecran.UNKNOWN

    private var transitionDebut: Long = 0L
    private val delaiTransition = 1200L  // temps d'animation du popup

    private val minuteur = Handler(Looper.getMainLooper())
    private val executeur = Runnable { avancer() }

    // ==================== VITESSES ====================
    private val delaiChargement = 1000L
    private val intervalleRecherche = 250L
    private val delaiAppui = 400L
    private val delaiOuvertureApp = 2500L
    private val delaiVerification = 5000L
    private val delaiAfterAction = 2000L

    companion object {
        @Volatile
        var estEnCours = false
            private set
    }

    // ==================== LANCEMENT / ARRÊT ====================
    fun lancer() {
        estEnCours = true
        persisterEtat(true)
        FenetreFlottanteService.synchroniserEtatExterne()
        prixTache = 0.0
        estJaima = false
        profilCible = null
        actionInstagramFaite = false
        essais = 0
        commencerTentatives = 0
        enAttenteDeVerif = false
        dernierEcran = Ecran.UNKNOWN
        chargerRatios()
        minuteur.post(executeur)
        log("Séquence démarrée")
    }

    fun arreter() {
        estEnCours = false
        persisterEtat(false)
        FenetreFlottanteService.synchroniserEtatExterne()
        minuteur.removeCallbacks(executeur)
        val s = Statistiques.lireAujourdhui()
        log("Séquence arrêtée [écran=$dernierEcran] — Aujourd'hui: ${s.valides} validées, ${s.rejetes} rejetées, \$${"%.4f".format(s.gains)}")
    }

    // ==================== CŒUR ====================
    private fun avancer() {
        try {
            val (paquet, elements) = service.lireEcranExterne()
            val ecran = detecterEcran(paquet, elements)

            if (ecran != dernierEcran) {                
                log("Écran : ${dernierEcran.name} → ${ecran.name}")
                essais = 0
                dernierEcran = ecran
            }

            // === NOUVEAU : pendant la transition, ne pas agir sur la page sous-jacente ===
            if (enTransition() && ecran in setOf(Ecran.TASK_LIST, Ecran.UNKNOWN, Ecran.MAUVAIS_ONGLET, Ecran.TASK_NEXT_POPUP)) {
                planifier(intervalleRecherche)
                return
            }

            when (ecran) {
                Ecran.TASK_LIST -> gererTaskList(elements)
                Ecran.TASK_POPUP -> gererTaskPopup(elements)
                Ecran.TASK_NEXT_POPUP -> gererTaskNextPopup(elements)
                Ecran.LINK_POPUP -> gererLinkPopup(elements)
                Ecran.VERIF_POPUP -> gererVerifPopup(elements)
                Ecran.COMMENTAIRE_POPUP -> gererCommentairePopup(elements)
                Ecran.CONFIRM_ANNULATION -> gererConfirmAnnulation(elements)
                Ecran.TACHE_EN_COURS -> gererTacheEnCours(elements)
                Ecran.MAUVAIS_ONGLET -> gererMauvaisOnglet(elements) 
                Ecran.INSTAGRAM_PROFILE -> gererInstagramProfile(elements)
                Ecran.INSTAGRAM_POST -> gererInstagramPost(elements)
                Ecran.UNKNOWN -> gererUnknown(paquet, elements)
            }
        } catch (e: Exception) {
            log("ERREUR: ${e.message}")
            planifier(delaiChargement)
        }
    }

    // ==================== DÉTECTION ====================
    private fun detecterEcran(paquet: String, elements: List<Element>): Ecran {
        val texts = elements.map { service.normaliserExterne(it.libelle).lowercase() }

        // 0. Tâche déjà en cours
        val aTacheEnCours = texts.any { t ->
            t.contains("tâche en cours") || t.contains("tache en cours")
        }
        if (aTacheEnCours || texts.any { t -> t.contains("ouvrir l'autre tâche") }) {
            return Ecran.TACHE_EN_COURS
        }   

        // 1. Confirmation d'annulation (le plus spécifique)
        if (texts.any { t -> marqueursAnnulation.any { m -> t.startsWith(m) } }) {
            return Ecran.CONFIRM_ANNULATION
        }

        // 2. Popup commentaire (marqueurs uniques)
        if (texts.any { t -> marqueursCommentaire.any { m -> t.contains(m) } }) {
            return Ecran.COMMENTAIRE_POPUP
        }

        // 3. Brave popups (ordre : plus spécifique d'abord)
        if (paquet.contains("brave", ignoreCase = true)) {
            val aVerif = texts.any { t -> nomsVerifier.any { n -> t.startsWith(n.lowercase()) } }
            val aCommencer = texts.any { t -> t.startsWith(prefixeCommencer.lowercase()) }
            val aTacheSuiv = texts.any { t -> t.startsWith(nomTacheSuivante.lowercase()) }
            val aOuvrir = texts.any { t -> t.startsWith(nomOuvrirInsta.lowercase()) }
            val aListe = texts.any { t -> prefixesTache.any { p -> t.startsWith(p.lowercase()) } }

            if (aVerif) return Ecran.VERIF_POPUP
            if (aTacheSuiv && !aCommencer) return Ecran.TASK_NEXT_POPUP
            if (aOuvrir) return Ecran.LINK_POPUP
            if (aCommencer) return Ecran.TASK_POPUP

            // === TASK_LIST avec tâches ===
            val aMarkerTaches = texts.any { t ->
                t.contains("tri les mieux payées") ||
                t.contains("associer un compte")
            }
            if (aListe) {
                return if (aMarkerTaches) Ecran.TASK_LIST else Ecran.MAUVAIS_ONGLET
            }

            // === TASK_LIST vide : 3 marqueurs possibles (page vide sans tâches) ===
            // Marqueurs uniques au tab Tâches (absents de Portefeuille, Mes tâches, Accueil) :
            //   1. "Surf Sites d'annonceurs" (bannière pub)
            //   2. "Comment fonctionne cette page" (bouton d'aide en haut)
            //   3. Offres publicitaires : X/MAX/Discord/GitHub/TikTok/YouTube + un nombre
            val aPRTaches = texts.any { t -> t == "pr tâches" }
            val aAdBanner = texts.any { t -> t.contains("sites d'annonceurs") }
            val aCommentPage = texts.any { t -> t.contains("comment fonctionne cette page") }
            val aOffres = texts.any { t ->
                t.startsWith("x ") || t.startsWith("max ") ||
                t.startsWith("discord ") || t.startsWith("github ") ||
                t.startsWith("tiktok ") || t.startsWith("youtube ")
            }

            if (aPRTaches && (aAdBanner || aCommentPage || aOffres)) {
                return Ecran.TASK_LIST
            }

            // === Fallback : nav links sans marqueur = mauvais onglet ===
            val aNavLinks = texts.count { t ->
                t == "accueil" || t == "tâches" || t == "mes tâches" ||
                t == "portefeuille" || t == "plus"
            }
            if (aNavLinks >= 4) return Ecran.MAUVAIS_ONGLET
        }

        // 4. Instagram
        if (paquet.contains("instagram", ignoreCase = true)) {
            val aCompteur = elements.any { e ->
                Regex("^[0-9]+([.,][0-9]+)?\\s*[KkMm]?$")
                    .matches(service.normaliserExterne(e.libelle).trim())
            }
            if (aCompteur) return Ecran.INSTAGRAM_POST

            val aSuivre = texts.any { t ->
                t.startsWith(nomSuivre.lowercase()) ||
                t.startsWith(nomSuivi.lowercase())
            }
            if (aSuivre) return Ecran.INSTAGRAM_PROFILE
        }

        return Ecran.UNKNOWN
    }

    // ==================== HANDLERS ====================
    private fun persisterEtat(enCours: Boolean) {
        service.getSharedPreferences("pr_auto", android.content.Context.MODE_PRIVATE)
            .edit()
            .putBoolean("auto_en_cours", enCours)
            .apply()
    }

    private fun gererTaskList(elements: List<Element>) {
        val trouves = prefixesTache.flatMap { service.chercherParPrefixe(it) }
            .filter { !estBlacklistee(it.libelle) }
            .sortedWith(compareBy({ it.zone.centerY() }, { it.zone.centerX() }))

        if (trouves.isEmpty()) {
            essais++
            if (essais > 5) {
                log("Liste vide ou blacklistée → actualiser")
                service.actualiserExterne()
                essais = 0
                planifier(delaiChargement)
            } else {
                planifier(intervalleRecherche)
            }
            return
        }

        essais = 0
        val choisie = trouves[0]
        tacheEnCoursLabel = choisie.libelle
        val libNorm = service.normaliserExterne(choisie.libelle)
        estJaima = libNorm.startsWith("J'aime", ignoreCase = true)

        // Extraire le username depuis "Abonnement sur Instagram @emirbursali · pl"
        // Pour les likes : pas de username dans le label (pattern différent)
        if (!estJaima) {
            val match = Regex("@([a-zA-Z0-9._]+)").find(libNorm)
            profilCible = match?.groupValues?.get(1)
            if (profilCible != null) {
                log("Profil cible : $profilCible")
            }
        } else {
            profilCible = null
        }

        if (service.cliquerExterne(choisie)) {
            log("Liste : appui « ${choisie.libelle} » (${if (estJaima) "like" else "follow"})")
            actionInstagramFaite = false
            planifier(delaiAppui)
        } else {
            planifier(intervalleRecherche)
        }
    }

    private fun gererTaskPopup(elements: List<Element>) {
        val commencer = elements.firstOrNull {
            service.normaliserExterne(it.libelle).startsWith(prefixeCommencer, ignoreCase = true)
        }
        if (commencer == null) {
            planifier(intervalleRecherche)
            return
        }

        val prix = extrairePrix(commencer.libelle)
        prixTache = prix

        // Plus de skip par prix. On clique Commencer, et detecterEcran identifiera
        // les vrais commentaires via leurs marqueurs ("Ajouter la capture",
        // "Vérifier mon commentaire", "Copier le commentaire") qui ne sont visibles
        // qu'après Commencer → gererCommentairePopup fera l'annulation propre.

        // Détection URL uniquement si visible (TASK_POPUP ne l'expose pas → garde la valeur du label)
        val lien = elements.firstOrNull {
            it.libelle.startsWith(prefixeLienInsta, ignoreCase = true)
        }
        if (lien != null) {
            val url = lien.libelle.lowercase()
            estJaima = url.contains("/reel/") || url.contains("/p/") ||
                    url.contains("/reels/") || url.contains("/tv/")
        }

        log("Tâche : « ${commencer.libelle} » (prix: \$${"%.4f".format(prix)}, ${if (estJaima) "like" else "follow"})")

        if (service.cliquerExterne(commencer)) {
            transitionDebut = System.currentTimeMillis()
            commencerTentatives++
            if (commencerTentatives > 5) {
                log("Trop de « Commencer » sans progression ($commencerTentatives) → blacklister + actualiser")
                tacheEnCoursLabel?.let { blacklisterTache(it) }
                commencerTentatives = 0
                service.actualiserExterne()
                essais = 0
                planifier(delaiChargement)
                return
            }
            planifier(delaiAppui)
        } else {
            planifier(intervalleRecherche)
        }
    }

    private fun gererTaskNextPopup(elements: List<Element>) {        
        val btn = elements.firstOrNull {
            service.normaliserExterne(it.libelle).startsWith(nomTacheSuivante, ignoreCase = true)
        }
        if (btn == null) {
            planifier(intervalleRecherche)
            return
        }
        if (service.cliquerExterne(btn)) {
            transitionDebut = System.currentTimeMillis()
            log("Tâche suivante cliquée")
            actionInstagramFaite = false
            planifier(delaiAppui)
        } else {
            planifier(intervalleRecherche)
        }
    }

    private fun gererLinkPopup(elements: List<Element>) {
        commencerTentatives = 0
        // Renforcer estJaima depuis l'URL (visible uniquement dans LINK_POPUP)
        val lienUrl = elements.firstOrNull {
            it.libelle.startsWith(prefixeLienInsta, ignoreCase = true)
        }
        if (lienUrl != null) {
            val url = lienUrl.libelle.lowercase()
            val fromUrl = url.contains("/reel/") || url.contains("/p/") ||
                    url.contains("/reels/") || url.contains("/tv/")
            if (fromUrl != estJaima) {
                log("estJaima corrigé par URL: $estJaima → $fromUrl")
                estJaima = fromUrl
            }

            // === NEW : extraire username depuis l'URL pour les follows ===
            // URL like : www.instagram.com/emirbursali  (pas /p/, /reel/...)
            if (!fromUrl) {
                val username = lienUrl.libelle
                    .removePrefix(prefixeLienInsta)
                    .substringBefore("/")
                    .substringBefore("?")
                    .trim()
                if (username.isNotEmpty()) {
                    profilCible = username
                    log("Profil cible (URL) : $username")
                }
            }
        }

        val ouvrir = elements.firstOrNull {
            service.normaliserExterne(it.libelle).startsWith(nomOuvrirInsta, ignoreCase = true)
        }
        if (ouvrir != null) {
            log("Lien popup : « $nomOuvrirInsta »")
            if (service.cliquerExterne(ouvrir)) {
                transitionDebut = System.currentTimeMillis()
                planifier(delaiOuvertureApp)
                return
            }
        }

        val lien = elements.firstOrNull {
            it.libelle.startsWith(prefixeLienInsta, ignoreCase = true)
        }
        if (lien != null) {
            log("Lien popup : lien direct")
            if (service.cliquerExterne(lien)) {
                planifier(delaiOuvertureApp)
                return
            }
        }

        planifier(intervalleRecherche)
    }

    private fun gererVerifPopup(elements: List<Element>) {
        // === GARDE-FOU : si on n'a jamais fait l'action Instagram, ne pas cliquer Vérifier ===
        // Cas typique : TACHE_EN_COURS → "Ouvrir l'autre tâche" → VERIF_POPUP
        // → on est sur le popup Vérifier MAIS on n'a jamais suivi/liké.
        // Cliquer Vérifier dans cet état = rejet PR.social garanti.
        if (!actionInstagramFaite) {
            val ouvrir = elements.firstOrNull {
                service.normaliserExterne(it.libelle).startsWith(nomOuvrirInsta, ignoreCase = true)
            }
            if (ouvrir != null) {
                log("Vérif sans action Instagram → clic « Ouvrir Instagram » d'abord")
                if (service.cliquerExterne(ouvrir)) {
                    planifier(delaiOuvertureApp)
                    return
                }
            }
            // Fallback : pas d'Ouvrir Instagram → annuler la tâche
            val annuler = elements.firstOrNull {
                service.normaliserExterne(it.libelle).startsWith("Annuler la tâche", ignoreCase = true)
            }
            if (annuler != null) {
                log("Vérif sans action + pas d'Ouvrir → annuler la tâche")
                if (service.cliquerExterne(annuler)) {
                    essais = 0
                    planifier(500L)
                    return
                }
            }
            essais++
            if (essais > 20) {
                log("Vérif bloquée → retour liste")
                service.ouvrirLienDirect(lienBrave)
                essais = 0
                planifier(delaiChargement * 2)
            } else {
                planifier(500L)
            }
            return
        }

        // === Flux normal : actionInstagramFaite == true ===
        val verifier = elements.firstOrNull { e ->
            val lib = service.normaliserExterne(e.libelle)
            nomsVerifier.any { nom -> lib.startsWith(nom, ignoreCase = true) }
        }

        if (verifier != null) {
            derniereVerifierRatioX = service.ratioX(verifier.zone.centerX())
            derniereVerifierRatioY = service.ratioY(verifier.zone.centerY())
            sauvegarderRatios()  

            if (service.cliquerExterne(verifier)) {
                transitionDebut = System.currentTimeMillis()
                log("Vérif : « ${verifier.libelle} » (ratio ${"%.3f".format(derniereVerifierRatioX!!)}×${"%.3f".format(derniereVerifierRatioY!!)})")
                Statistiques.ajouterValide(estJaima, prixTache)
                FenetreFlottanteService.mettreAJourStats()
                log("Tâche validée : ${if (estJaima) "like" else "follow"} \$${"%.4f".format(prixTache)}")
                enAttenteDeVerif = false
                essais = 0
                planifier(delaiVerification)
                return
            }
        }

        // Fallback clic à l'aveugle
        essais++
        val chromeSeul = elements.size < 15
        val ratioValide = derniereVerifierRatioX != null &&
                derniereVerifierRatioY != null &&
                derniereVerifierRatioY!! in 0.75f..0.92f &&
                derniereVerifierRatioX!! in 0.40f..0.60f

        if (chromeSeul && essais == 3 && ratioValide) {
            val x = service.pixelDepuisRatioX(derniereVerifierRatioX!!)
            val y = service.pixelDepuisRatioY(derniereVerifierRatioY!!)
            log("Vérif : clic à l'aveugle [$x, $y]")
            service.toucherPoint(x, y)
            Statistiques.ajouterValide(estJaima, prixTache)
            FenetreFlottanteService.mettreAJourStats()
            log("Tâche validée : ${if (estJaima) "like" else "follow"} \$${"%.4f".format(prixTache)}")
            enAttenteDeVerif = false
            essais = 0
            planifier(delaiVerification)
            return
        }

        if (essais > 40) {
            log("Vérif : timeout (aucun clic) → recharger")
            service.ouvrirLienDirect(lienBrave)
            essais = 0
            planifier(delaiChargement * 2)
            return
        }

        planifier(500L)
    }

    private fun gererCommentairePopup(elements: List<Element>) {
        val annuler = elements.firstOrNull {
            service.normaliserExterne(it.libelle).startsWith("Annuler la tâche", ignoreCase = true)
        }
        if (annuler != null && service.cliquerExterne(annuler)) {
            log("Commentaire → clic « Annuler la tâche »")
            essais = 0
            planifier(500L)
            return
        }
        essais++
        if (essais > 8) {
            log("Commentaire : annuler introuvable → back")
            service.performGlobalActionBack()
            essais = 0
            planifier(delaiChargement)
            return
        }
        planifier(300L)
    }

    private fun gererTacheEnCours(elements: List<Element>) {
        // 1. Commentaire en cours → annuler
        val estCommentaire = elements.any { e ->
            val lib = service.normaliserExterne(e.libelle).lowercase()
            lib.contains("tâche en cours") && lib.contains("commentaire")
        }
        if (estCommentaire) {
            log("Tâche en cours = commentaire → clic « Fermer »")
            val fermer = elements.firstOrNull {
                service.normaliserExterne(it.libelle).startsWith("Fermer", ignoreCase = true)
            }
            if (fermer != null && service.cliquerExterne(fermer)) {
                essais = 0
                planifier(delaiChargement)
                return
            }
            planifier(intervalleRecherche)
            return
        }

        // 2. Forme modale : bouton "Ouvrir l'autre tâche" en bas
        val ouvrir = elements.firstOrNull {
            service.normaliserExterne(it.libelle).startsWith("Ouvrir l'autre tâche", ignoreCase = true)
        }
        if (ouvrir != null) {
            if (service.cliquerExterne(ouvrir)) {
                log("Tâche en cours → clic « Ouvrir l'autre tâche » (reset prix/type)")
                prixTache = 0.0
                estJaima = false
                essais = 0
                planifier(delaiAppui)
                return
            }
        }

        // 3. === NOUVEAU : forme bannière ===
        // "Tâche en cours Abonnement sur Instagram [539, 494]" cliquable
        // Cette bannière (header) n'a ni "Ouvrir l'autre tâche" ni "Fermer".
        // Cliquer dessus ouvre le popup de la tâche en cours pour la reprendre.
        val banniere = elements.firstOrNull { e ->
            val lib = service.normaliserExterne(e.libelle)
            lib.startsWith("Tâche en cours", ignoreCase = true) &&
            (lib.contains("Abonnement", ignoreCase = true) ||
            lib.contains("J'aime", ignoreCase = true) ||
            lib.contains("aime", ignoreCase = true))
        }
        if (banniere != null) {
            if (service.cliquerExterne(banniere)) {
                val libNorm = service.normaliserExterne(banniere.libelle)
                estJaima = libNorm.contains("J'aime", ignoreCase = true) ||
                        libNorm.contains("aime", ignoreCase = true)
                log("Tâche en cours → clic bannière « ${banniere.libelle} » (${if (estJaima) "like" else "follow"})")
                actionInstagramFaite = false
                essais = 0
                planifier(delaiAppui)
                return
            }
        }

        // 4. Fallback : Fermer si présent
        essais++
        if (essais > 5) {
            val fermer = elements.firstOrNull {
                service.normaliserExterne(it.libelle).startsWith("Fermer", ignoreCase = true)
            }
            if (fermer != null && service.cliquerExterne(fermer)) {
                log("Tâche en cours → fallback Fermer")
                essais = 0
                planifier(delaiChargement)
                return
            }
            // Ni Ouvrir, ni bannière, ni Fermer → recharger /tasks pour sortir
            log("Tâche en cours : rien cliquable → recharger /tasks")
            service.ouvrirLienDirect(lienBrave)
            essais = 0
            planifier(delaiChargement * 2)
            return
        }
        planifier(intervalleRecherche)
    }

    private fun gererConfirmAnnulation(elements: List<Element>) {
        val oui = elements.firstOrNull { e ->
            val lib = service.normaliserExterne(e.libelle).lowercase()
            marqueursAnnulation.any { m -> lib.startsWith(m) }
        }
        if (oui != null && service.cliquerExterne(oui)) {
            log("Annulation confirmée")
            tacheEnCoursLabel?.let {
                blacklisterTache(it)
                log("Tâche blacklistée 60s : $it")
            }
            essais = 0
            planifier(delaiChargement)
            return
        }
        essais++
        if (essais > 5) {
            log("Confirmation introuvable → back")
            service.performGlobalActionBack()
            essais = 0
            planifier(delaiChargement)
            return
        }
        planifier(300L)
    }

    private fun gererInstagramProfile(elements: List<Element>) {
        if (actionInstagramFaite) {
            log("Instagram : action faite → retour Brave")
            enAttenteDeVerif = true 
            service.ouvrirBraveDirect()
            essais = 0
            planifier(1500L)
            return
        }

        // === NOUVEAU : vérifier que le bon profil est affiché ===
        // Sans cette vérif, si Instagram tarde à charger le nouveau profil,
        // l'écran montre l'ancien (déjà "Suivi(e)") → bot croit que c'est fait
        // → retour Brave → Vérifier → PR.social rejette (nouveau profil pas suivi).
        val cible = profilCible
        if (!cible.isNullOrEmpty()) {
            val profilVisible = elements.any { e ->
                service.normaliserExterne(e.libelle)
                    .lowercase()
                    .contains(cible.lowercase())
            }
            if (!profilVisible) {
                essais++
                if (essais % 5 == 0) {
                    log("Instagram profile : profil $cible pas encore affiché (essai $essais)")
                }
                if (essais > 20) {
                    log("Instagram profile : profil $cible toujours pas visible après 10s → abandon")
                    service.ouvrirBraveDirect()
                    essais = 0
                    actionInstagramFaite = false
                    profilCible = null
                    planifier(delaiChargement)
                    return
                }
                planifier(500L)
                return
            }
        }

        // Chercher "Suivre" (exact, pas "Suivi(e)")
        val suivre = elements.firstOrNull { e ->
            val lib = service.normaliserExterne(e.libelle)
            lib.startsWith(nomSuivre, ignoreCase = true) &&
                !lib.startsWith(nomSuivi, ignoreCase = true)
        }

        if (suivre != null) {
            if (service.cliquerExterne(suivre)) {
                log("Instagram : appui « Suivre »")
                actionInstagramFaite = true
                essais = 0
                planifier(delaiAfterAction)
                return
            }
        }

        val dejaSuivi = elements.any {
            service.normaliserExterne(it.libelle).startsWith(nomSuivi, ignoreCase = true)
        }
        if (dejaSuivi) {
            log("Instagram : déjà Suivi(e) → retour")
            actionInstagramFaite = true
            enAttenteDeVerif = true 
            essais = 0
            planifier(1500L)
            return
        }

        essais++
        if (essais > 20) {
            log("Instagram profile : page pas chargée après 10s → retour")
            service.ouvrirBraveDirect()
            essais = 0
            actionInstagramFaite = false
            planifier(delaiChargement)
            return
        }
        planifier(500L)
    }

    private fun gererInstagramPost(elements: List<Element>) {
        if (actionInstagramFaite) {
            log("Instagram post : like fait → retour Brave")
            enAttenteDeVerif = true
            service.ouvrirBraveDirect()
            essais = 0
            planifier(1500L)
            return
        }

        // Trouver un compteur (like ou commentaire) pour confirmer que le post est chargé
        val compteur = elements.firstOrNull { e ->
            Regex("^[0-9]+([.,][0-9]+)?\\s*[KkMm]?$")
                .matches(service.normaliserExterne(e.libelle).trim())
        }
        if (compteur == null) {
            essais++
            if (essais > 20) {
                log("Instagram post : pas chargé après 10s → retour")
                service.ouvrirBraveDirect()
                essais = 0
                planifier(delaiChargement)
                return
            }
            planifier(500L)
            return
        }

        // Tap AU-DESSUS du compteur = dans la zone média (photo, vidéo, reel)
        // Pour les photos carrées/paysage qui ne remplissent pas l'écran,
        // le centre est souvent sous l'image → double-tap ignoré par Instagram.
        val metrics = service.resources.displayMetrics
        val x = metrics.widthPixels / 2
        val compteurY = compteur.zone.centerY()
        val y = maxOf(compteurY - 400, metrics.heightPixels / 4)

        log("Instagram post : double tap [$x, $y] (compteurY=$compteurY)")
        service.doubleTapAt(x, y)
        actionInstagramFaite = true
        essais = 0
        planifier(1500L)
    }

    private fun gererUnknown(paquet: String, elements: List<Element>) {
        // === Si on est encore sur notre propre app, ouvrir Brave immédiatement ===
        if (paquet == service.packageName) {
            log("Écran inconnu (own app) → ouvrir Brave direct")
            service.ouvrirLienDirect(lienBrave)
            essais = 0
            planifier(delaiChargement * 2)
            return
        }

        essais++

        val surBrave = paquet.contains("brave", ignoreCase = true)
        val ratioValide = derniereVerifierRatioX != null &&
                derniereVerifierRatioY != null &&
                derniereVerifierRatioY!! in 0.75f..0.92f &&
                derniereVerifierRatioX!! in 0.40f..0.60f

        // === Clic à l'aveugle : essais==3 (1.5s), SANS chromeSeul ===
        // On vient de faire Suivre/like → le popup est là, on tape à sa position
        // même si la WebView ne l'expose pas encore
        if (enAttenteDeVerif && surBrave && ratioValide && (essais == 3 || essais == 6 || essais == 9)) {
            val x = service.pixelDepuisRatioX(derniereVerifierRatioX!!)
            val y = service.pixelDepuisRatioY(derniereVerifierRatioY!!)
            log("Écran inconnu : clic à l'aveugle #$essais [$x, $y] (ratio ${"%.3f".format(derniereVerifierRatioX!!)}×${"%.3f".format(derniereVerifierRatioY!!)})")
            service.toucherPoint(x, y)
            Statistiques.ajouterValide(estJaima, prixTache)
            FenetreFlottanteService.mettreAJourStats()
            log("Tâche validée : ${if (estJaima) "like" else "follow"} \$${"%.4f".format(prixTache)}")
            enAttenteDeVerif = false
            essais = 0
            planifier(delaiVerification)
            return
        }

        if (essais > 20) {
            if (surBrave) {
                log("Écran inconnu (Brave) → actualiser (scroll)")
                service.actualiserExterne()
            } else {
                log("Écran inconnu ($paquet) → recharger")
                service.ouvrirLienDirect(lienBrave)
            }
            enAttenteDeVerif = false
            essais = 0
            planifier(delaiChargement * 2)
        } else {
            planifier(500L)
        }
    }

    private fun gererMauvaisOnglet(elements: List<Element>) {
        val tachesLink = elements.firstOrNull { e ->
            service.normaliserExterne(e.libelle).equals("Tâches", ignoreCase = true)
        }

        // 1) Essayer le clic sur le nav link "Tâches" jusqu'à 3 fois
        if (tachesLink != null && essais < 3) {
            log("Mauvais onglet → clic « Tâches » (${essais + 1}/3)")
            if (service.cliquerExterne(tachesLink)) {
                essais++
                planifier(delaiChargement)
                return
            }
        }

        // 2) Fallback : URL direct (après 3 échecs de clic)
        essais++
        if (essais > 5) {
            log("Toujours mauvais onglet → URL direct")
            service.ouvrirLienDirect(lienBrave)
            essais = 0
            planifier(delaiChargement * 2)
            return
        }
        planifier(delaiChargement)
    }

    private fun estBlacklistee(label: String): Boolean {
        val skip = tacheSkipLabel ?: return false
        if (System.currentTimeMillis() > tacheSkipExpire) {
            tacheSkipLabel = null
            return false
        }
        return label == skip
    }

    private fun blacklisterTache(label: String) {
        tacheSkipLabel = label
        tacheSkipExpire = System.currentTimeMillis() + 60_000
    }

    // ==================== UTILITAIRES ====================
    private fun extrairePrix(texte: String): Double {
        val match = Regex("\\$([0-9]+\\.?[0-9]*)").find(texte)
        return match?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
    }

    private fun sauvegarderRatios() {
        service.getSharedPreferences("pr_auto", android.content.Context.MODE_PRIVATE)
            .edit()
            .putFloat("ratio_verif_x", derniereVerifierRatioX ?: 0f)
            .putFloat("ratio_verif_y", derniereVerifierRatioY ?: 0f)
            .apply()
    }

    private fun chargerRatios() {
        val prefs = service.getSharedPreferences("pr_auto", android.content.Context.MODE_PRIVATE)
        // Valeurs par défaut = ratios observés sur ton téléphone (0.499 × 0.903)
        // → utilisables dès le 1er cycle. Si le layout diffère sur un autre téléphone,
        //   le blind click ratera, mais le popup Vérifier sera détecté normalement
        //   et écrasera les ratios par les bons.
        val x = prefs.getFloat("ratio_verif_x", 0.499f)
        val y = prefs.getFloat("ratio_verif_y", 0.903f)
        if (x > 0f && y > 0f) {
            derniereVerifierRatioX = x
            derniereVerifierRatioY = y
        }
    }

    private fun planifier(delai: Long) {
        minuteur.postDelayed(executeur, delai)
    }

    private fun enTransition(): Boolean =
        System.currentTimeMillis() - transitionDebut < delaiTransition   

    private fun log(msg: String) {
        Log.d("pr_auto", "[SeqAuto] $msg")
        FenetreFlottanteService.ajouterLog("[SeqAuto] $msg")
    }
}