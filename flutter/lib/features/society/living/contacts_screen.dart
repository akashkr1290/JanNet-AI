import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../billing/billing_widgets.dart';
import '../gate/gate_widgets.dart';
import '../society_api.dart';
import 'living_api.dart';
import 'living_widgets.dart';

/// Numbers to call: those the Society Admin keeps, and the emergency numbers of India.
class ContactsScreen extends StatefulWidget {
  final Future<List<SocietyContact>> Function()? load;
  const ContactsScreen({super.key, this.load});

  @override
  State<ContactsScreen> createState() => _ContactsScreenState();
}

class _ContactsScreenState extends LivingState<ContactsScreen, List<SocietyContact>> {
  static const _emergency = [
    ('Police, fire or ambulance', '112'),
    ('Ambulance', '108'),
    ('Fire brigade', '101'),
    ('Women helpline', '181'),
  ];

  bool get _admin => SocietySession.instance.isAdmin;

  @override
  String get title => 'Contacts';

  @override
  Future<List<SocietyContact>> load() => (widget.load ?? LivingApi.instance.contacts)();

  Future<void> _call(String phone) async {
    final messenger = ScaffoldMessenger.of(context);
    if (!await openExternal(Uri(scheme: 'tel', path: phone))) {
      messenger.showSnackBar(SnackBar(content: Text(trs('Call {0}').replaceAll('{0}', phone))));
    }
  }

  Future<void> _add() async {
    final name = TextEditingController();
    final phone = TextEditingController();
    final note = TextEditingController();
    final done = await showDialog<bool>(
      context: context,
      builder: (_) => FormDialog(
        title: 'Add a contact',
        action: 'Add',
        fields: (context, refresh) => [
          TextField(
              controller: name, maxLength: 80, decoration: InputDecoration(labelText: trs('Name'), counterText: '')),
          const SizedBox(height: JanSpace.sm),
          TextField(
              controller: phone,
              keyboardType: TextInputType.phone,
              decoration: InputDecoration(labelText: trs('Phone number'))),
          const SizedBox(height: JanSpace.sm),
          TextField(
              controller: note,
              maxLength: 80,
              decoration: InputDecoration(labelText: trs('Note (optional)'), counterText: '')),
        ],
        onDone: () async {
          if (name.text.trim().length < 2) return 'Enter the name';
          if (phone.text.trim().length < 3) return 'Enter a phone number';
          await LivingApi.instance.addContact(name.text.trim(), phone.text.trim(), note.text);
          return null;
        },
      ),
    );
    if (done == true && mounted) reload();
  }

  Future<void> _remove(SocietyContact c) async {
    final yes = await confirmAction(context,
        title: trs('Remove {0}?').replaceAll('{0}', c.name),
        message: 'Residents no longer see this number.',
        action: 'Remove');
    if (yes) await run(() => LivingApi.instance.removeContact(c.contactId), 'Removed');
  }

  @override
  Widget? fab(List<SocietyContact> data) => !_admin
      ? null
      : FloatingActionButton.extended(
          onPressed: _add, icon: const Icon(Icons.add_rounded), label: const Text('Add a contact'));

  Widget _row(String name, String phone, {String? note, VoidCallback? onRemove}) => LivingRow(
        icon: Icons.phone_outlined,
        title: name,
        lines: [phone, note ?? ''],
        onTap: () => _call(phone),
        trailing: onRemove == null
            ? Text('Call', style: TextStyle(fontWeight: FontWeight.w700, color: JanColors.primary))
            : IconButton(
                tooltip: trs('Remove {0}').replaceAll('{0}', name),
                onPressed: busy ? null : onRemove,
                icon: Icon(Icons.close_rounded, color: JanColors.muted)),
      );

  @override
  List<Widget> rows(List<SocietyContact> data) => [
        const JanSectionHeader(title: 'Our society'),
        if (data.isEmpty)
          Text(_admin ? 'Add the gate, the office, a plumber and others here.' : 'The Society Admin has not added numbers yet.',
              style: TextStyle(color: JanColors.muted)),
        for (final c in data) _row(c.name, c.phone, note: c.note, onRemove: _admin ? () => _remove(c) : null),
        const JanSectionHeader(title: 'Emergency'),
        for (final (name, phone) in _emergency) _row(name, phone),
      ];
}
