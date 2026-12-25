import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/core/api/api_exception.dart';
import 'package:jannet_ai/core/platform_status.dart';
import 'package:jannet_ai/features/home_router.dart';
import 'package:jannet_ai/features/society/invitation_api.dart';
import 'package:jannet_ai/features/society/invitation_screen.dart';
import 'package:jannet_ai/features/society/society_api.dart';
import 'package:jannet_ai/features/society/society_staff_screen.dart';
import 'package:jannet_ai/main.dart';

void main() {
  const code = '7K4M-Q2XP-9DTR';

  setUp(() => FlutterSecureStorage.setMockInitialValues({}));

  Future<void> show(WidgetTester tester, Widget child) async {
    tester.view.physicalSize = const Size(800, 2000);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: SingleChildScrollView(child: child))));
  }

  test('a code is read from a link, a page address or typed text', () {
    for (final text in [code, ' 7k4mq2xp9dtr ', '7k4m q2xp 9dtr', 'https://web.example/#/join/$code']) {
      expect(InvitationCode.parse(text), code, reason: text);
    }
    for (final text in [null, '', '7K4M-Q2XP', 'https://web.example/#/join/']) {
      expect(InvitationCode.parse(text), isNull, reason: '$text');
    }
    expect(InvitationCode.fromRoute('/join/$code'), code);
    expect(InvitationCode.fromRoute('/join'), isNull);
    expect(InvitationCode.fromRoute('/privacy'), isNull);
  });

  test('the hours left are rounded up and never negative', () {
    final now = DateTime.utc(2026, 12, 25, 10);
    StaffInvitation until(DateTime end) =>
        StaffInvitation(invitationId: 'i', role: SocietyRole.guard, mobileLast4: '3210', expiresAt: end);
    expect(until(now.add(const Duration(hours: 48))).hoursLeft(now), 48);
    expect(until(now.add(const Duration(minutes: 61))).hoursLeft(now), 2);
    expect(until(now.subtract(const Duration(hours: 1))).hoursLeft(now), 0);
  });

  test('sign-in goes back to the invitation the person came for', () async {
    await SocietySession.instance.rememberInvitation(code);
    final home = await resolveHomeScreen();
    expect(home, isA<InvitationScreen>());
    expect((home as InvitationScreen).code, code);
    await SocietySession.instance.forget();
    expect(await SocietySession.instance.pendingInvitation, isNull);
  });

  testWidgets('an invitation link opens its page when the app starts', (tester) async {
    FlutterSecureStorage.setMockInitialValues({'jannet_onboarding_done_v1': 'true'});
    tester.view.physicalSize = const Size(1200, 4000);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    tester.binding.platformDispatcher.defaultRouteNameTestValue = '/join/$code';
    addTearDown(tester.binding.platformDispatcher.clearDefaultRouteNameTestValue);

    await tester.pumpWidget(const JannetApp());
    for (var i = 0; i < 10; i++) {
      await tester.pump(const Duration(milliseconds: 200));
    }
    expect(tester.widget<InvitationScreen>(find.byType(InvitationScreen)).code, code);
    expect(find.text('Open NagrikConnect'), findsOneWidget); // no server here, so the page offers the way out
    PlatformStatusService.instance.stop();
  });

  testWidgets('the admin picks a role and a number and gets a link', (tester) async {
    (String, String)? sent;
    var reloads = 0;
    await show(
      tester,
      StaffInviteForm(
        onInvite: (mobile, role) async {
          sent = (mobile, role);
          return const StaffInvitation(
            invitationId: 'i', role: SocietyRole.worker, mobileLast4: '3210', link: 'https://web.example/#/join/$code',
          );
        },
        onInvited: () => reloads++,
      ),
    );
    await tester.tap(find.text('Create invitation link'));
    await tester.pump();
    expect(find.text('Enter a 10-digit mobile number'), findsOneWidget);
    expect(sent, isNull);

    await tester.tap(find.text('Worker'));
    await tester.enterText(find.byType(TextField), '9876543210');
    await tester.tap(find.text('Create invitation link'));
    await tester.pump();
    await tester.pump();
    expect(sent, ('9876543210', SocietyRole.worker));
    expect(reloads, 1);
    expect(find.text('Link ready for ******3210'), findsOneWidget);
    expect(find.text('https://web.example/#/join/$code'), findsOneWidget);
    expect(find.text('Copy link'), findsOneWidget);
  });

  testWidgets('an invited person registers only with the invited number', (tester) async {
    final sent = <String>[];
    await show(
      tester,
      InvitationForm(
        info: const InvitationInfo(societyName: 'Demo Greens', role: SocietyRole.guard, mobileLast4: '3210'),
        onRegister: (name, mobile, email, password) async {
          sent.addAll([name, mobile, email]);
          throw ApiException(status: 409, error: 'CONFLICT', message: 'Already registered');
        },
        onSignIn: () async {},
      ),
    );
    final fields = find.byType(TextFormField);
    await tester.enterText(fields.at(0), 'Suresh Kumar');
    await tester.enterText(fields.at(1), '9999999999');
    await tester.enterText(fields.at(2), 'suresh@example.com');
    await tester.enterText(fields.at(3), 'Str0ng!pass');
    await tester.tap(find.text('Join the society'));
    await tester.pump();
    expect(find.text('Enter your mobile number ending in 3210'), findsOneWidget);
    expect(sent, isEmpty);

    await tester.enterText(fields.at(1), '9876543210');
    await tester.tap(find.text('Join the society'));
    await tester.pump();
    await tester.pump();
    expect(sent, ['Suresh Kumar', '9876543210', 'suresh@example.com']);
    expect(find.text('Already registered'), findsOneWidget);
    expect(find.text('I already have an account'), findsOneWidget);
  });
}
