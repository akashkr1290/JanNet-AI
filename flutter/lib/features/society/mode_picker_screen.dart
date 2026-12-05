import 'package:flutter/material.dart' hide Text;

import '../../core/api/api_exception.dart';
import '../../core/l10n/tr_text.dart';
import '../../core/theme/jan_tokens.dart';
import '../../core/widgets/error_text.dart';
import '../../core/widgets/jan_states.dart';
import '../../core/widgets/jan_surfaces.dart';
import '../complaints/screens/complaint_home_screen.dart';
import 'join_society_screen.dart';
import 'society_api.dart';
import 'society_home_screen.dart';

/// After login: Public (report civic issues to the government) or one of my
/// societies. The choice is remembered on this device; the Public and Society
/// homes both have a button to come back here.
class ModePickerScreen extends StatefulWidget {
  const ModePickerScreen({super.key});

  @override
  State<ModePickerScreen> createState() => _ModePickerScreenState();
}

class _ModePickerScreenState extends State<ModePickerScreen> {
  late Future<List<SocietyMembership>> _future;
  String? _entering;
  String? _error;

  @override
  void initState() {
    super.initState();
    _future = SocietyApi.instance.mine();
  }

  void _reload() => setState(() => _future = SocietyApi.instance.mine());

  Future<void> _public() async {
    await SocietySession.instance.rememberPublic();
    if (!mounted) return;
    Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => const ComplaintHomeScreen()));
  }

  Future<void> _society(EnterableSociety society) async {
    setState(() {
      _entering = society.societyId;
      _error = null;
    });
    try {
      await SocietyApi.instance.enter(society.societyId);
      if (!mounted) return;
      Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => const SocietyHomeScreen()));
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _entering = null);
    }
  }

  Future<void> _join() async {
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => const JoinSocietyScreen()));
    if (mounted) _reload();
  }

  Widget _choice({
    required IconData icon,
    required Color color,
    required String title,
    required String subtitle,
    required VoidCallback? onTap,
    bool busy = false,
  }) {
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.sm),
      child: JanCard(
        onTap: onTap,
        semanticLabel: trs(title),
        child: Row(
          children: [
            Container(
              width: 52,
              height: 52,
              decoration: BoxDecoration(color: color.withValues(alpha: 0.12), borderRadius: JanRadius.mdAll),
              child: Icon(icon, color: color, size: 28),
            ),
            const SizedBox(width: JanSpace.md),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(title, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w800)),
                  const SizedBox(height: JanSpace.xxs),
                  Text(subtitle, style: const TextStyle(color: JanColors.muted)),
                ],
              ),
            ),
            if (busy)
              const SizedBox(width: 22, height: 22, child: CircularProgressIndicator(strokeWidth: 2))
            else
              const Icon(Icons.chevron_right_rounded, color: JanColors.muted),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return JanPage(
      title: 'Where do you want to go?',
      maxWidth: 640,
      body: FutureBuilder<List<SocietyMembership>>(
        future: _future,
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
          final memberships = snapshot.data ?? const <SocietyMembership>[];
          final societies = EnterableSociety.fromMemberships(memberships);
          final pending = memberships.where((m) => m.isPending).length;
          return ListView(
            padding: const EdgeInsets.all(JanSpace.md),
            children: [
              _choice(
                icon: Icons.account_balance_rounded,
                color: JanColors.primary,
                title: 'Public',
                subtitle: 'Report road, water, garbage and other civic issues to the government.',
                onTap: _entering == null ? _public : null,
              ),
              const JanSectionHeader(title: 'My society'),
              if (snapshot.hasError)
                ErrorText(trs('Could not load your societies. You can still use Public.')),
              for (final s in societies)
                _choice(
                  icon: Icons.apartment_rounded,
                  color: JanColors.teal,
                  title: s.name,
                  subtitle: s.roles.map((r) => trs(SocietyRole.label(r))).join(', '),
                  onTap: _entering == null ? () => _society(s) : null,
                  busy: _entering == s.societyId,
                ),
              if (pending > 0)
                const Padding(
                  padding: EdgeInsets.only(bottom: JanSpace.sm),
                  child: JanBanner(
                    message: 'Your join request is waiting for approval.',
                    tone: JanBannerTone.warning,
                  ),
                ),
              if (_error != null) ...[ErrorText(_error!), const SizedBox(height: JanSpace.sm)],
              OutlinedButton.icon(
                onPressed: _join,
                icon: const Icon(Icons.add_home_outlined),
                label: Text(societies.isEmpty ? 'Join your society' : 'Join another society'),
              ),
            ],
          );
        },
      ),
    );
  }
}
