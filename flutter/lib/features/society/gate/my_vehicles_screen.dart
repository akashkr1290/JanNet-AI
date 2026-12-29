import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_states.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../helpdesk/helpdesk_widgets.dart';
import '../household/household_api.dart';
import '../society_api.dart';
import 'gate_api.dart';
import 'gate_widgets.dart';

/// Resident: my flat's vehicles (Figma "Resident: My vehicles"). Listed
/// vehicles pass the gate without a request; every entry and exit is still
/// written in the register. The Society Admin sees every vehicle here.
class MyVehiclesScreen extends StatefulWidget {
  const MyVehiclesScreen({super.key});

  @override
  State<MyVehiclesScreen> createState() => _MyVehiclesScreenState();
}

class _MyVehiclesScreenState extends State<MyVehiclesScreen> {
  final _plate = TextEditingController();
  final _note = TextEditingController();
  late Future<List<ResidentVehicle>> _future = GateApi.instance.vehicles();
  late final Future<List<Home>> _flats = _myFlats();
  String? _unitId;
  String _type = 'CAR';
  bool _saving = false;

  /// I may add and remove vehicles of at least one flat.
  bool _may = false;

  @override
  void initState() {
    super.initState();
    _flats.ignore(); // starts it; the form below appears with the answer
  }
  String? _error;

  @override
  void dispose() {
    _plate.dispose();
    _note.dispose();
    super.dispose();
  }

  Future<List<Home>> _myFlats() async {
    final flats = await homesWhere((r) => r.manageHelp);
    if (mounted) {
      setState(() {
        _may = flats.isNotEmpty;
        if (flats.length == 1) _unitId = flats.single.unitId;
      });
    }
    return flats;
  }

  void _reload() => setState(() => _future = GateApi.instance.vehicles());

  Future<void> _add() async {
    final unitId = _unitId;
    if (unitId == null) {
      setState(() => _error = trs('Choose your flat'));
      return;
    }
    final plate = cleanPlate(_plate.text);
    if (plate.length < 4) {
      setState(() => _error = trs('Enter the vehicle number, for example UP32AB1234'));
      return;
    }
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      await GateApi.instance.addVehicle(unitId: unitId, plate: plate, vehicleType: _type, note: _note.text);
      _plate.clear();
      _note.clear();
      _reload();
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  Future<void> _remove(ResidentVehicle v) async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text('Remove {0}?'.replaceAll('{0}', v.display)),
        content: const Text('The guard will ask the flat when it comes next time.'),
        actions: [
          TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Keep it')),
          FilledButton(onPressed: () => Navigator.of(context).pop(true), child: const Text('Remove')),
        ],
      ),
    );
    if (ok != true) return;
    try {
      await GateApi.instance.removeVehicle(v.vehicleId);
      _reload();
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    }
  }

  @override
  Widget build(BuildContext context) {
    return JanPage(
      title: 'My vehicles',
      maxWidth: 640,
      body: ListView(
        padding: const EdgeInsets.all(JanSpace.md),
        children: [
          FutureBuilder<List<ResidentVehicle>>(
            future: _future,
            builder: (context, snapshot) {
              if (snapshot.connectionState != ConnectionState.done) {
                return const SizedBox(height: 120, child: JanLoadingView());
              }
              if (snapshot.hasError) return ErrorText(snapshot.error.toString());
              final vehicles = snapshot.data!;
              if (vehicles.isEmpty) {
                return Padding(
                  padding: const EdgeInsets.only(bottom: JanSpace.sm),
                  child: Text('No vehicles yet. Add yours so the guard lets them in without calling you.',
                      style: TextStyle(color: JanColors.muted)),
                );
              }
              return Column(
                children: [
                  for (final v in vehicles)
                    Padding(
                      padding: const EdgeInsets.only(bottom: JanSpace.xs),
                      child: JanCard(
                        padding: const EdgeInsets.all(14),
                        borderRadius: JanRadius.mdAll,
                        child: Row(
                          children: [
                            GateTile(
                              icon: v.vehicleType == 'BIKE' ? Icons.two_wheeler_rounded : Icons.directions_car_outlined,
                              background: JanColors.amberLight,
                              foreground: JanColors.amberDark,
                              size: 44,
                            ),
                            const SizedBox(width: JanSpace.sm),
                            Expanded(
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Text(v.display,
                                      style: TextStyle(fontSize: 16, fontWeight: FontWeight.w800, color: JanColors.navy)),
                                  Text(
                                      [
                                        if (v.unitLabel != null) v.unitLabel!,
                                        trs(ResidentVehicle.typeLabel(v.vehicleType)),
                                        if (v.note != null) v.note!,
                                      ].join('  |  '),
                                      style: TextStyle(fontSize: 12.5, color: JanColors.muted)),
                                ],
                              ),
                            ),
                            if (_may || SocietySession.instance.isAdmin)
                              IconButton(
                                tooltip: trs('Remove {0}').replaceAll('{0}', v.display),
                                onPressed: () => _remove(v),
                                icon: Icon(Icons.close_rounded, color: JanColors.muted),
                              ),
                          ],
                        ),
                      ),
                    ),
                ],
              );
            },
          ),
          if (_error != null) ...[ErrorText(_error!), const SizedBox(height: JanSpace.sm)],
          if (_may) ...[
            const GateLabel('ADD A VEHICLE'),
            FutureBuilder<List<Home>>(
              future: _flats,
              builder: (context, snapshot) {
                final flats = snapshot.data ?? const <Home>[];
                if (flats.length < 2) return const SizedBox.shrink();
                return Padding(
                  padding: const EdgeInsets.only(bottom: JanSpace.sm),
                  child: Wrap(
                    spacing: JanSpace.xs,
                    runSpacing: JanSpace.xs,
                    children: [
                      for (final f in flats)
                        HelpdeskFilterChip(
                            label: f.unitLabel, selected: _unitId == f.unitId, onTap: () => setState(() => _unitId = f.unitId)),
                    ],
                  ),
                );
              },
            ),
            TextField(
              controller: _plate,
              textCapitalization: TextCapitalization.characters,
              decoration: InputDecoration(labelText: trs('Vehicle number'), hintText: 'UP 32 AB 1234'),
            ),
            const SizedBox(height: JanSpace.sm),
            Wrap(
              spacing: JanSpace.xs,
              children: [
                for (final t in const ['CAR', 'BIKE', 'OTHER'])
                  HelpdeskFilterChip(label: ResidentVehicle.typeLabel(t), selected: _type == t, onTap: () => setState(() => _type = t)),
              ],
            ),
            const SizedBox(height: JanSpace.sm),
            TextField(
              controller: _note,
              maxLength: 60,
              decoration: InputDecoration(labelText: trs('Note (optional)'), hintText: trs('For example White Swift')),
            ),
            FilledButton(onPressed: _saving ? null : _add, child: const Text('Add vehicle')),
          ],
        ],
      ),
    );
  }
}
