import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/core/widgets/jan_logo.dart';

void main() {
  testWidgets('the MyNivjan logo is drawn and read out once', (tester) async {
    await tester.pumpWidget(const MaterialApp(
      home: Scaffold(
        body: Column(children: [JanLogo(), JanLogo(onDark: true, showMark: false, fontSize: 34), JanLogoMark(size: 96)]),
      ),
    ));

    expect(tester.takeException(), isNull);
    expect(find.byWidgetPredicate((w) => w is Semantics && w.properties.label == 'MyNivjan'), findsNWidgets(2));
    expect(tester.getSize(find.byType(JanLogoMark).last), const Size(96, 96));
    // The name keeps its shape: about four times as wide as its letters are high.
    expect(tester.getSize(find.byType(JanLogo).at(1)).width, closeTo(34 * 4.4, 1));
  });
}
