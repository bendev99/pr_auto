package mg.bendev.pr_auto

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            JournalFichier.initialiser(applicationContext)
            Statistiques.initialiser(applicationContext)
        } catch (e: Exception) {
            android.util.Log.e("pr_auto", "Init error: ${e.message}")
        }
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)

        MethodChannel(
            flutterEngine.dartExecutor.binaryMessenger,
            "mg.bendev.pr_auto/overlay"
        ).setMethodCallHandler { call, result ->
            when (call.method) {
                "afficherFenetre" -> {
                    if (Settings.canDrawOverlays(this)) {
                        startService(Intent(this, FenetreFlottanteService::class.java))
                        result.success("Fenêtre affichée")
                    } else {
                        result.error("NO_OVERLAY", "Permission overlay manquante", null)
                    }
                }
                "getStats" -> {
                    val map = Statistiques.toMap().toMutableMap()
                    map["running"] = SequenceAutomatisee.estEnCours
                    result.success(map)
                }
                "demanderOverlay" -> {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    startActivity(intent)
                    result.success("Active la permission, puis reviens")
                }
                "demanderAccessibilite" -> {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    result.success("Active pr_auto, puis reviens")
                }
                "lancerAuto" -> {
                    val ok = ServiceAccessibilite.lancerSequenceAutomatisee()
                    if (ok) {
                        result.success(null)
                    } else {
                        result.error("NO_SERVICE",
                            "Service d'accessibilité déconnecté. Active-le dans Paramètres → Accessibilité → PR AUTO.",
                            null)
                    }
                }
                "arreterAuto" -> {
                    ServiceAccessibilite.arreterSequenceAutomatisee()
                    result.success(null)
                }
                "etatPermissions" -> {
                    val overlay = Settings.canDrawOverlays(this)
                    val accessibilite = accessibiliteActivee()
                    result.success(mapOf(
                        "overlay" to overlay,
                        "accessibilite" to accessibilite
                    ))
                }
                "cheminJournal" -> {
                    result.success(JournalFichier.chemin())
                }
                "partagerJournal" -> {
                    val f = JournalFichier.fichierActuel()
                    if (f != null && f.exists()) {
                        val content = try { f.readText() } catch (e: Exception) { "" }
                        if (content.isNotEmpty()) {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, f.name)
                                putExtra(Intent.EXTRA_TEXT, content)
                            }
                            startActivity(Intent.createChooser(intent, "Partager le journal"))
                            result.success("OK")
                        } else {
                            result.error("EMPTY", "Fichier vide", null)
                        }
                    } else {
                        result.error("NO_FILE", "Pas de fichier journal", null)
                    }
                }
                "getHistorique" -> {
                    result.success(mapOf(
                        "historique" to Statistiques.lireHistorique(),
                        "total" to Statistiques.lireTotalCumule()
                    ))
                }
                else -> result.notImplemented()
            }
        }
    }

    private fun accessibiliteActivee(): Boolean {
        val services = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return services.split(":").any { it.startsWith("$packageName/") }
    }
}