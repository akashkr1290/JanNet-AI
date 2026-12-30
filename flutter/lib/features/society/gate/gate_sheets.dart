import 'package:flutter/material.dart' hide Text;
import 'package:flutter/services.dart';

import '../../../core/api/api_exception.dart';
import '../../../core/guard_device.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../society_api.dart';
import 'gate_api.dart';
import 'gate_widgets.dart';

/// Guard: nobody answered in the app, so phone the flat (Figma "Guard: Call
/// the flat"). Shows the residents' numbers, then Let in after call (with a
/// note of who agreed) or Turn away. Returns the updated entry.
Future<GateEntry?> showCallFlat(BuildContext context, GateEntry entry) {
  return showModalBottomSheet<GateEntry>(
    context: context,
    isScrollControlled: true,
    showDragHandle: true,
    builder: (_) => _CallFlatSheet(entry: entry),
  );
}

class _CallFlatSheet extends StatefulWidget {
  final GateEntry entry;
  const _CallFlatSheet({required this.entry});

  @override
  State<_CallFlatSheet> createState() => _CallFlatSheetState();
}

class _CallFlatSheetState extends State<_CallFlatSheet> {
  late final Future<List<FlatContact>> _future = GateApi.instance.contacts(widget.entry.entryId);
  final _note = TextEditingController();
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _note.dispose();
    super.dispose();
  }

  Future<void> _decide(String decision) async {
    if (decision == 'LET_IN' && _note.text.trim().length < 3) {
      setState(() => _error = trs('Write who agreed on the phone, for example: Mr Sharma said yes'));
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final updated = await GateApi.instance.guardDecision(widget.entry.entryId, decision, note: _note.text.trim());
      if (mounted) Navigator.of(context).pop(updated);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final e = widget.entry;
    return SafeArea(
      child: Padding(
        padding: EdgeInsets.fromLTRB(JanSpace.md, 0, JanSpace.md, JanSpace.md + MediaQuery.of(context).viewInsets.bottom),
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text('Call {0}'.replaceAll('{0}', e.unitLabel ?? ''),
                  style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800, color: JanColors.navy)),
              const SizedBox(height: JanSpace.xxs),
              Text('{0} is waiting. Nobody answered in the app.'.replaceAll('{0}', e.displayName),
                  style: TextStyle(color: JanColors.muted)),
              const SizedBox(height: JanSpace.sm),
              FutureBuilder<List<FlatContact>>(
                future: _future,
                builder: (context, snapshot) {
                  if (snapshot.connectionState != ConnectionState.done) {
                    return const SizedBox(height: 80, child: JanLoadingView());
                  }
                  if (snapshot.hasError) return ErrorText(snapshot.error.toString());
                  final contacts = snapshot.data!;
                  if (contacts.isEmpty) {
                    return Padding(
                      padding: const EdgeInsets.only(bottom: JanSpace.sm),
                      child: Text('Nobody from this flat uses MyNivjan yet. Use the intercom or the society register.',
                          style: TextStyle(color: JanColors.amberDark)),
                    );
                  }
                  return Column(children: [for (final c in contacts) _ContactRow(contact: c)]);
                },
              ),
              const SizedBox(height: JanSpace.xs),
              TextField(
                controller: _note,
                maxLength: 200,
                decoration: InputDecoration(
                  labelText: trs('Who agreed on the phone?'),
                  hintText: trs('For example: Mrs Asha said yes'),
                ),
              ),
              if (_error != null) ...[ErrorText(_error!), const SizedBox(height: JanSpace.xs)],
              Row(
                children: [
                  Expanded(
                    child: GateButton(
                      label: 'Turn away',
                      kind: GateButtonKind.danger,
                      onPressed: _busy ? null : () => _decide('TURN_AWAY'),
                    ),
                  ),
                  const SizedBox(width: JanSpace.xs),
                  if (e.actions.canKeepParcel) ...[
                    Expanded(
                      child: GateButton(label: 'Keep parcel', onPressed: _busy ? null : () => _decide('KEEP_PARCEL')),
                    ),
                    const SizedBox(width: JanSpace.xs),
                  ],
                  Expanded(
                    child: GateButton(
                      label: 'Let in after call',
                      kind: GateButtonKind.primary,
                      onPressed: _busy ? null : () => _decide('LET_IN'),
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _ContactRow extends StatelessWidget {
  final FlatContact contact;
  const _ContactRow({required this.contact});

  @override
  Widget build(BuildContext context) {
    final number = contact.mobileNumber;
    return Container(
      margin: const EdgeInsets.only(bottom: JanSpace.xs),
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: JanColors.divider),
      ),
      child: Row(
        children: [
          GateTile(icon: Icons.person_rounded, background: JanColors.tealLight, foreground: JanColors.teal, size: 40),
          const SizedBox(width: JanSpace.sm),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(contact.name, style: TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: JanColors.navy)),
                Text([trs(SocietyRole.label(contact.role)), if (number != null) number].join('  |  '),
                    style: TextStyle(fontSize: 12.5, color: JanColors.muted)),
              ],
            ),
          ),
          if (number != null)
            IconButton.filled(
              tooltip: trs('Call {0}').replaceAll('{0}', contact.name),
              onPressed: () => openExternal(Uri(scheme: 'tel', path: number)),
              icon: const Icon(Icons.call_rounded),
            ),
        ],
      ),
    );
  }
}

/// Guard: enter a guest's 6-digit code, see who it is for, let them in.
/// Returns the new register row.
Future<GateEntry?> showEnterCode(BuildContext context, {bool scan = false}) {
  return showModalBottomSheet<GateEntry>(
    context: context,
    isScrollControlled: true,
    showDragHandle: true,
    builder: (_) => _CodeSheet(scan: scan),
  );
}

class _CodeSheet extends StatefulWidget {
  /// Opens the QR scanner at once.
  final bool scan;
  const _CodeSheet({this.scan = false});

  @override
  State<_CodeSheet> createState() => _CodeSheetState();
}

class _CodeSheetState extends State<_CodeSheet> {
  final _code = TextEditingController();
  VisitorPass? _pass;
  bool _busy = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    if (widget.scan) _scan();
  }

  /// The QR code of a guest says MYNIVJAN:482913.
  Future<void> _scan() async {
    try {
      final text = await GuardDevice.scan();
      if (!mounted || text == null) return;
      final code = RegExp(r'^MYNIVJAN:([0-9]{6})$').firstMatch(text.trim())?.group(1);
      if (code == null) {
        setState(() => _error = trs('This is not an entry code of MyNivjan'));
        return;
      }
      _code.text = code;
      await _check();
    } on PlatformException {
      if (mounted) setState(() => _error = trs('This phone cannot scan. Type the code.'));
    }
  }

  @override
  void dispose() {
    _code.dispose();
    super.dispose();
  }

  String get _digits => _code.text.replaceAll(RegExp(r'[^0-9]'), '');

  Future<void> _check() async {
    if (_digits.length != 6) {
      setState(() => _error = trs('Enter the 6-digit code'));
      return;
    }
    setState(() {
      _busy = true;
      _error = null;
      _pass = null;
    });
    try {
      final pass = await GateApi.instance.checkCode(_digits);
      if (mounted) setState(() => _pass = pass);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _letIn() async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final entry = await GateApi.instance.useCode(_digits);
      if (mounted) Navigator.of(context).pop(entry);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final pass = _pass;
    return SafeArea(
      child: Padding(
        padding: EdgeInsets.fromLTRB(JanSpace.md, 0, JanSpace.md, JanSpace.md + MediaQuery.of(context).viewInsets.bottom),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text('Enter code', style: TextStyle(fontSize: 18, fontWeight: FontWeight.w800, color: JanColors.navy)),
            const SizedBox(height: JanSpace.sm),
            TextField(
              controller: _code,
              autofocus: !widget.scan,
              keyboardType: TextInputType.number,
              maxLength: 7,
              textAlign: TextAlign.center,
              style: const TextStyle(fontSize: 28, fontWeight: FontWeight.w800, letterSpacing: 6),
              decoration: InputDecoration(labelText: trs('6-digit code'), counterText: ''),
              onChanged: (_) {
                if (_pass != null) setState(() => _pass = null);
              },
              onSubmitted: (_) => _check(),
            ),
            if (pass != null) ...[
              const SizedBox(height: JanSpace.sm),
              Container(
                padding: const EdgeInsets.all(14),
                decoration: BoxDecoration(color: JanColors.tealLight, borderRadius: BorderRadius.circular(12)),
                child: Row(
                  children: [
                    Icon(Icons.verified_rounded, color: JanColors.teal),
                    const SizedBox(width: JanSpace.sm),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(pass.guestCount > 1 ? '${pass.guestName} + ${pass.guestCount - 1}' : pass.guestName,
                              style: TextStyle(fontSize: 16, fontWeight: FontWeight.w800, color: JanColors.navy)),
                          Text([
                            trs(GateKind.label(pass.kind)),
                            if (pass.unitLabel != null) pass.unitLabel!,
                            if (pass.createdByName != null) trs('Code from {0}').replaceAll('{0}', pass.createdByName!),
                          ].join('  |  '), style: TextStyle(fontSize: 12.5, color: JanColors.teal)),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ],
            if (_error != null) ...[const SizedBox(height: JanSpace.xs), ErrorText(_error!)],
            const SizedBox(height: JanSpace.sm),
            FilledButton(
              onPressed: _busy ? null : (pass == null ? _check : _letIn),
              child: Text(pass == null ? 'Check code' : 'Let in'),
            ),
            if (pass == null && GuardDevice.canScan)
              TextButton.icon(
                onPressed: _busy ? null : _scan,
                icon: const Icon(Icons.qr_code_scanner_rounded),
                label: const Text('Scan the QR code'),
              ),
          ],
        ),
      ),
    );
  }
}

/// Guard: pick the flat a visitor is going to (search by label).
Future<UnitOption?> pickFlat(BuildContext context) {
  return showModalBottomSheet<UnitOption>(
    context: context,
    isScrollControlled: true,
    showDragHandle: true,
    builder: (_) => const _FlatPicker(),
  );
}

class _FlatPicker extends StatefulWidget {
  const _FlatPicker();

  @override
  State<_FlatPicker> createState() => _FlatPickerState();
}

class _FlatPickerState extends State<_FlatPicker> {
  final _search = TextEditingController();
  late Future<List<UnitOption>> _future = SocietyApi.instance.units();

  @override
  void dispose() {
    _search.dispose();
    super.dispose();
  }

  void _find(String text) => setState(() => _future = SocietyApi.instance.units(query: text.trim()));

  @override
  Widget build(BuildContext context) {
    return SafeArea(
      child: SizedBox(
        height: MediaQuery.of(context).size.height * 0.75,
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: JanSpace.md),
              child: TextField(
                controller: _search,
                autofocus: true,
                textInputAction: TextInputAction.search,
                onSubmitted: _find,
                onChanged: (v) {
                  if (v.trim().length >= 2 || v.isEmpty) _find(v);
                },
                decoration: InputDecoration(
                  labelText: trs('Flat'),
                  hintText: trs('For example A-101'),
                  prefixIcon: const Icon(Icons.search_rounded),
                ),
              ),
            ),
            Expanded(
              child: FutureBuilder<List<UnitOption>>(
                future: _future,
                builder: (context, snapshot) {
                  if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
                  if (snapshot.hasError) return Center(child: ErrorText(snapshot.error.toString()));
                  final units = snapshot.data!;
                  if (units.isEmpty) {
                    return Center(child: Text('No flat found', style: TextStyle(color: JanColors.muted)));
                  }
                  return ListView.builder(
                    itemCount: units.length,
                    itemBuilder: (context, i) {
                      final u = units[i];
                      return ListTile(
                        leading: Icon(Icons.apartment_rounded, color: JanColors.teal),
                        title: Text(u.label),
                        subtitle: u.blockName == null ? null : Text(u.blockName!),
                        onTap: () => Navigator.of(context).pop(u),
                      );
                    },
                  );
                },
              ),
            ),
          ],
        ),
      ),
    );
  }
}
