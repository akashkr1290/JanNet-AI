import 'package:flutter/material.dart' hide Text;

import '../../core/mobile_number.dart';
import '../../core/api/api_exception.dart';
import '../../core/l10n/tr_text.dart';
import '../../core/theme/jan_tokens.dart';
import '../../core/widgets/error_text.dart';
import '../../core/widgets/jan_states.dart';
import '../../core/widgets/jan_surfaces.dart';
import 'proof_widgets.dart';
import 'society_api.dart';

/// JanNet Society: join requests and members.
/// Society Admin: sees every request and member, approves or rejects, removes
/// members and adds staff (maintenance, worker, guard) by mobile number.
/// Owner: sees and decides the tenant and family requests for their own flat.
class SocietyMembersScreen extends StatefulWidget {
  final bool embedded;
  const SocietyMembersScreen({super.key, this.embedded = false});

  @override
  State<SocietyMembersScreen> createState() => _SocietyMembersScreenState();
}

class _SocietyMembersScreenState extends State<SocietyMembersScreen> {
  bool _showRequests = true;
  late Future<List<MemberInfo>> _future;
  final Set<String> _busy = {};
  String? _error;

  bool get _isAdmin => SocietySession.instance.isAdmin;

  @override
  void initState() {
    super.initState();
    _future = _load();
  }

  Future<List<MemberInfo>> _load() => SocietyApi.instance.members(_showRequests ? 'PENDING' : 'APPROVED');

  void _reload() => setState(() => _future = _load());

