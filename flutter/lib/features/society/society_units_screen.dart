import 'dart:async';

import 'package:flutter/material.dart' hide Text;

import '../../core/l10n/tr_text.dart';
import '../../core/theme/jan_tokens.dart';
import '../../core/widgets/jan_states.dart';
import '../../core/widgets/jan_surfaces.dart';
import 'society_api.dart';
import 'units/add_units_sheet.dart';
import 'units/unit_dialogs.dart';

/// Society Admin: Manage Blocks and Units. One list of all units (a table on
/// wide screens, cards on a phone) with a block filter and a search. Units
/// are added one by one or many at once, and every block and unit can be
/// edited or deleted.
class SocietyUnitsScreen extends StatefulWidget {
  /// True when shown as a tab inside the society home (no own app bar).
  final bool embedded;
  const SocietyUnitsScreen({super.key, this.embedded = false});

  @override
  State<SocietyUnitsScreen> createState() => _SocietyUnitsScreenState();
}

class _SocietyUnitsScreenState extends State<SocietyUnitsScreen> {
  final _search = TextEditingController();
  Timer? _typing;

  List<BlockInfo>? _blocks;
  List<UnitOption> _units = const [];
  Object? _error;
  bool _loading = true;

  /// A block id, [SocietyApi.noBlock], or null for all units.
  String? _filter;

