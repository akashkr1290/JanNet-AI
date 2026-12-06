import 'package:flutter/material.dart' hide Text;

import '../../core/api/api_exception.dart';
import '../../core/l10n/tr_text.dart';
import '../../core/theme/jan_tokens.dart';
import '../../core/widgets/error_text.dart';
import '../../core/widgets/jan_states.dart';
import '../../core/widgets/jan_surfaces.dart';
import 'society_api.dart';

/// JanNet Society, Society Admin: blocks (towers, phases, lanes) and the
/// flats or villas in them. Flats are added all at once with the generator
/// (floors x flats per floor, or a number series) or by pasting a CSV list.
class SocietyUnitsScreen extends StatefulWidget {
  /// True when shown as a tab inside the society home (no own app bar).
  final bool embedded;
  const SocietyUnitsScreen({super.key, this.embedded = false});

  @override
  State<SocietyUnitsScreen> createState() => _SocietyUnitsScreenState();
}

class _SocietyUnitsScreenState extends State<SocietyUnitsScreen> {
  late Future<List<BlockInfo>> _blocks;
  String? _openBlockId;
  Future<List<UnitOption>>? _units;

  @override
  void initState() {
    super.initState();
    _blocks = SocietyApi.instance.blocks();
  }

  void _reload() {
    setState(() {
      _blocks = SocietyApi.instance.blocks();
      if (_openBlockId != null) _units = SocietyApi.instance.units(blockId: _openBlockId);
    });
  }

  void _toggleBlock(String blockId) {
    setState(() {
      if (_openBlockId == blockId) {
        _openBlockId = null;
        _units = null;
      } else {
        _openBlockId = blockId;
        _units = SocietyApi.instance.units(blockId: blockId);
      }
    });
  }

  Future<void> _addBlock() async {
    final added = await showDialog<bool>(context: context, builder: (_) => const _AddBlockDialog());
    if (added == true) _reload();
  }

  Future<void> _addUnits(List<BlockInfo> blocks) async {
    final result = await showModalBottomSheet<BulkUnitsResult>(
      context: context,
      isScrollControlled: true,
      showDragHandle: true,
      builder: (_) => _AddUnitsSheet(blocks: blocks),
    );
    if (result == null || !mounted) return;
    _reload();
    await showDialog<void>(context: context, builder: (_) => _BulkResultDialog(result: result));
  }

  @override
  Widget build(BuildContext context) {
    final body = FutureBuilder<List<BlockInfo>>(
      future: _blocks,
      builder: (context, snapshot) {
        if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
        if (snapshot.hasError) {
          return JanErrorState(message: snapshot.error.toString(), onRetry: _reload);
        }
        final blocks = snapshot.data!;
        return ListView(
          padding: const EdgeInsets.all(JanSpace.md),
          children: [
            Wrap(
              spacing: JanSpace.xs,
              runSpacing: JanSpace.xs,
              children: [
                FilledButton.icon(
                  onPressed: () => _addUnits(blocks),
                  icon: const Icon(Icons.add_home_work_outlined),
                  label: const Text('Add flats'),
                ),
                OutlinedButton.icon(
                  onPressed: _addBlock,
                  icon: const Icon(Icons.domain_add_outlined),
                  label: const Text('Add block'),
                ),
              ],
            ),
            const SizedBox(height: JanSpace.md),
            if (blocks.isEmpty)
              const JanEmptyState(
                icon: Icons.apartment_rounded,
                title: 'No blocks yet',
                message: 'Add a block (tower, phase or lane), then add its flats. A villa society can add villas without blocks.',
              ),
            for (final b in blocks)
              Padding(
                padding: const EdgeInsets.only(bottom: JanSpace.xs),
                child: JanCard(
                  padding: EdgeInsets.zero,
                  child: Column(
                    children: [
                      ListTile(
                        leading: const Icon(Icons.apartment_rounded, color: JanColors.teal),
                        title: Text(b.name, style: const TextStyle(fontWeight: FontWeight.w700)),
                        subtitle: Text('{0} flats'.replaceAll('{0}', '${b.unitCount}')),
                        trailing: Icon(_openBlockId == b.blockId
                            ? Icons.expand_less_rounded
                            : Icons.expand_more_rounded),
                        onTap: () => _toggleBlock(b.blockId),
                      ),
                      if (_openBlockId == b.blockId) _UnitList(units: _units),
                    ],
                  ),
                ),
              ),
          ],
        );
      },
    );
    if (widget.embedded) return body;
    return JanPage(title: 'Blocks and flats', maxWidth: 900, body: body);
  }
}

