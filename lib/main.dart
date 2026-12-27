import 'package:material_ui/material_ui.dart';
import 'package:flutter/services.dart';

import 'dart:async';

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

class _MyAppState extends State<MyApp> {
  String etatPermissions = 'Vérification…';
  bool permissionsOk = false;
  int compteur = 0;
  Timer? _timerCompteur;

  @override
  void initState() {
    super.initState();
    verifierPermissions();
    // Rafraîchir le compteur toutes les 2 secondes
    _timerCompteur = Timer.periodic(
      const Duration(seconds: 2),
      (_) => rafraichirCompteur(),
    );
  }

  @override
  void dispose() {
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
        etatPermissions = reponse ?? 'Sans réponse';
        permissionsOk = reponse?.contains('accordées') == true;
      });
    } on PlatformException catch (e) {
      if (!mounted) return;
      setState(() => etatPermissions = 'Erreur : ${e.message}');
    } on MissingPluginException {
      if (!mounted) return;
      setState(() => etatPermissions = 'Android uniquement');
    }
  }

  Future<void> demanderOverlay() async {
    await envoyer('demanderOverlay');
    verifierPermissions();
  }

  Future<void> demanderAccessibilite() async {
    await envoyer('demanderAccessibilite');
    verifierPermissions();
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
      title: 'Auto',
      debugShowCheckedModeBanner: false,
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: Colors.deepPurple),
      ),
      home: Scaffold(
        appBar: AppBar(title: const Text('Assistant Auto')),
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
                        'Tâches complétées : $compteur',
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

                // État permissions
                Container(
                  padding: const EdgeInsets.all(16),
                  decoration: BoxDecoration(
                    color: permissionsOk
                        ? Colors.green.shade50
                        : Colors.orange.shade100,
                    borderRadius: BorderRadius.circular(12),
                  ),
                  child: Row(
                    children: [
                      Icon(
                        permissionsOk ? Icons.check_circle : Icons.warning,
                        color: permissionsOk ? Colors.green : Colors.orange,
                        size: 20,
                      ),
                      const SizedBox(width: 8),
                      Expanded(
                        child: Text(
                          etatPermissions,
                          style: const TextStyle(fontSize: 13),
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 32),

                // Boutons permissions
                if (!permissionsOk) ...[
                  ElevatedButton.icon(
                    onPressed: demanderOverlay,
                    icon: const Icon(Icons.fullscreen),
                    label: const Text('Autoriser overlay'),
                  ),
                  const SizedBox(height: 10),
                  ElevatedButton.icon(
                    onPressed: demanderAccessibilite,
                    icon: const Icon(Icons.accessibility),
                    label: const Text('Autoriser accessibilité'),
                  ),
                  const SizedBox(height: 32),
                ],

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
