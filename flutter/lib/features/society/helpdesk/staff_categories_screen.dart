import 'package:flutter/material.dart' hide Text;
import 'package:flutter/services.dart';

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import 'helpdesk_api.dart';
import 'helpdesk_widgets.dart';

/// Society Admin: which work each worker does (a table to tick), and the list
/// of categories with their time limits. A new complaint suggests the worker
/// of its category with the fewest open jobs.
class StaffCategoriesScreen extends StatefulWidget {
  const StaffCategoriesScreen({super.key});

  @override
  State<StaffCategoriesScreen> createState() => _StaffCategoriesScreenState();
}

class _StaffCategoriesScreenState extends State<StaffCategoriesScreen> {
  late Future<void> _future = _load();
  List<HelpdeskCategory> _categories = const [];
  List<WorkerOption> _workers = const [];

  /// Workers whose ticks are being saved.
  final Set<String> _saving = {};
  String? _error;

  Future<void> _load() async {
    final categories = await HelpdeskApi.instance.categories();
    final workers = await HelpdeskApi.instance.workers();
    // By name, so rows do not jump when the number of jobs changes.
    workers.sort((a, b) => a.name.toLowerCase().compareTo(b.name.toLowerCase()));
    _categories = categories;
    _workers = workers;
  }

  void _reload() => setState(() {
        _error = null;
        _future = _load();
      });

  Future<void> _tick(WorkerOption worker, String code, bool on) async {
    setState(() {
      _saving.add(worker.membershipId);
      _error = null;
    });
    try {
      final codes = {...worker.trades};
      on ? codes.add(code) : codes.remove(code);
      final saved = await HelpdeskApi.instance.setTrades(worker.membershipId, codes.toList());
      if (!mounted) return;
      setState(() => _workers = [for (final w in _workers) w.membershipId == saved.membershipId ? saved : w]);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _saving.remove(worker.membershipId));
    }
  }

  Future<void> _edit([HelpdeskCategory? category]) async {
    final done = await showDialog<String>(
      context: context,
      builder: (_) => CategoryDialog(
        category: category,
        onSave: (name, hours) =>
            HelpdeskApi.instance.saveCategory(code: category?.code, name: name, slaHours: hours),
        onRemove: () => HelpdeskApi.instance.removeCategory(category!.code),
      ),
    );
    if (done == null || !mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(done)));
    _reload();
  }

  Widget _categoryRow(HelpdeskCategory c) {
    final staff = _workers.where((w) => w.trades.contains(c.code)).length;
    final who = staff == 0 ? trs('No staff yet') : trs('{0} staff').replaceAll('{0}', '$staff');
    final hours = trs('fix in {0} hours').replaceAll('{0}', '${c.slaHours}');
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.xs),
      child: JanCard(
        onTap: () => _edit(c),
        child: Row(
          children: [
            CategoryTile(code: c.code, size: 40),
            const SizedBox(width: JanSpace.sm),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(c.name, style: const TextStyle(fontWeight: FontWeight.w700)),
                  Text('$who, $hours',
                      style: TextStyle(color: staff == 0 ? JanColors.amberDark : JanColors.muted)),
                ],
              ),
            ),
            Icon(Icons.edit_outlined, color: JanColors.muted),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return JanPage(
      title: 'Define Staff Categories',
      maxWidth: 1000,
      body: FutureBuilder<void>(
        future: _future,
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
          if (snapshot.hasError) return JanErrorState(message: snapshot.error.toString(), onRetry: _reload);
          return ListView(
            padding: const EdgeInsets.all(JanSpace.md),
            children: [
              Text('Tick the work each person can do. A new complaint suggests the right person with the fewest open jobs.',
                  style: TextStyle(color: JanColors.muted)),
              const SizedBox(height: JanSpace.md),
              if (_error != null) ...[ErrorText(_error!), const SizedBox(height: JanSpace.sm)],
              if (_workers.isEmpty)
                const JanBanner(message: 'No workers yet. Invite them under Manage Facility Staff.')
              else
                SkillTable(categories: _categories, workers: _workers, saving: _saving, onTick: _tick),
              const JanSectionHeader(title: 'Categories'),
              for (final c in _categories) _categoryRow(c),
              const SizedBox(height: JanSpace.xs),
              Align(
                alignment: Alignment.centerLeft,
                child: FilledButton.icon(
                  onPressed: _edit,
                  icon: const Icon(Icons.add_rounded),
                  label: const Text('Add category'),
                ),
              ),
            ],
          );
        },
      ),
    );
  }
}

/// Workers down, categories across, a tick where a worker does that work. The
/// names stay in place while the categories scroll sideways on a phone.
class SkillTable extends StatelessWidget {
  final List<HelpdeskCategory> categories;
  final List<WorkerOption> workers;

  /// Membership ids of the workers that cannot be changed right now.
  final Set<String> saving;
  final void Function(WorkerOption worker, String categoryCode, bool on) onTick;

  const SkillTable({
    super.key,
    required this.categories,
    required this.workers,
    this.saving = const {},
    required this.onTick,
  });

  @override
  Widget build(BuildContext context) {
    // Both halves have rows of the same height, also with large text.
    final text = MediaQuery.textScalerOf(context);
    final headHeight = text.scale(16) * 2.4 + 16;
    final rowHeight = text.scale(16) * 2.6 + 18;
    final columnWidth = text.scale(16) * 5 + 30;
    final line = BorderSide(color: JanColors.divider);

    Widget cell({required double height, double? width, required Widget child, bool head = false, bool start = false}) =>
        Container(
          height: height,
          width: width,
          alignment: start ? AlignmentDirectional.centerStart : Alignment.center,
          padding: EdgeInsets.symmetric(horizontal: start ? JanSpace.sm : 6),
          decoration: BoxDecoration(color: head ? JanColors.surfaceAlt : JanColors.card, border: Border(bottom: line)),
          child: child,
        );

    Text heading(String name) => Text(
          name,
          maxLines: 2,
          overflow: TextOverflow.ellipsis,
          textAlign: TextAlign.center,
          style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w700),
        );

