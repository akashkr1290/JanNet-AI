import 'package:flutter/material.dart' hide Text;

import '../../core/api/api_exception.dart';
import '../../core/l10n/tr_text.dart';
import '../../core/mobile_number.dart';
import '../../core/theme/jan_tokens.dart';
import '../../core/validators.dart';
import '../../core/widgets/error_text.dart';
import '../../core/widgets/jan_form_widgets.dart';
import '../../core/widgets/jan_states.dart';
import '../../core/widgets/jan_surfaces.dart';
import '../auth/auth_api.dart';
import '../auth/auth_navigation.dart';
import '../auth/screens/otp_verification_screen.dart';
import '../auth/widgets/auth_layout.dart';
import '../home_router.dart';
import '../landing/landing_screen.dart';
import 'invitation_api.dart';
import 'society_api.dart';
import 'society_home_screen.dart';

/// JanNet Society: somebody opened an invitation link: staff from the Society
/// Admin, or a co-owner, tenant or family member from the people of a flat. Signed in: one button joins the society. Not signed in: a
/// short registration, or sign-in; the invitation waits on this device and
/// comes back after sign-in.
class InvitationScreen extends StatefulWidget {
  final String code;
  const InvitationScreen({super.key, required this.code});

  @override
  State<InvitationScreen> createState() => _InvitationScreenState();
}

class _InvitationScreenState extends State<InvitationScreen> {
  late Future<(InvitationInfo, bool)> _future = _load();
  bool _busy = false;
  String? _error;

  /// Set once the invitation is used up, so a retry only enters the society.
  String? _joinedSociety;

  /// A co-owner is in after the Society Admin confirms.
  bool _waits = false;

  Future<(InvitationInfo, bool)> _load() async =>
      (await InvitationApi.instance.info(widget.code), await AuthApi.instance.isLoggedIn);

  Future<void> _accept() async {
    final navigator = Navigator.of(context);
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      var society = _joinedSociety;
      if (society == null) {
        final joined = await InvitationApi.instance.accept(widget.code);
        await SocietySession.instance.forgetInvitation();
        if (!joined.isApproved) {
          if (mounted) setState(() => _waits = true);
          return;
        }
        society = _joinedSociety = joined.societyId;
      }
      await SocietyApi.instance.enter(society);
      if (navigator.mounted) openAsOnlyPage(navigator, const SocietyHomeScreen());
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _signIn({bool otherAccount = false}) async {
    final navigator = Navigator.of(context);
    if (otherAccount) await AuthApi.instance.logout();
    await SocietySession.instance.rememberInvitation(widget.code);
    if (navigator.mounted) openSignIn(navigator);
  }

  /// Without the invitation: my home when signed in, the first page otherwise.
  Future<void> _leave() async {
    final navigator = Navigator.of(context);
    await SocietySession.instance.forgetInvitation();
    final Widget next = await AuthApi.instance.isLoggedIn ? await resolveHomeScreen() : const LandingScreen();
    if (navigator.mounted) openAsOnlyPage(navigator, next);
  }

  Future<void> _register(String name, String mobile, String email, String password) async {
    final navigator = Navigator.of(context);
    await AuthApi.instance.register(
      fullName: name,
      mobileNumber: mobile,
      email: email,
      password: password,
      otpChannel: 'EMAIL',
    );
    await SocietySession.instance.rememberInvitation(widget.code);
    if (!navigator.mounted) return;
    navigator.push(
      MaterialPageRoute(
        builder: (_) =>
            OtpVerificationScreen(mobileNumber: mobile, purpose: 'REGISTRATION', channel: 'EMAIL', email: email),
      ),
    );
  }

  Widget _signedIn() => Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (_error != null) ...[ErrorText(_error!), const SizedBox(height: JanSpace.md)],
          FilledButton(
            onPressed: _busy ? null : _accept,
            child: _busy ? const JanButtonSpinner() : const Text('Join the society'),
          ),
          const SizedBox(height: JanSpace.xs),
          TextButton(
            onPressed: _busy ? null : () => _signIn(otherAccount: true),
            child: const Text('Use another account'),
          ),
          TextButton(onPressed: _busy ? null : _leave, child: const Text('Not now')),
        ],
      );

  @override
  Widget build(BuildContext context) {
    return JanAuthLayout(
      child: FutureBuilder<(InvitationInfo, bool)>(
        future: _future,
        builder: (context, snapshot) {
          if (snapshot.connectionState != ConnectionState.done) return const JanLoadingView();
          if (snapshot.hasError) {
            final error = snapshot.error;
            final gone = error is ApiException && error.status == 404;
            return Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                JanErrorState.fromError(
                  error,
                  fallback: 'The invitation could not be opened.',
                  onRetry: gone ? null : () => setState(() {
                            _future = _load();
                          }),
                ),
                TextButton(onPressed: _leave, child: const Text('Open NagrikConnect')),
              ],
            );
          }
          final (info, signedIn) = snapshot.data!;
          return Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              InvitationHeader(info: info),
              if (info.role == SocietyRole.tenant && !_waits) ...[
                const JanBanner(
                    message: 'You will decide about visitors, daily help and vehicles of the flat. The owner can see who came and left, the daily help and the vehicles.'),
                const SizedBox(height: JanSpace.md),
              ],
              if (_waits) ...[
                const JanBanner(
                    tone: JanBannerTone.success,
                    message: 'Done. You can enter after the Society Admin confirms you as co-owner.'),
                const SizedBox(height: JanSpace.sm),
                FilledButton(onPressed: _leave, child: const Text('Open NagrikConnect')),
              ] else if (signedIn) _signedIn() else InvitationForm(info: info, onRegister: _register, onSignIn: _signIn),
            ],
          );
        },
      ),
    );
  }
}

