import '../../../core/api/api_client.dart';
import '../society_api.dart';

int _int(Object? json) => (json as num?)?.toInt() ?? 0;

/// One guard, worker or maintenance person in a month.
class StaffPay {
  final int staffId;
  final String name;
  final String role;
  final bool onDuty;

  /// Days of the month on which duty was started.
  final List<int> workedDays;

  /// Rupees for [baseDays] working days; 0 until the pay is entered.
  final int monthlyPay;
  final int baseDays;

  /// Days that are paid, or were paid when [paidOn] is set.
  final int days;
  final int amount;
  final DateTime? paidOn;

  const StaffPay({
    required this.staffId,
    required this.name,
    required this.role,
    this.onDuty = false,
    this.workedDays = const [],
    this.monthlyPay = 0,
    this.baseDays = 0,
    this.days = 0,
    this.amount = 0,
    this.paidOn,
  });

  bool get paid => paidOn != null;

  /// The salary for other days, in whole rupees like the server counts it.
  int amountFor(int days) => baseDays == 0 ? 0 : (2 * monthlyPay * days + baseDays) ~/ (2 * baseDays);

  factory StaffPay.fromJson(Map<String, dynamic> json) => StaffPay(
        staffId: _int(json['staffId']),
        name: json['name'] as String? ?? '',
        role: json['role'] as String? ?? '',
        onDuty: json['onDuty'] == true,
        workedDays: [for (final d in json['workedDays'] as List? ?? const []) _int(d)],
        monthlyPay: _int(json['monthlyPay']),
        baseDays: _int(json['baseDays']),
        days: _int(json['days']),
        amount: _int(json['amount']),
        paidOn: json['paidOn'] is String ? DateTime.tryParse(json['paidOn'] as String) : null,
      );
}

class StaffMonth {
  final String period;
  final int onDutyNow;
  final int paid;
  final List<StaffPay> staff;
  const StaffMonth({required this.period, this.onDutyNow = 0, this.paid = 0, this.staff = const []});

  factory StaffMonth.fromJson(Map<String, dynamic> json) => StaffMonth(
        period: json['period'] as String,
        onDutyNow: _int(json['onDutyNow']),
        paid: _int(json['paid']),
        staff: [for (final s in json['staff'] as List? ?? const []) StaffPay.fromJson(s as Map<String, dynamic>)],
      );
}

/// Attendance and salaries, only for the Society Admin.
class StaffPayApi {
  StaffPayApi._();
  static final StaffPayApi instance = StaffPayApi._();

  static const _base = '/society/staff-pay';
  final ApiClient _api = ApiClient.instance;

  Future<StaffMonth> month(String period) async => StaffMonth.fromJson(await SocietyApi.instance
      .inSociety((t) => _api.get(_base, query: {'period': period}, bearer: t)) as Map<String, dynamic>);

  Future<void> setPay(int staffId, int monthlyPay, int baseDays) => SocietyApi.instance.inSociety((t) =>
      _api.put('$_base/$staffId', body: {'monthlyPay': monthlyPay, 'baseDays': baseDays}, bearer: t));

  /// [days] for each staffId.
  Future<void> pay(String period, Map<int, int> days) => SocietyApi.instance.inSociety((t) => _api.post('$_base/pay',
      body: {
        'period': period,
        'staff': [for (final MapEntry(:key, :value) in days.entries) {'staffId': key, 'days': value}],
      },
      bearer: t));
}
