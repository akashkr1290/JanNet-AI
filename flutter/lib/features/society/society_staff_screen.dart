import 'package:flutter/material.dart' hide Text;
import 'package:flutter/services.dart';

import '../../core/api/api_exception.dart';
import '../../core/l10n/tr_text.dart';
import '../../core/mobile_number.dart';
import '../../core/theme/jan_tokens.dart';
import '../../core/widgets/error_text.dart';
import '../../core/widgets/jan_states.dart';
import '../../core/widgets/jan_surfaces.dart';
import 'gate/gate_widgets.dart';
import 'invitation_api.dart';
import 'society_api.dart';

/// JanNet Society, Society Admin: invite guards, workers and maintenance staff
/// with a link, see who joined and who did not yet, and remove staff.
class SocietyStaffScreen extends StatefulWidget {
  const SocietyStaffScreen({super.key});

  @override
  State<SocietyStaffScreen> createState() => _SocietyStaffScreenState();
}

class _SocietyStaffScreenState extends State<SocietyStaffScreen> {
  late Future<(List<MemberInfo>, List<StaffInvitation>)> _future = _load();
  String? _error;

  Future<(List<MemberInfo>, List<StaffInvitation>)> _load() async {
    final members = await SocietyApi.instance.members('APPROVED');
    final invited = await InvitationApi.instance.open();
    return ([for (final m in members) if (SocietyRole.staff.contains(m.role)) m], invited);
  }

  void _reload() => setState(() {
        _future = _load();
      });

  Future<void> _run(Future<void> Function() action, String done) async {
    setState(() => _error = null);
    try {
      await action();
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(done)));
      _reload();
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    }
  }

  Future<void> _confirm({
    required String title,
    required String message,
    required String action,
    required Future<void> Function() run,
    required String done,
  }) async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(title),
        content: Text(message),
        actions: [
          TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Back')),
          FilledButton(
            style: FilledButton.styleFrom(backgroundColor: JanColors.error),
            onPressed: () => Navigator.of(context).pop(true),
            child: Text(action),
          ),
        ],
      ),
    );
    if (ok == true && mounted) await _run(run, done);
  }

  Future<void> _addDirectly() async {
    final added = await showDialog<bool>(context: context, builder: (_) => const AddStaffDialog());
    if (added != true || !mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Staff added')));
    _reload();
  }

  Widget _row({required String title, required String subtitle, required String state, required bool active,
      required String action, required VoidCallback onAction}) {
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.xs),
      child: JanCard(
        child: Row(
          children: [
            Icon(active ? Icons.badge_outlined : Icons.schedule_send_outlined,
                color: active ? JanColors.teal : JanColors.amberDark),
            const SizedBox(width: JanSpace.sm),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(title, style: const TextStyle(fontWeight: FontWeight.w700)),
                  Text(subtitle, style: TextStyle(color: JanColors.muted)),
                  Text(state,
                      style: TextStyle(
                          color: active ? JanColors.teal : JanColors.amberDark, fontWeight: FontWeight.w700)),
                ],
              ),
            ),
            TextButton(onPressed: onAction, child: Text(action, style: TextStyle(color: JanColors.error))),
          ],
        ),
      ),
    );
  }

  Widget _member(MemberInfo m) => _row(
        title: m.fullName,
        subtitle: [trs(SocietyRole.label(m.role)), if (m.mobileLast4 != null) '******${m.mobileLast4}'].join(' | '),
        state: 'Active',
        active: true,
        action: 'Remove',
        onAction: () => _confirm(
          title: 'Remove member?',
          message: trs('{0} will lose access to this society.').replaceAll('{0}', m.fullName),
          action: 'Remove',
          run: () => SocietyApi.instance.remove(m.membershipId),
          done: 'Member removed',
        ),
      );

  Widget _invited(StaffInvitation i) => _row(
        title: '******${i.mobileLast4}',
        subtitle: SocietyRole.label(i.role),
        state: trs('Invited, {0} hours left').replaceAll('{0}', '${i.hoursLeft(DateTime.now())}'),
        active: false,
        action: 'Cancel',
        onAction: () => _confirm(
          title: 'Cancel this invitation?',
          message: 'The link stops working at once.',
          action: 'Cancel invitation',
          run: () => InvitationApi.instance.cancel(i.invitationId),
          done: 'Invitation cancelled',
        ),
      );

  @override
  Widget build(BuildContext context) {
    return JanPage(
      title: 'Manage Facility Staff',
      maxWidth: 820,
      body: ListView(
        padding: const EdgeInsets.all(JanSpace.md),
        children: [
          StaffInviteForm(onInvite: InvitationApi.instance.invite, onInvited: _reload),
          if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
          FutureBuilder<(List<MemberInfo>, List<StaffInvitation>)>(
            future: _future,
            builder: (context, snapshot) {
              if (snapshot.connectionState != ConnectionState.done) {
                return const Padding(padding: EdgeInsets.all(JanSpace.xl), child: JanLoadingView());
              }
              if (snapshot.hasError) {
                return JanErrorState(message: snapshot.error.toString(), onRetry: _reload);
              }
              final (staff, invited) = snapshot.data!;
              return Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  JanSectionHeader(title: trs('Staff ({0})').replaceAll('{0}', '${staff.length + invited.length}')),
                  if (staff.isEmpty && invited.isEmpty)
                    Text('No staff yet. Create an invitation link above.', style: TextStyle(color: JanColors.muted)),
                  for (final i in invited) _invited(i),
                  for (final m in staff) _member(m),
                ],
              );
            },
          ),
          const SizedBox(height: JanSpace.sm),
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton.icon(
              onPressed: _addDirectly,
              icon: const Icon(Icons.person_add_alt_rounded),
              label: const Text('Add someone who already has an account'),
            ),
          ),
        ],
      ),
    );
  }
}

