import 'package:material_ui/material_ui.dart';
import 'package:flutter/services.dart';

const canalOverlay = MethodChannel('mg.bendev.pr_auto/overlay');

void main() {
  runApp(const MyApp());
}

class MyApp extends StatelessWidget {
  const MyApp({super.key});

  // This widget is the root of your application.
  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Flutter Demo',
      debugShowCheckedModeBanner: false,
      theme: ThemeData(colorScheme: .fromSeed(seedColor: Colors.deepPurple)),
      home: Scaffold(
        appBar: AppBar(title: const Text('Flutter Demo Home Page')),
        body: Center(
          child: Column(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              const Text('Assistant semi-automatique'),
              const SizedBox(height: 16),
              ElevatedButton(
                onPressed: () async {
                  try {
                    final reponse = await canalOverlay.invokeMethod<String>(
                      'afficherFenetre',
                    );
                    print('Réponse de Kotlin : $reponse');
                  } on PlatformException catch (e) {
                    print('Erreur Kotlin : ${e.message}');
                  } on MissingPluginException {
                    print('Aucun récepteur Kotlin pour ce canal');
                  }
                },
                child: const Text('Afficher la fenêtre flottante'),
              ),
              const SizedBox(height: 12),
              ElevatedButton(
                onPressed: () async {
                  final reponse = await canalOverlay.invokeMethod<String>(
                    'demanderPermissions',
                  );
                  if (!context.mounted) return;
                  ScaffoldMessenger.of(context).showSnackBar(
                    SnackBar(content: Text(reponse ?? 'Sans réponse')),
                  );
                },
                child: const Text('Autoriser les permissions'),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