class _UnitList extends StatelessWidget {
  final Future<List<UnitOption>>? units;
  const _UnitList({required this.units});

  @override
  Widget build(BuildContext context) {
    return FutureBuilder<List<UnitOption>>(
      future: units,
      builder: (context, snapshot) {
        if (snapshot.connectionState != ConnectionState.done) {
          return const Padding(padding: EdgeInsets.all(JanSpace.md), child: LinearProgressIndicator());
        }
        if (snapshot.hasError) {
          return Padding(padding: const EdgeInsets.all(JanSpace.md), child: ErrorText(snapshot.error.toString()));
        }
        final list = snapshot.data!;
        if (list.isEmpty) {
          return const Padding(
            padding: EdgeInsets.all(JanSpace.md),
            child: Text('No flats in this block yet.', style: TextStyle(color: JanColors.muted)),
          );
        }
        return Padding(
          padding: const EdgeInsets.fromLTRB(JanSpace.md, 0, JanSpace.md, JanSpace.md),
          child: Wrap(
            spacing: JanSpace.xs,
            runSpacing: JanSpace.xs,
            children: [for (final u in list) Chip(label: Text(u.label))],
          ),
        );
      },
    );
  }
}

class _AddBlockDialog extends StatefulWidget {
  const _AddBlockDialog();

  @override
  State<_AddBlockDialog> createState() => _AddBlockDialogState();
}

class _AddBlockDialogState extends State<_AddBlockDialog> {
  final _name = TextEditingController();
  String _kind = 'TOWER';
  bool _saving = false;
  String? _error;

  static const _kinds = {'TOWER': 'Tower', 'PHASE': 'Phase', 'LANE': 'Lane', 'OTHER': 'Other'};

  @override
  void dispose() {
    _name.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    if (_name.text.trim().isEmpty) {
      setState(() => _error = 'Enter the block name');
      return;
    }
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      await SocietyApi.instance.createBlock(_name.text.trim(), _kind);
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
      title: const Text('Add block'),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          TextField(
            controller: _name,
            autofocus: true,
            decoration: InputDecoration(labelText: trs('Block name'), hintText: 'Tower A'),
          ),
          const SizedBox(height: JanSpace.sm),
          DropdownButtonFormField<String>(
            initialValue: _kind,
            decoration: InputDecoration(labelText: trs('Kind')),
            items: [
              for (final e in _kinds.entries) DropdownMenuItem(value: e.key, child: Text(e.value)),
            ],
            onChanged: (v) => setState(() => _kind = v ?? 'TOWER'),
          ),
          if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
        ],
      ),
      actions: [
        TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Cancel')),
        FilledButton(onPressed: _saving ? null : _save, child: const Text('Save')),
      ],
    );
  }
}

enum _AddMode { floors, series, csv }

class _AddUnitsSheet extends StatefulWidget {
  final List<BlockInfo> blocks;
  const _AddUnitsSheet({required this.blocks});

  @override
  State<_AddUnitsSheet> createState() => _AddUnitsSheetState();
}

