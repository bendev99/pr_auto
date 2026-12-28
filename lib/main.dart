import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:flutter/services.dart';

const canalOverlay = MethodChannel('mg.bendev.pr_auto/overlay');

Future<void> envoyer(String methode, [dynamic arguments]) async {
  try {
    await canalOverlay.invokeMethod(methode, arguments);
  } on MissingPluginException {
  } on PlatformException {}
}

void main() {
  runApp(const MyApp());
}

class MyApp extends StatefulWidget {
  const MyApp({super.key});
  @override
  State<MyApp> createState() => _MyAppState();
}

class _MyAppState extends State<MyApp> with WidgetsBindingObserver {
  bool overlayOk = false;
  bool accessibiliteOk = false;
  int compteur = 0;
  double gains = 0.0;
  Timer? _timerCompteur;

  bool get permissionsOk => overlayOk && accessibiliteOk;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    verifierPermissions();
    _timerCompteur = Timer.periodic(
      const Duration(seconds: 2),
      (_) => rafraichirCompteur(),
    );
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      verifierPermissions();
    }
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _timerCompteur?.cancel();
    super.dispose();
  }

  Future<void> rafraichirCompteur() async {
    try {
      final val = await canalOverlay.invokeMethod<String>('getCompteur');
      if (mounted) {
        setState(() => compteur = int.tryParse(val ?? '0') ?? 0);
      }
    } catch (_) {}
  }

  Future<void> verifierPermissions() async {
    try {
      final reponse = await canalOverlay.invokeMethod<String>(
        'etatPermissions',
      );
      if (!mounted) return;
      setState(() {
        overlayOk =
            reponse?.contains('overlay') == false ||
            reponse?.contains('accordées') == true;
        accessibiliteOk =
            reponse?.contains('accessibilité') == false ||
            reponse?.contains('accordées') == true;
        // Plus précis :
        overlayOk = reponse?.contains('overlay') != true;
        accessibiliteOk = reponse?.contains('accessibilité') != true;
      });
    } catch (_) {
      if (!mounted) return;
      setState(() {
        overlayOk = false;
        accessibiliteOk = false;
      });
    }
  }

  Future<void> demanderOverlay() async {
    await envoyer('demanderOverlay');
  }

  Future<void> demanderAccessibilite() async {
    await envoyer('demanderAccessibilite');
  }

  Future<void> afficherFenetre() async {
    await envoyer('afficherFenetre');
  }

  Future<void> lancerAuto() async {
    await afficherFenetre();
    await Future.delayed(const Duration(milliseconds: 500));
    await envoyer('lancerAuto');
  }

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'PR AUTO BOT',
      debugShowCheckedModeBanner: false,
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: Colors.deepPurple),
      ),
      home: Scaffold(
        appBar: AppBar(title: const Text('PR AUTO BOT')),
        body: Center(
          child: Padding(
            padding: const EdgeInsets.all(32),
            child: Column(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                // Compteur
                Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 24,
                    vertical: 12,
                  ),
                  decoration: BoxDecoration(
                    color: Colors.green.shade100,
                    borderRadius: BorderRadius.circular(12),
                  ),
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      const Icon(Icons.task_alt, color: Colors.green),
                      const SizedBox(width: 8),
                      Text(
                        'Tâches: $compteur',
                        style: const TextStyle(
                          fontSize: 18,
                          fontWeight: FontWeight.bold,
                          color: Colors.green,
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 24),

                // ← Switches pour les permissions
                Material(
                  color: Colors.grey.shade100,
                  borderRadius: BorderRadius.circular(12),
                  child: Padding(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 8,
                      vertical: 8,
                    ),
                    child: Column(
                      children: [
                        SwitchListTile(
                          title: const Text('Affichage par-dessus (overlay)'),
                          subtitle: Text(
                            overlayOk ? 'Activée' : 'Non activée',
                            style: TextStyle(
                              fontSize: 12,
                              color: overlayOk ? Colors.green : Colors.orange,
                            ),
                          ),
                          value: overlayOk,
                          onChanged: (_) {
                            if (!overlayOk) demanderOverlay();
                          },
                        ),
                        SwitchListTile(
                          title: const Text('Accessibilité'),
                          subtitle: Text(
                            accessibiliteOk ? 'Activée' : 'Non activée',
                            style: TextStyle(
                              fontSize: 12,
                              color: accessibiliteOk
                                  ? Colors.green
                                  : Colors.orange,
                            ),
                          ),
                          value: accessibiliteOk,
                          onChanged: (_) {
                            if (!accessibiliteOk) demanderAccessibilite();
                          },
                        ),
                      ],
                    ),
                  ),
                ),
                const SizedBox(height: 32),

                // Bouton afficher fenêtre flottante
                OutlinedButton.icon(
                  onPressed: permissionsOk ? afficherFenetre : null,
                  icon: const Icon(Icons.widgets),
                  label: const Text('Afficher fenêtre flottante'),
                ),
                const SizedBox(height: 16),

                // Bouton lancer
                FilledButton.icon(
                  onPressed: permissionsOk ? lancerAuto : null,
                  icon: const Icon(Icons.play_arrow, size: 28),
                  label: const Text(
                    "Lancer l'automatisation",
                    style: TextStyle(fontSize: 18),
                  ),
                  style: FilledButton.styleFrom(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 32,
                      vertical: 16,
                    ),
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