class InvitationHeader extends StatelessWidget {
  final InvitationInfo info;
  const InvitationHeader({super.key, required this.info});

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(bottom: JanSpace.lg),
        child: JanPageHeading(
          title: trs('Join {0}')
              .replaceAll('{0}', [if (info.unitLabel != null) info.unitLabel!, info.societyName].join(', ')),
          subtitle: (info.invitedBy == null
                  ? trs('The Society Admin invited you. Your role: {0}.')
                  : trs('{1} invited you. Your role: {0}.').replaceAll('{1}', info.invitedBy!))
              .replaceAll('{0}', trs(SocietyRole.label(info.role))),
        ),
      );
}

/// Short registration of an invited person. The home area is not asked for: it
/// is only needed for civic complaints and can be set later.
class InvitationForm extends StatefulWidget {
  final InvitationInfo info;
  final Future<void> Function(String name, String mobile, String email, String password) onRegister;
  final Future<void> Function() onSignIn;
  const InvitationForm({super.key, required this.info, required this.onRegister, required this.onSignIn});

  @override
  State<InvitationForm> createState() => _InvitationFormState();
}

class _InvitationFormState extends State<InvitationForm> {
  final _formKey = GlobalKey<FormState>();
  final _name = TextEditingController();
  final _mobile = TextEditingController();
  final _email = TextEditingController();
  final _password = TextEditingController();
  bool _hidden = true;
  bool _busy = false;
  String? _error;

  @override
  void dispose() {
    _name.dispose();
    _mobile.dispose();
    _email.dispose();
    _password.dispose();
    super.dispose();
  }

  String? _checkMobile(String? value) {
    final v = (value ?? '').trim();
    return v.length == MobileNumberFormatter.maxDigits && v.endsWith(widget.info.mobileLast4)
        ? null
        : trs('Enter your mobile number ending in {0}').replaceAll('{0}', widget.info.mobileLast4);
  }

  static String? _translated(String? message) => message == null ? null : trs(message);

