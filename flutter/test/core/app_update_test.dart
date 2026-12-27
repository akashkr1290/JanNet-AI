import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/core/update/app_update.dart';
import 'package:jannet_ai/core/update/update_banner.dart';

void main() {
  const latest = '{"build":12,"version":"0.11.0-pilot","files":{'
      '"arm64-v8a":{"name":"app-12-arm64-v8a.apk","sha256":"ab","size":100},'
      '"armeabi-v7a":{"name":"app-12-armeabi-v7a.apk","sha256":"cd","size":90}}}';

  test('only a newer build is an update, and never for a local build', () {
    final update = AppUpdate.newerThan(11, latest)!;
    expect(update.version, '0.11.0-pilot');
    expect(update.files['arm64-v8a']!.url, endsWith('/api/v1/public/app/app-12-arm64-v8a.apk'));
    expect(update.files['armeabi-v7a']!.sha256, 'cd');
    expect(AppUpdate.newerThan(12, latest), isNull);
    expect(AppUpdate.newerThan(13, latest), isNull);
    expect(AppUpdate.newerThan(0, latest), isNull);
  });

  testWidgets('nothing is shown without an update', (tester) async {
    await tester.pumpWidget(MaterialApp(home: UpdateBanner(check: () async => null)));
    await tester.pump();
    expect(find.text('Update'), findsNothing);
  });

  testWidgets('one tap updates; a permission or an error is explained and can be tried again', (tester) async {
    final answers = <Future<String> Function()>[
      () async => 'PERMISSION',
      () async => throw PlatformException(code: 'FAILED'),
      () async => 'STARTED',
    ];
    await tester.pumpWidget(MaterialApp(
      home: Scaffold(
        body: UpdateBanner(
          check: () async => AppUpdate.newerThan(11, latest),
          install: (_, onProgress) => answers.removeAt(0)(),
        ),
      ),
    ));
    await tester.pump();
    expect(find.text('Version 0.11.0-pilot'), findsOneWidget);
    for (final message in [
      'Allow NagrikConnect to install its update, come back here and press Update again.',
      'The update did not work. Check your internet and try again.',
      'Android installs the update. Open NagrikConnect again after that.',
    ]) {
      await tester.tap(find.text('Update'));
      await tester.pump();
      await tester.pump();
      expect(find.text(message), findsOneWidget);
    }
  });
}
