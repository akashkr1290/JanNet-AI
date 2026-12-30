import 'package:flutter/material.dart' hide Text;
import 'package:image_picker/image_picker.dart';

import '../../../core/api/api_exception.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../../complaints/picked_photo.dart';
import '../billing/billing_widgets.dart';
import 'facility_kinds.dart';
import 'living_api.dart';
import 'living_widgets.dart';

/// Society Admin: a new facility (starts with the values of its kind) or an
/// existing one with its photo and closed days. Closes with true after saving.
class FacilityFormScreen extends StatefulWidget {
  final Amenity facility;
  final Future<void> Function(Amenity facility)? save;
  const FacilityFormScreen({super.key, required this.facility, this.save});

  @override
  State<FacilityFormScreen> createState() => _FacilityFormScreenState();
}

class _FacilityFormScreenState extends State<FacilityFormScreen> {
  late Amenity _now = widget.facility;
  late final _name = TextEditingController(text: _now.name);
  late final _rules = TextEditingController(text: _now.details ?? '');
  late final _price = _number(_now.price);
  late final _deposit = _number(_now.deposit);
  late final _people = _number(_now.maxPeople ?? 0);
  late final _places = TextEditingController(text: '${_now.places}');
  late int _open = _now.openHour;
  late int _close = _now.closeHour;
  late int _slot = _now.slotHours;
  late int _ahead = _now.daysAhead;
  late int _limit = _now.monthLimit ?? 0;
  late bool _bookable = _now.bookable;
  late bool _approve = _now.needsApproval;
  late bool _noDues = _now.noDues;
  bool _busy = false;
  String? _error;

  bool get _isNew => _now.amenityId.isEmpty;

  static TextEditingController _number(int value) => TextEditingController(text: value == 0 ? '' : '$value');

