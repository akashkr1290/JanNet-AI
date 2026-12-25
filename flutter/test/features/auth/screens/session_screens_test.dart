import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/core/auth/session_events.dart';
import 'package:jannet_ai/core/platform_status.dart';
import 'package:jannet_ai/features/auth/screens/device_conflict_screen.dart';
import 'package:jannet_ai/features/auth/screens/session_ended_screen.dart';

/// One account, one device: the question at sign-in and the message on the
/// device that was signed out.
void main() {
  // The sign-in layout's status banner starts a 5-minute poll; it must stop
  // inside the test, because a timer still running at its end fails it.
  void stopStatusPoll() => PlatformStatusService.instance.stop();

  test('the question reads the device and time from the server', () {
    final screen = DeviceConflictScreen.fromDetails(const ['Chrome on Windows', '2026-12-25T11:10:00Z']);
    expect(screen.device, 'Chrome on Windows');
    expect(screen.lastUsed!.toUtc(), DateTime.utc(2026, 12, 25, 11, 10));
    expect(DeviceConflictScreen.fromDetails(const []).device, 'Another device');
  });

  testWidgets('continuing answers true and cancelling answers false', (tester) async {
    tester.view.physicalSize = const Size(900, 2400);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    final answers = <bool?>[];
    await tester.pumpWidget(MaterialApp(
      home: Builder(
        builder: (context) => TextButton(
          onPressed: () async => answers.add(await Navigator.of(context).push<bool>(
              MaterialPageRoute(builder: (_) => const DeviceConflictScreen(device: 'Phone app')))),
          child: const Text('open'),
        ),
      ),
    ));
    for (final button in ['Continue on this device', 'Cancel']) {
      await tester.tap(find.text('open'));
      await tester.pump();
      await tester.pump(const Duration(seconds: 1));
      expect(find.text('Phone app'), findsOneWidget);
      await tester.tap(find.text(button));
      await tester.pump();
      await tester.pump(const Duration(seconds: 1));
    }
    expect(answers, [true, false]);
    stopStatusPoll();
  });

  for (final (reason, title) in [
    (SessionEnd.openedElsewhere, 'You are signed out on this device'),
    (SessionEnd.expired, 'Please sign in again'),
  ]) {
    testWidgets('the signed-out device is told why: $reason', (tester) async {
      await tester.pumpWidget(MaterialApp(home: SessionEndedScreen(reason: reason)));
      expect(find.text(title), findsOneWidget);
      expect(find.text('Sign in on this device'), findsOneWidget);
      stopStatusPoll();
    });
  }
}
