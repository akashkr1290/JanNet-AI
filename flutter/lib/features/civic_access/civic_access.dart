import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import '../../core/api/api_client.dart';
import '../auth/auth_navigation.dart';
import '../complaints/screens/complaint_home_screen.dart';
import '../society/society_api.dart';
import 'coming_soon_screen.dart';

/// May this person open the Civic side (public problems)? It shows "Coming
/// soon" until an administrator opens it for everyone (Setup, Civic side).
/// Before that the passcode opens it for one account.
class CivicAccess {
  CivicAccess._();
  static final CivicAccess instance = CivicAccess._();

  static const _key = 'jannet_civic_open';
  static const _path = '/users/me/civic-access';
  final _storage = const FlutterSecureStorage();

  /// The answer kept on this device is used first, so the Civic side also
  /// opens without internet; the server's answer then counts from the next time.
  Future<bool> isOpen() async {
    try {
      if (await _storage.read(key: _key) == 'true') {
        _ask().ignore();
        return true;
      }
      return await _ask();
    } catch (_) {
      return false;
    }
  }

  Future<bool> _ask() async => _keep(await ApiClient.instance.get(_path));

  /// Throws an ApiException with the server's text for a wrong passcode.
  Future<void> unlock(String passcode) async =>
      _keep(await ApiClient.instance.post(_path, body: {'passcode': passcode}));

  Future<bool> _keep(dynamic json) async {
    final open = (json as Map<String, dynamic>)['open'] == true;
    await _storage.write(key: _key, value: '$open');
    return open;
  }

  /// On sign-out: the next person on this device starts closed.
  Future<void> forget() => _storage.delete(key: _key);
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
