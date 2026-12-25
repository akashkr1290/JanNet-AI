import 'package:flutter/material.dart' hide Text;

import '../../../core/mobile_number.dart';
import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../gate/gate_widgets.dart';
import '../helpdesk/helpdesk_widgets.dart';
import '../society_api.dart';
import 'daily_help_detail_screen.dart';
import 'workforce_api.dart';

/// Resident: the flat's daily help (Figma "Resident: My daily help"): who is
/// inside now, this month's days, add a person (Figma "Resident: Add daily help").
class MyDailyHelpScreen extends StatefulWidget {
  const MyDailyHelpScreen({super.key});

  @override
  State<MyDailyHelpScreen> createState() => _MyDailyHelpScreenState();
}

class _MyDailyHelpScreenState extends State<MyDailyHelpScreen> {
  late Future<List<DailyHelper>> _future = WorkforceApi.instance.myDailyHelp();

  void _reload() => setState(() => _future = WorkforceApi.instance.myDailyHelp());

  Future<void> _add() async {
    final added = await showModalBottomSheet<DailyHelper>(
      context: context,
      isScrollControlled: true,
      builder: (_) => const _AddHelperSheet(),
    );
    if (added != null) _reload();
  }

  @override
  Widget build(BuildContext context) {
    return JanPage(
      title: 'Daily help',
      maxWidth: 640,
      floatingActionButton: FloatingActionButton.extended(
        onPressed: _add,
        icon: const Icon(Icons.add_rounded),
        label: const Text('Add daily help'),
      ),
      body: FutureBuilder<List<DailyHelper>>(
        future: _future,
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
          if (snapshot.hasError) return JanErrorState(message: snapshot.error.toString(), onRetry: _reload);
          final helpers = snapshot.data!;
          return RefreshIndicator(
            onRefresh: () async => _reload(),
            child: ListView(
              padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.md, JanSpace.md, 96),
              children: [
                if (helpers.isEmpty)
                  const Padding(
                    padding: EdgeInsets.only(bottom: JanSpace.sm),
                    child: Text('No daily help yet. Add your maid, cook or driver so the guard knows them.',
                        style: TextStyle(color: JanColors.muted)),
                  ),
                for (final h in helpers)
                  Padding(
                    padding: const EdgeInsets.only(bottom: JanSpace.xs),
                    child: JanCard(
                      padding: const EdgeInsets.all(14),
                      borderRadius: JanRadius.mdAll,
                      semanticLabel: h.name,
                      onTap: () async {
                        await Navigator.of(context)
                            .push(MaterialPageRoute(builder: (_) => DailyHelpDetailScreen(helper: h)));
                        _reload();
                      },
                      child: Row(
                        children: [
                          const GateTile(icon: Icons.person_outline_rounded, size: 44),
                          const SizedBox(width: JanSpace.sm),
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text('${h.name}  |  ${trs(HelperKind.label(h.kind))}',
                                    style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: JanColors.navy)),
                                Text(
                                  [
                                    if (h.inside) trs('In since {0}').replaceAll('{0}', clockTime(h.insideSince)),
                                    trs('{0} days this month').replaceAll('{0}', '${h.daysThisMonth}'),
                                  ].join('  |  '),
                                  style: const TextStyle(fontSize: 12.5, color: JanColors.muted),
                                ),
                              ],
                            ),
                          ),
                          if (h.inside)
                            const Text('Inside', style: TextStyle(fontWeight: FontWeight.w700, color: JanColors.teal)),
                        ],
                      ),
                    ),
                  ),
                if (helpers.isNotEmpty) ...[
                  const SizedBox(height: JanSpace.xs),
                  const AiNote(
                    icon: Icons.notifications_none_rounded,
                    background: JanColors.primaryLight,
                    foreground: JanColors.primary,
                    text: 'You get a notification when they come in and leave. Turn it off for one person from their page.',
                  ),
                ],
              ],
            ),
          );
        },
      ),
    );
  }
}

class _AddHelperSheet extends StatefulWidget {
  const _AddHelperSheet();

  @override
  State<_AddHelperSheet> createState() => _AddHelperSheetState();
}

class _AddHelperSheetState extends State<_AddHelperSheet> {
  final _name = TextEditingController();
  final _phone = TextEditingController();
  late final Future<List<SocietyMembership>> _flats = _myFlats();
  String? _unitId;
  String _kind = 'MAID';
  bool _saving = false;
  String? _error;
  DailyHelper? _added;

