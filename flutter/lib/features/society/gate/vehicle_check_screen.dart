import 'package:flutter/material.dart' hide Text;
import 'package:image_picker/image_picker.dart';

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../../complaints/picked_photo.dart';
import '../helpdesk/helpdesk_widgets.dart';
import 'gate_api.dart';
import 'gate_widgets.dart';
import 'log_visitor_screen.dart';

/// Guard: a vehicle at the gate (Figma "Guard: Vehicle at the gate"). Type the
/// number or photograph the plate (read by AI, photo not stored): a
/// resident's own vehicle goes in at once, a vehicle inside can be marked out,
/// a blocked one is shown in red, anything else is logged as a visitor.
class VehicleCheckScreen extends StatefulWidget {
  const VehicleCheckScreen({super.key});

  @override
  State<VehicleCheckScreen> createState() => _VehicleCheckScreenState();
}

class _VehicleCheckScreenState extends State<VehicleCheckScreen> {
  final _plate = TextEditingController();
  VehicleCheck? _check;
  String? _readNote;
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _plate.dispose();
    super.dispose();
  }

  Future<void> _run(Future<void> Function() work) async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await work();
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _checkTyped() async {
    final plate = cleanPlate(_plate.text);
    if (plate.length < 4) {
      setState(() => _error = trs('Enter the vehicle number, for example UP32AB1234'));
      return;
    }
    await _run(() async {
      final check = await GateApi.instance.checkVehicle(plate);
      if (mounted) {
        setState(() {
          _check = check;
          _readNote = null;
        });
      }
    });
  }

  Future<PickedPhoto?> _takePhoto() async {
    try {
      final file = await ImagePicker().pickImage(source: ImageSource.camera, imageQuality: 80, maxWidth: 1600, maxHeight: 1600);
      if (file == null) return null;
      return await PickedPhoto.fromXFile(file);
    } catch (_) {
      if (mounted) setState(() => _error = trs('Could not open the camera or gallery.'));
      return null;
    }
  }

  Future<void> _photo() async {
    final picked = await _takePhoto();
    if (picked == null || !mounted) return;
    await _run(() async {
      final read = await GateApi.instance.readPlate(picked.upload);
      if (!mounted) return;
      final check = read.check;
      setState(() {
        _check = check;
        if (check != null) {
          _plate.text = check.display;
          _readNote = trs('Read from the photo: {0}. Check it matches the plate.').replaceAll('{0}', check.display);
        } else {
          _readNote = null;
          _error = trs(read.readStatus == 'NO_PLATE'
              ? 'No number plate found in the photo. Type the number.'
              : 'Reading plates is not available now. Type the number.');
        }
      });
    });
  }

  Future<void> _letIn(VehicleCheck check) => _run(() async {
        await GateApi.instance.vehicleIn(check.plate);
        if (!mounted) return;
        ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('{0} let in'.replaceAll('{0}', check.display))));
        Navigator.of(context).pop(true);
      });

  Future<void> _markExit(GateEntry entry, VehicleCheck check) => _run(() async {
        await GateApi.instance.markExit(entry.entryId);
        if (!mounted) return;
        ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text('{0} went out'.replaceAll('{0}', check.display))));
        Navigator.of(context).pop(true);
      });

  Future<void> _logVisitor() async {
    final entry = await Navigator.of(context).push<GateEntry>(MaterialPageRoute(builder: (_) => const LogVisitorScreen()));
    if (entry != null && mounted) Navigator.of(context).pop(true);
  }

  @override
  Widget build(BuildContext context) {
    final check = _check;
    return JanPage(
      title: 'Vehicle',
      maxWidth: 640,
      body: ListView(
        padding: const EdgeInsets.all(JanSpace.md),
        children: [
          TextField(
            controller: _plate,
            autofocus: true,
            textCapitalization: TextCapitalization.characters,
            textInputAction: TextInputAction.search,
            onSubmitted: (_) => _checkTyped(),
            style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w700, letterSpacing: 1),
            decoration: InputDecoration(
              labelText: trs('Vehicle number'),
              hintText: 'UP 32 AB 1234',
              suffixIcon: IconButton(
                tooltip: trs('Read the number from a photo'),
                onPressed: _busy ? null : _photo,
                icon: const Icon(Icons.photo_camera_outlined),
              ),
            ),
          ),
          const SizedBox(height: JanSpace.sm),
          OutlinedButton.icon(
            onPressed: _busy ? null : _checkTyped,
            icon: const Icon(Icons.search_rounded),
            label: const Text('Check'),
          ),
          if (_busy) const Padding(padding: EdgeInsets.only(top: JanSpace.sm), child: LinearProgressIndicator()),
          if (_readNote != null) ...[
            const SizedBox(height: JanSpace.sm),
            AiNote(text: _readNote!, background: JanColors.primaryLight, foreground: JanColors.navy),
          ],
          if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
          if (check != null) ...[
            const SizedBox(height: JanSpace.md),
            if (check.blocked)
              Container(
                padding: const EdgeInsets.all(14),
                decoration: BoxDecoration(color: JanColors.errorLight, borderRadius: BorderRadius.circular(14)),
                child: Row(
                  children: [
                    const Icon(Icons.block_rounded, color: JanColors.error),
                    const SizedBox(width: JanSpace.sm),
                    Expanded(
                      child: Text(
                        trs('{0} is blocked by the Society Admin: {1}. Do not let it in.')
                            .replaceAll('{0}', check.display)
                            .replaceAll('{1}', check.blockedReason!),
                        style: const TextStyle(color: JanColors.error, fontWeight: FontWeight.w600),
                      ),
                    ),
                  ],
                ),
              )
            else if (check.insideEntry != null)
              JanCard(
                padding: const EdgeInsets.all(14),
                borderRadius: JanRadius.mdAll,
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    Text('{0} is inside now'.replaceAll('{0}', check.display),
                        style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800, color: JanColors.navy)),
                    Text([
                      if (check.insideEntry!.unitLabel != null) check.insideEntry!.unitLabel!,
                      trs('In {0}').replaceAll('{0}', clockTime(check.insideEntry!.enteredAt)),
                    ].join('  |  '), style: const TextStyle(color: JanColors.muted)),
                    const SizedBox(height: JanSpace.sm),
                    FilledButton(
                      onPressed: _busy ? null : () => _markExit(check.insideEntry!, check),
                      child: const Text('Mark exit'),
                    ),
                  ],
                ),
              )
            else if (check.residentVehicle != null)
              JanCard(
                padding: const EdgeInsets.all(14),
                borderRadius: JanRadius.mdAll,
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    Row(
                      children: [
                        const GateTile(icon: Icons.verified_rounded, background: JanColors.tealLight, foreground: JanColors.teal, size: 44),
                        const SizedBox(width: JanSpace.sm),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              const Text('Resident vehicle',
                                  style: TextStyle(fontSize: 16, fontWeight: FontWeight.w800, color: JanColors.navy)),
                              Text([
                                if (check.residentVehicle!.unitLabel != null) check.residentVehicle!.unitLabel!,
                                trs(ResidentVehicle.typeLabel(check.residentVehicle!.vehicleType)),
                                if (check.residentVehicle!.note != null) check.residentVehicle!.note!,
                              ].join('  |  '), style: const TextStyle(color: JanColors.muted)),
                            ],
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: JanSpace.sm),
                    FilledButton(onPressed: _busy ? null : () => _letIn(check), child: const Text('Let in')),
                  ],
                ),
              )
            else
              JanCard(
                padding: const EdgeInsets.all(14),
                borderRadius: JanRadius.mdAll,
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    Text('{0} is not a resident vehicle'.replaceAll('{0}', check.display),
                        style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800, color: JanColors.navy)),
                    const Text('Log it as a visitor and ask the flat.', style: TextStyle(color: JanColors.muted)),
                    const SizedBox(height: JanSpace.sm),
                    FilledButton(onPressed: _logVisitor, child: const Text('Log visitor')),
                  ],
                ),
              ),
          ],
        ],
      ),
    );
  }
}
