import 'package:flutter/material.dart' hide Text;
import 'package:flutter/services.dart';

import '../../../core/api/api_exception.dart';
import '../../../core/api/geo_api.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../../complaints/location/device_position.dart';
import '../../complaints/location/geo_models.dart';

/// Where a citizen lives: a city, town or Gram Panchayat, and its ward when
/// the ward list is known (most villages have none).
class HomeArea {
  final LocalBodyRef body;
  final WardRef? ward;
  const HomeArea(this.body, [this.ward]);
}

/// "Where do you live?" on the registration form. The area is found from the
/// phone's location or a 6-digit PIN code in the government lists, then the
/// citizen confirms it - it is never typed, and never a made-up list of wards.
///
/// [onChanged] gets null until an area is confirmed. [onUnavailable] tells the
/// form that no area could be found, so registration can go on without one.
class HomeAreaField extends StatefulWidget {
  final ValueChanged<HomeArea?> onChanged;
  final VoidCallback onUnavailable;
  final bool enabled;

  const HomeAreaField({super.key, required this.onChanged, required this.onUnavailable, this.enabled = true});

  @override
  State<HomeAreaField> createState() => _HomeAreaFieldState();
}

class _HomeAreaFieldState extends State<HomeAreaField> {
  final _pin = TextEditingController();
  bool _busy = false;
  String? _error;

  /// Places to choose from, and the district they are in.
  List<LocalBodyRef> _bodies = const [];
  DistrictRef? _district;

  LocalBodyRef? _body;
  List<WardRef> _wards = const [];
  WardRef? _ward;
  bool _confirmed = false;

  /// Only the newest answer counts (a second PIN typed while the first loads).
  int _request = 0;

  @override
  void dispose() {
    _pin.dispose();
    super.dispose();
  }

  Future<void> _find(Future<void> Function(int request) task) async {
    final request = ++_request;
    widget.onChanged(null);
    setState(() {
      _busy = true;
      _error = null;
      _bodies = const [];
      _district = null;
      _body = null;
      _wards = const [];
      _ward = null;
      _confirmed = false;
    });
    try {
      await task(request);
    } on ApiException catch (e) {
      if (_isCurrent(request)) _fail(e.message);
    } catch (_) {
      if (_isCurrent(request)) _fail('Could not find your area. Try again or enter your PIN code.');
    } finally {
      if (_isCurrent(request)) setState(() => _busy = false);
    }
  }

  bool _isCurrent(int request) => mounted && request == _request;

  void _fail(String message) {
    setState(() => _error = message);
    widget.onUnavailable();
  }

  Future<void> _useLocation() => _find((request) async {
        final fix = await DevicePosition.read();
        if (!_isCurrent(request)) return;
        if (!fix.ok) {
          _fail('${trs(DevicePosition.explain(fix.failure!))} ${trs('Enter your PIN code instead.')}');
          return;
        }
        final area = await GeoApi.instance.publicAreaOf(fix.point!);
        if (!_isCurrent(request)) return;
        final bodies = _unique([
          if (area.localBody != null) area.localBody!,
          ...?area.village?.localBodies,
          ...area.localBodyChoices,
        ]);
        if (bodies.isEmpty) {
          _fail('Your location is outside the areas on our list. Enter your PIN code instead.');
          return;
        }
        setState(() {
          _district = area.district;
          _bodies = bodies;
        });
        // Only a ward whose published map contains the point is filled in.
        await _choose(bodies.first, request: request, ward: area.ward);
      });

  Future<void> _usePin(String pin) => _find((request) async {
        final area = await GeoApi.instance.publicPincode(pin);
        if (!_isCurrent(request)) return;
        final bodies = _unique([
          ...area.towns,
          ...area.localBodies.map((b) => b.body),
          for (final v in area.villages) ...v.localBodies,
        ]);
        if (bodies.isEmpty) {
          _fail('This PIN code is not on our list. Check the number.');
          return;
        }
        setState(() {
          _district = area.district;
          _bodies = bodies;
        });
        if (bodies.length == 1) await _choose(bodies.first, request: request);
      });

  static List<LocalBodyRef> _unique(List<LocalBodyRef> bodies) => {for (final b in bodies) b.code: b}.values.toList();

  /// Shows a place for confirmation and loads its wards.
  Future<void> _choose(LocalBodyRef body, {required int request, WardRef? ward}) async {
    setState(() {
      _body = body;
      _ward = null;
      _wards = const [];
      _confirmed = false;
    });
    widget.onChanged(null);
    List<WardRef> wards;
    try {
      wards = await GeoApi.instance.publicWards(body.code);
    } catch (_) {
      wards = const []; // the ward is optional
    }
    if (!_isCurrent(request) || _body != body) return;
    setState(() {
      _wards = wards;
      _ward = ward != null && wards.contains(ward) ? wards.firstWhere((w) => w == ward) : null;
    });
  }

