import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/core/api/api_exception.dart';
import 'package:jannet_ai/features/civic_access/civic_access.dart';
import 'package:jannet_ai/core/l10n/app_strings.dart';
import 'package:jannet_ai/features/civic_access/civic_preview_screen.dart';
import 'package:jannet_ai/features/civic_access/civic_preview_steps.dart';
import 'package:jannet_ai/features/civic_access/coming_soon_screen.dart';
import 'package:jannet_ai/features/complaints/screens/complaint_home_screen.dart';
import 'package:jannet_ai/features/home_router.dart';
import 'package:jannet_ai/features/society/mode_picker_screen.dart';

void main() {
  setUp(() {
    FlutterSecureStorage.setMockInitialValues({});
    CivicAccess.instance.fetch = () async => throw ApiException.network();
    CivicAccess.instance.close = () async => throw ApiException.network();
  });

  test('going to the Society side locks Civic until the passcode is entered again', () async {
    final civic = CivicAccess.instance;
    civic.open = (_) async => {'open': true, 'everyone': false};
    civic.fetch = () async => {'open': true, 'everyone': false};
    await civic.unlock('right one');
    expect(await civic.isOpen(), isTrue);

    // The server could not be told and still says open: closed all the same.
    await civic.leave();
    expect(await civic.isOpen(), isFalse);
    civic.fetch = () async => throw ApiException.network();
    expect(await civic.isOpen(), isFalse);

    civic.fetch = () async => {'open': true, 'everyone': false};
    await civic.unlock('right one');
    expect(await civic.isOpen(), isTrue);

    // Open for everyone: nothing to lock.
    civic.fetch = () async => {'open': true, 'everyone': true};
    await civic.isOpen();
    await civic.leave();
    expect(await civic.isOpen(), isTrue);
  });

  test('Civic is closed until the server says it is open', () async {
    expect(await CivicAccess.instance.isOpen(), isFalse); // no server here
    CivicAccess.instance.fetch = () async => {'open': true, 'everyone': false};
    expect(await CivicAccess.instance.isOpen(), isTrue);
    expect(await CivicAccess.instance.forEveryone(), isFalse);
    // The server's answer counts, not the one kept on the phone.
    CivicAccess.instance.fetch = () async => {'open': false, 'everyone': false};
    expect(await CivicAccess.instance.isOpen(), isFalse);
  });

  test('a person without access starts at the choice, also after using Civic before', () async {
    FlutterSecureStorage.setMockInitialValues({'jannet_mode': 'PUBLIC'});
    expect(await resolveHomeScreen(), isA<ModePickerScreen>());
  });

  test('without internet the last answer counts, and signing out closes it', () async {
    final later = DateTime.now().add(const Duration(hours: 1)).millisecondsSinceEpoch;
    FlutterSecureStorage.setMockInitialValues({'jannet_mode': 'PUBLIC', 'jannet_civic_open_until': '$later'});
    expect(await CivicAccess.instance.isOpen(), isTrue);
    // Opened with the passcode: the app still starts at the choice.
    expect(await resolveHomeScreen(), isA<ModePickerScreen>());

    FlutterSecureStorage.setMockInitialValues(
        {'jannet_mode': 'PUBLIC', 'jannet_civic_open_until': '$later', 'jannet_civic_everyone': 'true'});
    expect(await resolveHomeScreen(), isA<ComplaintHomeScreen>());
    await CivicAccess.instance.forget();
    expect(await CivicAccess.instance.isOpen(), isFalse);
  });

  test('an answer older than 12 hours or from an older app opens nothing', () async {
    FlutterSecureStorage.setMockInitialValues({'jannet_civic_open': 'true', 'jannet_civic_open_until': '1000'});
    expect(await CivicAccess.instance.isOpen(), isFalse);
  });

  testWidgets('Coming soon asks for the passcode and opens only with the right one', (tester) async {
    // Tall enough for the passcode box and its message without scrolling.
    tester.view.physicalSize = const Size(400, 1200);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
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
    expect(find.text('About Civic'), findsOneWidget);
    expect(find.byType(TextField), findsNothing); // hidden, and nothing on the page mentions it
    expect(find.textContaining('asscode'), findsNothing);

    await tester.longPress(find.byKey(const Key('civic-icon')));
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

  testWidgets('About Civic opens the first page of the app, and its Civic goes back', (tester) async {
    tester.view.physicalSize = const Size(1200, 4000);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(const MaterialApp(home: ComingSoonScreen()));
    await tester.tap(find.text('About Civic'));
    // The first page has endless motion: no pumpAndSettle.
    await tester.pump();
    await tester.pump(const Duration(seconds: 1));
    expect(find.text('What you can report'), findsOneWidget);
    expect(find.text('Sign in'), findsNothing);

    await tester.tap(find.text('Report an Issue'));
    await tester.pump();
    await tester.pump(const Duration(seconds: 1));
    expect(find.text('What you can report'), findsNothing);
    expect(find.text('Coming soon'), findsOneWidget);
  });

  for (final size in const [Size(360, 640), Size(1200, 900)]) {
    testWidgets('Preview goes through every screen of every role at $size', (tester) async {
      tester.view.physicalSize = size;
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      await tester.pumpWidget(const MaterialApp(home: ComingSoonScreen()));
      await tester.tap(find.text('Preview'));
      await tester.pumpAndSettle();
      for (final role in previewRoles) {
        for (var i = 0; i < role.steps.length; i++) {
          expect(find.text('Step ${i + 1} of ${role.steps.length}'), findsOneWidget, reason: role.name);
          expect(find.text(role.steps[i].text), findsWidgets);
          final last = role == previewRoles.last && i == role.steps.length - 1;
          await tester.tap(find.text(last ? 'Finish' : 'Next'));
          await tester.pumpAndSettle();
        }
      }
      expect(find.byType(CivicPreviewScreen), findsNothing);
      expect(find.text('Coming soon'), findsOneWidget);
    });
  }

  testWidgets('every preview screen fits in Tamil too', (tester) async {
    AppStrings.currentLanguage.value = 'TA';
    addTearDown(() => AppStrings.currentLanguage.value = 'EN');
    tester.view.physicalSize = const Size(360, 640);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(const MaterialApp(home: CivicPreviewScreen()));
    final steps = previewRoles.fold(0, (sum, role) => sum + role.steps.length);
    for (var i = 1; i < steps; i++) {
      await tester.tap(find.byType(FilledButton));
      await tester.pumpAndSettle();
      expect(tester.takeException(), isNull);
    }
  });
}
