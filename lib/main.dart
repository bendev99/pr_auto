import 'dart:async';

import 'package:material_ui/material_ui.dart';
import 'package:flutter/services.dart';

const canalOverlay = MethodChannel('mg.bendev.pr_auto/overlay');

Future<void> envoyer(String methode, [dynamic arguments]) async {
  try {
    await canalOverlay.invokeMethod(methode, arguments);
  } on MissingPluginException catch (e) {
    debugPrint('MethodChannel: $methode non implémenté: $e');
  } on PlatformException catch (e) {
    debugPrint('MethodChannel: $methode erreur: ${e.code} ${e.message}');
  } catch (e) {
    debugPrint('MethodChannel: $methode exception: $e');
  }
}

class StatsJour {
  final int valides;
  final int rejetes;
  final int total;
  final double gains;
  final int likes;
  final double likesGains;
  final int follows;
  final double followsGains;

  StatsJour({
    required this.valides,
    required this.rejetes,
    required this.total,
    required this.gains,
    required this.likes,
    required this.likesGains,
    required this.follows,
    required this.followsGains,
  });

  factory StatsJour.fromMap(Map m) => StatsJour(
    valides: (m['valides'] as num?)?.toInt() ?? 0,
    rejetes: (m['rejetes'] as num?)?.toInt() ?? 0,
    total: (m['total'] as num?)?.toInt() ?? 0,
    gains: (m['gains'] as num?)?.toDouble() ?? 0.0,
    likes: (m['likes'] as num?)?.toInt() ?? 0,
    likesGains: (m['likesGains'] as num?)?.toDouble() ?? 0.0,
    follows: (m['follows'] as num?)?.toInt() ?? 0,
    followsGains: (m['followsGains'] as num?)?.toDouble() ?? 0.0,
  );

  static final vide = StatsJour(
    valides: 0,
    rejetes: 0,
    total: 0,
    gains: 0.0,
    likes: 0,
    likesGains: 0.0,
    follows: 0,
    followsGains: 0.0,
  );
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
  bool _isRunning = false;
  StatsJour _stats = StatsJour.vide;
  Timer? _timerStats;

  bool get permissionsOk => overlayOk && accessibiliteOk;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    verifierPermissions();
    rafraichirStats();
    _timerStats = Timer.periodic(
      const Duration(seconds: 2),
      (_) => rafraichirStats(),
    );
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      verifierPermissions();
      rafraichirStats();
    }
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _timerStats?.cancel();
    super.dispose();
  }

  Future<void> rafraichirStats() async {
    try {
      final val = await canalOverlay.invokeMethod<Map>('getStats');
      if (!mounted || val == null) return;
      setState(() {
        _stats = StatsJour.fromMap(val);
        _isRunning = (val['running'] as bool?) ?? false;
      });
    } catch (_) {}
  }

  Future<void> verifierPermissions() async {
    try {
      final reponse = await canalOverlay.invokeMethod<Map>('etatPermissions');
      if (!mounted) return;
      setState(() {
        overlayOk = reponse?['overlay'] == true;
        accessibiliteOk = reponse?['accessibilite'] == true;
      });
    } catch (_) {
      if (!mounted) return;
      setState(() {
        overlayOk = false;
        accessibiliteOk = false;
      });
    }
  }

  Future<void> demanderOverlay() async => envoyer('demanderOverlay');
  Future<void> demanderAccessibilite() async =>
      envoyer('demanderAccessibilite');
  Future<void> afficherFenetre() async => envoyer('afficherFenetre');

  Future<void> lancerAuto() async {
    await afficherFenetre();
    await Future.delayed(const Duration(milliseconds: 500));
    await envoyer('lancerAuto');
    setState(() => _isRunning = true);
  }

  Future<void> arreterAuto() async {
    await envoyer('arreterAuto');
    setState(() => _isRunning = false);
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
            padding: const EdgeInsets.all(24),
            child: Column(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                // ---- Stats du jour ----
                Container(
                  padding: const EdgeInsets.all(16),
                  decoration: BoxDecoration(
                    color: Colors.green.shade50,
                    borderRadius: BorderRadius.circular(12),
                    border: Border.all(color: Colors.green.shade200),
                  ),
                  child: Column(
                    children: [
                      Text(
                        'Aujourd\'hui — \$${_stats.gains.toStringAsFixed(4)}',
                        style: const TextStyle(
                          fontSize: 18,
                          fontWeight: FontWeight.bold,
                          color: Colors.green,
                        ),
                      ),
                      const SizedBox(height: 12),
                      Text(
                        "Total tâches : ${_stats.total}",
                        style: TextStyle(
                          fontSize: 18,
                          color: Colors.green.shade700,
                        ),
                      ),

                      const Divider(height: 24),
                      Row(
                        mainAxisAlignment: MainAxisAlignment.spaceAround,
                        children: [
                          _cellule(
                            '❤️ Likes',
                            _stats.likes,
                            Colors.pink,
                            '\$${_stats.likesGains.toStringAsFixed(4)}',
                          ),
                          _cellule(
                            '👤 Follows',
                            _stats.follows,
                            Colors.indigo,
                            '\$${_stats.followsGains.toStringAsFixed(4)}',
                          ),
                        ],
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 24),

                // ---- Switches permissions ----
                Material(
                  color: Colors.grey.shade100,
                  borderRadius: BorderRadius.circular(12),
                  child: Padding(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 8,
                      vertical: 4,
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
                const SizedBox(height: 24),

                OutlinedButton.icon(
                  onPressed: permissionsOk ? afficherFenetre : null,
                  icon: const Icon(Icons.widgets),
                  label: const Text('Afficher fenêtre flottante'),
                ),
                const SizedBox(height: 12),

                if (!_isRunning)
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
                  )
                else
                  FilledButton.icon(
                    onPressed: arreterAuto,
                    icon: const Icon(Icons.pause, size: 28),
                    label: const Text('Pause', style: TextStyle(fontSize: 18)),
                    style: FilledButton.styleFrom(
                      backgroundColor: Colors.orange,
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

  Widget _cellule(String label, int nb, Color couleur, [String? sousTitre]) {
    return Column(
      children: [
        Text(
          label,
          style: TextStyle(fontSize: 11, color: Colors.grey.shade700),
        ),
        Text(
          nb.toString(),
          style: TextStyle(
            fontSize: 20,
            fontWeight: FontWeight.bold,
            color: couleur,
          ),
        ),
        if (sousTitre != null)
          Text(
            sousTitre,
            style: TextStyle(fontSize: 10, color: Colors.grey.shade600),
          ),
      ],
    );
  }
}
