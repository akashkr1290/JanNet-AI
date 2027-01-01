import 'package:flutter/material.dart' hide Text;

import '../../core/api/api_client.dart';
import '../../core/api/api_exception.dart';
import '../../core/l10n/tr_text.dart';
import '../../core/theme/jan_tokens.dart';
import '../../core/widgets/jan_states.dart';
import '../../core/widgets/jan_surfaces.dart';

/// Setup, Civic side: open it for everyone, or keep "Coming soon" and set the
/// passcode that lets a person in.
class CivicAccessAdminTab extends StatefulWidget {
  const CivicAccessAdminTab({super.key});

  @override
  State<CivicAccessAdminTab> createState() => _CivicAccessAdminTabState();
}

class _CivicAccessAdminTabState extends State<CivicAccessAdminTab> {
  static const _path = '/admin/civic-access';
  final _passcode = TextEditingController();
  bool _open = false;
  bool _passcodeSet = false;
  bool _loading = true;
  bool _saving = false;
  Object? _error;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _passcode.dispose();
    super.dispose();
  }

  void _use(dynamic json) {
    _open = (json as Map<String, dynamic>)['openForEveryone'] == true;
    _passcodeSet = json['passcodeSet'] == true;
  }

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      _use(await ApiClient.instance.get(_path));
    } catch (e) {
      _error = e;
    }
    if (mounted) setState(() => _loading = false);
  }

  Future<void> _save() async {
    final messenger = ScaffoldMessenger.of(context);
    setState(() => _saving = true);
    try {
      _use(await ApiClient.instance
          .put(_path, body: {'openForEveryone': _open, 'newPasscode': _passcode.text.trim()}));
      _passcode.clear();
      messenger.showSnackBar(const SnackBar(content: Text('Saved')));
    } on ApiException catch (e) {
      messenger.showSnackBar(SnackBar(content: Text(e.message)));
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    if (_loading) return const JanLoadingView();
    if (_error != null) return JanErrorState.fromError(_error, fallback: 'Could not load.', onRetry: _load);
    return ListView(
      padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.sm, JanSpace.md, JanSpace.xxl),
      children: [
        JanCard(
          child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            SwitchListTile(
              contentPadding: EdgeInsets.zero,
              title: const Text('Civic is open for everyone', style: TextStyle(fontWeight: FontWeight.w800)),
              subtitle: const Text('Off: people see "Coming soon" and need the passcode. Officers and '
                  'administrators keep their own screens.'),
              value: _open,
              onChanged: (v) => setState(() => _open = v),
            ),
            const SizedBox(height: JanSpace.sm),
            TextField(
              controller: _passcode,
              autocorrect: false,
              enableSuggestions: false,
              maxLength: 64,
              decoration: InputDecoration(
                labelText: trs(_passcodeSet ? 'New passcode (empty keeps the old one)' : 'Passcode'),
                helperText: trs('At least 6 characters. It opens Civic until the person goes to Society, at most 12 hours. A new passcode closes it for everyone.'),
                helperMaxLines: 3,
              ),
            ),
            if (!_open && !_passcodeSet)
              const JanBanner(
                tone: JanBannerTone.warning,
                message: 'No passcode is set, so nobody can open Civic.',
              ),
          ]),
        ),
        const SizedBox(height: JanSpace.md),
        FilledButton(onPressed: _saving ? null : _save, child: Text(_saving ? 'Saving...' : 'Save')),
      ],
    );
  }
}
