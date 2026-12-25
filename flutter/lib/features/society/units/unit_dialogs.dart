import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../society_api.dart';

const blockKinds = {'TOWER': 'Tower', 'PHASE': 'Phase', 'LANE': 'Lane', 'OTHER': 'Other'};
const unitTypes = {'FLAT': 'Flat', 'VILLA': 'Villa', 'SHOP': 'Shop', 'OTHER': 'Other'};

/// Adds a block, or changes [block]. Closes with true when saved.
class BlockDialog extends StatefulWidget {
  final BlockInfo? block;
  const BlockDialog({super.key, this.block});

  @override
  State<BlockDialog> createState() => _BlockDialogState();
}

class _BlockDialogState extends State<BlockDialog> {
  late final _name = TextEditingController(text: widget.block?.name);
  late String _kind = widget.block?.kind ?? 'TOWER';
  bool _saving = false;
  String? _error;

  @override
  void dispose() {
    _name.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    final name = _name.text.trim();
    if (name.isEmpty) {
      setState(() => _error = 'Enter the block name');
      return;
    }
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      final block = widget.block;
      if (block == null) {
        await SocietyApi.instance.createBlock(name, _kind);
      } else {
        await SocietyApi.instance.updateBlock(block.blockId, name, _kind);
      }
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
      title: Text(widget.block == null ? 'Add block' : 'Edit block'),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            TextField(
              controller: _name,
              autofocus: true,
              maxLength: 60,
              decoration: InputDecoration(labelText: trs('Block name'), hintText: 'Tower A'),
            ),
            const SizedBox(height: JanSpace.sm),
            DropdownButtonFormField<String>(
              initialValue: _kind,
              decoration: InputDecoration(labelText: trs('Kind')),
              items: [
                for (final e in blockKinds.entries) DropdownMenuItem(value: e.key, child: Text(e.value)),
              ],
              onChanged: (v) => setState(() => _kind = v ?? 'TOWER'),
            ),
            if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
          ],
        ),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Cancel')),
        FilledButton(onPressed: _saving ? null : _save, child: const Text('Save')),
      ],
    );
  }
}

/// Adds one unit, or changes [unit]. Closes with true when saved.
class UnitDialog extends StatefulWidget {
  final List<BlockInfo> blocks;
  final UnitOption? unit;

  /// The block a new unit starts with.
  final String? blockId;
  const UnitDialog({super.key, required this.blocks, this.unit, this.blockId});

  @override
  State<UnitDialog> createState() => _UnitDialogState();
}

class _UnitDialogState extends State<UnitDialog> {
  late final _label = TextEditingController(text: widget.unit?.label);
  late final _floor = TextEditingController(text: widget.unit?.floor?.toString());
  late String _type = widget.unit?.unitType ?? 'FLAT';
  late String? _blockId = widget.unit == null ? widget.blockId : widget.unit!.blockId;
  bool _saving = false;
  String? _error;

  @override
  void dispose() {
    _label.dispose();
    _floor.dispose();
    super.dispose();
  }

  Future<void> _save() async {
    final label = _label.text.trim();
    final floorText = _floor.text.trim();
    final floor = int.tryParse(floorText);
    if (label.isEmpty) {
      setState(() => _error = 'Enter the unit number');
      return;
    }
    if (floorText.isNotEmpty && (floor == null || floor < -5 || floor > 200)) {
      setState(() => _error = 'The floor must be a number from -5 to 200');
      return;
    }
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      await SocietyApi.instance
          .saveUnit(unitId: widget.unit?.unitId, label: label, blockId: _blockId, unitType: _type, floor: floor);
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
      title: Text(widget.unit == null ? 'Add one unit' : 'Edit unit'),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            TextField(
              controller: _label,
              autofocus: true,
              maxLength: 40,
              decoration: InputDecoration(labelText: trs('Unit number'), hintText: 'A-101'),
            ),
            const SizedBox(height: JanSpace.sm),
            DropdownButtonFormField<String?>(
              initialValue: _blockId,
              isExpanded: true,
              decoration: InputDecoration(labelText: trs('Block')),
              items: [
                const DropdownMenuItem<String?>(value: null, child: Text('No block')),
                for (final b in widget.blocks) DropdownMenuItem<String?>(value: b.blockId, child: Text(b.name)),
              ],
              onChanged: (v) => setState(() => _blockId = v),
            ),
            const SizedBox(height: JanSpace.sm),
            DropdownButtonFormField<String>(
              initialValue: _type,
              decoration: InputDecoration(labelText: trs('Type')),
              items: [
                for (final e in unitTypes.entries) DropdownMenuItem(value: e.key, child: Text(e.value)),
              ],
              onChanged: (v) => setState(() => _type = v ?? 'FLAT'),
            ),
            const SizedBox(height: JanSpace.sm),
            TextField(
              controller: _floor,
              keyboardType: const TextInputType.numberWithOptions(signed: true),
              decoration: InputDecoration(labelText: trs('Floor (optional)')),
            ),
            if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
          ],
        ),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Cancel')),
        FilledButton(onPressed: _saving ? null : _save, child: const Text('Save')),
      ],
    );
  }
}

/// Asks before deleting. Closes with true when deleted; an answer such as
/// "somebody lives in this unit" is shown in the dialog.
class DeleteDialog extends StatefulWidget {
  final String title;
  final String message;
  final Future<void> Function() onDelete;
  const DeleteDialog({super.key, required this.title, required this.message, required this.onDelete});

  @override
  State<DeleteDialog> createState() => _DeleteDialogState();
}

class _DeleteDialogState extends State<DeleteDialog> {
  bool _busy = false;
  String? _error;

  Future<void> _delete() async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await widget.onDelete();
      if (mounted) Navigator.of(context).pop(true);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: Text(widget.title),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(widget.message),
          if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
        ],
      ),
      actions: [
        TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Cancel')),
        FilledButton(
          style: FilledButton.styleFrom(backgroundColor: JanColors.error),
          onPressed: _busy ? null : _delete,
          child: const Text('Delete'),
        ),
      ],
    );
  }
}