  @override
  void dispose() {
    for (final c in [_name, _rules, _price, _deposit, _people, _places]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<bool> _run(Future<void> Function() action) async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await action();
      return true;
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
      return false;
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  String? get _problem {
    if (_name.text.trim().length < 2) return 'Enter the name';
    if (_open >= _close) return 'It must close after it opens';
    if (_bookable && _open + _slot > _close) return 'At least one booking must fit between opening and closing';
    final places = int.tryParse(_places.text) ?? 0;
    if (_bookable && (places < 1 || places > 50)) return 'Places: 1 to 50';
    return null;
  }

  Future<void> _save() async {
    final problem = _problem;
    if (problem != null) {
      setState(() => _error = problem);
      return;
    }
    final people = int.tryParse(_people.text) ?? 0;
    final facility = Amenity(
      amenityId: _now.amenityId,
      name: _name.text.trim(),
      kind: _now.kind,
      details: _rules.text.trim().isEmpty ? null : _rules.text.trim(),
      bookable: _bookable,
      openHour: _open,
      closeHour: _close,
      slotHours: _bookable ? _slot : 1,
      places: _bookable ? int.parse(_places.text) : 1,
      maxPeople: people == 0 ? null : people,
      price: _bookable ? int.tryParse(_price.text) ?? 0 : 0,
      deposit: _bookable ? int.tryParse(_deposit.text) ?? 0 : 0,
      daysAhead: _ahead,
      needsApproval: _bookable && _approve,
      monthLimit: _bookable && _limit > 0 ? _limit : null,
      noDues: _bookable && _noDues,
    );
    final navigator = Navigator.of(context);
    if (await _run(() => (widget.save ?? LivingApi.instance.saveAmenity)(facility)) && navigator.mounted) {
      navigator.pop(true);
    }
  }

  void _use(List<Amenity> all) {
    final fresh = all.where((a) => a.amenityId == _now.amenityId).firstOrNull;
    if (fresh != null && mounted) setState(() => _now = fresh);
  }

  Future<void> _photo() async {
    final messenger = ScaffoldMessenger.of(context);
    try {
      final file = await ImagePicker()
          .pickImage(source: ImageSource.gallery, imageQuality: 80, maxWidth: 1600, maxHeight: 1600);
      if (file == null) return;
      final photo = await PickedPhoto.fromXFile(file);
      if (photo.validationError != null) {
        messenger.showSnackBar(SnackBar(content: Text(photo.validationError!)));
        return;
      }
      await _run(() async => _use(await LivingApi.instance.amenityPhoto(_now.amenityId, photo.upload)));
    } catch (_) {
      messenger.showSnackBar(const SnackBar(content: Text('Could not open the camera or gallery.')));
    }
  }

  Future<void> _closeDays() async {
    final today = todayDate();
    final last = today.add(const Duration(days: 365));
    var from = today, to = today;
    final reason = TextEditingController();
    await showDialog<bool>(
      context: context,
      builder: (_) => FormDialog(
        title: 'Close for some days',
        action: 'Close facility',
        danger: true,
        fields: (context, refresh) => [
          Text('Bookings on these days are cancelled and the people are told the reason.',
              style: TextStyle(color: JanColors.muted)),
          const SizedBox(height: JanSpace.sm),
          DayField(
              label: 'From',
              value: from,
              first: today,
              last: last,
              onChanged: (d) => refresh(() {
                    from = d;
                    if (to.isBefore(d)) to = d;
                  })),
          const SizedBox(height: JanSpace.sm),
          DayField(label: 'Until', value: to, first: from, last: last, onChanged: (d) => refresh(() => to = d)),
          const SizedBox(height: JanSpace.sm),
          TextField(
              controller: reason,
              maxLength: 120,
              decoration: InputDecoration(
                  labelText: trs('Reason'), hintText: trs('For example cleaning or painting'), counterText: '')),
        ],
        onDone: () async {
          if (reason.text.trim().isEmpty) return 'Write the reason';
          _use(await LivingApi.instance.closeAmenity(_now.amenityId, from, to, reason.text.trim()));
          return null;
        },
      ),
    );
  }

  Future<void> _remove() async {
    final navigator = Navigator.of(context);
    final yes = await confirmAction(context,
        title: trs('Remove {0}?').replaceAll('{0}', _now.name),
        message: 'Coming bookings are cancelled and the people are told.',
        action: 'Remove');
    if (yes && await _run(() => LivingApi.instance.removeAmenity(_now.amenityId)) && navigator.mounted) {
      navigator.pop(true);
    }
  }

  Widget _choice(String label, int value, List<int> choices, String Function(int) text, ValueChanged<int> onChanged) =>
      DropdownButtonFormField<int>(
        initialValue: value,
        isExpanded: true,
        decoration: InputDecoration(labelText: trs(label)),
        items: [for (final c in {...choices, value}.toList()..sort()) DropdownMenuItem(value: c, child: Text(text(c)))],
        onChanged: (v) => setState(() => onChanged(v ?? value)),
      );

  Widget _digits(String label, TextEditingController controller, {String? prefix}) => TextField(
        controller: controller,
        keyboardType: TextInputType.number,
        inputFormatters: rupeeInput,
        decoration: InputDecoration(labelText: trs(label), prefixText: prefix),
      );

  static Widget _pair(Widget a, Widget b) => Padding(
        padding: const EdgeInsets.only(bottom: JanSpace.sm),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [Expanded(child: a), const SizedBox(width: JanSpace.sm), Expanded(child: b)],
        ),
      );

  Widget _switch(String title, String subtitle, bool value, ValueChanged<bool> onChanged) => SwitchListTile(
        contentPadding: EdgeInsets.zero,
        title: Text(title, style: const TextStyle(fontWeight: FontWeight.w700)),
        subtitle: Text(subtitle),
        value: value,
        onChanged: (v) => setState(() => onChanged(v)),
      );

  @override
  Widget build(BuildContext context) => JanPage(
        title: _isNew ? 'New facility' : widget.facility.name,
        maxWidth: 640,
        body: ListView(
          padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.md, JanSpace.md, JanSpace.xxl),
          children: [
            if (_now.photoUrl != null)
              Padding(
                padding: const EdgeInsets.only(bottom: JanSpace.xs),
                child: FacilityPhoto(url: _now.photoUrl!, name: _now.name),
              ),
            if (!_isNew)
              Align(
                alignment: Alignment.centerLeft,
                child: TextButton.icon(
                    onPressed: _busy ? null : _photo,
                    icon: const Icon(Icons.photo_camera_outlined),
                    label: Text(_now.photoUrl == null ? 'Add a photo' : 'Change the photo')),
              ),
            TextField(
                controller: _name, maxLength: 80, decoration: InputDecoration(labelText: trs('Name'), counterText: '')),
            const SizedBox(height: JanSpace.sm),
            _pair(_choice('Opens at', _open, [for (var h = 0; h < 24; h++) h], hourLabel, (v) => _open = v),
                _choice('Closes at', _close, [for (var h = 1; h <= 24; h++) h], hourLabel, (v) => _close = v)),
            TextField(
                controller: _rules,
                maxLength: 300,
                minLines: 2,
                maxLines: 4,
                decoration: InputDecoration(labelText: trs('Rules or details (optional)'), counterText: '')),
            _switch('Booking needed', 'Off: open to everybody, only hours and rules are shown.', _bookable,
                (v) => _bookable = v),
            if (_bookable) ...[
              const SizedBox(height: JanSpace.xs),
              _pair(
                  _choice('One booking lasts', _slot, const [1, 2, 3, 4, 6, 8, 12, 24],
                      (h) => trs(h == 1 ? '1 hour' : '{0} hours').replaceAll('{0}', '$h'), (v) => _slot = v),
                  _choice('Book at most', _ahead, const [7, 14, 30, 60, 90],
                      (d) => trs('{0} days ahead').replaceAll('{0}', '$d'), (v) => _ahead = v)),
              _pair(_digits('Price', _price, prefix: '₹ '), _digits('Deposit', _deposit, prefix: '₹ ')),
              _pair(_digits('People at most', _people), _digits('Places at the same time', _places)),
              Text('Price and deposit are paid to the society, not in the app.', style: TextStyle(color: JanColors.muted)),
              const SizedBox(height: JanSpace.sm),
              _choice(
                  'Bookings of one flat in a month',
                  _limit,
                  const [0, 1, 2, 3, 4, 8],
                  (n) => n == 0 ? trs('No limit') : trs('At most {0}').replaceAll('{0}', '$n'),
                  (v) => _limit = v),
              _switch('I approve every booking', 'The flat waits for your answer.', _approve, (v) => _approve = v),
              _switch('Not for flats with late bills', 'They can book again after paying.', _noDues, (v) => _noDues = v),
            ],
            if (!_isNew) ...[
              const JanSectionHeader(title: 'Closed days'),
              for (final c in _now.closures)
                LivingRow(
                  icon: Icons.event_busy_outlined,
                  title: closureLine(c),
                  trailing: TextButton(
                      onPressed: _busy
                          ? null
                          : () => _run(() async =>
                              _use(await LivingApi.instance.openAmenity(_now.amenityId, c.closureId))),
                      child: const Text('Open again')),
                ),
              OutlinedButton.icon(
                  onPressed: _busy ? null : _closeDays,
                  icon: const Icon(Icons.event_busy_outlined),
                  label: const Text('Close for some days')),
            ],
            const SizedBox(height: JanSpace.md),
            if (_error != null) ...[ErrorText(_error!), const SizedBox(height: JanSpace.sm)],
            FilledButton(onPressed: _busy ? null : _save, child: Text(_busy ? 'Saving...' : 'Save')),
            if (!_isNew)
              TextButton.icon(
                  onPressed: _busy ? null : _remove,
                  icon: Icon(Icons.delete_outline_rounded, color: JanColors.error),
                  label: Text('Remove this facility', style: TextStyle(color: JanColors.error))),
          ],
        ),
      );
}

/// Photo of a facility; nothing when it cannot be loaded.
class FacilityPhoto extends StatelessWidget {
  final String url;
  final String name;
  const FacilityPhoto({super.key, required this.url, required this.name});

  @override
  Widget build(BuildContext context) => ClipRRect(
        borderRadius: JanRadius.lgAll,
        child: Image.network(url,
            height: 180,
            width: double.infinity,
            fit: BoxFit.cover,
            semanticLabel: name,
            errorBuilder: (_, __, ___) => const SizedBox.shrink()),
      );
}
