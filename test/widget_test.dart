import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';

import 'package:pr_auto/main.dart';

void main() {
  testWidgets('Affiche l\'écran de configuration', (WidgetTester tester) async {
    await tester.pumpWidget(const MyApp());

    expect(find.text('Assistant semi-automatique'), findsOneWidget);
    expect(find.text('Séquence (une étape par ligne)'), findsOneWidget);
    expect(find.text('Nom de la cible (ex. Suivre)'), findsOneWidget);
    expect(find.text('Sur la même ligne que (ex. Message)'), findsOneWidget);
    expect(find.text('Au-dessus de (ex. Voir tout)'), findsOneWidget);
    expect(find.text('Afficher la fenêtre flottante'), findsOneWidget);
    expect(find.text('Autoriser les permissions'), findsOneWidget);
  });

  testWidgets('Saisit une séquence dans le premier champ', (
    WidgetTester tester,
  ) async {
    await tester.pumpWidget(const MyApp());

    final sequenceField = find.byType(TextField).first;
    await tester.enterText(sequenceField, 'Suivre\nVoir tout');
    await tester.pump();

    expect(find.text('Suivre\nVoir tout'), findsOneWidget);
  });
}
