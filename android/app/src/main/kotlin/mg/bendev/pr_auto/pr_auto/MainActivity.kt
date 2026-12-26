package mg.bendev.pr_auto.pr_auto

import android.util.Log
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

import android.content.Intent
import android.net.Uri
import android.provider.Settings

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
                        result.success("Fenêtre flottante affichée")
                    } else {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                        startActivity(intent)
                        result.success("Permission demandée : active-la, puis reviens")
                    }
                }
                "demanderPermissions" -> {
                    when {
                        !Settings.canDrawOverlays(this) -> {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:$packageName")
                            )
                            startActivity(intent)
                            result.success("Active l'affichage par-dessus les autres applications, puis reviens appuyer sur le bouton")
                        }
                        !accessibiliteActivee() -> {
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            result.success("Active pr_auto dans Applications installées, puis reviens")
                        }
                        else -> {
                            result.success("Toutes les permissions sont déjà accordées")
                        }
                    }
                }
                "definirFiltre" -> {
                    ServiceAccessibilite.definirFiltre(
                        call.argument<String>("nom") ?: "",
                        call.argument<String>("voisin") ?: "",
                        call.argument<String>("auDessus") ?: ""
                    )
                    result.success(null)
                }
                "definirSequence" -> {
                    ServiceAccessibilite.definirSequence(
                        call.argument<String>("etapes") ?: ""
                    )
                    result.success(null)
                }
                "etatPermissions" -> {
                    val overlay = Settings.canDrawOverlays(this)
                    val accessibilite = accessibiliteActivee()
                    result.success(
                        when {
                            overlay && accessibilite ->
                                "Toutes les permissions sont accordées"
                            !overlay ->
                                "Permission manquante : affichage par-dessus les autres applications"
                            else ->
                                "Permission manquante : service d'accessibilité"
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