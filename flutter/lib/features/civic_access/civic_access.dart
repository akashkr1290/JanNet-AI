import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import '../../core/api/api_client.dart';
import '../../core/api/api_exception.dart';
import '../auth/auth_navigation.dart';
import '../complaints/screens/complaint_home_screen.dart';
import '../society/society_api.dart';
import 'coming_soon_screen.dart';

/// May this person open the Civic side (public problems)? It shows "Coming
/// soon" until an administrator opens it for everyone (Setup, Civic side).
/// Before that the passcode opens it for one account, until the person goes
/// to the Society side or leaves the app, and for 12 hours at most.
class CivicAccess {
  CivicAccess._();
  static final CivicAccess instance = CivicAccess._();

  static const _key = 'jannet_civic_open_until';
  static const _everyoneKey = 'jannet_civic_everyone';
  /// The person went to the other side: closed here, also when the server could
  /// not be told yet.
  static const _leftKey = 'jannet_civic_left';
  static const _path = '/users/me/civic-access';
  final _storage = const FlutterSecureStorage();

  /// The server decides. Only without internet the last answer kept on this
  /// device counts, for at most 12 hours, as long as the passcode does.
  Future<bool> isOpen() async {
    try {
      return await _ask().timeout(const Duration(seconds: 6));
    } on ApiException catch (e) {
      if (e.status > 0) return false; // the server said no
      return _kept();
    } catch (_) {
      return _kept();
    }
  }

  Future<bool> _kept() async {
    try {
      final until = int.tryParse(await _storage.read(key: _key) ?? '') ?? 0;
      return until > DateTime.now().millisecondsSinceEpoch;
    } catch (_) {
      return false;
    }
  }

  /// Open without a passcode: the app may then start on the Civic side. Known after [isOpen].
  Future<bool> forEveryone() async {
    try {
      return await _storage.read(key: _everyoneKey) == 'true';
    } catch (_) {
      return false;
    }
  }

  /// Closes it again for this account, on every device.
  Future<void> lock() async => _keep(await close());

  /// The person goes to the Society side: the next visit needs the passcode
  /// again. Nothing happens while Civic is open for everyone. Never waits for
  /// the internet and never fails.
  Future<void> leave() async {
    try {
      if (await forEveryone()) return;
      await _storage.write(key: _leftKey, value: 'true');
      await _storage.write(key: _key, value: '0');
    } catch (_) {
      // The server closes it below.
    }
    unawaited(_tellServer());
  }

  Future<void> _tellServer() async {
    try {
      await close();
    } catch (_) {
      // Offline: closed on this device, and told again at the next question.
    }
  }

  Future<bool> _hasLeft() async {
    try {
      return await _storage.read(key: _leftKey) == 'true';
    } catch (_) {
      return false;
    }
  }

  @visibleForTesting
  Future<dynamic> Function() close = () => ApiClient.instance.delete(_path);

  @visibleForTesting
  Future<dynamic> Function(String passcode) open =
      (passcode) => ApiClient.instance.post(_path, body: {'passcode': passcode});

  /// Asks the server; replaced in tests.
  @visibleForTesting
  Future<dynamic> Function() fetch = () => ApiClient.instance.get(_path);

  Future<bool> _ask() async => _keep(await fetch());

  /// Throws an ApiException with the server's text for a wrong passcode.
  Future<void> unlock(String passcode) async {
    final answer = await open(passcode);
    await _storage.delete(key: _leftKey);
    await _keep(answer);
  }

  Future<bool> _keep(dynamic json) async {
    final everyone = (json as Map<String, dynamic>)['everyone'] == true;
    var open = json['open'] == true;
    if (open && !everyone && await _hasLeft()) {
      open = false;
      unawaited(_tellServer());
    }
    await _storage.write(
        key: _key, value: open ? '${DateTime.now().add(const Duration(hours: 12)).millisecondsSinceEpoch}' : '0');
    await _storage.write(key: _everyoneKey, value: '$everyone');
    return open;
  }

  /// On sign-out: the next person on this device starts closed.
  Future<void> forget() async {
    await _storage.delete(key: _key);
    await _storage.delete(key: _everyoneKey);
    await _storage.delete(key: _leftKey);
  }
}

/// Opens the Civic side, or the "Coming soon" page in front of it.
Future<void> openCivic(NavigatorState navigator) async {
  if (!await CivicAccess.instance.isOpen()) {
    if (navigator.mounted) navigator.push(MaterialPageRoute(builder: (_) => const ComingSoonScreen()));
    return;
  }
  await SocietySession.instance.rememberPublic();
  if (navigator.mounted) openAsOnlyPage(navigator, const ComplaintHomeScreen());
}
