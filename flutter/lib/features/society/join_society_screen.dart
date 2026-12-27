import 'dart:async';

import 'package:flutter/material.dart' hide Text;

import '../../core/api/api_exception.dart';
import '../../core/l10n/tr_text.dart';
import '../../core/theme/jan_tokens.dart';
import '../../core/widgets/error_text.dart';
import '../../core/widgets/jan_states.dart';
import '../../core/widgets/jan_surfaces.dart';
import 'invitation_screen.dart';
import 'proof_widgets.dart';
import 'society_api.dart';

/// JanNet Society: find my society, pick my flat or villa, and ask to join
/// as owner, tenant or family member. The Society Admin (or the flat's owner,
/// for tenants and family) approves the request.
class JoinSocietyScreen extends StatefulWidget {
  const JoinSocietyScreen({super.key});

  @override
  State<JoinSocietyScreen> createState() => _JoinSocietyScreenState();
}

class _JoinSocietyScreenState extends State<JoinSocietyScreen> {
  final _societyQuery = TextEditingController();
  final _unitQuery = TextEditingController();
  Timer? _debounce;

  List<SocietySearchResult> _societies = const [];
  SocietySearchResult? _society;
  List<UnitOption> _units = const [];
  UnitOption? _unit;
  String _role = SocietyRole.owner;
  String _familyOf = 'OWNER';
  ProofDraft _proof = const ProofDraft();

  bool _searching = false;
  bool _sending = false;
  String? _error;
  List<SocietyMembership> _pending = const [];

  @override
  void initState() {
    super.initState();
    _loadPending();
  }

  @override
  void dispose() {
    _debounce?.cancel();
    _societyQuery.dispose();
    _unitQuery.dispose();
    super.dispose();
  }

  Future<void> _loadPending() async {
    try {
      final mine = await SocietyApi.instance.mine();
      if (mounted) setState(() => _pending = mine.where((m) => m.isPending).toList());
    } catch (_) {
      // The list of my requests is a convenience; the form still works.
    }
  }

  void _onSocietyQuery(String text) {
    _debounce?.cancel();
    _debounce = Timer(const Duration(milliseconds: 350), () => _searchSocieties(text.trim()));
  }

