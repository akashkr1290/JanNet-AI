import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/core/api/api_exception.dart';
import 'package:jannet_ai/features/civic_access/civic_access.dart';
import 'package:jannet_ai/features/civic_access/coming_soon_screen.dart';
import 'package:jannet_ai/features/complaints/screens/complaint_home_screen.dart';
import 'package:jannet_ai/features/home_router.dart';
import 'package:jannet_ai/features/society/mode_picker_screen.dart';

void main() {
  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  test('Civic is closed until the server says it is open', () async {
    expect(await CivicAccess.instance.isOpen(), isFalse); // no server here
  });

  test('a person without access starts at the choice, also after using Civic before', () async {
    FlutterSecureStorage.setMockInitialValues({'jannet_mode': 'PUBLIC'});
    expect(await resolveHomeScreen(), isA<ModePickerScreen>());
  });

  test('a person with access goes straight to Civic, and signing out closes it', () async {
    FlutterSecureStorage.setMockInitialValues({'jannet_mode': 'PUBLIC', 'jannet_civic_open': 'true'});
    expect(await resolveHomeScreen(), isA<ComplaintHomeScreen>());
    await CivicAccess.instance.forget();
    expect(await CivicAccess.instance.isOpen(), isFalse);
  });

  testWidgets('Coming soon asks for the passcode and opens only with the right one', (tester) async {
    final sent = <String>[];
    var opened = 0;
    await tester.pumpWidget(MaterialApp(
      home: ComingSoonScreen(
        unlock: (passcode) async {
          sent.add(passcode);
          if (passcode != 'right-1') {
            throw ApiException(status: 400, error: '400 BAD_REQUEST', message: 'Wrong passcode');
          }
        },
        onOpened: (_) async => opened++,
      ),
    ));
    expect(find.text('Coming soon'), findsOneWidget);
    expect(find.byType(TextField), findsNothing);

    await tester.tap(find.text('I have a passcode'));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField), 'wrong-1');
    await tester.tap(find.text('Open Civic'));
    await tester.pumpAndSettle();
    expect(find.text('Wrong passcode'), findsOneWidget);
    expect(opened, 0);

    await tester.enterText(find.byType(TextField), ' right-1 ');
    await tester.tap(find.text('Open Civic'));
    await tester.pumpAndSettle();
    expect(find.text('Wrong passcode'), findsNothing);
    expect(sent, ['wrong-1', 'right-1']);
    expect(opened, 1);
  });
}
