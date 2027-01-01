import 'package:flutter/material.dart' hide Text;

import '../../core/api/api_exception.dart';
import '../../core/l10n/tr_text.dart';
import '../auth/auth_navigation.dart';
import '../civic_access/civic_access.dart';
import 'mode_picker_screen.dart';
import 'society_api.dart';
import 'society_home_screen.dart';

/// The two sides of the app a person can use with one account.
enum HomeMode {
  /// Public problems, reported to the government.
  civic,

  /// My housing society.
  society,
}

/// Civic / Society switch at the top of both homes. Society opens the society
/// used last (or the only one); with several, or none yet, it opens the list
/// where one can be chosen or joined, and Back returns here. Civic shows
/// "Coming soon" while it is closed (civic_access).
class HomeModeSwitch extends StatefulWidget {
  final HomeMode current;
  const HomeModeSwitch({super.key, required this.current});

  @override
  State<HomeModeSwitch> createState() => _HomeModeSwitchState();
}

class _HomeModeSwitchState extends State<HomeModeSwitch> {
  bool _busy = false;

  Future<void> _select(HomeMode mode) async {
    if (_busy || mode == widget.current) return;
    final navigator = Navigator.of(context);
    final messenger = ScaffoldMessenger.of(context);
    setState(() => _busy = true);
    try {
      if (mode == HomeMode.civic) {
        await openCivic(navigator);
        return;
      }
      await openSociety(navigator, fromCivic: true);
    } on ApiException catch (e) {
      messenger.showSnackBar(SnackBar(content: Text(e.message)));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return SegmentedButton<HomeMode>(
      showSelectedIcon: false,
      expandedInsets: EdgeInsets.zero,
      segments: const [
        ButtonSegment(
            value: HomeMode.civic,
            icon: Icon(Icons.account_balance_outlined),
            label: Text('Civic', maxLines: 1, overflow: TextOverflow.ellipsis)),
        ButtonSegment(
            value: HomeMode.society,
            icon: Icon(Icons.apartment_outlined),
            label: Text('Society', maxLines: 1, overflow: TextOverflow.ellipsis)),
      ],
      selected: {widget.current},
      onSelectionChanged: _busy ? null : (s) => _select(s.first),
    );
  }
}

/// Opens my society, or the list to choose or join one. Throws [ApiException]
/// when the server cannot be reached.
/// [fromCivic]: Civic locks again, unless it is open for everyone.
Future<void> openSociety(NavigatorState navigator, {bool fromCivic = false}) async {
  final entered = await enterMySociety();
  if (!navigator.mounted) return;
  if (fromCivic) {
    final back = await CivicAccess.instance.forEveryone();
    await CivicAccess.instance.leave();
    if (!navigator.mounted) return;
    if (!entered && !back) {
      // No way back to Civic without the passcode.
      openAsOnlyPage(navigator, const ModePickerScreen());
      return;
    }
  }
  if (entered) {
    openAsOnlyPage(navigator, const SocietyHomeScreen());
  } else {
    navigator.push(MaterialPageRoute(builder: (_) => const ModePickerScreen()));
  }
}

/// Enters the society used last on this device, or my only one. False when the
/// person has to choose or join one first. Throws [ApiException] when the
/// server cannot be reached.
Future<bool> enterMySociety() async {
  final last = await SocietySession.instance.lastSocietyId;
  if (last != null) {
    try {
      await SocietyApi.instance.enter(last);
      return true;
    } on ApiException catch (e) {
      // No longer a member, or the society is closed: look at the list instead.
      if (e.status != 403 && e.status != 404 && e.status != 409) rethrow;
    }
  }
  final mine = EnterableSociety.fromMemberships(await SocietyApi.instance.mine());
  if (mine.length != 1) return false;
  await SocietyApi.instance.enter(mine.first.societyId);
  return true;
}
