import 'package:flutter/material.dart' hide Text;

import '../../core/api/api_exception.dart';
import '../../core/l10n/tr_text.dart';
import '../../core/theme/jan_tokens.dart';
import '../../core/widgets/error_text.dart';
import '../../core/widgets/jan_states.dart';
import '../../core/widgets/jan_surfaces.dart';
import '../admin/admin_api.dart';
import '../admin/models/admin_user.dart';
import 'society_api.dart';

/// JanNet Society, Super Admin: list societies, create one (its own database
/// is created with it) and name its first Society Admin.
class AdminSocietiesScreen extends StatefulWidget {
  const AdminSocietiesScreen({super.key});

  @override
  State<AdminSocietiesScreen> createState() => _AdminSocietiesScreenState();
}

class _AdminSocietiesScreenState extends State<AdminSocietiesScreen> {
  late Future<List<SocietyInfo>> _future;

  @override
  void initState() {
    super.initState();
    _future = SocietyApi.instance.adminList();
  }

  void _reload() => setState(() => _future = SocietyApi.instance.adminList());

  Future<void> _create() async {
    final created = await showDialog<SocietyInfo>(context: context, builder: (_) => const _CreateSocietyDialog());
    if (created == null || !mounted) return;
    _reload();
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(content: Text('{0} is ready. Now name its Society Admin.'.replaceAll('{0}', created.name))),
    );
  }

  Future<void> _nameAdmin(SocietyInfo society) async {
    final done = await showDialog<bool>(context: context, builder: (_) => _NameAdminDialog(society: society));
    if (done == true && mounted) {
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(trs('Society Admin added'))));
    }
  }

  (String, JanBannerTone) _status(String status) => switch (status) {
        'ACTIVE' => ('Active', JanBannerTone.success),
        'PROVISIONING' => ('Setting up', JanBannerTone.warning),
        'SUSPENDED' => ('Suspended', JanBannerTone.error),
        _ => (status, JanBannerTone.info),
      };

  @override
  Widget build(BuildContext context) {
    return JanPage(
      title: 'Societies',
      maxWidth: 900,
      floatingActionButton: FloatingActionButton.extended(
        onPressed: _create,
        icon: const Icon(Icons.add_business_outlined),
        label: const Text('New society'),
      ),
      body: FutureBuilder<List<SocietyInfo>>(
        future: _future,
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
          if (snapshot.hasError) return JanErrorState(message: snapshot.error.toString(), onRetry: _reload);
          final list = snapshot.data!;
          if (list.isEmpty) {
            return JanEmptyState(
              icon: Icons.apartment_rounded,
              title: 'No societies yet',
              message: 'Create the first society. MyNivjan makes a separate database for it.',
              actionLabel: 'New society',
              onAction: _create,
            );
          }
          return ListView(
            padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.md, JanSpace.md, 96),
            children: [
              for (final s in list)
                Padding(
                  padding: const EdgeInsets.only(bottom: JanSpace.xs),
                  child: JanCard(
                    child: Row(
                      children: [
                        Icon(Icons.apartment_rounded, color: JanColors.teal),
                        const SizedBox(width: JanSpace.sm),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(s.name, style: const TextStyle(fontWeight: FontWeight.w700)),
                              Text([s.slug, if (s.city != null) s.city!].join(' | '),
                                  style: TextStyle(color: JanColors.muted)),
                              const SizedBox(height: JanSpace.xxs),
                              Builder(builder: (_) {
                                final (label, tone) = _status(s.status);
                                return JanBanner(message: label, tone: tone);
                              }),
                            ],
                          ),
                        ),
                        const SizedBox(width: JanSpace.sm),
                        if (s.status == 'ACTIVE')
                          Column(
                            children: [
                              OutlinedButton(onPressed: () => _nameAdmin(s), child: const Text('Add admin')),
                              TextButton(
                                onPressed: () => showDialog<void>(
                                    context: context, builder: (_) => SocietyAdminsDialog(society: s)),
                                child: const Text('Admins'),
                              ),
                            ],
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

/// Suggests a society code from its name: "Demo Greens Phase 2" gives
/// demo_greens_phase_2 (the backend rule: 3-24 characters, a-z, 0-9 or _,
/// starting with a letter).
String suggestSocietySlug(String name) {
  var s = name.toLowerCase().replaceAll(RegExp(r'[^a-z0-9]+'), '_').replaceAll(RegExp(r'^_+|_+$'), '');
  if (s.isNotEmpty && !RegExp(r'^[a-z]').hasMatch(s)) s = 's_$s';
  return s.length > 24 ? s.substring(0, 24).replaceAll(RegExp(r'_+$'), '') : s;
}

class _CreateSocietyDialog extends StatefulWidget {
  const _CreateSocietyDialog();

  @override
  State<_CreateSocietyDialog> createState() => _CreateSocietyDialogState();
}

class _CreateSocietyDialogState extends State<_CreateSocietyDialog> {
  final _name = TextEditingController();
  final _slug = TextEditingController();
  final _city = TextEditingController();
  final _state = TextEditingController();
  final _pincode = TextEditingController();
  bool _slugEdited = false;
  bool _saving = false;
  String? _error;

  static final _slugRule = RegExp(r'^[a-z][a-z0-9_]{2,23}$');

  @override
  void dispose() {
    for (final c in [_name, _slug, _city, _state, _pincode]) {
      c.dispose();
    }
    super.dispose();
  }

  Future<void> _save() async {
    final slug = _slug.text.trim();
    final pincode = _pincode.text.trim();
    if (_name.text.trim().isEmpty) {
      setState(() => _error = trs('Enter the society name'));
      return;
    }
    if (!_slugRule.hasMatch(slug)) {
      setState(() => _error = trs('Code: 3-24 lower-case letters, digits or _, starting with a letter'));
      return;
    }
    if (pincode.isNotEmpty && !RegExp(r'^[1-9][0-9]{5}$').hasMatch(pincode)) {
      setState(() => _error = trs('Enter a 6-digit PIN code'));
      return;
    }
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      final created = await SocietyApi.instance.adminCreate(
        name: _name.text.trim(),
        slug: slug,
        city: _city.text.trim(),
        state: _state.text.trim(),
        pincode: pincode,
      );
      if (mounted) Navigator.of(context).pop(created);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: const Text('New society'),
      content: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            TextField(
              controller: _name,
              autofocus: true,
              decoration: InputDecoration(labelText: trs('Society name')),
              onChanged: (v) {
                if (!_slugEdited) _slug.text = suggestSocietySlug(v);
              },
            ),
            const SizedBox(height: JanSpace.sm),
            TextField(
              controller: _slug,
              decoration: InputDecoration(
                labelText: trs('Code (cannot be changed later)'),
                helperText: trs('Names the society database, for example demo_greens'),
              ),
              onChanged: (_) => _slugEdited = true,
            ),
            const SizedBox(height: JanSpace.sm),
            TextField(controller: _city, decoration: InputDecoration(labelText: trs('City'))),
            const SizedBox(height: JanSpace.sm),
            TextField(controller: _state, decoration: InputDecoration(labelText: trs('State'))),
            const SizedBox(height: JanSpace.sm),
            TextField(
              controller: _pincode,
              keyboardType: TextInputType.number,
              decoration: InputDecoration(labelText: trs('PIN code')),
            ),
            if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
          ],
        ),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.of(context).pop(), child: const Text('Cancel')),
        FilledButton(onPressed: _saving ? null : _save, child: Text(_saving ? 'Creating...' : 'Create')),
      ],
    );
  }
}

class _NameAdminDialog extends StatefulWidget {
  final SocietyInfo society;
  const _NameAdminDialog({required this.society});

  @override
  State<_NameAdminDialog> createState() => _NameAdminDialogState();
}

class _NameAdminDialogState extends State<_NameAdminDialog> {
  final _search = TextEditingController();
  List<AdminUser> _found = const [];
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _search.dispose();
    super.dispose();
  }

  Future<void> _find() async {
    final text = _search.text.trim();
    if (text.length < 3) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final users = await AdminApi.instance.listUsers(search: text, pageSize: 10);
      if (mounted) setState(() => _found = users);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _pick(AdminUser user) async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await SocietyApi.instance.adminAddSocietyAdmin(widget.society.societyId, user.userId);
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
      title: Text('Society Admin for {0}'.replaceAll('{0}', widget.society.name)),
      content: SizedBox(
        width: 420,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text('Find the person by mobile number or name. They need a MyNivjan account first.',
                style: TextStyle(color: JanColors.muted)),
            const SizedBox(height: JanSpace.sm),
            TextField(
              controller: _search,
              textInputAction: TextInputAction.search,
              onSubmitted: (_) => _find(),
              decoration: InputDecoration(
                labelText: trs('Mobile number or name'),
                suffixIcon: IconButton(
                  tooltip: trs('Search'),
                  icon: const Icon(Icons.search_rounded),
                  onPressed: _find,
                ),
              ),
            ),
            if (_busy) const LinearProgressIndicator(),
            for (final u in _found)
              ListTile(
                leading: const Icon(Icons.person_outline_rounded),
                title: Text(u.fullName),
                subtitle: Text(u.mobileNumber),
                trailing: const Icon(Icons.chevron_right_rounded),
                onTap: _busy ? null : () => _pick(u),
              ),
            if (_error != null) ...[const SizedBox(height: JanSpace.sm), ErrorText(_error!)],
          ],
        ),
      ),
      actions: [
        TextButton(onPressed: () => Navigator.of(context).pop(false), child: const Text('Close')),
      ],
    );
  }
}