/// Role and mobile number in, one-time link out.
class StaffInviteForm extends StatefulWidget {
  final Future<StaffInvitation> Function(String mobileNumber, String role) onInvite;
  final VoidCallback onInvited;
  const StaffInviteForm({super.key, required this.onInvite, required this.onInvited});

  @override
  State<StaffInviteForm> createState() => _StaffInviteFormState();
}

class _StaffInviteFormState extends State<StaffInviteForm> {
  final _mobile = TextEditingController();
  String _role = SocietyRole.guard;
  bool _saving = false;
  String? _error;
  StaffInvitation? _made;
  String _madeFor = '';

  @override
  void dispose() {
    _mobile.dispose();
    super.dispose();
  }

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
      final made = await widget.onInvite(mobile, _role);
      if (!mounted) return;
      setState(() {
        _made = made;
        _madeFor = mobile;
        _mobile.clear();
      });
      widget.onInvited();
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  Future<void> _copy(StaffInvitation made) async {
    await Clipboard.setData(ClipboardData(text: made.link ?? ''));
    if (mounted) ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Link copied')));
  }

  Future<void> _whatsApp(StaffInvitation made) async {
    final text = Uri.encodeComponent(made.shareText ?? made.link ?? '');
    if (!await openExternal(Uri.parse('https://wa.me/91$_madeFor?text=$text'))) await _copy(made);
  }