  Future<void> _act(MemberInfo m, Future<void> Function(String id) action, String done) async {
    setState(() {
      _busy.add(m.membershipId);
      _error = null;
    });
    try {
      await action(m.membershipId);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(done)));
      _reload();
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy.remove(m.membershipId));
    }
  }

  Future<void> _viewProof(MemberInfo m) async {
    setState(() => _error = null);
    try {
      final url = await SocietyApi.instance.proofUrl(m.membershipId);
      if (mounted) await showProof(context, url);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    }
  }

  Future<void> _confirmRemove(MemberInfo m) async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (_) => AlertDialog(
        title: const Text('Remove member?'),
        content: Text('{0} will lose access to this society.'.replaceAll('{0}', m.fullName)),
        actions: [
          TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Cancel')),
          FilledButton(
            style: FilledButton.styleFrom(backgroundColor: JanColors.error),
            onPressed: () => Navigator.of(context).pop(true),
            child: const Text('Remove'),
          ),
        ],
      ),
    );
    if (ok == true) await _act(m, SocietyApi.instance.remove, trs('Member removed'));
  }

  Future<void> _addStaff() async {
    final added = await showDialog<bool>(context: context, builder: (_) => const _AddStaffDialog());
    if (added == true && mounted) {
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(trs('Staff added'))));
      if (!_showRequests) _reload();
    }
  }

  Widget _memberCard(MemberInfo m) {
    final busy = _busy.contains(m.membershipId);
    final checks = m.checks;
    final details = [
      trs(SocietyRole.label(m.role)),
      if (m.unitLabel != null) m.unitLabel!,
      if (m.mobileLast4 != null) '******${m.mobileLast4}',
    ].join(' | ');
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.xs),
      child: JanCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                CircleAvatar(
                  backgroundColor: JanColors.tealLight,
                  child: Text(m.fullName.isEmpty ? '?' : m.fullName.characters.first.toUpperCase(),
                      style: TextStyle(color: JanColors.teal, fontWeight: FontWeight.w800)),
                ),
                const SizedBox(width: JanSpace.sm),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(m.fullName, style: const TextStyle(fontWeight: FontWeight.w700)),
                      Text(details, style: TextStyle(color: JanColors.muted)),
                    ],
                  ),
                ),
              ],
            ),
            const SizedBox(height: JanSpace.xs),
            if (checks != null) RequestCheckList(checks: checks, role: m.role),
            if (busy)
              const LinearProgressIndicator()
            else if (_showRequests)
              Wrap(
                spacing: JanSpace.xs,
                runSpacing: JanSpace.xs,
                children: [
                  if (checks != null && checks.proofAdded)
                    OutlinedButton.icon(
                      onPressed: () => _viewProof(m),
                      icon: const Icon(Icons.description_outlined),
                      label: const Text('View proof'),
                    ),
                  if (checks == null || checks.mayApprove)
                    FilledButton.icon(
                      onPressed: () => _act(m, SocietyApi.instance.approve, trs('Request approved')),
                      icon: const Icon(Icons.check_rounded),
                      label: const Text('Approve'),
                    )
                  else
                    FilledButton.icon(
                      onPressed: () => _act(m, SocietyApi.instance.askForProof, trs('The resident is asked for a proof')),
                      icon: const Icon(Icons.mail_outline_rounded),
                      label: const Text('Ask for proof'),
                    ),
                  OutlinedButton.icon(
                    onPressed: () => _act(m, SocietyApi.instance.reject, trs('Request rejected')),
                    icon: const Icon(Icons.close_rounded),
                    label: const Text('Reject'),
                  ),
                ],
              )
            else if (_isAdmin)
              Align(
                alignment: Alignment.centerRight,
                child: TextButton.icon(
                  onPressed: () => _confirmRemove(m),
                  icon: Icon(Icons.person_remove_outlined, color: JanColors.error),
                  label: Text('Remove', style: TextStyle(color: JanColors.error)),
                ),
              ),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final body = ListView(
      padding: const EdgeInsets.all(JanSpace.md),
      children: [
        Row(
          children: [
            Expanded(
              child: SegmentedButton<bool>(
                segments: const [
                  ButtonSegment(value: true, label: Text('Requests'), icon: Icon(Icons.how_to_reg_outlined)),
                  ButtonSegment(value: false, label: Text('Members'), icon: Icon(Icons.groups_outlined)),
                ],
                selected: {_showRequests},
                onSelectionChanged: (s) => setState(() {
                  _showRequests = s.first;
                  _future = _load();
                }),
              ),
            ),
          ],
        ),
        if (_isAdmin) ...[
          const SizedBox(height: JanSpace.sm),
          Align(
            alignment: Alignment.centerLeft,
            child: OutlinedButton.icon(
              onPressed: _addStaff,
              icon: const Icon(Icons.badge_outlined),
              label: const Text('Add staff'),
            ),
          ),
        ],
        if (_isAdmin && _showRequests) ...[
          const SizedBox(height: JanSpace.sm),
          const JanBanner(
            message: 'Check each person before you let them into the society. Only you see the proof, and it is deleted after your decision. Do not ask for Aadhaar.',
          ),
        ],
        if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
        const SizedBox(height: JanSpace.sm),
        FutureBuilder<List<MemberInfo>>(
          future: _future,
          builder: (context, snapshot) {
            if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
            if (snapshot.hasError) return JanErrorState(message: snapshot.error.toString(), onRetry: _reload);
            final list = snapshot.data!;
            if (list.isEmpty) {
              return JanEmptyState(
                icon: _showRequests ? Icons.inbox_outlined : Icons.groups_outlined,
                title: _showRequests ? 'No requests waiting' : 'No members yet',
                message: _showRequests
                    ? 'New join requests for your society appear here.'
                    : 'Approved residents and staff appear here.',
              );
            }
            return Column(children: [for (final m in list) _memberCard(m)]);
          },
        ),
      ],
    );
    if (widget.embedded) return body;
    return JanPage(title: 'Manage Resident Access', maxWidth: 820, body: body);
  }
}

class _AddStaffDialog extends StatefulWidget {
  const _AddStaffDialog();

  @override
  State<_AddStaffDialog> createState() => _AddStaffDialogState();
}

class _AddStaffDialogState extends State<_AddStaffDialog> {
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
