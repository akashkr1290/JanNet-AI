import 'package:flutter/material.dart' hide Text;
import 'package:image_picker/image_picker.dart';

import '../../../core/mobile_number.dart';
import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../../complaints/picked_photo.dart';
import '../helpdesk/helpdesk_widgets.dart';
import '../society_api.dart';
import 'gate_api.dart';
import 'gate_sheets.dart';

/// Guard: log a visitor and ask the flat (Figma "Guard: Log a visitor").
/// Type, name, optional mobile and company, the flat, vehicle number (typed
/// or read from a photo of the plate) and an optional photo. Returns the new
/// register row.
class LogVisitorScreen extends StatefulWidget {
  const LogVisitorScreen({super.key});

  @override
  State<LogVisitorScreen> createState() => _LogVisitorScreenState();
}

class _LogVisitorScreenState extends State<LogVisitorScreen> {
  final _name = TextEditingController();
  final _phone = TextEditingController();
  final _company = TextEditingController();
  final _plate = TextEditingController();
  String _kind = GateKind.delivery;
  int _count = 1;
  String _vehicleType = 'BIKE';
  UnitOption? _flat;
  PickedPhoto? _photo;
  bool _saving = false;
  bool _reading = false;
  String? _error;

  @override
  void dispose() {
    for (final c in [_name, _phone, _company, _plate]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<void> _pickFlat() async {
    final flat = await pickFlat(context);
    if (flat != null && mounted) setState(() => _flat = flat);
  }

  Future<PickedPhoto?> _camera() async {
    try {
      final file = await ImagePicker().pickImage(source: ImageSource.camera, imageQuality: 80, maxWidth: 1600, maxHeight: 1600);
      if (file == null) return null;
      final photo = await PickedPhoto.fromXFile(file);
      final problem = photo.validationError;
      if (problem != null) {
        if (mounted) setState(() => _error = trs(problem));
        return null;
      }
      return photo;
    } catch (_) {
      if (mounted) setState(() => _error = trs('Could not open the camera or gallery.'));
      return null;
    }
  }

  Future<void> _visitorPhoto() async {
    final photo = await _camera();
    if (photo != null && mounted) setState(() => _photo = photo);
  }

  /// Reads the plate from a photo; the photo is only read, never kept.
  Future<void> _readPlate() async {
    final photo = await _camera();
    if (photo == null || !mounted) return;
    setState(() {
      _reading = true;
      _error = null;
    });
    try {
      final read = await GateApi.instance.readPlate(photo.upload);
      if (!mounted) return;
      final check = read.check;
      if (check != null) {
        _plate.text = check.display;
        if (check.blocked) {
          setState(() => _error = trs('Blocked by the Society Admin: {0}').replaceAll('{0}', check.blockedReason!));
        }
      } else {
        setState(() => _error = trs(read.readStatus == 'NO_PLATE'
            ? 'No number plate found in the photo. Type the number.'
            : 'Reading plates is not available now. Type the number.'));
      }
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _reading = false);
    }
  }

  Future<void> _save() async {
    if (_name.text.trim().length < 2) {
      setState(() => _error = trs('Enter the visitor name'));
      return;
    }
    final flat = _flat;
    if (flat == null) {
      setState(() => _error = trs('Choose the flat the visitor is going to'));
      return;
    }
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      final entry = await GateApi.instance.logVisitor(
        kind: _kind,
        visitorName: _name.text.trim(),
        unitId: flat.unitId,
        visitorPhone: _phone.text,
        guestCount: _count,
        vehiclePlate: cleanPlate(_plate.text),
        vehicleType: _plate.text.trim().isEmpty ? null : _vehicleType,
        company: _company.text,
        photo: _photo?.upload,
      );
      if (mounted) Navigator.of(context).pop(entry);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final photo = _photo;
    return JanPage(
      title: 'Log visitor',
      maxWidth: 640,
      bottomBar: SafeArea(
        top: false,
        child: Padding(
          padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.xs, JanSpace.md, JanSpace.md),
          child: FilledButton.icon(
            onPressed: _saving ? null : _save,
            icon: _saving
                ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                : const Icon(Icons.notifications_active_outlined),
            label: const Text('Ask the flat'),
          ),
        ),
      ),
      body: ListView(
        padding: const EdgeInsets.all(JanSpace.md),
        children: [
          Wrap(
            spacing: JanSpace.xs,
            runSpacing: JanSpace.xs,
            children: [
              for (final k in GateKind.visitorKinds)
                HelpdeskFilterChip(label: GateKind.label(k), selected: _kind == k, onTap: () => setState(() => _kind = k)),
            ],
          ),
          const SizedBox(height: JanSpace.md),
          TextField(
            controller: _name,
            textCapitalization: TextCapitalization.words,
            maxLength: 80,
            decoration: InputDecoration(labelText: trs('Name'), counterText: ''),
          ),
          const SizedBox(height: JanSpace.sm),
          Row(
            children: [
              Expanded(
                child: TextField(
                  controller: _phone,
                  keyboardType: TextInputType.phone,
                  inputFormatters: mobileNumberInput,
                  decoration: InputDecoration(labelText: trs('Mobile (optional)')),
                ),
              ),
              const SizedBox(width: JanSpace.sm),
              Expanded(
                child: TextField(
                  controller: _company,
                  decoration: InputDecoration(labelText: trs('Company'), hintText: trs('For example Swiggy')),
                ),
              ),
            ],
          ),
          const SizedBox(height: JanSpace.sm),
          JanCard(
            onTap: _pickFlat,
            semanticLabel: trs('Flat'),
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
            borderRadius: JanRadius.mdAll,
            child: Row(
              children: [
                const Icon(Icons.apartment_rounded, color: JanColors.teal),
                const SizedBox(width: JanSpace.sm),
                Expanded(
                  child: Text(_flat == null ? 'Choose the flat' : [_flat!.label, if (_flat!.blockName != null) _flat!.blockName!].join('  |  '),
                      style: TextStyle(
                          fontSize: 15,
                          fontWeight: _flat == null ? FontWeight.w500 : FontWeight.w700,
                          color: _flat == null ? JanColors.muted : JanColors.navy)),
                ),
                const Icon(Icons.chevron_right_rounded, color: JanColors.primary),
              ],
            ),
          ),
          const SizedBox(height: JanSpace.sm),
          Row(
            children: [
              const Text('People', style: TextStyle(fontWeight: FontWeight.w600, color: JanColors.ink)),
              const Spacer(),
              IconButton(
                tooltip: trs('Fewer people'),
                onPressed: _count > 1 ? () => setState(() => _count--) : null,
                icon: const Icon(Icons.remove_circle_outline),
              ),
              Text('$_count', style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
              IconButton(
                tooltip: trs('More people'),
                onPressed: _count < 20 ? () => setState(() => _count++) : null,
                icon: const Icon(Icons.add_circle_outline),
              ),
            ],
          ),
          TextField(
            controller: _plate,
            textCapitalization: TextCapitalization.characters,
            decoration: InputDecoration(
              labelText: trs('Vehicle number (optional)'),
              hintText: 'UP 32 AB 1234',
              suffixIcon: _reading
                  ? const Padding(
                      padding: EdgeInsets.all(12),
                      child: SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2)),
                    )
                  : IconButton(
                      tooltip: trs('Read the number from a photo'),
                      onPressed: _readPlate,
                      icon: const Icon(Icons.photo_camera_outlined),
                    ),
            ),
            onChanged: (_) => setState(() {}),
          ),
          if (_plate.text.trim().isNotEmpty) ...[
            const SizedBox(height: JanSpace.xs),
            Wrap(
              spacing: JanSpace.xs,
              children: [
                for (final t in const ['CAR', 'BIKE', 'OTHER'])
                  HelpdeskFilterChip(
                      label: ResidentVehicle.typeLabel(t), selected: _vehicleType == t, onTap: () => setState(() => _vehicleType = t)),
              ],
            ),
          ],
          const SizedBox(height: JanSpace.md),
          Row(
            children: [
              InkWell(
                onTap: _visitorPhoto,
                borderRadius: BorderRadius.circular(12),
                child: Container(
                  width: 96,
                  height: 96,
                  clipBehavior: Clip.antiAlias,
                  decoration: BoxDecoration(
                    color: JanColors.white,
                    borderRadius: BorderRadius.circular(12),
                    border: Border.all(color: JanColors.border),
                  ),
                  child: photo == null
                      ? const Column(
                          mainAxisAlignment: MainAxisAlignment.center,
                          children: [
                            Icon(Icons.photo_camera_outlined, color: JanColors.primary),
                            SizedBox(height: 4),
                            Text('Visitor', style: TextStyle(fontSize: 11.5, color: JanColors.primary, fontWeight: FontWeight.w600)),
                          ],
                        )
                      : Image.memory(photo.upload.bytes, fit: BoxFit.cover, semanticLabel: trs('Visitor photo')),
                ),
              ),
              const SizedBox(width: JanSpace.sm),
              const Expanded(
                child: Text('Optional photo, shown only to the flat. Deleted after 90 days.',
                    style: TextStyle(fontSize: 12.5, color: JanColors.muted)),
              ),
            ],
          ),
          if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
        ],
      ),
    );
  }
}
