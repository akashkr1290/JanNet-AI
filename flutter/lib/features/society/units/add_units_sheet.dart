import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../society_api.dart';
import 'csv_file.dart' as csv_file;

enum _AddMode { floors, series, csv }

const _sample = 'label,block,type,floor\nA-101,Tower A,FLAT,1\nV-12,,VILLA,\n';

/// Adds many units at once: by floor, as a number series, or from a CSV list
/// (typed, pasted or, on the website, a file).
class AddUnitsSheet extends StatefulWidget {
  final List<BlockInfo> blocks;

  /// The block chosen in the list, if any.
  final String? blockId;
  const AddUnitsSheet({super.key, required this.blocks, this.blockId});

  @override
  State<AddUnitsSheet> createState() => _AddUnitsSheetState();
}

class _AddUnitsSheetState extends State<AddUnitsSheet> {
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
  late final void Function() _stopDrops;
  String? _error;
  List<String> _lineErrors = const [];

  @override
  void initState() {
    super.initState();
    _blockId = widget.blockId ?? (widget.blocks.isEmpty ? null : widget.blocks.first.blockId);
    _stopDrops = csv_file.listenForDrop(_useFile);
    for (final c in [_prefix, _from, _to, _perFloor, _start, _end]) {
      c.addListener(() => setState(() {}));
    }
  }

  /// Puts the file into the text box, so the list can be read before it is saved.
  void _useFile(String text) {
    if (!mounted) return;
    setState(() {
      _mode = _AddMode.csv;
      _csv.text = text;
      _error = null;
      _lineErrors = const [];
    });
  }

  Future<void> _chooseFile() async {
    final text = await csv_file.pick();
    if (text != null) _useFile(text);
  }

  @override
  void dispose() {
    _stopDrops();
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
      _lineErrors = const [];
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
      if (!mounted) return;
      if (result.errors.isEmpty) {
        Navigator.of(context).pop(result);
      } else {
        // Nothing was saved: keep the list open so the lines can be corrected.
        setState(() => _lineErrors = result.errors);
      }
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
            const Text('Add many units', style: TextStyle(fontSize: 20, fontWeight: FontWeight.w800)),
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
              if (csv_file.available) ...[
                Container(
                  padding: const EdgeInsets.all(JanSpace.md),
                  decoration: BoxDecoration(
                    color: JanColors.surfaceAlt,
                    borderRadius: JanRadius.mdAll,
                    border: Border.all(color: JanColors.border),
                  ),
                  child: Column(
                    children: [
                      Icon(Icons.upload_file_outlined, color: JanColors.primary, size: 32),
                      const SizedBox(height: JanSpace.xs),
                      const Text('Drop your CSV file here', style: TextStyle(fontWeight: FontWeight.w700)),
                      const SizedBox(height: JanSpace.xs),
                      Wrap(
                        alignment: WrapAlignment.center,
                        spacing: JanSpace.xs,
                        runSpacing: JanSpace.xs,
                        children: [
                          OutlinedButton(onPressed: _chooseFile, child: const Text('Choose file')),
                          TextButton(
                            onPressed: () => csv_file.download('units-sample.csv', _sample),
                            child: const Text('Download sample file'),
                          ),
                        ],
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: JanSpace.sm),
              ],
              TextField(
                controller: _csv,
                minLines: 6,
                maxLines: 12,
                style: const TextStyle(fontFamily: 'monospace'),
                decoration: const InputDecoration(
                  border: OutlineInputBorder(),
                  hintText: _sample,
                ),
              ),
            ],
            if (_mode != _AddMode.csv) ...[
              const SizedBox(height: JanSpace.md),
              if (preview == null)
                Text('Check the numbers to see a preview.', style: TextStyle(color: JanColors.muted))
              else
                JanCard(
                  color: JanColors.surfaceAlt,
                  elevated: false,
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text('{0} units will be added'.replaceAll('{0}', '${preview.length}'),
                          style: const TextStyle(fontWeight: FontWeight.w700)),
                      const SizedBox(height: JanSpace.xxs),
                      Text(
                        preview.length <= 6
                            ? preview.join(', ')
                            : '${preview.take(4).join(', ')} ... ${preview.last}',
                        style: TextStyle(color: JanColors.muted),
                      ),
                    ],
                  ),
                ),
            ],
            if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
            if (_lineErrors.isNotEmpty) ...[
              const SizedBox(height: JanSpace.sm),
              const Text('Nothing was added. Correct these lines and try again:',
                  style: TextStyle(fontWeight: FontWeight.w700)),
              for (final e in _lineErrors.take(20)) Text(e, style: TextStyle(color: JanColors.error)),
              if (_lineErrors.length > 20)
                Text('and {0} more'.replaceAll('{0}', '${_lineErrors.length - 20}')),
            ],
            const SizedBox(height: JanSpace.md),
            FilledButton(
              onPressed: _saving ? null : _save,
              child: Text(_saving
                  ? 'Saving...'
                  : preview == null
                      ? 'Add units'
                      : 'Add {0} units'.replaceAll('{0}', '${preview.length}')),
            ),
          ],
        ),
      ),
    );
  }
}

/// How many units were added, after a successful save.
class BulkResultDialog extends StatelessWidget {
  final BulkUnitsResult result;
  const BulkResultDialog({super.key, required this.result});

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: const Text('Units added'),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('Added: {0}'.replaceAll('{0}', '${result.created}')),
          Text('Already there, skipped: {0}'.replaceAll('{0}', '${result.skipped}')),
          if (result.blocksCreated > 0) Text('New blocks: {0}'.replaceAll('{0}', '${result.blocksCreated}')),
        ],
      ),
      actions: [
        FilledButton(onPressed: () => Navigator.of(context).pop(), child: const Text('Done')),
      ],
    );
  }
}
