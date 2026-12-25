import 'package:flutter/material.dart' hide Text;

import '../../../core/mobile_number.dart';
import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../society_api.dart';
import 'gate_api.dart';
import 'gate_widgets.dart';

/// Gate block list. Guards see who must not be let in; the Society Admin adds
/// a mobile number and/or a vehicle number with a reason, and lifts blocks.
class BlocklistScreen extends StatefulWidget {
  const BlocklistScreen({super.key});

  @override
  State<BlocklistScreen> createState() => _BlocklistScreenState();
}

class _BlocklistScreenState extends State<BlocklistScreen> {
  late Future<List<GateBlock>> _future = GateApi.instance.blocks();

  bool get _admin => SocietySession.instance.isAdmin;

  void _reload() => setState(() => _future = GateApi.instance.blocks());

  Future<void> _add() async {
    final added = await showDialog<bool>(context: context, builder: (_) => const _AddBlockDialog());
    if (added == true) _reload();
  }

  Future<void> _remove(GateBlock b) async {
    try {
      await GateApi.instance.removeBlock(b.blockId);
      _reload();
    } on ApiException catch (e) {
      if (mounted) ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(e.message)));
    }
  }

  @override
  Widget build(BuildContext context) {
    return JanPage(
      title: 'Block list',
      maxWidth: 640,
      floatingActionButton: _admin
          ? FloatingActionButton.extended(
              onPressed: _add,
              icon: const Icon(Icons.block_rounded),
              label: const Text('Block someone'),
            )
          : null,
      body: FutureBuilder<List<GateBlock>>(
        future: _future,
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
          if (snapshot.hasError) return JanErrorState(message: snapshot.error.toString(), onRetry: _reload);
          final blocks = snapshot.data!;
          if (blocks.isEmpty) {
            return const JanEmptyState(
              icon: Icons.verified_user_outlined,
              title: 'Nobody is blocked',
              message: 'The Society Admin can block a mobile number or a vehicle number.',
            );
          }
          return ListView(
            padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.md, JanSpace.md, 96),
            children: [
              for (final b in blocks)
                Padding(
                  padding: const EdgeInsets.only(bottom: JanSpace.xs),
                  child: JanCard(
                    padding: const EdgeInsets.all(14),
                    borderRadius: JanRadius.mdAll,
                    child: Row(
                      children: [
                        const GateTile(icon: Icons.block_rounded, background: JanColors.errorLight, foreground: JanColors.error),
                        const SizedBox(width: JanSpace.sm),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                  [
                                    if (b.personName != null) b.personName!,
                                    if (b.phone != null) b.phone!,
                                    if (b.vehicleDisplay != null) b.vehicleDisplay!,
                                  ].join('  |  '),
                                  style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: JanColors.navy)),
                              Text(b.reason, style: const TextStyle(fontSize: 12.5, color: JanColors.error)),
                            ],
                          ),
                        ),
                        if (_admin)
                          IconButton(
                            tooltip: trs('Lift this block'),
                            onPressed: () => _remove(b),
                            icon: const Icon(Icons.close_rounded, color: JanColors.muted),
                          ),
                      ],
                    ),
                  ),
                ),
            ],
          );
        },
      ),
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
  final _phone = TextEditingController();
  final _plate = TextEditingController();
  final _reason = TextEditingController();
  bool _saving = false;
  String? _error;

  @override
  void dispose() {
    for (final c in [_name, _phone, _plate, _reason]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<void> _save() async {
    if (_phone.text.trim().isEmpty && _plate.text.trim().isEmpty) {
      setState(() => _error = trs('Enter a mobile number or a vehicle number to block'));
      return;
    }
    if (_reason.text.trim().length < 3) {
      setState(() => _error = trs('Write why, so guards know'));
      return;
    }
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      await GateApi.instance.addBlock(
        personName: _name.text,
        phone: _phone.text,
        vehiclePlate: cleanPlate(_plate.text),
        reason: _reason.text.trim(),
      );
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
      title: const Text('Block someone'),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            TextField(controller: _name, decoration: InputDecoration(labelText: trs('Name (optional)'))),
            const SizedBox(height: JanSpace.sm),
            TextField(
              controller: _phone,
              keyboardType: TextInputType.phone,
              inputFormatters: mobileNumberInput,
              decoration: InputDecoration(labelText: trs('Mobile number')),
            ),
            const SizedBox(height: JanSpace.sm),
            TextField(
              controller: _plate,
              textCapitalization: TextCapitalization.characters,
              decoration: InputDecoration(labelText: trs('Vehicle number'), hintText: 'UP 32 AB 1234'),
            ),
            const SizedBox(height: JanSpace.sm),
            TextField(
              controller: _reason,
              maxLength: 200,
              decoration: InputDecoration(labelText: trs('Reason guards will see')),
            ),
            if (_error != null) ErrorText(_error!),
          ],
        ),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Cancel')),
        FilledButton(onPressed: _saving ? null : _save, child: const Text('Block')),
      ],
    );
  }
}