class _AddUnitsSheetState extends State<_AddUnitsSheet> {
  _AddMode _mode = _AddMode.floors;
  String? _blockId;
  final _prefix = TextEditingController(text: 'A-');
  final _from = TextEditingController(text: '1');
  final _to = TextEditingController(text: '12');
  final _perFloor = TextEditingController(text: '4');
  final _start = TextEditingController(text: '1');
  final _end = TextEditingController(text: '40');
  String _seriesType = 'VILLA';
  final _csv = TextEditingController();
  bool _saving = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    if (widget.blocks.isNotEmpty) _blockId = widget.blocks.first.blockId;
    for (final c in [_prefix, _from, _to, _perFloor, _start, _end]) {
      c.addListener(() => setState(() {}));
    }
  }

  @override
  void dispose() {
    for (final c in [_prefix, _from, _to, _perFloor, _start, _end, _csv]) {
      c.dispose();
    }
    super.dispose();
  }

  int? _int(TextEditingController c) => int.tryParse(c.text.trim());

  List<String>? get _preview {
    switch (_mode) {
      case _AddMode.floors:
        final from = _int(_from), to = _int(_to), per = _int(_perFloor);
        if (from == null || to == null || per == null || to < from || per < 1) return null;
        if ((to - from + 1) * per > 2000) return null;
        return UnitLabelPreview.floors(_prefix.text.trim(), from, to, per);
      case _AddMode.series:
        final start = _int(_start), end = _int(_end);
        if (start == null || end == null || end < start || end - start + 1 > 2000) return null;
        return UnitLabelPreview.series(_prefix.text.trim(), start, end);
      case _AddMode.csv:
        return null;
    }
  }

  Future<void> _save() async {
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      final api = SocietyApi.instance;
      final BulkUnitsResult result;
      switch (_mode) {
        case _AddMode.floors:
          if (_preview == null) throw ApiException(status: 400, error: 'INVALID', message: trs('Check the floors and flats per floor (at most 2000 flats at once).'));
          result = await api.generateFloors(
            blockId: _blockId,
            prefix: _prefix.text.trim(),
            fromFloor: _int(_from)!,
            toFloor: _int(_to)!,
            unitsPerFloor: _int(_perFloor)!,
          );
        case _AddMode.series:
          if (_preview == null) throw ApiException(status: 400, error: 'INVALID', message: trs('Check the first and last number (at most 2000 at once).'));
          result = await api.generateSeries(
            blockId: _blockId,
            prefix: _prefix.text.trim(),
            startNumber: _int(_start)!,
            endNumber: _int(_end)!,
            unitType: _seriesType,
          );
        case _AddMode.csv:
          if (_csv.text.trim().isEmpty) throw ApiException(status: 400, error: 'INVALID', message: trs('Paste the list of flats first.'));
          result = await api.importCsv(_csv.text);
      }
      if (mounted) Navigator.of(context).pop(result);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  Widget _number(TextEditingController c, String label) => Expanded(
        child: TextField(
          controller: c,
          keyboardType: TextInputType.number,
          decoration: InputDecoration(labelText: trs(label)),
        ),
      );

  @override
  Widget build(BuildContext context) {
    final preview = _preview;
    return Padding(
      padding: EdgeInsets.only(bottom: MediaQuery.of(context).viewInsets.bottom),
      child: SingleChildScrollView(
        padding: const EdgeInsets.fromLTRB(JanSpace.md, 0, JanSpace.md, JanSpace.lg),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const Text('Add flats', style: TextStyle(fontSize: 20, fontWeight: FontWeight.w800)),
            const SizedBox(height: JanSpace.sm),
            SegmentedButton<_AddMode>(
              segments: const [
                ButtonSegment(value: _AddMode.floors, label: Text('By floor'), icon: Icon(Icons.stairs_outlined)),
                ButtonSegment(value: _AddMode.series, label: Text('Number series'), icon: Icon(Icons.format_list_numbered)),
                ButtonSegment(value: _AddMode.csv, label: Text('Paste list'), icon: Icon(Icons.table_rows_outlined)),
              ],
              selected: {_mode},
              onSelectionChanged: (s) => setState(() {
                _mode = s.first;
                if (_mode == _AddMode.series && _prefix.text == 'A-') _prefix.text = 'V-';
                if (_mode == _AddMode.floors && _prefix.text == 'V-') _prefix.text = 'A-';
              }),
            ),
            const SizedBox(height: JanSpace.md),
            if (_mode != _AddMode.csv) ...[
              DropdownButtonFormField<String?>(
                initialValue: _blockId,
                decoration: InputDecoration(labelText: trs('Block')),
                items: [
                  const DropdownMenuItem<String?>(value: null, child: Text('No block')),
                  for (final b in widget.blocks) DropdownMenuItem<String?>(value: b.blockId, child: Text(b.name)),
                ],
                onChanged: (v) => setState(() => _blockId = v),
              ),
              const SizedBox(height: JanSpace.sm),
              TextField(
                controller: _prefix,
                decoration: InputDecoration(labelText: trs('Label starts with'), hintText: 'A-'),
              ),
              const SizedBox(height: JanSpace.sm),
            ],
            if (_mode == _AddMode.floors)
              Row(children: [
                _number(_from, 'From floor'),
                const SizedBox(width: JanSpace.xs),
                _number(_to, 'To floor'),
                const SizedBox(width: JanSpace.xs),
                _number(_perFloor, 'Flats per floor'),
              ]),
            if (_mode == _AddMode.series) ...[
              Row(children: [
                _number(_start, 'First number'),
                const SizedBox(width: JanSpace.xs),
                _number(_end, 'Last number'),
              ]),
              const SizedBox(height: JanSpace.sm),
              DropdownButtonFormField<String>(
                initialValue: _seriesType,
                decoration: InputDecoration(labelText: trs('Type')),
                items: const [
                  DropdownMenuItem(value: 'VILLA', child: Text('Villa')),
                  DropdownMenuItem(value: 'FLAT', child: Text('Flat')),
                  DropdownMenuItem(value: 'SHOP', child: Text('Shop')),
                ],
                onChanged: (v) => setState(() => _seriesType = v ?? 'VILLA'),
              ),
            ],
            if (_mode == _AddMode.csv) ...[
              const JanBanner(
                message: 'One flat per line: label,block,type,floor. Only the label is required. A first line with the word label is skipped. Blocks that do not exist yet are created.',
              ),
              const SizedBox(height: JanSpace.sm),
              TextField(
                controller: _csv,
                minLines: 6,
                maxLines: 12,
                style: const TextStyle(fontFamily: 'monospace'),
                decoration: const InputDecoration(
                  border: OutlineInputBorder(),
                  hintText: 'label,block,type,floor\nA-101,Tower A,FLAT,1\nV-12,,VILLA,',
                ),
              ),
            ],
            if (_mode != _AddMode.csv) ...[
              const SizedBox(height: JanSpace.md),
              if (preview == null)
                const Text('Check the numbers to see a preview.', style: TextStyle(color: JanColors.muted))
              else
                JanCard(
                  color: JanColors.surfaceAlt,
                  elevated: false,
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text('{0} flats will be added'.replaceAll('{0}', '${preview.length}'),
                          style: const TextStyle(fontWeight: FontWeight.w700)),
                      const SizedBox(height: JanSpace.xxs),
                      Text(
                        preview.length <= 6
                            ? preview.join(', ')
                            : '${preview.take(4).join(', ')} ... ${preview.last}',
                        style: const TextStyle(color: JanColors.muted),
                      ),
                    ],
                  ),
                ),
            ],
            if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
            const SizedBox(height: JanSpace.md),
            FilledButton(
              onPressed: _saving ? null : _save,
              child: Text(_saving ? 'Saving...' : 'Add flats'),
            ),
          ],
        ),
      ),
    );
  }
}

class _BulkResultDialog extends StatelessWidget {
  final BulkUnitsResult result;
  const _BulkResultDialog({required this.result});

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: const Text('Flats added'),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text('Added: {0}'.replaceAll('{0}', '${result.created}')),
            Text('Already there, skipped: {0}'.replaceAll('{0}', '${result.skipped}')),
            if (result.blocksCreated > 0) Text('New blocks: {0}'.replaceAll('{0}', '${result.blocksCreated}')),
            if (result.errors.isNotEmpty) ...[
              const SizedBox(height: JanSpace.sm),
              const Text('Lines not added:', style: TextStyle(fontWeight: FontWeight.w700)),
              for (final e in result.errors.take(20)) Text(e, style: const TextStyle(color: JanColors.error)),
              if (result.errors.length > 20)
                Text('and {0} more'.replaceAll('{0}', '${result.errors.length - 20}')),
            ],
          ],
        ),
      ),
      actions: [
        FilledButton(onPressed: () => Navigator.of(context).pop(), child: const Text('Done')),
      ],
    );
  }
}