  Widget _link(StaffInvitation made) => Padding(
        padding: const EdgeInsets.only(top: JanSpace.md),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(trs('Link ready for {0}').replaceAll('{0}', '******${made.mobileLast4}'),
                style: TextStyle(color: JanColors.teal, fontWeight: FontWeight.w800)),
            const SizedBox(height: JanSpace.xs),
            SelectableText(made.link ?? '', style: const TextStyle(fontWeight: FontWeight.w600)),
            const SizedBox(height: JanSpace.sm),
            Wrap(
              spacing: JanSpace.xs,
              runSpacing: JanSpace.xs,
              children: [
                FilledButton.icon(
                  onPressed: () => _whatsApp(made),
                  icon: const Icon(Icons.chat_outlined),
                  label: const Text('WhatsApp'),
                ),
                OutlinedButton.icon(
                  onPressed: () => _copy(made),
                  icon: const Icon(Icons.copy_rounded),
                  label: const Text('Copy link'),
                ),
              ],
            ),
            const SizedBox(height: JanSpace.xs),
            Text('Send it now: the link is shown only once. If it gets lost, create a new one.',
                style: TextStyle(color: JanColors.muted)),
          ],
        ),
      );

  @override
  Widget build(BuildContext context) {
    final made = _made;
    return JanCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('Invite staff', style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: JanSpace.sm),
          Wrap(
            spacing: JanSpace.xs,
            runSpacing: JanSpace.xs,
            children: [
              for (final r in const [SocietyRole.guard, SocietyRole.worker, SocietyRole.maintenance])
                ChoiceChip(
                  label: Text(SocietyRole.label(r)),
                  selected: _role == r,
                  onSelected: (_) => setState(() => _role = r),
                ),
            ],
          ),
          const SizedBox(height: JanSpace.sm),
          TextField(
            controller: _mobile,
            keyboardType: TextInputType.phone,
            inputFormatters: mobileNumberInput,
            maxLength: MobileNumberFormatter.maxDigits,
            decoration: InputDecoration(labelText: trs('Mobile number'), prefixText: '+91 '),
          ),
          Text('The link works once, only for this mobile number, for 48 hours.',
              style: TextStyle(color: JanColors.muted)),
          const SizedBox(height: JanSpace.sm),
          FilledButton.icon(
            onPressed: _saving ? null : _create,
            icon: const Icon(Icons.link_rounded),
            label: Text(_saving ? 'Saving...' : 'Create invitation link'),
          ),
          if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
          if (made != null) _link(made),
        ],
      ),
    );
  }
}

/// Adds a person who already has an account at once, without a link. The only way
/// to make another Society Admin.
class AddStaffDialog extends StatefulWidget {
  const AddStaffDialog({super.key});

  @override
  State<AddStaffDialog> createState() => _AddStaffDialogState();
}

class _AddStaffDialogState extends State<AddStaffDialog> {
  final _mobile = TextEditingController();
  String _role = SocietyRole.guard;
  bool _saving = false;
  String? _error;

  @override
  void dispose() {
    _mobile.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    final mobile = _mobile.text.trim();
    if (!RegExp(r'^[6-9]\d{9}$').hasMatch(mobile)) {
      setState(() => _error = trs('Enter a 10-digit mobile number'));
      return;
    }
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      await SocietyApi.instance.addStaff(mobile, _role);
      if (mounted) Navigator.of(context).pop(true);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: const Text('Add staff'),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('The person must already have a NagrikConnect account with this mobile number.',
              style: TextStyle(color: JanColors.muted)),
          const SizedBox(height: JanSpace.sm),
          TextField(
            controller: _mobile,
            autofocus: true,
            keyboardType: TextInputType.phone,
            inputFormatters: mobileNumberInput,
            decoration: InputDecoration(labelText: trs('Mobile number'), prefixText: '+91 '),
          ),
          const SizedBox(height: JanSpace.sm),
          DropdownButtonFormField<String>(
            initialValue: _role,
            decoration: InputDecoration(labelText: trs('Role')),
            items: [
              for (final r in const [SocietyRole.guard, SocietyRole.worker, SocietyRole.maintenance, SocietyRole.admin])
                DropdownMenuItem(value: r, child: Text(SocietyRole.label(r))),
            ],
            onChanged: (v) => setState(() => _role = v ?? SocietyRole.guard),
          ),
          if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
        ],
      ),
      actions: [
        TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Cancel')),
        FilledButton(onPressed: _saving ? null : _save, child: Text(_saving ? 'Saving...' : 'Add')),
      ],
    );
  }
}
