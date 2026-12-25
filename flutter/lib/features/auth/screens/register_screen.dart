import '../../../core/mobile_number.dart';
import '../../settings/screens/privacy_policy_screen.dart';
import '../../../core/widgets/error_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_form_widgets.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../widgets/auth_layout.dart';
import 'package:flutter/material.dart' hide Text;

import '../../../core/api/api_exception.dart';
import '../../../core/validators.dart';
import '../auth_api.dart';
import '../widgets/home_area_field.dart';
import 'otp_verification_screen.dart';
import '../../../core/l10n/tr_text.dart';

/// SRS Screen 16.1 "Registration / Login" (registration half) - Phase 17.
/// Public/unauthenticated screen (SecurityConfig permits `/auth/**` and
/// `/public/areas/**` without a token). Fields match RegisterRequest: Full
/// Name, Mobile Number, Email (optional), home area, Password.
///
/// The home area (SRS 16.1 "Ward/Area") is found from the phone's location or
/// a PIN code, see HomeAreaField. It is asked for, but registration can go on
/// without one when none could be found.
class RegisterScreen extends StatefulWidget {
  const RegisterScreen({super.key});

  @override
  State<RegisterScreen> createState() => _RegisterScreenState();
}

class _RegisterScreenState extends State<RegisterScreen> {
  final _formKey = GlobalKey<FormState>();
  final _fullNameController = TextEditingController();
  final _mobileController = TextEditingController();
  final _emailController = TextEditingController();
  final _passwordController = TextEditingController();
  final _confirmPasswordController = TextEditingController();
  bool _loading = false;
  bool _obscurePassword = true;
  bool _obscureConfirm = true;
  String? _error;

  // Audit GAP-004 (SRS 15.1/15.2): verify by SMS (default) or by e-mail.
  String _otpChannel = 'SMS';

  HomeArea? _homeArea;
  bool _areaUnavailable = false;
  String? _areaError;

  static final _mobilePattern = RegExp(r'^[6-9]\d{9}$');
  static final _passwordPattern =
      RegExp(r'^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^a-zA-Z0-9]).{8,}$');

