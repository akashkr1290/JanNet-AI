import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_api.dart';
import '../billing/billing_widgets.dart';
import '../society_api.dart';
import 'household_api.dart';

/// A tenant or family member of my flat: what they may do, until when the
/// tenant stays, and removing them.
class PersonScreen extends StatefulWidget {
  final Home home;
  final HomePerson person;
  const PersonScreen({super.key, required this.home, required this.person});

  @override
  State<PersonScreen> createState() => _PersonScreenState();
}

class _PersonScreenState extends State<PersonScreen> {
  late HomeRights _rights = widget.person.rights ?? const HomeRights();
  late DateTime? _until = widget.person.stayUntil;
  bool _busy = false;
  String? _error;

  bool get _tenant => widget.person.role == SocietyRole.tenant;

  /// Returns false when the server refused; the message is shown.
  Future<bool> _run(Future<void> Function() action) async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await action();
      return true;
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
      return false;
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _setRights(HomeRights rights) async {
    final before = _rights;
    setState(() => _rights = rights);
    final saved = await _run(() => HouseholdApi.instance.setRights(widget.person.membershipId, rights));
    if (!saved && mounted) setState(() => _rights = before);
  }

  Future<void> _setStay(DateTime? until) async {
    if (await _run(() => HouseholdApi.instance.setStay(widget.person.membershipId, until)) && mounted) {
      setState(() => _until = until);
    }
  }

  Future<void> _remove() async {
    final navigator = Navigator.of(context);
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(trs('Remove {0} from {1}?')
            .replaceAll('{0}', widget.person.fullName)
            .replaceAll('{1}', widget.home.unitLabel)),
        content: Text(_tenant
            ? 'The tenant and their family lose access at once. Their entry codes, vehicles and daily help are removed, and the gate asks you again.'
            : 'They lose access to this flat at once and their entry codes stop working.'),
        actions: [
          TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Keep')),
          FilledButton(
            style: FilledButton.styleFrom(backgroundColor: JanColors.error),
            onPressed: () => Navigator.of(context).pop(true),
            child: const Text('Remove'),
          ),
        ],
      ),
    );
    if (ok != true || !mounted) return;
    if (await _run(() => SocietyApi.instance.remove(widget.person.membershipId)) && navigator.mounted) navigator.pop();
  }

  Widget _switch(String title, String subtitle, bool value, HomeRights Function(bool on) change) => SwitchListTile(
        contentPadding: EdgeInsets.zero,
        value: value,
        onChanged: _busy ? null : (on) => _setRights(change(on)),
        title: Text(title, style: const TextStyle(fontWeight: FontWeight.w700)),
        subtitle: Text(subtitle),
      );

  @override
  Widget build(BuildContext context) {
    final p = widget.person;
    final today = todayDate();
    final until = _until;
    return JanPage(
      title: SocietyRole.label(p.role),
      maxWidth: 640,
      body: ListView(
        padding: const EdgeInsets.all(JanSpace.md),
        children: [
          JanCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(p.fullName, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800)),
                Text([widget.home.unitLabel, if (p.mobileLast4 != null) '******${p.mobileLast4}'].join('  |  '),
                    style: TextStyle(color: JanColors.muted)),
              ],
            ),
          ),
          if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
          const JanSectionHeader(title: 'What this person may do'),
          JanCard(
            child: Column(
              children: [
                if (!_tenant) ...[
                  _switch('Let visitors in', 'Gets the gate request like you', _rights.admit,
                      (on) => _rights.copyWith(admit: on)),
                  _switch('Make entry codes', 'For guests, cabs and deliveries', _rights.makeCodes,
                      (on) => _rights.copyWith(makeCodes: on)),
                  _switch('Add daily help and vehicles', 'Also gate passes', _rights.manageHelp,
                      (on) => _rights.copyWith(manageHelp: on)),
                ],
                _switch('Pay bills', 'Seeing the bills is always on', _rights.pay, (on) => _rights.copyWith(pay: on)),
              ],
            ),
          ),
          const SizedBox(height: JanSpace.xs),
          Text(
              _tenant
                  ? 'Visitors, daily help, vehicles, helpdesk and SOS are always on for a tenant.'
                  : 'Helpdesk, community board and SOS are always on.',
              style: TextStyle(color: JanColors.muted)),
          if (_tenant) ...[
            const JanSectionHeader(title: 'Rent agreement'),
            JanCard(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  Text(until == null ? trs('No end date') : trs('Until {0}').replaceAll('{0}', dayLabel(until)),
                      style: const TextStyle(fontWeight: FontWeight.w700)),
                  Text('Access for the tenant and their family ends after this day.',
                      style: TextStyle(color: JanColors.muted)),
                  const SizedBox(height: JanSpace.sm),
                  DayField(
                    label: 'Last day',
                    value: until != null && !until.isBefore(today)
                        ? until
                        : DateTime(today.year, today.month + 11, today.day),
                    first: today,
                    last: DateTime(today.year + 10, today.month, today.day),
                    onChanged: (d) => _setStay(d),
                  ),
                  if (until != null)
                    Align(
                      alignment: Alignment.centerLeft,
                      child: TextButton(
                          onPressed: _busy ? null : () => _setStay(null), child: const Text('Remove the end date')),
                    ),
                ],
              ),
            ),
          ],
          const SizedBox(height: JanSpace.lg),
          OutlinedButton.icon(
            style: OutlinedButton.styleFrom(foregroundColor: JanColors.error),
            onPressed: _busy ? null : _remove,
            icon: const Icon(Icons.person_remove_outlined),
            label: const Text('Remove from my flat'),
          ),
        ],
      ),
    );
  }
}