/// The Society Admins of a society. Removing one here is for a society with no
/// second admin who could agree.
class SocietyAdminsDialog extends StatefulWidget {
  final SocietyInfo society;
  final Future<List<(String, String)>> Function()? load;
  const SocietyAdminsDialog({super.key, required this.society, this.load});

  @override
  State<SocietyAdminsDialog> createState() => _SocietyAdminsDialogState();
}

class _SocietyAdminsDialogState extends State<SocietyAdminsDialog> {
  List<(String, String)>? _admins;
  String? _error;

  /// Membership id that was tapped once; the second tap removes.
  String? _sure;

  @override
  void initState() {
    super.initState();
    _run(widget.load ?? () => SocietyApi.instance.adminSocietyAdmins(widget.society.societyId));
  }

  Future<void> _run(Future<List<(String, String)>> Function() call) async {
    try {
      final admins = await call();
      if (mounted) {
        setState(() {
          _admins = admins;
          _error = null;
          _sure = null;
        });
      }
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    }
  }

  @override
  Widget build(BuildContext context) => AlertDialog(
        title: Text(trs('Society Admins of {0}').replaceAll('{0}', widget.society.name)),
        content: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              if (_error != null) ErrorText(_error!),
              if (_admins == null && _error == null) const LinearProgressIndicator(),
              if (_admins?.isEmpty ?? false) const Text('No Society Admin yet.'),
              for (final (id, name) in _admins ?? const <(String, String)>[])
                Row(
                  children: [
                    Expanded(child: Text(name, style: const TextStyle(fontWeight: FontWeight.w700))),
                    TextButton(
                      onPressed: () => _sure == id
                          ? _run(() => SocietyApi.instance.adminRemoveSocietyAdmin(widget.society.societyId, id))
                          : setState(() => _sure = id),
                      child: Text(_sure == id ? 'Yes, remove' : 'Remove', style: TextStyle(color: JanColors.error)),
                    ),
                  ],
                ),
            ],
          ),
        ),
        actions: [TextButton(onPressed: () => Navigator.of(context).pop(), child: const Text('Close'))],
      );
}
