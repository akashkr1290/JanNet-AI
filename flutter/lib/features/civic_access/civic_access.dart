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
/// Before that the passcode opens it for one account, for 12 hours.
class CivicAccess {
  CivicAccess._();
  static final CivicAccess instance = CivicAccess._();

  static const _key = 'jannet_civic_open_until';
  static const _everyoneKey = 'jannet_civic_everyone';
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
  Future<void> lock() async => _keep(await ApiClient.instance.delete(_path));

  /// Asks the server; replaced in tests.
  @visibleForTesting
  Future<dynamic> Function() fetch = () => ApiClient.instance.get(_path);

  Future<bool> _ask() async => _keep(await fetch());

  /// Throws an ApiException with the server's text for a wrong passcode.
  Future<void> unlock(String passcode) async =>
      _keep(await ApiClient.instance.post(_path, body: {'passcode': passcode}));

  Future<bool> _keep(dynamic json) async {
    final open = (json as Map<String, dynamic>)['open'] == true;
    await _storage.write(
        key: _key, value: open ? '${DateTime.now().add(const Duration(hours: 12)).millisecondsSinceEpoch}' : '0');
    await _storage.write(key: _everyoneKey, value: '${json['everyone'] == true}');
    return open;
  }

  /// On sign-out: the next person on this device starts closed.
  Future<void> forget() async {
    await _storage.delete(key: _key);
    await _storage.delete(key: _everyoneKey);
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