  @override
  void dispose() {
    _name.dispose();
    _phone.dispose();
    super.dispose();
  }

  Future<List<SocietyMembership>> _myFlats() async {
    final societyId = SocietySession.instance.societyId;
    final seen = <String>{};
    final flats = (await SocietyApi.instance.mine())
        .where((m) => m.societyId == societyId && m.isApproved && SocietyRole.residents.contains(m.role))
        .where((m) => m.unitId != null && seen.add(m.unitId!))
        .toList();
    if (flats.length == 1 && mounted) setState(() => _unitId = flats.single.unitId);
    return flats;
  }

  Future<void> _save() async {
    final unitId = _unitId;
    if (unitId == null) {
      setState(() => _error = trs('Choose your flat'));
      return;
    }
    if (_name.text.trim().length < 2) {
      setState(() => _error = trs('Enter the name'));
      return;
    }
    if (_phone.text.replaceAll(RegExp(r'[^0-9]'), '').length < 10) {
      setState(() => _error = trs('Enter a 10-digit mobile number'));
      return;
    }
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      final added = await WorkforceApi.instance
          .addDailyHelp(unitId: unitId, name: _name.text, phone: _phone.text, kind: _kind);
      if (mounted) setState(() => _added = added);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final added = _added;
    return Padding(
      padding: EdgeInsets.fromLTRB(JanSpace.md, JanSpace.md, JanSpace.md, JanSpace.md + MediaQuery.of(context).viewInsets.bottom),
      child: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const Text('Add daily help', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800, color: JanColors.navy)),
            const SizedBox(height: JanSpace.sm),
            if (added != null) ...[
              Container(
                padding: const EdgeInsets.symmetric(vertical: 16, horizontal: 16),
                decoration: BoxDecoration(color: JanColors.navy, borderRadius: BorderRadius.circular(14)),
                child: Column(
                  children: [
                    const Text('GATE CODE',
                        style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700, color: JanColors.primaryLight)),
                    const SizedBox(height: 4),
                    Semantics(
                      label: trs('Gate code {0}').replaceAll('{0}', added.spacedCode),
                      child: ExcludeSemantics(
                        child: Text(added.spacedCode,
                            style: const TextStyle(fontSize: 30, fontWeight: FontWeight.w800, color: JanColors.white)),
                      ),
                    ),
                    const SizedBox(height: 4),
                    const Text('Same code every day. Show it to the guard.',
                        style: TextStyle(fontSize: 12.5, color: JanColors.primaryLight)),
                  ],
                ),
              ),
              const SizedBox(height: JanSpace.md),
              FilledButton(onPressed: () => Navigator.of(context).pop(added), child: const Text('Done')),
            ] else ...[
              FutureBuilder<List<SocietyMembership>>(
                future: _flats,
                builder: (context, snapshot) {
                  final flats = snapshot.data ?? const <SocietyMembership>[];
                  if (flats.length < 2) return const SizedBox.shrink();
                  return Padding(
                    padding: const EdgeInsets.only(bottom: JanSpace.sm),
                    child: Wrap(
                      spacing: JanSpace.xs,
                      runSpacing: JanSpace.xs,
                      children: [
                        for (final f in flats)
                          HelpdeskFilterChip(
                              label: f.unitLabel ?? '', selected: _unitId == f.unitId, onTap: () => setState(() => _unitId = f.unitId)),
                      ],
                    ),
                  );
                },
              ),
              TextField(
                controller: _name,
                textCapitalization: TextCapitalization.words,
                maxLength: 80,
                decoration: InputDecoration(labelText: trs('Name'), counterText: ''),
              ),
              const SizedBox(height: JanSpace.sm),
              TextField(
                controller: _phone,
                keyboardType: TextInputType.phone,
                inputFormatters: mobileNumberInput,
                decoration: InputDecoration(labelText: trs('Mobile number')),
              ),
              const SizedBox(height: JanSpace.sm),
              Wrap(
                spacing: JanSpace.xs,
                runSpacing: JanSpace.xs,
                children: [
                  for (final k in HelperKind.all)
                    HelpdeskFilterChip(label: HelperKind.label(k), selected: _kind == k, onTap: () => setState(() => _kind = k)),
                ],
              ),
              if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
              const SizedBox(height: JanSpace.md),
              FilledButton(onPressed: _saving ? null : _save, child: const Text('Add')),
            ],
          ],
        ),
      ),
    );
  }
}