  Future<void> _submit() async {
    if (!_formKey.currentState!.validate()) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await widget.onRegister(_name.text.trim(), _mobile.text.trim(), _email.text.trim(), _password.text);
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = e.message);
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    return Form(
      key: _formKey,
      autovalidateMode: AutovalidateMode.onUserInteraction,
      child: AutofillGroup(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const JanFieldLabel('Full Name'),
            TextFormField(
              controller: _name,
              textInputAction: TextInputAction.next,
              textCapitalization: TextCapitalization.words,
              autofillHints: const [AutofillHints.name],
              decoration: InputDecoration(
                hintText: trs('Your full name'),
                prefixIcon: const Icon(Icons.badge_outlined),
              ),
              validator: (v) => _translated(validatePersonName(v)),
            ),
            const SizedBox(height: JanSpace.md),
            const JanFieldLabel('Mobile Number'),
            TextFormField(
              controller: _mobile,
              keyboardType: TextInputType.phone,
              inputFormatters: mobileNumberInput,
              textInputAction: TextInputAction.next,
              autofillHints: const [AutofillHints.telephoneNumberNational],
              decoration: InputDecoration(
                hintText: '******${widget.info.mobileLast4}',
                prefixIcon: const Icon(Icons.phone_iphone_rounded),
                prefixText: '+91  ',
                helperText: trs('This link works only for the number ending in {0}.')
                    .replaceAll('{0}', widget.info.mobileLast4),
                helperMaxLines: 2,
              ),
              validator: _checkMobile,
            ),
            const SizedBox(height: JanSpace.md),
            const JanFieldLabel('Email Address'),
            TextFormField(
              controller: _email,
              keyboardType: TextInputType.emailAddress,
              textInputAction: TextInputAction.next,
              autofillHints: const [AutofillHints.email],
              decoration: InputDecoration(
                hintText: trs('name@example.com'),
                prefixIcon: const Icon(Icons.alternate_email_rounded),
                helperText: trs('Your verification code comes here.'),
              ),
              validator: (v) => (v ?? '').contains('@') ? null : trs('Enter a valid email address'),
            ),
            const SizedBox(height: JanSpace.md),
            const JanFieldLabel('Create Password'),
            TextFormField(
              controller: _password,
              obscureText: _hidden,
              textInputAction: TextInputAction.done,
              autofillHints: const [AutofillHints.newPassword],
              decoration: InputDecoration(
                hintText: trs('At least 8 characters'),
                errorMaxLines: 2,
                prefixIcon: const Icon(Icons.lock_outline_rounded),
                suffixIcon: IconButton(
                  tooltip: trs(_hidden ? 'Show password' : 'Hide password'),
                  icon: Icon(_hidden ? Icons.visibility_outlined : Icons.visibility_off_outlined),
                  onPressed: () => setState(() => _hidden = !_hidden),
                ),
              ),
              validator: (v) => _translated(validateNewPassword(v)),
            ),
            JanPasswordStrength(controller: _password),
            const SizedBox(height: JanSpace.lg),
            if (_error != null) ...[ErrorText(_error!), const SizedBox(height: JanSpace.md)],
            FilledButton(
              onPressed: _busy ? null : _submit,
              child: _busy ? const JanButtonSpinner() : const Text('Join the society'),
            ),
            const SizedBox(height: JanSpace.xs),
            TextButton(onPressed: _busy ? null : widget.onSignIn, child: const Text('I already have an account')),
            Wrap(
              alignment: WrapAlignment.center,
              crossAxisAlignment: WrapCrossAlignment.center,
              children: [
                Text('By creating an account you agree to the', style: TextStyle(color: JanColors.muted, fontSize: 13)),
                TextButton(
                    onPressed: () => Navigator.of(context).pushNamed('/terms'), child: const Text('Terms of Use')),
                Text('and', style: TextStyle(color: JanColors.muted, fontSize: 13)),
                TextButton(
                    onPressed: () => Navigator.of(context).pushNamed('/privacy'), child: const Text('Privacy Policy')),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

/// Asks for the code of an invitation (the link opens in the browser; in the
/// Android app the code is typed or the link pasted) and opens it.
class InvitationCodeDialog extends StatefulWidget {
  const InvitationCodeDialog({super.key});

  static Future<void> open(BuildContext context) async {
    final navigator = Navigator.of(context);
    final code = await showDialog<String>(context: context, builder: (_) => const InvitationCodeDialog());
    if (code != null) navigator.push(MaterialPageRoute(builder: (_) => InvitationScreen(code: code)));
  }

  @override
  State<InvitationCodeDialog> createState() => _InvitationCodeDialogState();
}

class _InvitationCodeDialogState extends State<InvitationCodeDialog> {
  final _code = TextEditingController();
  String? _error;

  @override
  void dispose() {
    _code.dispose();
    super.dispose();
  }

  void _open() {
    final code = InvitationCode.parse(_code.text);
    if (code == null) {
      setState(() => _error = trs('Check the code: it has 12 letters and digits.'));
    } else {
      Navigator.of(context).pop(code);
    }
  }

  @override
  Widget build(BuildContext context) => AlertDialog(
        title: const Text('Invitation'),
        content: TextField(
          controller: _code,
          autofocus: true,
          textCapitalization: TextCapitalization.characters,
          onSubmitted: (_) => _open(),
          decoration: InputDecoration(
            labelText: trs('Invitation link or code'),
            hintText: 'XXXX-XXXX-XXXX',
            errorText: _error,
            errorMaxLines: 2,
          ),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.of(context).pop(), child: const Text('Cancel')),
          FilledButton(onPressed: _open, child: const Text('Continue')),
        ],
      );
}