    String jobs(WorkerOption w) =>
        w.openJobs == 1 ? trs('1 open job') : trs('{0} open jobs').replaceAll('{0}', '${w.openJobs}');

    return LayoutBuilder(
      builder: (context, box) {
        final nameWidth = (box.maxWidth * 0.36).clamp(120.0, 240.0);
        return ClipRRect(
          borderRadius: JanRadius.mdAll,
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SizedBox(
                width: nameWidth,
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    cell(height: headHeight, head: true, start: true, child: heading('Staff')),
                    for (final w in workers)
                      cell(
                        height: rowHeight,
                        start: true,
                        child: Column(
                          mainAxisAlignment: MainAxisAlignment.center,
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(w.name,
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700)),
                            Text(jobs(w),
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: TextStyle(fontSize: 13, color: JanColors.muted)),
                          ],
                        ),
                      ),
                  ],
                ),
              ),
              Expanded(
                child: SingleChildScrollView(
                  scrollDirection: Axis.horizontal,
                  child: Column(
                    children: [
                      Row(
                        children: [
                          for (final c in categories)
                            cell(height: headHeight, width: columnWidth, head: true, child: heading(c.name)),
                        ],
                      ),
                      for (final w in workers)
                        Row(
                          children: [
                            for (final c in categories)
                              cell(
                                height: rowHeight,
                                width: columnWidth,
                                child: Checkbox(
                                  value: w.trades.contains(c.code),
                                  semanticLabel: '${w.name}, ${trs(c.name)}',
                                  onChanged: saving.contains(w.membershipId)
                                      ? null
                                      : (on) => onTick(w, c.code, on ?? false),
                                ),
                              ),
                          ],
                        ),
                    ],
                  ),
                ),
              ),
            ],
          ),
        );
      },
    );
  }
}

/// Adds a category, or changes or removes one. Closes with the message to show.
class CategoryDialog extends StatefulWidget {
  final HelpdeskCategory? category;
  final Future<void> Function(String name, int slaHours) onSave;
  final Future<void> Function() onRemove;
  const CategoryDialog({super.key, this.category, required this.onSave, required this.onRemove});

  @override
  State<CategoryDialog> createState() => _CategoryDialogState();
}

class _CategoryDialogState extends State<CategoryDialog> {
  static const _maxHours = 720;

  late final _name = TextEditingController(text: _isOther ? trs(widget.category!.name) : widget.category?.name);
  late final _hours = TextEditingController(text: '${widget.category?.slaHours ?? 24}');
  bool _saving = false;
  bool _askRemove = false;
  String? _error;

  /// "Other" takes everything that fits nowhere else, so it stays.
  bool get _isOther => widget.category?.code == 'OTHER';

  @override
  void dispose() {
    _name.dispose();
    _hours.dispose();
    super.dispose();
  }

  Future<void> _run(Future<void> Function() action, String done) async {
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      await action();
      if (mounted) Navigator.of(context).pop(done);
    } on ApiException catch (e) {
      if (mounted) {
        setState(() {
          _error = e.message;
          _askRemove = false;
        });
      }
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  void _save() {
    final name = _isOther ? widget.category!.name : _name.text.trim();
    final hours = int.tryParse(_hours.text) ?? 0;
    if (name.length < 2) {
      setState(() => _error = 'Enter a name for the category');
    } else if (hours < 1 || hours > _maxHours) {
      setState(() => _error = 'The time limit is 1 to 720 hours');
    } else {
      _run(() => widget.onSave(name, hours), widget.category == null ? 'Category added' : 'Category saved');
    }
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: Text(widget.category == null ? 'Add category' : 'Change category'),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            TextField(
              controller: _name,
              enabled: !_isOther,
              maxLength: 40,
              textCapitalization: TextCapitalization.sentences,
              decoration: InputDecoration(labelText: trs('Name of the work'), hintText: trs('Example: Pest control')),
            ),
            const SizedBox(height: JanSpace.xs),
            TextField(
              controller: _hours,
              keyboardType: TextInputType.number,
              inputFormatters: [FilteringTextInputFormatter.digitsOnly, LengthLimitingTextInputFormatter(3)],
              decoration: InputDecoration(
                labelText: trs('Fix within (hours)'),
                helperText: trs('After this time you are told that the complaint is late.'),
                helperMaxLines: 2,
              ),
            ),
            if (widget.category != null && !_isOther) ...[
              const SizedBox(height: JanSpace.sm),
              if (_askRemove) ...[
                Text('Remove this category? It is taken from every worker. Old complaints keep it.',
                    style: TextStyle(color: JanColors.error)),
                TextButton(
                  onPressed: _saving ? null : () => _run(widget.onRemove, 'Category removed'),
                  child: Text('Yes, remove', style: TextStyle(color: JanColors.error)),
                ),
              ] else
                TextButton.icon(
                  onPressed: _saving ? null : () => setState(() => _askRemove = true),
                  icon: Icon(Icons.delete_outline_rounded, color: JanColors.error),
                  label: Text('Remove category', style: TextStyle(color: JanColors.error)),
                ),
            ],
            if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
          ],
        ),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.of(context).pop(), child: const Text('Cancel')),
        FilledButton(onPressed: _saving ? null : _save, child: Text(_saving ? 'Saving...' : 'Save')),
      ],
    );
  }
}
