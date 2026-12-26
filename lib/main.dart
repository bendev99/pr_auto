import 'package:material_ui/material_ui.dart';
import 'package:flutter/services.dart';

const canalOverlay = MethodChannel('mg.bendev.pr_auto/overlay');

String filtreNom = '';
String filtreVoisin = '';
String filtreAuDessus = '';

void envoyerFiltre() {
  envoyer('definirFiltre', {
    'nom': filtreNom,
    'voisin': filtreVoisin,
    'auDessus': filtreAuDessus,
  });
}

/// Envoie un appel au natif en ignorant les erreurs quand le canal
/// n'existe pas (tests, plateformes non Android) ou n'est pas encore lié.
Future<void> envoyer(String methode, [dynamic arguments]) async {
  try {
    await canalOverlay.invokeMethod(methode, arguments);
  } on MissingPluginException {
    // Pas de canal natif : plateforme non Android ou test.
  } on PlatformException {
    // Service natif pas encore lié : on ignore.
  }
}

String _avant(String s, String sep) {
  final i = s.indexOf(sep);
  return i < 0 ? s : s.substring(0, i);
}

/// Vérifie la syntaxe de chaque ligne de séquence avant l'envoi.
/// Retourne une liste de problèmes lisibles (vide si tout est valide).
List<String> verifierSequence(String texte) {
  final problemes = <String>[];
  final lignes = texte.split('\n');
  for (var i = 0; i < lignes.length; i++) {
    final ligne = lignes[i].trim();
    if (ligne.isEmpty) continue;
    final numero = i + 1;
    final bas = ligne.toLowerCase();
    final premier = bas.split(' ').first;

    if (ligne.startsWith('@')) {
      if (ligne.length == 1) {
        problemes.add('Ligne $numero : repère vide après « @ »');
      }
      continue;
    }
    if (premier == 'retour' || premier == 'revenir') continue;
    if (bas == 'actualiser') continue;
    if (bas.startsWith('ouvrir')) {
      if (ligne.substring(6).trim().isEmpty) {
        problemes.add('Ligne $numero : lien manquant après « ouvrir »');
      }
      continue;
    }
    if (premier == 'vérifier' || premier == 'verifier' || premier == 'attendre') {
      if (ligne.substring(premier.length).trim().isEmpty) {
        problemes.add('Ligne $numero : texte manquant après « $premier »');
      }
      continue;
    }
    if (premier == 'sinon') {
      problemes.add('Ligne $numero : « sinon » doit suivre une étape principale');
      continue;
    }

    // Étape de clic : « Nom [< Repère] [?|!] [sinon ...] »
    final principal = _avant(ligne, ' sinon ').trim();
    var corps = principal;
    if (corps.endsWith('?') || corps.endsWith('!')) {
      corps = corps.substring(0, corps.length - 1).trim();
    }
    if (corps.isEmpty) {
      problemes.add('Ligne $numero : nom de cible manquant');
      continue;
    }
    final iSep = corps.indexOf('<');
    if (iSep >= 0) {
      if (corps.substring(0, iSep).trim().isEmpty) {
        problemes.add('Ligne $numero : nom manquant avant « < »');
      }
      if (corps.substring(iSep + 1).trim().isEmpty) {
        problemes.add('Ligne $numero : repère manquant après « < »');
      }
    }
  }
  return problemes;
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
  String etatPermissions = 'Vérification des permissions…';
  List<String> problemes = const [];

  @override
  void initState() {
    super.initState();
    verifierPermissions();
  }

  Future<void> verifierPermissions() async {
    String message;
    try {
      final reponse = await canalOverlay.invokeMethod<String>('etatPermissions');
      message = reponse ?? 'Sans réponse';
    } on PlatformException catch (e) {
      message = 'Erreur : ${e.message}';
    } on MissingPluginException {
      message = 'Canal natif indisponible (Android uniquement)';
    }
    if (!mounted) return;
    setState(() => etatPermissions = message);
  }

  Future<void> afficherFenetre() async {
    String message;
    try {
      final reponse = await canalOverlay.invokeMethod<String>('afficherFenetre');
      message = reponse ?? 'Sans réponse';
    } on PlatformException catch (e) {
      message = 'Erreur : ${e.message}';
    } on MissingPluginException {
      message = 'Canal natif indisponible (Android uniquement)';
    }
    montrer(message);
    verifierPermissions();
  }

  Future<void> demanderPermissions() async {
    String message;
    try {
      final reponse =
          await canalOverlay.invokeMethod<String>('demanderPermissions');
      message = reponse ?? 'Sans réponse';
    } on PlatformException catch (e) {
      message = 'Erreur : ${e.message}';
    } on MissingPluginException {
      message = 'Canal natif indisponible (Android uniquement)';
    }
    montrer(message);
    verifierPermissions();
  }

  void montrer(String message) {
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text(message)),
    );
  }

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Assistant semi-automatique',
      debugShowCheckedModeBanner: false,
      theme: ThemeData(colorScheme: .fromSeed(seedColor: Colors.deepPurple)),
      home: Scaffold(
        appBar: AppBar(title: const Text('Assistant semi-automatique')),
        body: SingleChildScrollView(
          child: Column(
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 32, vertical: 8),
                child: Text(
                  etatPermissions,
                  textAlign: TextAlign.center,
                ),
              ),
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 32),
                child: TextField(
                  maxLines: 4,
                  decoration: const InputDecoration(
                    labelText: 'Séquence (une étape par ligne)',
                  ),
                  onChanged: (valeur) {
                    envoyer('definirSequence', {'etapes': valeur});
                    final p = verifierSequence(valeur);
                    if (p.join('\n') != problemes.join('\n')) {
                      setState(() => problemes = p);
                    }
                  },
                ),
              ),
              for (final probleme in problemes)
                Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 32, vertical: 2),
                  child: Text(
                    probleme,
                    style: TextStyle(color: Colors.red.shade700, fontSize: 12),
                  ),
                ),
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 32),
                child: Column(
                  children: [
                    TextField(
                      decoration: const InputDecoration(
                        labelText: 'Nom de la cible (ex. Suivre)',
                      ),
                      onChanged: (valeur) {
                        filtreNom = valeur;
                        envoyerFiltre();
                      },
                    ),
                    TextField(
                      decoration: const InputDecoration(
                        labelText: 'Sur la même ligne que (ex. Message)',
                      ),
                      onChanged: (valeur) {
                        filtreVoisin = valeur;
                        envoyerFiltre();
                      },
                    ),
                    TextField(
                      decoration: const InputDecoration(
                        labelText: 'Au-dessus de (ex. Voir tout)',
                      ),
                      onChanged: (valeur) {
                        filtreAuDessus = valeur;
                        envoyerFiltre();
                      },
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 16),
              ElevatedButton(
                onPressed: afficherFenetre,
                child: const Text('Afficher la fenêtre flottante'),
              ),
              const SizedBox(height: 12),
              ElevatedButton(
                onPressed: demanderPermissions,
                child: const Text('Autoriser les permissions'),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