  void _pickBody(LocalBodyRef? body) {
    if (body != null) _choose(body, request: _request);
  }

  void _confirm() {
    final body = _body;
    if (body == null) return;
    setState(() => _confirmed = true);
    widget.onChanged(HomeArea(body, _ward));
  }

  void _change() {
    widget.onChanged(null);
    setState(() {
      _confirmed = false;
      _body = null;
      _bodies = const [];
      _pin.clear();
    });
  }

  @override
  Widget build(BuildContext context) {
    final body = _body;
    if (_confirmed && body != null) return _summary(body);
    final enabled = widget.enabled && !_busy;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        OutlinedButton.icon(
          onPressed: enabled ? _useLocation : null,
          icon: _busy
              ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
              : const Icon(Icons.my_location_rounded),
          label: Text(_busy ? 'Finding your area...' : 'Use my current location'),
        ),
        const SizedBox(height: JanSpace.sm),
        TextField(
          controller: _pin,
          enabled: widget.enabled,
          keyboardType: TextInputType.number,
          inputFormatters: [FilteringTextInputFormatter.digitsOnly, LengthLimitingTextInputFormatter(6)],
          onChanged: (v) {
            if (v.length == 6) _usePin(v);
          },
          decoration: InputDecoration(
            labelText: trs('Or enter your PIN code'),
            hintText: '201001',
            prefixIcon: const Icon(Icons.pin_drop_outlined),
          ),
        ),
        if (_error != null) ...[
          const SizedBox(height: JanSpace.sm),
          ErrorText(_error!),
          const Text('You can also create the account without an area.', style: TextStyle(color: JanColors.slate)),
        ],
        if (_bodies.length > 1) ...[
          const SizedBox(height: JanSpace.sm),
          DropdownButtonFormField<LocalBodyRef>(
            key: ValueKey('${_bodies.first.code}-${_bodies.length}'),
            initialValue: body,
            isExpanded: true,
            decoration: InputDecoration(labelText: trs('Your city, town or Gram Panchayat')),
            items: [
              for (final b in _bodies)
                DropdownMenuItem(value: b, child: Text(b.label, overflow: TextOverflow.ellipsis)),
            ],
            onChanged: enabled ? _pickBody : null,
          ),
        ],
        if (body != null) ...[const SizedBox(height: JanSpace.sm), _question(body)],
      ],
    );
  }

  String get _districtLine {
    final d = _district;
    return d == null ? '' : '${d.name}, ${d.stateName}';
  }

  Widget _question(LocalBodyRef body) {
    return JanCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          const Text('Is this your area?', style: TextStyle(color: JanColors.slate, fontWeight: FontWeight.w600)),
          const SizedBox(height: JanSpace.xxs),
          Text(body.label, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w800, color: JanColors.navy)),
          if (_district != null) Text(_districtLine, style: const TextStyle(color: JanColors.slate)),
          if (_wards.isNotEmpty) ...[
            const SizedBox(height: JanSpace.sm),
            DropdownButtonFormField<WardRef>(
              key: ValueKey('ward-${body.code}-${_wards.length}'),
              initialValue: _ward,
              isExpanded: true,
              decoration: InputDecoration(labelText: trs('Ward (if you know it)')),
              items: [
                for (final w in _wards)
                  DropdownMenuItem(value: w, child: Text(_wardLabel(w), overflow: TextOverflow.ellipsis)),
              ],
              onChanged: (w) => setState(() => _ward = w),
            ),
          ],
          const SizedBox(height: JanSpace.md),
          FilledButton(onPressed: widget.enabled ? _confirm : null, child: const Text('Yes, this is my area')),
        ],
      ),
    );
  }

  static String _wardLabel(WardRef w) =>
      w.wardNumber != null && !w.name.contains(w.wardNumber!) ? '${w.shortLabel} - ${w.name}' : w.name;

  Widget _summary(LocalBodyRef body) {
    return JanCard(
      child: Row(
        children: [
          const Icon(Icons.location_on_rounded, color: JanColors.primary),
          const SizedBox(width: JanSpace.sm),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(body.label, style: const TextStyle(fontWeight: FontWeight.w800, color: JanColors.navy)),
                if (_ward != null) Text(_wardLabel(_ward!), style: const TextStyle(color: JanColors.slate)),
                if (_district != null) Text(_districtLine, style: const TextStyle(color: JanColors.slate)),
              ],
            ),
          ),
          TextButton(onPressed: widget.enabled ? _change : null, child: const Text('Change')),
        ],
      ),
    );
  }
}