  Future<void> _submit() async {
    final fieldsValid = _formKey.currentState!.validate();
    final areaMissing = _homeArea == null && !_areaUnavailable;
    setState(() => _areaError = areaMissing ? 'Find your area and confirm it.' : null);
    if (!fieldsValid || areaMissing) return;
    setState(() {
      _loading = true;
      _error = null;
    });
    final mobile = _mobileController.text.trim();
    final email = _emailController.text.trim();
    try {
      await AuthApi.instance.register(
        fullName: _fullNameController.text.trim(),
        mobileNumber: mobile,
        email: email,
        password: _passwordController.text,
        localBodyCode: _homeArea?.body.code,
        wardId: _homeArea?.ward?.wardId,
        otpChannel: _otpChannel,
      );
      if (!mounted) return;
      Navigator.of(context).pushReplacement(
        MaterialPageRoute(
          builder: (_) => OtpVerificationScreen(
            mobileNumber: mobile,
            purpose: 'REGISTRATION',
            channel: _otpChannel,
            email: email.isEmpty ? null : email,
          ),
        ),
      );
    } on ApiException catch (e) {
      setState(() => _error = e.message);
    } catch (e) {
      setState(() => _error = 'Registration failed: $e');
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  void dispose() {
    _fullNameController.dispose();
    _mobileController.dispose();
    _emailController.dispose();
    _passwordController.dispose();
    _confirmPasswordController.dispose();
    super.dispose();
  }

  void _openPrivacy() =>
      Navigator.of(context).push(MaterialPageRoute(builder: (_) => const PrivacyPolicyScreen()));

  void _openTerms() =>
      Navigator.of(context).push(MaterialPageRoute(builder: (_) => const TermsOfUseScreen()));

  // UI redesign: reference "Create your account". Validation rules, the API
  // call and the OTP hand-off above are unchanged.
  @override
  Widget build(BuildContext context) {
    return JanAuthLayout(
      showBackButton: true,
      child: Form(
        key: _formKey,
        autovalidateMode: AutovalidateMode.onUserInteraction,
        child: AutofillGroup(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              const JanAuthHeader(
                title: 'Create your account',
                subtitle: 'Join JanNet AI to report and track civic issues in your city.',
              ),
              const JanFieldLabel('Full Name'),
              TextFormField(
                controller: _fullNameController,
                textInputAction: TextInputAction.next,
                textCapitalization: TextCapitalization.words,
                autofillHints: const [AutofillHints.name],
                decoration: InputDecoration(
                  hintText: trs('Your full name'),
                  prefixIcon: Icon(Icons.badge_outlined),
                ),
                validator: validatePersonName, // audit GAP-054 (SRS 17.1)
              ),
              const SizedBox(height: JanSpace.md),
              const JanFieldLabel('Mobile Number'),
              TextFormField(
                controller: _mobileController,
                keyboardType: TextInputType.phone,
                inputFormatters: mobileNumberInput,
                textInputAction: TextInputAction.next,
                autofillHints: const [AutofillHints.telephoneNumberNational],
                decoration: InputDecoration(
                  hintText: trs('10-digit number'),
                  prefixIcon: Icon(Icons.phone_iphone_rounded),
                  prefixText: '+91  ',
                  helperText: trs('Used to sign in and for complaint updates.'),
                ),
                validator: (v) => (v == null || !_mobilePattern.hasMatch(v.trim()))
                    ? 'Enter a valid 10-digit mobile number'
                    : null,
              ),
              const SizedBox(height: JanSpace.md),
              const JanFieldLabel('Email Address (optional)'),
              TextFormField(
                controller: _emailController,
                keyboardType: TextInputType.emailAddress,
                textInputAction: TextInputAction.next,
                autofillHints: const [AutofillHints.email],
                decoration: InputDecoration(
                  hintText: trs('name@example.com'),
                  prefixIcon: Icon(Icons.alternate_email_rounded),
                ),
                validator: (v) {
                  if (v == null || v.trim().isEmpty) {
                    return _otpChannel == 'EMAIL' ? 'Enter your email to receive the code by email' : null;
                  }
                  return v.contains('@') ? null : 'Enter a valid email address';
                },
              ),
              const SizedBox(height: JanSpace.md),
              const JanFieldLabel('Send verification code by'),
              SegmentedButton<String>(
                segments: const [
                  ButtonSegment(value: 'SMS', icon: Icon(Icons.sms_outlined), label: Text('SMS')),
                  ButtonSegment(value: 'EMAIL', icon: Icon(Icons.alternate_email_rounded), label: Text('Email')),
                ],
                selected: {_otpChannel},
                onSelectionChanged: _loading ? null : (s) => setState(() => _otpChannel = s.first),
              ),
              const SizedBox(height: JanSpace.md),
              const JanFieldLabel('Where do you live?'),
              HomeAreaField(
                enabled: !_loading,
                onChanged: (area) => setState(() {
                  _homeArea = area;
                  _areaUnavailable = false;
                  _areaError = null;
                }),
                onUnavailable: () => setState(() => _areaUnavailable = true),
              ),
              if (_areaError != null) ...[const SizedBox(height: JanSpace.xs), ErrorText(_areaError!)],
              const SizedBox(height: JanSpace.md),
              const JanFieldLabel('Create Password'),
              TextFormField(
                controller: _passwordController,
                obscureText: _obscurePassword,
                textInputAction: TextInputAction.next,
                autofillHints: const [AutofillHints.newPassword],
                decoration: InputDecoration(
                  hintText: trs('At least 8 characters'),
                  prefixIcon: const Icon(Icons.lock_outline_rounded),
                  suffixIcon: IconButton(
                    tooltip: trs(_obscurePassword ? 'Show password' : 'Hide password'),
                    icon: Icon(_obscurePassword ? Icons.visibility_outlined : Icons.visibility_off_outlined),
                    onPressed: () => setState(() => _obscurePassword = !_obscurePassword),
                  ),
                ),
                validator: (v) => (v == null || !_passwordPattern.hasMatch(v))
                    ? 'At least 8 characters, with upper, lower, a digit, and a special character'
                    : null,
              ),
              JanPasswordStrength(controller: _passwordController),
              const SizedBox(height: JanSpace.md),
              const JanFieldLabel('Confirm Password'),
              TextFormField(
                controller: _confirmPasswordController,
                obscureText: _obscureConfirm,
                textInputAction: TextInputAction.done,
                decoration: InputDecoration(
                  hintText: trs('Re-enter your password'),
                  prefixIcon: const Icon(Icons.lock_reset_rounded),
                  suffixIcon: IconButton(
                    tooltip: trs(_obscureConfirm ? 'Show password' : 'Hide password'),
                    icon: Icon(_obscureConfirm ? Icons.visibility_outlined : Icons.visibility_off_outlined),
                    onPressed: () => setState(() => _obscureConfirm = !_obscureConfirm),
                  ),
                ),
                validator: (v) => (v != _passwordController.text) ? 'Passwords do not match' : null,
              ),
              const SizedBox(height: JanSpace.xl),
              if (_error != null) ...[
                ErrorText(_error!),
                const SizedBox(height: JanSpace.md),
              ],
              FilledButton(
                onPressed: _loading ? null : _submit,
                child: _loading ? const JanButtonSpinner() : const Text('Create Account'),
              ),
              const SizedBox(height: JanSpace.sm),
              Wrap(
                alignment: WrapAlignment.center,
                crossAxisAlignment: WrapCrossAlignment.center,
                children: [
                  const Text('By creating an account you agree to the', style: TextStyle(color: JanColors.muted, fontSize: 13)),
                  TextButton(onPressed: _openTerms, child: const Text('Terms of Use')),
                  const Text('and', style: TextStyle(color: JanColors.muted, fontSize: 13)),
                  TextButton(onPressed: _openPrivacy, child: const Text('Privacy Policy')),
                ],
              ),
              TextButton(
                onPressed: _loading ? null : () => Navigator.of(context).maybePop(),
                child: const TextRich(
                  TextSpan(
                    text: 'Already have an account? ',
                    style: TextStyle(color: JanColors.slate, fontWeight: FontWeight.w500),
                    children: [
                      TextSpan(
                        text: 'Sign In',
                        style: TextStyle(color: JanColors.primary, fontWeight: FontWeight.w800, decoration: TextDecoration.underline),
                      ),
                    ],
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
