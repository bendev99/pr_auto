package mg.bendev.pr_auto.pr_auto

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