  /// Answers of an older filter or search are ignored.
  int _request = 0;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _typing?.cancel();
    _search.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    final request = ++_request;
    setState(() => _loading = true);
    try {
      final blocks = await SocietyApi.instance.blocks();
      final units = await SocietyApi.instance.units(blockId: _filter, query: _search.text.trim());
      if (!mounted || request != _request) return;
      setState(() {
        _blocks = blocks;
        _units = units;
        _error = null;
        _loading = false;
      });
    } catch (e) {
      if (!mounted || request != _request) return;
      setState(() {
        _error = e;
        _loading = false;
      });
    }
  }

  void _choose(String? filter) {
    _filter = filter;
    _load();
  }

  void _searchChanged(String _) {
    _typing?.cancel();
    _typing = Timer(const Duration(milliseconds: 350), _load);
  }

  BlockInfo? get _block => _blocks?.where((b) => b.blockId == _filter).firstOrNull;

  Future<void> _open(Widget dialog) async {
    final changed = await showDialog<bool>(context: context, builder: (_) => dialog);
    if (changed == true && mounted) await _load();
  }

  Future<void> _addMany() async {
    final result = await showModalBottomSheet<BulkUnitsResult>(
      context: context,
      isScrollControlled: true,
      showDragHandle: true,
      builder: (_) => AddUnitsSheet(blocks: _blocks ?? const [], blockId: _block?.blockId),
    );
    if (result == null || !mounted) return;
    unawaited(_load());
    await showDialog<void>(context: context, builder: (_) => BulkResultDialog(result: result));
  }

  void _deleteBlock(BlockInfo block) => _open(DeleteDialog(
        title: 'Delete block?',
        message: '{0} will be deleted. A block that still has units cannot be deleted.'.replaceAll('{0}', block.name),
        onDelete: () async {
          await SocietyApi.instance.deleteBlock(block.blockId);
          _filter = null;
        },
      ));

  void _deleteUnit(UnitOption unit) => _open(DeleteDialog(
        title: 'Delete unit?',
        message: '{0} will be deleted. Its old complaints and visitor records are kept.'.replaceAll('{0}', unit.label),
        onDelete: () => SocietyApi.instance.deleteUnit(unit.unitId),
      ));

  Widget _filterChip(String label, String? value) => ChoiceChip(
        label: Text(label),
        selected: _filter == value,
        onSelected: (_) => _choose(value),
      );

  Widget _controls(List<BlockInfo> blocks) {
    final block = _block;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Wrap(
          spacing: JanSpace.xs,
          runSpacing: JanSpace.xs,
          children: [
            FilledButton.icon(
              onPressed: _addMany,
              icon: const Icon(Icons.add_home_work_outlined),
              label: const Text('Add many units'),
            ),
            OutlinedButton.icon(
              onPressed: () => _open(UnitDialog(blocks: blocks, blockId: block?.blockId)),
              icon: const Icon(Icons.add_rounded),
              label: const Text('Add one unit'),
            ),
            OutlinedButton.icon(
              onPressed: () => _open(const BlockDialog()),
              icon: const Icon(Icons.domain_add_outlined),
              label: const Text('Add block'),
            ),
          ],
        ),
        const SizedBox(height: JanSpace.md),
        TextField(
          controller: _search,
          onChanged: _searchChanged,
          decoration: InputDecoration(
            prefixIcon: const Icon(Icons.search_rounded),
            hintText: trs('Search a unit'),
          ),
        ),
        const SizedBox(height: JanSpace.sm),
        Wrap(
          spacing: JanSpace.xs,
          runSpacing: JanSpace.xs,
          children: [
            _filterChip('All blocks', null),
            for (final b in blocks) _filterChip(b.name, b.blockId),
            _filterChip('No block', SocietyApi.noBlock),
          ],
        ),
        if (block != null) ...[
          const SizedBox(height: JanSpace.sm),
          Wrap(
            crossAxisAlignment: WrapCrossAlignment.center,
            spacing: JanSpace.xs,
            children: [
              Text(blockKinds[block.kind] ?? block.kind, style: TextStyle(color: JanColors.muted)),
              Text(block.name, style: TextStyle(fontWeight: FontWeight.w800, color: JanColors.navy)),
              Text('{0} units'.replaceAll('{0}', '${block.unitCount}'), style: TextStyle(color: JanColors.muted)),
              TextButton.icon(
                onPressed: () => _open(BlockDialog(block: block)),
                icon: const Icon(Icons.edit_outlined, size: 18),
                label: const Text('Edit block'),
              ),
              TextButton.icon(
                style: TextButton.styleFrom(foregroundColor: JanColors.error),
                onPressed: () => _deleteBlock(block),
                icon: const Icon(Icons.delete_outline_rounded, size: 18),
                label: const Text('Delete block'),
              ),
            ],
          ),
        ],
        const SizedBox(height: JanSpace.md),
        SizedBox(height: 4, child: _loading ? const LinearProgressIndicator() : null),
      ],
    );
  }

  Widget _list(List<BlockInfo> blocks) {
    return LayoutBuilder(builder: (context, constraints) {
      final wide = constraints.maxWidth >= 760;
      return CustomScrollView(
        slivers: [
          SliverPadding(
            padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.md, JanSpace.md, 0),
            sliver: SliverToBoxAdapter(child: _controls(blocks)),
          ),
          if (_error != null)
            SliverPadding(
              padding: const EdgeInsets.all(JanSpace.md),
              sliver: SliverToBoxAdapter(child: JanBanner(message: _error.toString(), tone: JanBannerTone.error)),
            ),
          if (_units.isEmpty && !_loading && _error == null)
            SliverPadding(
              padding: const EdgeInsets.all(JanSpace.lg),
              sliver: SliverToBoxAdapter(
                child: Text(
                  _search.text.trim().isEmpty && _filter == null
                      ? 'No units yet. Add a block (tower, phase or lane), then add its units. A villa society can add villas without blocks.'
                      : 'No unit found.',
                  textAlign: TextAlign.center,
                  style: TextStyle(color: JanColors.muted, height: 1.45),
                ),
              ),
            ),
          SliverPadding(
            padding: const EdgeInsets.symmetric(horizontal: JanSpace.md),
            sliver: SliverList.builder(
              itemCount: _units.isEmpty ? 0 : _units.length + (wide ? 1 : 0),
              itemBuilder: (context, i) {
                if (wide && i == 0) return const _TableHead();
                final unit = _units[wide ? i - 1 : i];
                void edit() => _open(UnitDialog(blocks: blocks, unit: unit));
                void delete() => _deleteUnit(unit);
                return wide
                    ? _TableRow(unit: unit, onEdit: edit, onDelete: delete)
                    : _UnitCard(unit: unit, onEdit: edit, onDelete: delete);
              },
            ),
          ),
          SliverPadding(
            padding: const EdgeInsets.all(JanSpace.md),
            sliver: SliverToBoxAdapter(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  if (_units.length >= SocietyApi.maxUnits)
                    Text('Only the first {0} units are shown. Choose a block or search.'
                        .replaceAll('{0}', '${SocietyApi.maxUnits}')),
                  Text(
                    'A unit with residents cannot be deleted. Remove its residents first. Old complaints and visitor records of a deleted unit are kept.',
                    style: TextStyle(color: JanColors.muted, fontSize: 13.5, height: 1.4),
                  ),
                ],
              ),
            ),
          ),
        ],
      );
    });
  }

  @override
  Widget build(BuildContext context) {
    final blocks = _blocks;
    final Widget body;
    if (blocks != null) {
      body = _list(blocks);
    } else if (_error != null) {
      body = JanErrorState(message: _error.toString(), onRetry: _load);
    } else {
      body = const JanLoadingView();
    }
    if (widget.embedded) return body;
    return JanPage(title: 'Manage Blocks and Units', body: body);
  }
}

