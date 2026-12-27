import '../../core/api/api_client.dart';
import '../../core/api/api_time.dart';
import 'society_api.dart';

/// The code in an invitation link or typed by hand (XXXX-XXXX-XXXX).
class InvitationCode {
  static const _length = 12;
  static final _notInCode = RegExp(r'[^0-9A-Z]');

  /// The code in its written form, or null when [text] cannot be one. A pasted
  /// link works too.
  static String? parse(String? text) {
    final last = (text ?? '').trim().split('/').last;
    final plain = last.toUpperCase().replaceAll(_notInCode, '');
    if (plain.length != _length) return null;
    return [for (var i = 0; i < _length; i += 4) plain.substring(i, i + 4)].join('-');
  }

  /// The code when a page address is an invitation link: /join/XXXX-XXXX-XXXX.
  static String? fromRoute(String? route) =>
      route != null && route.startsWith('/join/') ? parse(route) : null;
}

/// What an invitation link is for (GET /public/society-invitations/{code}).
class InvitationInfo {
  final String societyName;
  final String role;
  final String mobileLast4;

  /// Only for an invitation to a flat.
  final String? unitLabel;
  final String? invitedBy;

  const InvitationInfo(
      {required this.societyName, required this.role, required this.mobileLast4, this.unitLabel, this.invitedBy});

  factory InvitationInfo.fromJson(Map<String, dynamic> json) => InvitationInfo(
        societyName: json['societyName'] as String? ?? '',
        role: json['role'] as String? ?? '',
        mobileLast4: json['mobileLast4'] as String? ?? '',
        unitLabel: json['unitLabel'] as String?,
        invitedBy: json['invitedBy'] as String?,
      );
}

/// An invitation nobody accepted yet. [link] and [shareText] are only known
/// right after it was made; the server does not keep them.
class StaffInvitation {
  final String invitationId;
  final String role;
  final String mobileLast4;
  final DateTime? expiresAt;
  final String? link;
  final String? shareText;

  const StaffInvitation({
    required this.invitationId,
    required this.role,
    required this.mobileLast4,
    this.expiresAt,
    this.link,
    this.shareText,
  });

  factory StaffInvitation.fromJson(Map<String, dynamic> json) => StaffInvitation(
        invitationId: json['invitationId'] as String? ?? '',
        role: json['role'] as String? ?? '',
        mobileLast4: json['mobileLast4'] as String? ?? '',
        expiresAt: parseApiTimestamp(json['expiresAt']),
        link: json['link'] as String?,
        shareText: json['shareText'] as String?,
      );

  /// Hours until the link ends, rounded up.
  int hoursLeft(DateTime now) {
    final minutes = expiresAt?.difference(now).inMinutes ?? 0;
    return minutes <= 0 ? 0 : (minutes / 60).ceil();
  }
}

/// Staff invitations of JanNet Society.
class InvitationApi {
  InvitationApi._();
  static final InvitationApi instance = InvitationApi._();

  final ApiClient _api = ApiClient.instance;

  Future<StaffInvitation> invite(String mobileNumber, String role) async {
    final json = await SocietyApi.instance.inSociety((t) =>
        _api.post('/society/invitations', body: {'mobileNumber': mobileNumber, 'role': role}, bearer: t));
    return StaffInvitation.fromJson(json as Map<String, dynamic>);
  }

  Future<List<StaffInvitation>> open() async {
    final json = await SocietyApi.instance.inSociety((t) => _api.get('/society/invitations', bearer: t));
    return (json as List<dynamic>).map((e) => StaffInvitation.fromJson(e as Map<String, dynamic>)).toList();
  }

  Future<void> cancel(String invitationId) =>
      SocietyApi.instance.inSociety((t) => _api.post('/society/invitations/$invitationId/cancel', bearer: t));

  Future<InvitationInfo> info(String code) async =>
      InvitationInfo.fromJson(await _api.get('/public/society-invitations/$code') as Map<String, dynamic>);

  Future<SocietyMembership> accept(String code) async => SocietyMembership.fromJson(
      await _api.post('/societies/invitations/$code/accept') as Map<String, dynamic>);
}
