import 'dart:async';
import 'dart:convert';
import 'dart:js_interop';

import 'package:flutter/widgets.dart';
import 'package:web/web.dart' as web;

import '../../core/l10n/app_strings.dart';
import '../../core/l10n/language_store.dart';
import '../../core/l10n/languages.dart';
import '../../core/l10n/translator.dart';
import '../../core/theme/jan_tokens.dart';
import '../../core/theme/theme_store.dart';
import 'first_page.dart';

const bool available = true;

Widget build(FirstPageActions actions) => _FirstPageFrame(actions);

/// Shows web/first_page/index.html in a frame and answers its messages. The
/// message format is described at the top of web/first_page/first_page.js.
class _FirstPageFrame extends StatefulWidget {
  final FirstPageActions actions;
  const _FirstPageFrame(this.actions);

  @override
  State<_FirstPageFrame> createState() => _FirstPageFrameState();
}

class _FirstPageFrameState extends State<_FirstPageFrame> {
  web.HTMLIFrameElement? _frame;
  Timer? _patience;

  /// English texts of the page, known once it is ready.
  List<String> _texts = const [];
  String? _sent;

  late final JSFunction _listener = ((web.Event event) => _received(event as web.MessageEvent)).toJS;

  @override
  void initState() {
    super.initState();
    web.window.addEventListener('message', _listener);
    // A page that never answers must not leave the visitor without a first page.
    _patience = Timer(const Duration(seconds: 15), () {
      if (mounted) widget.actions.onUnavailable();
    });
  }

  @override
  void dispose() {
    _patience?.cancel();
    web.window.removeEventListener('message', _listener);
    super.dispose();
  }

  void _created(Object element) {
    final frame = element as web.HTMLIFrameElement;
    frame.style
      ..border = '0'
      ..width = '100%'
      ..height = '100%';
    frame.title = 'NagrikConnect';
    frame.src = 'first_page/index.html?theme=${JanColors.isDark ? 'dark' : 'light'}';
    _frame = frame;
  }

  void _received(web.MessageEvent event) {
    if (!mounted || event.origin != web.window.location.origin) return;
    final data = event.data;
    if (data == null || !data.isA<JSString>()) return;
    final Object? message;
    try {
      message = jsonDecode((data as JSString).toDart);
    } on FormatException {
      return;
    }
    if (message is! Map<String, dynamic>) return;
    final value = message['value'];
    switch (message['type']) {
      case 'ready':
        _patience?.cancel();
        _texts = [for (final text in message['texts'] as List<dynamic>) '$text'];
        _sent = null; // also after the browser loaded the frame again
        _send();
      case 'no3d':
        widget.actions.onUnavailable();
      case 'civic':
        widget.actions.onCivic();
      case 'society':
        widget.actions.onSociety();
      case 'signin':
        widget.actions.onSignIn();
      case 'privacy':
        widget.actions.onPrivacy();
      case 'terms':
        widget.actions.onTerms();
      case 'theme':
        ThemeStore.instance.choose(value == 'dark' ? ThemeChoice.dark : ThemeChoice.light);
      case 'language':
        if (JanLanguage.all.any((l) => l.code == value)) LanguageStore.instance.choose('$value');
    }
  }

  /// Sends the theme, the language and the translated texts when they changed.
  void _send() {
    if (_texts.isEmpty) return;
    final setup = jsonEncode({
      'type': 'setup',
      'signedIn': widget.actions.signedIn,
      'theme': JanColors.isDark ? 'dark' : 'light',
      'language': AppStrings.currentLanguage.value,
      'languages': [
        for (final l in JanLanguage.all) {'code': l.code, 'name': l.nativeName},
      ],
      'texts': {for (final text in _texts) text: Translator.translate(text)},
    });
    if (setup == _sent) return;
    _sent = setup;
    _frame?.contentWindow?.postMessage(setup.toJS, web.window.location.origin.toJS);
  }

  @override
  Widget build(BuildContext context) {
    _send(); // a language or theme change rebuilds every widget
    return HtmlElementView.fromTagName(tagName: 'iframe', onElementCreated: _created);
  }
}
