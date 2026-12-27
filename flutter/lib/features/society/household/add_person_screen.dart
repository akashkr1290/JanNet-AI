import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/mobile_number.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_widgets.dart';
import '../invitation_api.dart';
import '../invitation_link.dart';
import '../society_api.dart';
import 'household_api.dart';

/// Invite a co-owner, tenant or family member to my flat with a one-time link.
class AddPersonScreen extends StatefulWidget {
  final Home home;
  final Future<StaffInvitation> Function(
      {required String unitId, required String role, required String mobileNumber, DateTime? stayUntil})? onInvite;

  /// Selected first; otherwise family.
  final String? role;
  const AddPersonScreen({super.key, required this.home, this.onInvite, this.role});

  @override
  State<AddPersonScreen> createState() => _AddPersonScreenState();
}

class _AddPersonScreenState extends State<AddPersonScreen> {
  final _mobile = TextEditingController();
  late String _role = widget.role ??
      (widget.home.mayInvite.contains(SocietyRole.family) ? SocietyRole.family : widget.home.mayInvite.first);
  bool _hasEnd = true;
  DateTime _until = DateTime(todayDate().year, todayDate().month + 11, todayDate().day);
  bool _saving = false;
  String? _error;
  StaffInvitation? _made;
  String _madeFor = '';

  @override
  void dispose() {
    _mobile.dispose();
    super.dispose();
  }

  static String _explain(String role) => switch (role) {
        SocietyRole.coOwner => 'Same rights as you. The Society Admin confirms a co-owner before they get in.',
        SocietyRole.tenant =>
          'The tenant decides about visitors, entry codes, daily help and vehicles from then on. You can see the activity.',
        _ => 'Can answer the gate, make entry codes and add daily help. Paying bills is off until you allow it.',
      };

  Future<void> _create() async {
    final mobile = _mobile.text.trim();
    if (!RegExp(r'^[6-9]\d{9}$').hasMatch(mobile)) {
      setState(() => _error = 'Enter a 10-digit mobile number');
      return;
    }
    setState(() {
      _saving = true;
      _error = null;
      _made = null;
    });
    try {
      final made = await (widget.onInvite ?? HouseholdApi.instance.invite)(
        unitId: widget.home.unitId,
        role: _role,
        mobileNumber: mobile,
        stayUntil: _role == SocietyRole.tenant && _hasEnd ? _until : null,
      );
      if (!mounted) return;
      setState(() {
        _made = made;
        _madeFor = mobile;
        _mobile.clear();
      });
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final made = _made;
    final today = todayDate();
    return JanPage(
      title: 'Add a person',
      maxWidth: 640,
      body: ListView(
        padding: const EdgeInsets.all(JanSpace.md),
        children: [
          JanCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Text(widget.home.unitLabel, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800)),
                const SizedBox(height: JanSpace.sm),
                Wrap(
                  spacing: JanSpace.xs,
                  runSpacing: JanSpace.xs,
                  children: [
                    for (final r in widget.home.mayInvite)
                      ChoiceChip(
                        label: Text(SocietyRole.label(r)),
                        selected: _role == r,
                        onSelected: (_) => setState(() => _role = r),
                      ),
                  ],
                ),
                const SizedBox(height: JanSpace.xs),
                Text(_explain(_role), style: TextStyle(color: JanColors.muted)),
                const SizedBox(height: JanSpace.sm),
                TextField(
                  controller: _mobile,
                  keyboardType: TextInputType.phone,
                  inputFormatters: mobileNumberInput,
                  decoration: InputDecoration(labelText: trs('Mobile number'), prefixText: '+91  '),
                ),
                if (_role == SocietyRole.tenant) ...[
                  SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    value: _hasEnd,
                    onChanged: (on) => setState(() => _hasEnd = on),
                    title: const Text('The rent agreement has an end date'),
                    subtitle: const Text('Access for the tenant and their family ends after this day.'),
                  ),
                  if (_hasEnd)
                    DayField(
                      label: 'Last day',
                      value: _until,
                      first: today,
                      last: DateTime(today.year + 10, today.month, today.day),
                      onChanged: (d) => setState(() => _until = d),
                    ),
                ],
                if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
                const SizedBox(height: JanSpace.md),
                FilledButton.icon(
                  onPressed: _saving ? null : _create,
                  icon: const Icon(Icons.link_rounded),
                  label: Text(_saving ? 'Creating...' : 'Create invitation link'),
                ),
                if (made != null) InvitationLink(invitation: made, mobileNumber: _madeFor),
              ],
            ),
          ),
          const SizedBox(height: JanSpace.sm),
          Text('The link works once, for 48 hours, and only for this mobile number.',
              style: TextStyle(color: JanColors.muted)),
        ],
      ),
    );
  }
}
