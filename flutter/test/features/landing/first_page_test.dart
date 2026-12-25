import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/core/l10n/languages.dart';
import 'package:jannet_ai/core/l10n/translator.dart';
import 'package:jannet_ai/features/landing/first_page.dart';

/// The website's 3D first page is plain HTML (web/first_page/), so these tests
/// read the file. The app translates its texts and answers its messages.
void main() {
  final html = File('web/first_page/index.html').readAsStringSync();
  final script = File('web/first_page/first_page.js').readAsStringSync();
  final body = html
      .substring(html.indexOf('<body>'))
      .replaceAll(RegExp(r'<script[^>]*>[^<]*</script>'), '')
      .replaceAll(RegExp(r'translate="no">Nagrik<span[^>]*>Connect'), '>');

  test('every text of the page is translated in every language', () {
    final texts = {
      for (final m in RegExp('>([^<>]+)<').allMatches(body)) m.group(1)!.trim(),
      for (final m in RegExp('aria-label="([^"]+)"').allMatches(body)) m.group(1)!,
    }.where((t) => t.contains(RegExp('[a-zA-Z]')));
    expect(texts.length, greaterThan(60));
    for (final language in JanLanguage.all.where((l) => l.code != 'EN')) {
      for (final text in texts.where((t) => t != 'SOS')) {
        expect(Translator.translateTo(text, language.code), isNot(text), reason: '${language.code}: $text');
      }
    }
  });

  test('every button of the page is answered by the app', () {
    final app = File('lib/features/landing/first_page_web.dart').readAsStringSync();
    final actions = {for (final m in RegExp('data-act="([a-z]+)"').allMatches(body)) m.group(1)!};
    expect(actions, {'civic', 'society', 'signin', 'privacy', 'terms', 'theme'});
    for (final type in {...actions, 'ready', 'no3d', 'language'}) {
      expect(app, contains("case '$type':"));
    }
    expect(script, contains('event.origin !== window.location.origin'));
  });

  test('the page loads nothing from other websites', () {
    expect(RegExp('(src|href)="(https?:)?//').hasMatch(html), isFalse);
  });

  test('phones use the drawn first page', () => expect(firstPageAvailable, isFalse));
}
