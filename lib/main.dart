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

class StatsJourDatee {
  final DateTime date;
  final int valides;
  final int rejetes;
  final int total;
  final double gains;
  final int likes;
  final double likesGains;
  final int follows;
  final double followsGains;

  StatsJourDatee({
    required this.date,
    required this.valides,
    required this.rejetes,
    required this.total,
    required this.gains,
    required this.likes,
    required this.likesGains,
    required this.follows,
    required this.followsGains,
  });

  factory StatsJourDatee.fromMap(Map m) {
    final dateStr = m['date'] as String? ?? '';
    final date = DateTime.tryParse(dateStr) ?? DateTime.now();
    return StatsJourDatee(
      date: date,
      valides: (m['valides'] as num?)?.toInt() ?? 0,
      rejetes: (m['rejetes'] as num?)?.toInt() ?? 0,
      total: (m['total'] as num?)?.toInt() ?? 0,
      gains: (m['gains'] as num?)?.toDouble() ?? 0.0,
      likes: (m['likes'] as num?)?.toInt() ?? 0,
      likesGains: (m['likesGains'] as num?)?.toDouble() ?? 0.0,
      follows: (m['follows'] as num?)?.toInt() ?? 0,
      followsGains: (m['followsGains'] as num?)?.toDouble() ?? 0.0,
    );
  }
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
    try {
      await canalOverlay.invokeMethod('lancerAuto');
      setState(() => _isRunning = true);
    } on PlatformException catch (e) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(e.message ?? "Erreur inconnue"),
          backgroundColor: Colors.red,
          duration: const Duration(seconds: 5),
        ),
      );
      if (e.code == "NO_SERVICE") {
        await envoyer('demanderAccessibilite');
      }
    }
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
        useMaterial3: true,
      ),
      home: Scaffold(
        appBar: AppBar(
          title: const Text('PR AUTO BOT'),
          actions: [
            Builder(
              builder: (navContext) => IconButton(
                icon: const Icon(Icons.history),
                tooltip: 'Historique',
                onPressed: () {
                  Navigator.push(
                    navContext,
                    MaterialPageRoute(builder: (_) => const HistoriqueScreen()),
                  );
                },
              ),
            ),
          ],
        ),
        body: Center(
          child: Padding(
            padding: const EdgeInsets.all(24),
            child: Column(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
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
                      Row(
                        mainAxisAlignment: MainAxisAlignment.spaceAround,
                        children: [
                          _cellule('Total', _stats.total, Colors.blueGrey),
                        ],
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

// ==================== ÉCRAN HISTORIQUE ====================

class HistoriqueScreen extends StatefulWidget {
  const HistoriqueScreen({super.key});

  @override
  State<HistoriqueScreen> createState() => _HistoriqueScreenState();
}

class _HistoriqueScreenState extends State<HistoriqueScreen> {
  List<StatsJourDatee> _historique = [];
  Map<String, dynamic> _total = {};
  bool _loading = true;

  @override
  void initState() {
    super.initState();
    _charger();
  }

  Future<void> _charger() async {
    try {
      final res = await canalOverlay.invokeMethod<Map>('getHistorique');
      if (!mounted) return;
      setState(() {
        _historique = (res?['historique'] as List? ?? [])
            .map((e) => StatsJourDatee.fromMap(e as Map))
            .toList();
        _total = (res?['total'] as Map?)?.cast<String, dynamic>() ?? {};
        _loading = false;
      });
    } catch (e) {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Historique')),
      body: _loading
          ? const Center(child: CircularProgressIndicator())
          : RefreshIndicator(
              onRefresh: _charger,
              child: _historique.isEmpty ? _buildEmpty() : _buildContent(),
            ),
    );
  }

  Widget _buildEmpty() {
    return ListView(
      children: [
        SizedBox(height: MediaQuery.of(context).size.height * 0.3),
        Icon(Icons.history, size: 64, color: Colors.grey.shade400),
        const SizedBox(height: 16),
        Center(
          child: Text(
            'Aucun historique',
            style: TextStyle(fontSize: 18, color: Colors.grey.shade600),
          ),
        ),
        const SizedBox(height: 8),
        Center(
          child: Text(
            'Lance l\'automatisation pour commencer',
            style: TextStyle(fontSize: 13, color: Colors.grey.shade500),
          ),
        ),
      ],
    );
  }

  Widget _buildContent() {
    return ListView(
      padding: const EdgeInsets.all(16),
      children: [
        _buildTotalCard(),
        const SizedBox(height: 16),
        _buildChart(),
        const SizedBox(height: 24),
        _buildListe(),
      ],
    );
  }

  Widget _buildTotalCard() {
    return Container(
      padding: const EdgeInsets.all(20),
      decoration: BoxDecoration(
        gradient: LinearGradient(
          colors: [Colors.green.shade400, Colors.green.shade600],
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
        ),
        borderRadius: BorderRadius.circular(16),
        boxShadow: [
          BoxShadow(
            color: Colors.green.withValues(alpha: 0.3),
            blurRadius: 12,
            offset: const Offset(0, 6),
          ),
        ],
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            'TOTAL CUMULÉ',
            style: TextStyle(
              fontSize: 11,
              color: Colors.white.withValues(alpha: 0.85),
              letterSpacing: 1.2,
              fontWeight: FontWeight.w600,
            ),
          ),
          const SizedBox(height: 8),
          Text(
            '\$${(_total['gains'] as num?)?.toStringAsFixed(4) ?? '0.0000'}',
            style: const TextStyle(
              fontSize: 34,
              fontWeight: FontWeight.bold,
              color: Colors.white,
            ),
          ),
          const SizedBox(height: 16),
          Row(
            children: [
              _statMini('❤', '${_total['likes'] ?? 0} likes'),
              const SizedBox(width: 24),
              _statMini('👤', '${_total['follows'] ?? 0} follows'),
            ],
          ),
        ],
      ),
    );
  }

  Widget _statMini(String icon, String text) {
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Text(icon, style: const TextStyle(fontSize: 14, color: Colors.white)),
        const SizedBox(width: 6),
        Text(text, style: const TextStyle(fontSize: 13, color: Colors.white)),
      ],
    );
  }

  Widget _buildChart() {
    final last7 = _historique.take(7).toList().reversed.toList();
    if (last7.isEmpty) return const SizedBox.shrink();
    final maxGain = last7.map((e) => e.gains).reduce((a, b) => a > b ? a : b);
    if (maxGain <= 0) return const SizedBox.shrink();

    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: Colors.grey.shade50,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: Colors.grey.shade200),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text(
            '7 DERNIERS JOURS',
            style: TextStyle(
              fontSize: 11,
              fontWeight: FontWeight.w600,
              color: Colors.grey,
              letterSpacing: 1.2,
            ),
          ),
          const SizedBox(height: 16),
          SizedBox(
            height: 130,
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.end,
              mainAxisAlignment: MainAxisAlignment.spaceEvenly,
              children: last7.map((day) {
                final ratio = maxGain > 0 ? day.gains / maxGain : 0.0;
                final height = (90 * ratio).clamp(4, 90).toDouble();
                final isToday = _isToday(day.date);
                return Expanded(
                  child: Column(
                    mainAxisAlignment: MainAxisAlignment.end,
                    children: [
                      Text(
                        '\$${day.gains.toStringAsFixed(3)}',
                        style: TextStyle(
                          fontSize: 9,
                          color: Colors.grey.shade600,
                        ),
                      ),
                      const SizedBox(height: 4),
                      Container(
                        height: height,
                        margin: const EdgeInsets.symmetric(horizontal: 4),
                        decoration: BoxDecoration(
                          color: isToday
                              ? Colors.deepPurple
                              : Colors.deepPurple.shade200,
                          borderRadius: BorderRadius.circular(6),
                        ),
                      ),
                      const SizedBox(height: 8),
                      Text(
                        _shortDay(day.date),
                        style: TextStyle(
                          fontSize: 10,
                          fontWeight: isToday
                              ? FontWeight.bold
                              : FontWeight.normal,
                          color: isToday
                              ? Colors.deepPurple
                              : Colors.grey.shade700,
                        ),
                      ),
                    ],
                  ),
                );
              }).toList(),
            ),
          ),
        ],
      ),
    );
  }

  bool _isToday(DateTime d) {
    final now = DateTime.now();
    return d.year == now.year && d.month == now.month && d.day == now.day;
  }

  String _shortDay(DateTime d) {
    if (_isToday(d)) return "Auj.";
    final hier = DateTime.now().subtract(const Duration(days: 1));
    if (d.year == hier.year && d.month == hier.month && d.day == hier.day) {
      return "Hier";
    }
    return "${d.day}/${d.month}";
  }

  Widget _buildListe() {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        const Text(
          'DÉTAIL PAR JOUR',
          style: TextStyle(
            fontSize: 11,
            fontWeight: FontWeight.w600,
            color: Colors.grey,
            letterSpacing: 1.2,
          ),
        ),
        const SizedBox(height: 8),
        ..._historique.map(_buildDayCard).toList(),
      ],
    );
  }

  Widget _buildDayCard(StatsJourDatee jour) {
    final isToday = _isToday(jour.date);
    final label = isToday ? "Aujourd'hui" : _formatDate(jour.date);

    return Container(
      margin: const EdgeInsets.only(bottom: 8),
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(
          color: isToday ? Colors.deepPurple.shade200 : Colors.grey.shade200,
          width: isToday ? 2 : 1,
        ),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    label,
                    style: TextStyle(
                      fontSize: 15,
                      fontWeight: FontWeight.w600,
                      color: isToday ? Colors.deepPurple : Colors.black87,
                    ),
                  ),
                  const SizedBox(height: 2),
                  Text(
                    '${jour.total} tâche${jour.total > 1 ? "s" : ""}',
                    style: TextStyle(fontSize: 12, color: Colors.grey.shade600),
                  ),
                ],
              ),
              Text(
                '\$${jour.gains.toStringAsFixed(4)}',
                style: TextStyle(
                  fontSize: 18,
                  fontWeight: FontWeight.bold,
                  color: Colors.green.shade700,
                ),
              ),
            ],
          ),
          const SizedBox(height: 10),
          Row(
            children: [
              _badge(
                '❤',
                '${jour.likes}',
                Colors.pink,
                '\$${jour.likesGains.toStringAsFixed(4)}',
              ),
              const SizedBox(width: 12),
              _badge(
                '👤',
                '${jour.follows}',
                Colors.indigo,
                '\$${jour.followsGains.toStringAsFixed(4)}',
              ),
            ],
          ),
        ],
      ),
    );
  }

  Widget _badge(String icon, String count, Color color, String gain) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.1),
        borderRadius: BorderRadius.circular(6),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Text(icon, style: TextStyle(fontSize: 12, color: color)),
          const SizedBox(width: 4),
          Text(
            count,
            style: TextStyle(
              fontSize: 12,
              fontWeight: FontWeight.w600,
              color: color,
            ),
          ),
          const SizedBox(width: 4),
          Text(
            gain,
            style: TextStyle(fontSize: 11, color: color.withValues(alpha: 0.7)),
          ),
        ],
      ),
    );
  }

  String _formatDate(DateTime d) {
    const mois = [
      'jan',
      'fév',
      'mars',
      'avr',
      'mai',
      'juin',
      'juil',
      'août',
      'sep',
      'oct',
      'nov',
      'déc',
    ];
    return '${d.day} ${mois[d.month - 1]}';
  }
}
