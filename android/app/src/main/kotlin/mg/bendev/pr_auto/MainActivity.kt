package mg.bendev.pr_auto

import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {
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
                "getCompteur" -> {
                    result.success(ServiceAccessibilite.compteur.toString())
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
                    ServiceAccessibilite.lancerSequenceAutomatisee()
                    result.success(null)
                }
                "etatPermissions" -> {
                    val overlay = Settings.canDrawOverlays(this)
                    val accessibilite = accessibiliteActivee()
                    result.success(
                        when {
                            overlay && accessibilite -> "Toutes les permissions sont accordées"
                            !overlay && !accessibilite -> "Permissions manquantes : overlay + accessibilité"
                            !overlay -> "Permission manquante : overlay"
                            else -> "Permission manquante : accessibilité"
                        }
                    )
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        JournalFichier.initialiser(applicationContext)
    }
}   