  Future<void> _searchSocieties(String text) async {
    if (text.length < 2) {
      setState(() => _societies = const []);
      return;
    }
    setState(() {
      _searching = true;
      _error = null;
    });
    try {
      final found = await SocietyApi.instance.search(text);
      if (mounted) setState(() => _societies = found);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _searching = false);
    }
  }

  Future<void> _pickSociety(SocietySearchResult society) async {
    setState(() {
      _society = society;
      _unit = null;
      _units = const [];
      _unitQuery.clear();
    });
    await _searchUnits('');
  }

  void _onUnitQuery(String text) {
    _debounce?.cancel();
    _debounce = Timer(const Duration(milliseconds: 300), () => _searchUnits(text.trim()));
  }

  Future<void> _searchUnits(String text) async {
    final society = _society;
    if (society == null) return;
    setState(() {
      _searching = true;
      _error = null;
    });
    try {
      final found = await SocietyApi.instance.joinableUnits(society.societyId, text);
      if (mounted) setState(() => _units = found);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _searching = false);
    }
  }

  Future<void> _send() async {
    final society = _society;
    final unit = _unit;
    if (society == null || unit == null) return;
    setState(() {
      _sending = true;
      _error = null;
    });
    try {
      final request = await SocietyApi.instance.join(society.societyId, unit.unitId, _role,
          familyOf: _role == SocietyRole.family ? _familyOf : null);
      var proofSent = true;
      final photo = ProofType.neededFor(_role) ? _proof.photo : null;
      if (photo != null) {
        try {
          await SocietyApi.instance.addProof(request.membershipId, _proof.type, photo.upload);
        } on ApiException {
          proofSent = false; // the request itself is saved; the proof can be added from the list
        }
      }
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(proofSent
            ? 'Request sent. You can enter {0} once it is approved.'.replaceAll('{0}', society.name)
            : 'Request sent, but the proof was not. Add it again under Waiting for approval.')),
      );
      setState(() {
        _proof = const ProofDraft();
        _society = null;
        _unit = null;
        _units = const [];
      });
      await _loadPending();
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  Future<void> _addProof(SocietyMembership request) async {
    final sent = await showModalBottomSheet<bool>(
      context: context,
      isScrollControlled: true,
      showDragHandle: true,
      builder: (_) => AddProofSheet(request: request),
    );
    if (sent != true || !mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content: Text('Proof sent to the Society Admin.')));
    await _loadPending();
  }

  Future<void> _cancel(SocietyMembership request) async {
    try {
      await SocietyApi.instance.cancelRequest(request.membershipId);
      await _loadPending();
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    }
  }

  @override
  Widget build(BuildContext context) {
    return JanPage(
      title: 'Join your society',
      maxWidth: 760,
      body: ListView(
        padding: const EdgeInsets.all(JanSpace.md),
        children: [
          if (_pending.isNotEmpty) ...[
            const JanSectionHeader(title: 'Waiting for approval'),
            for (final p in _pending)
              Padding(
                padding: const EdgeInsets.only(bottom: JanSpace.xs),
                child: JanCard(
                  child: Row(
                    children: [
                      Icon(Icons.hourglass_top_rounded, color: JanColors.warning),
                      const SizedBox(width: JanSpace.sm),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(p.societyName, style: const TextStyle(fontWeight: FontWeight.w700)),
                            Text('${trs(SocietyRole.label(p.role))}, ${p.unitLabel ?? '-'}',
                                style: TextStyle(color: JanColors.muted)),
                            if (ProofType.neededFor(p.role))
                              Text(
                                p.proofAdded
                                    ? 'Proof added'
                                    : p.proofRequested
                                        ? 'The Society Admin asks for a proof'
                                        : 'No proof added yet',
                                style: TextStyle(
                                    color: p.proofAdded ? JanColors.teal : JanColors.amberDark,
                                    fontWeight: FontWeight.w700),
                              ),
                            Wrap(
                              spacing: JanSpace.xs,
                              children: [
                                if (ProofType.neededFor(p.role))
                                  TextButton(
                                    onPressed: () => _addProof(p),
                                    child: Text(p.proofAdded ? 'Change proof' : 'Add proof'),
                                  ),
                                TextButton(onPressed: () => _cancel(p), child: const Text('Cancel request')),
                              ],
                            ),
                          ],
                        ),
                      ),
                    ],
                  ),
                ),
              ),
          ],
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton.icon(
              onPressed: () => InvitationCodeDialog.open(context),
              icon: const Icon(Icons.link_rounded),
              label: const Text('I have an invitation'),
            ),
          ),
          const JanSectionHeader(title: '1. Find your society'),
          TextField(
            controller: _societyQuery,
            onChanged: _onSocietyQuery,
            textInputAction: TextInputAction.search,
            decoration: InputDecoration(
              labelText: trs('Society name or PIN code'),
              prefixIcon: const Icon(Icons.search_rounded),
            ),
          ),
          if (_searching) const LinearProgressIndicator(),
          if (_society == null)
            for (final s in _societies)
              ListTile(
                leading: Icon(Icons.apartment_rounded, color: JanColors.teal),
                title: Text(s.name),
                subtitle: s.place.isEmpty ? null : Text(s.place),
                onTap: () => _pickSociety(s),
              ),
          if (_society == null && _societies.isEmpty && _societyQuery.text.trim().length >= 2 && !_searching)
            const Padding(
              padding: EdgeInsets.only(top: JanSpace.sm),
              child: JanBanner(message: 'No society found. Ask your Society Admin to get it added to NagrikConnect.'),
            ),
          if (_society != null) ...[
            Padding(
              padding: const EdgeInsets.only(top: JanSpace.sm),
              child: JanCard(
                child: Row(
                  children: [
                    Icon(Icons.apartment_rounded, color: JanColors.teal),
                    const SizedBox(width: JanSpace.sm),
                    Expanded(child: Text(_society!.name, style: const TextStyle(fontWeight: FontWeight.w700))),
                    TextButton(
                      onPressed: () => setState(() {
                        _society = null;
                        _unit = null;
                      }),
                      child: const Text('Change'),
                    ),
                  ],
                ),
              ),
            ),
            const JanSectionHeader(title: '2. Pick your flat or villa'),
            TextField(
              controller: _unitQuery,
              onChanged: _onUnitQuery,
              decoration: InputDecoration(
                labelText: trs('Flat or villa number'),
                hintText: 'A-101',
                prefixIcon: const Icon(Icons.door_front_door_outlined),
              ),
            ),
            const SizedBox(height: JanSpace.xs),
            if (_units.isEmpty && !_searching)
              Text('No flat matches. Check the number with your Society Admin.',
                  style: TextStyle(color: JanColors.muted)),
            Wrap(
              spacing: JanSpace.xs,
              runSpacing: JanSpace.xs,
              children: [
                for (final u in _units)
                  ChoiceChip(
                    label: Text(u.blockName == null ? u.label : '${u.label} (${u.blockName})'),
                    selected: _unit?.unitId == u.unitId,
                    onSelected: (_) => setState(() => _unit = u),
                  ),
              ],
            ),
            const JanSectionHeader(title: '3. You are'),
            SegmentedButton<String>(
              segments: [
                for (final r in SocietyRole.joinable)
                  ButtonSegment(value: r, label: Text(SocietyRole.label(r))),
              ],
              selected: {_role},
              onSelectionChanged: (s) => setState(() => _role = s.first),
            ),
            const SizedBox(height: JanSpace.xs),
            if (_role == SocietyRole.family)
              Wrap(
                spacing: JanSpace.xs,
                children: [
                  for (final (side, label) in const [('OWNER', 'Family of the owner'), ('TENANT', 'Family of the tenant')])
                    ChoiceChip(
                      label: Text(label),
                      selected: _familyOf == side,
                      onSelected: (_) => setState(() => _familyOf = side),
                    ),
                ],
              ),
            Text(
              _role == SocietyRole.owner
                  ? 'The Society Admin checks owner requests.'
                  : _role == SocietyRole.family && _familyOf == 'TENANT'
                      ? 'The tenant or the Society Admin checks this request.'
                      : 'The flat owner or the Society Admin checks this request.',
              style: TextStyle(color: JanColors.muted),
            ),
            if (ProofType.neededFor(_role)) ...[
              const JanSectionHeader(title: '4. Add a proof'),
              Text('The Society Admin needs it to approve you. You can also add it after sending the request.',
                  style: TextStyle(color: JanColors.muted)),
              const SizedBox(height: JanSpace.xs),
              ProofField(value: _proof, onChanged: (d) => setState(() => _proof = d)),
            ],
          ],
          if (_error != null) ...[
            const SizedBox(height: JanSpace.md),
            ErrorText(_error!),
          ],
          const SizedBox(height: JanSpace.lg),
          FilledButton.icon(
            onPressed: _society != null && _unit != null && !_sending ? _send : null,
            icon: const Icon(Icons.send_rounded),
            label: Text(_sending ? 'Sending...' : 'Send join request'),
          ),
        ],
      ),
    );
  }
}