String _residents(UnitOption unit) {
  final living = unit.residents ?? 0, waiting = unit.waiting ?? 0;
  return [
    living == 0 ? trs('Empty') : trs('{0} living here'.replaceAll('{0}', '$living')),
    if (waiting > 0) trs('{0} waiting for approval'.replaceAll('{0}', '$waiting')),
  ].join(', ');
}

class _TableHead extends StatelessWidget {
  const _TableHead();

  @override
  Widget build(BuildContext context) {
    final style = TextStyle(fontWeight: FontWeight.w700, color: JanColors.navy);
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: JanSpace.md, vertical: JanSpace.sm),
      decoration: BoxDecoration(
        color: JanColors.inset,
        borderRadius: const BorderRadius.vertical(top: Radius.circular(JanRadius.md)),
      ),
      child: _columns(
        Text('Unit', style: style),
        Text('Block', style: style),
        Text('Type', style: style),
        Text('Floor', style: style),
        Text('Residents', style: style),
        Text('Actions', style: style),
      ),
    );
  }
}

Widget _columns(Widget unit, Widget block, Widget type, Widget floor, Widget residents, Widget actions) => Row(
      children: [
        Expanded(flex: 14, child: unit),
        Expanded(flex: 18, child: block),
        Expanded(flex: 10, child: type),
        Expanded(flex: 8, child: floor),
        Expanded(flex: 24, child: residents),
        SizedBox(width: 220, child: Align(alignment: Alignment.centerRight, child: actions)),
      ],
    );

class _TableRow extends StatelessWidget {
  final UnitOption unit;
  final VoidCallback onEdit;
  final VoidCallback onDelete;
  const _TableRow({required this.unit, required this.onEdit, required this.onDelete});

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: JanSpace.md, vertical: JanSpace.xs),
      decoration: BoxDecoration(
        color: JanColors.surface,
        border: Border(bottom: BorderSide(color: JanColors.divider)),
      ),
      child: _columns(
        Text(unit.label, style: TextStyle(fontWeight: FontWeight.w700, color: JanColors.navy)),
        Text(unit.blockName ?? 'No block'),
        Text(unitTypes[unit.unitType] ?? 'Flat'),
        Text(unit.floor == null ? '-' : '${unit.floor}'),
        Text(_residents(unit)),
        Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            TextButton.icon(
              onPressed: onEdit,
              icon: const Icon(Icons.edit_outlined, size: 18),
              label: const Text('Edit'),
            ),
            TextButton.icon(
              style: TextButton.styleFrom(foregroundColor: JanColors.error),
              onPressed: onDelete,
              icon: const Icon(Icons.delete_outline_rounded, size: 18),
              label: const Text('Delete'),
            ),
          ],
        ),
      ),
    );
  }
}

class _UnitCard extends StatelessWidget {
  final UnitOption unit;
  final VoidCallback onEdit;
  final VoidCallback onDelete;
  const _UnitCard({required this.unit, required this.onEdit, required this.onDelete});

  @override
  Widget build(BuildContext context) {
    final details = [
      trs(unitTypes[unit.unitType] ?? 'Flat'),
      if (unit.blockName != null) unit.blockName!,
      if (unit.floor != null) trs('floor {0}'.replaceAll('{0}', '${unit.floor}')),
      _residents(unit),
    ].join(', ');
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.xs),
      child: JanCard(
        padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.xs, JanSpace.xs, JanSpace.xs),
        child: Row(
          children: [
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(unit.label, style: TextStyle(fontWeight: FontWeight.w800, fontSize: 16, color: JanColors.navy)),
                  Text(details, style: TextStyle(color: JanColors.muted)),
                ],
              ),
            ),
            IconButton(onPressed: onEdit, tooltip: trs('Edit'), icon: const Icon(Icons.edit_outlined)),
            IconButton(
              onPressed: onDelete,
              tooltip: trs('Delete'),
              icon: Icon(Icons.delete_outline_rounded, color: JanColors.error),
            ),
          ],
        ),
      ),
    );
  }
}
