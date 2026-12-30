import 'package:flutter/material.dart' hide Text;

import '../../core/api/api_exception.dart';
import '../../core/l10n/tr_text.dart';
import '../../core/theme/jan_tokens.dart';
import '../../core/widgets/error_text.dart';
import '../../core/widgets/jan_states.dart';
import '../../core/widgets/jan_surfaces.dart';
import 'proof_widgets.dart';
import 'society_api.dart';

/// JanNet Society: join requests and members.
/// Society Admin: sees every request and member, approves or rejects, and
/// removes members. Staff are invited on SocietyStaffScreen.
/// The people of a flat decide on MyFlatScreen.
class SocietyMembersScreen extends StatefulWidget {
  final bool embedded;

  /// Starts with the waiting requests; false: with the members.
  final bool requests;
  final Future<List<MemberInfo>> Function(String status)? load;
  const SocietyMembersScreen({super.key, this.embedded = false, this.requests = true, this.load});

  @override
  State<SocietyMembersScreen> createState() => _SocietyMembersScreenState();
}

class _SocietyMembersScreenState extends State<SocietyMembersScreen> {
  late bool _showRequests = widget.requests;
  final _search = TextEditingController();
  late Future<List<MemberInfo>> _future;
  final Set<String> _busy = {};
  String? _error;

  @override
  void dispose() {
    _search.dispose();
    super.dispose();
  }

  bool get _isAdmin => SocietySession.instance.isAdmin;

  @override
  void initState() {
    super.initState();
    _future = _load();
  }

  Future<List<MemberInfo>> _load() => (widget.load ?? SocietyApi.instance.members)(_showRequests ? 'PENDING' : 'APPROVED');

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
        content: Text((m.role == SocietyRole.admin
                ? '{0} is a Society Admin. A second Society Admin has to agree before the access ends.'
                : '{0} will lose access to this society.')
            .replaceAll('{0}', m.fullName)),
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
    if (ok != true) return;
    var gone = true;
    await _act(m, (id) async => gone = await SocietyApi.instance.remove(id), trs('Saved'));
    if (!gone && mounted) {
      ScaffoldMessenger.of(context)
        ..clearSnackBars()
        ..showSnackBar(const SnackBar(content: Text('The other admins were asked. One of them has to agree.')));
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
            else if (_isAdmin && m.removalAskedBy != null) ...[
              Text(trs('{0} wants to remove this Society Admin. A second admin has to agree.')
                  .replaceAll('{0}', m.removalAskedBy!),
                  style: TextStyle(color: JanColors.amberDark, fontWeight: FontWeight.w600)),
              const SizedBox(height: JanSpace.xs),
              Wrap(
                spacing: JanSpace.xs,
                runSpacing: JanSpace.xs,
                children: [
                  OutlinedButton(
                    onPressed: () => _act(m, SocietyApi.instance.keepAdmin, trs('Society Admin stays')),
                    child: const Text('Keep'),
                  ),
                  OutlinedButton(
                    style: OutlinedButton.styleFrom(foregroundColor: JanColors.error),
                    onPressed: () => _confirmRemove(m),
                    child: const Text('Agree and remove'),
                  ),
                ],
              ),
            ] else if (_isAdmin)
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
        if (_isAdmin && _showRequests) ...[
          const SizedBox(height: JanSpace.sm),
          const JanBanner(
            message: 'Check each person before you let them into the society. Only you see the proof, and it is deleted after your decision. Do not ask for Aadhaar.',
          ),
        ],
        if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
        const SizedBox(height: JanSpace.sm),
        if (!_showRequests) ...[
          TextField(
            controller: _search,
            onChanged: (_) => setState(() {}),
            decoration:
                InputDecoration(labelText: trs('Name, flat or role'), prefixIcon: const Icon(Icons.search_rounded)),
          ),
          const SizedBox(height: JanSpace.sm),
        ],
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
            final words = _showRequests ? '' : _search.text.trim().toLowerCase();
            final shown = words.isEmpty
                ? list
                : list
                    .where((m) => [m.fullName, m.unitLabel ?? '', trs(SocietyRole.label(m.role)), m.mobileLast4 ?? '']
                        .any((t) => t.toLowerCase().contains(words)))
                    .toList();
            if (shown.isEmpty) return Text('Nothing found.', style: TextStyle(color: JanColors.muted));
            return Column(children: [for (final m in shown) _memberCard(m)]);
          },
        ),
      ],
    );
    if (widget.embedded) return body;
    return JanPage(title: 'Manage Resident Access', maxWidth: 820, body: body);
  }
}
