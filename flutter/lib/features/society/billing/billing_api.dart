import '../../../core/api/api_client.dart';
import '../../../core/api/api_config.dart';
import '../../../core/api/api_time.dart';
import '../../../core/api/upload_file.dart';
import '../../../core/l10n/tr_text.dart';
import '../society_api.dart';

/// JanNet Society: maintenance bills. Amounts are whole rupees. Money goes
/// straight to the society; the app only keeps the books.
class BillStatus {
  static const draft = 'DRAFT';
  static const due = 'DUE';
  static const check = 'CHECK';
  static const paid = 'PAID';
  static const cancelled = 'CANCELLED';

  /// English label; the Text widget translates it.
  static String label(Bill b) => switch (b.status) {
        draft => 'Draft',
        due => b.late ? 'Late' : 'Not paid yet',
        check => 'Check payment',
        paid => 'Paid',
        _ => 'Cancelled',
      };
}

class PayMethod {
  static const upi = 'UPI';
  static const all = [upi, 'CASH', 'CHEQUE', 'BANK'];

  static String label(String method) => switch (method) {
        'CASH' => 'Cash',
        'CHEQUE' => 'Cheque',
        'BANK' => 'Bank transfer',
        _ => 'UPI',
      };
}

/// 230000 -> "₹2,30,000"
String rupees(int amount) {
  final digits = '${amount.abs()}';
  var out = digits.length > 3 ? digits.substring(digits.length - 3) : digits;
  for (var end = digits.length - 3; end > 0; end -= 2) {
    out = '${digits.substring(end - 2 < 0 ? 0 : end - 2, end)},$out';
  }
  return '${amount < 0 ? '- ' : ''}₹$out';
}

const _months = [
  'January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', //
  'December',
];

/// "2026-12"
String periodOf(DateTime day) => '${day.year}-${day.month.toString().padLeft(2, '0')}';

String shiftPeriod(String period, int months) =>
    periodOf(DateTime(int.parse(period.substring(0, 4)), int.parse(period.substring(5)) + months));

/// "December 2026" in the chosen language.
String monthLabel(String period) => '${trs(_months[int.parse(period.substring(5)) - 1])} ${period.substring(0, 4)}';

/// "10/12/2026"
String dayLabel(DateTime? day) => day == null ? '-' : '${day.day}/${day.month}/${day.year}';

/// A day as the server reads it: "2026-12-10".
String _isoDay(DateTime day) => '${periodOf(day)}-${day.day.toString().padLeft(2, '0')}';

DateTime? _day(Object? json) => json is String ? DateTime.tryParse(json) : null;
int _int(Object? json) => (json as num?)?.toInt() ?? 0;

class Bill {
  final String billId;
  final String period;
  final String unitLabel;
  final int amount;
  final int penalty;
  final int total;
  final String status;
  final bool late;
  final DateTime? dueOn;
  final String? penaltyRemovedWhy;
  final String? cancelReason;
  final String? paymentId;
  final String? method;
  final String? reference;
  final DateTime? paidOn;
  final String? receiptNo;
  final String? refuseReason;

  const Bill({
    required this.billId,
    required this.period,
    required this.unitLabel,
    required this.amount,
    this.penalty = 0,
    int? total,
    required this.status,
    this.late = false,
    this.dueOn,
    this.penaltyRemovedWhy,
    this.cancelReason,
    this.paymentId,
    this.method,
    this.reference,
    this.paidOn,
    this.receiptNo,
    this.refuseReason,
  }) : total = total ?? amount + penalty;

  factory Bill.fromJson(Map<String, dynamic> json) => Bill(
        billId: json['billId'] as String? ?? '',
        period: json['period'] as String? ?? '2026-01',
        unitLabel: json['unitLabel'] as String? ?? '',
        amount: _int(json['amount']),
        penalty: _int(json['penalty']),
        total: _int(json['total']),
        status: json['status'] as String? ?? '',
        late: json['late'] == true,
        dueOn: _day(json['dueOn']),
        penaltyRemovedWhy: json['penaltyRemovedWhy'] as String?,
        cancelReason: json['cancelReason'] as String?,
        paymentId: json['paymentId'] as String?,
        method: json['method'] as String?,
        reference: json['reference'] as String?,
        paidOn: _day(json['paidOn']),
        receiptNo: json['receiptNo'] as String?,
        refuseReason: json['refuseReason'] as String?,
      );
}

/// A bill of my own unit; [upiLink] opens a UPI app with the amount filled in.
class MyBill {
  final Bill bill;
  final String? upiId;
  final String? upiLink;

  /// False when the owner or tenant did not allow me to pay.
  final bool mayPay;
  const MyBill({required this.bill, this.upiId, this.upiLink, this.mayPay = true});

  factory MyBill.fromJson(Map<String, dynamic> json) => MyBill(
        bill: Bill.fromJson(json['bill'] as Map<String, dynamic>),
        upiId: json['upiId'] as String?,
        upiLink: json['upiLink'] as String?,
        mayPay: json['mayPay'] as bool? ?? true,
      );
}

class BillMonth {
  final String period;
  final int drafts;
  final int billed;
  final int billedCount;
  final int received;
  final int receivedCount;
  final int stillDue;
  final int stillDueCount;
  final DateTime? suggestedDueOn;
  final List<Bill> bills;

  const BillMonth({
    required this.period,
    this.drafts = 0,
    this.billed = 0,
    this.billedCount = 0,
    this.received = 0,
    this.receivedCount = 0,
    this.stillDue = 0,
    this.stillDueCount = 0,
    this.suggestedDueOn,
    this.bills = const [],
  });

  factory BillMonth.fromJson(Map<String, dynamic> json) => BillMonth(
        period: json['period'] as String,
        drafts: _int(json['drafts']),
        billed: _int(json['billed']),
        billedCount: _int(json['billedCount']),
        received: _int(json['received']),
        receivedCount: _int(json['receivedCount']),
        stillDue: _int(json['stillDue']),
        stillDueCount: _int(json['stillDueCount']),
        suggestedDueOn: _day(json['suggestedDueOn']),
        bills: (json['bills'] as List<dynamic>? ?? const [])
            .map((e) => Bill.fromJson(e as Map<String, dynamic>))
            .toList(),
      );
}

class PendingPayment {
  final Bill bill;
  final String enteredByName;
  final DateTime? enteredAt;
  const PendingPayment({required this.bill, required this.enteredByName, this.enteredAt});

  factory PendingPayment.fromJson(Map<String, dynamic> json) => PendingPayment(
        bill: Bill.fromJson(json['bill'] as Map<String, dynamic>),
        enteredByName: json['enteredByName'] as String? ?? 'Member',
        enteredAt: parseApiTimestamp(json['enteredAt']),
      );
}

class PenaltyKind {
  static const none = 'NONE';
  static const fixed = 'FIXED';
  static const percent = 'PERCENT';

  static String label(String kind) => switch (kind) {
        fixed => 'Fixed amount',
        percent => 'Percent per month',
        _ => 'No penalty',
      };
}

class BillingSettings {
  final bool autoCreate;
  final int createDay;
  final int payByDay;
  final int unitAmount;
  final String penaltyKind;
  final int penaltyAmount;
  final num penaltyPercent;
  final int graceDays;
  final String? upiId;

  const BillingSettings({
    this.autoCreate = false,
    this.createDay = 1,
    this.payByDay = 10,
    this.unitAmount = 0,
    this.penaltyKind = PenaltyKind.none,
    this.penaltyAmount = 0,
    this.penaltyPercent = 0,
    this.graceDays = 5,
    this.upiId,
  });

  factory BillingSettings.fromJson(Map<String, dynamic> json) => BillingSettings(
        autoCreate: json['autoCreate'] == true,
        createDay: _int(json['createDay']),
        payByDay: _int(json['payByDay']),
        unitAmount: _int(json['unitAmount']),
        penaltyKind: json['penaltyKind'] as String? ?? PenaltyKind.none,
        penaltyAmount: _int(json['penaltyAmount']),
        penaltyPercent: json['penaltyPercent'] as num? ?? 0,
        graceDays: _int(json['graceDays']),
        upiId: json['upiId'] as String?,
      );

  Map<String, dynamic> toJson() => {
        'autoCreate': autoCreate,
        'createDay': createDay,
        'payByDay': payByDay,
        'unitAmount': unitAmount,
        'penaltyKind': penaltyKind,
        'penaltyAmount': penaltyAmount,
        'penaltyPercent': penaltyPercent,
        'graceDays': graceDays,
        'upiId': upiId,
      };
}

class Expense {
  final String expenseId;
  final String title;
  final int amount;
  final DateTime? spentOn;
  final bool billAdded;
  const Expense({required this.expenseId, required this.title, required this.amount, this.spentOn, this.billAdded = false});

  factory Expense.fromJson(Map<String, dynamic> json) => Expense(
        expenseId: json['expenseId'] as String? ?? '',
        title: json['title'] as String? ?? '',
        amount: _int(json['amount']),
        spentOn: _day(json['spentOn']),
        billAdded: json['billAdded'] == true,
      );
}

/// Money in and out of a month, for every resident. Never says which unit has
/// not paid.
class Ledger {
  final String period;
  final int moneyIn;
  final int payments;
  final int billsPaid;
  final int billsSent;
  final int moneyOut;
  final int left;
  final List<Expense> expenses;

  const Ledger({
    required this.period,
    this.moneyIn = 0,
    this.payments = 0,
    this.billsPaid = 0,
    this.billsSent = 0,
    this.moneyOut = 0,
    this.left = 0,
    this.expenses = const [],
  });

  factory Ledger.fromJson(Map<String, dynamic> json) => Ledger(
        period: json['period'] as String,
        moneyIn: _int(json['moneyIn']),
        payments: _int(json['payments']),
        billsPaid: _int(json['billsPaid']),
        billsSent: _int(json['billsSent']),
        moneyOut: _int(json['moneyOut']),
        left: _int(json['left']),
        expenses: (json['expenses'] as List<dynamic>? ?? const [])
            .map((e) => Expense.fromJson(e as Map<String, dynamic>))
            .toList(),
      );
}

class BillingApi {
  BillingApi._();
  static final BillingApi instance = BillingApi._();

  static const _base = '/society/billing';
  final ApiClient _api = ApiClient.instance;

  Future<dynamic> _get(String path, [Map<String, String>? query]) =>
      SocietyApi.instance.inSociety((t) => _api.get('$_base$path', query: query, bearer: t));
  Future<dynamic> _post(String path, [Map<String, dynamic>? body]) =>
      SocietyApi.instance.inSociety((t) => _api.post('$_base$path', body: body, bearer: t));
  Future<dynamic> _put(String path, Map<String, dynamic> body) =>
      SocietyApi.instance.inSociety((t) => _api.put('$_base$path', body: body, bearer: t));

  Bill _bill(dynamic json) => Bill.fromJson(json as Map<String, dynamic>);
  BillMonth _month(dynamic json) => BillMonth.fromJson(json as Map<String, dynamic>);
  Uri _link(dynamic json) => Uri.parse(ApiConfig.resolve((json as Map<String, dynamic>)['url'] as String));

  // ---- residents ----

  Future<List<MyBill>> mine() async =>
      (await _get('/bills/mine') as List<dynamic>).map((e) => MyBill.fromJson(e as Map<String, dynamic>)).toList();

  Future<void> pay(String billId, String utr, DateTime paidOn) =>
      _post('/bills/$billId/pay', {'utr': utr, 'paidOn': _isoDay(paidOn)});

  /// A link to the PDF that works for a few minutes.
  Future<Uri> receipt(String billId) async => _link(await _post('/bills/$billId/receipt'));

  Future<Ledger> ledger(String period) async =>
      Ledger.fromJson(await _get('/ledger', {'period': period}) as Map<String, dynamic>);

  Future<Uri> ledgerPdf(String period) async => _link(await _post('/ledger/pdf?period=$period'));

  // ---- Society Admin ----

  Future<BillingSettings> settings() async =>
      BillingSettings.fromJson(await _get('/settings') as Map<String, dynamic>);

  Future<void> saveSettings(BillingSettings settings) => _put('/settings', settings.toJson());

  Future<BillMonth> month(String period) async => _month(await _get('/bills', {'period': period}));

  Future<BillMonth> createDrafts(String period) async => _month(await _post('/drafts', {'period': period}));

  Future<BillMonth> deleteDrafts(String period) async => _month(await _post('/drafts/delete', {'period': period}));

  Future<BillMonth> sendDrafts(String period, DateTime dueOn) async =>
      _month(await _post('/drafts/send', {'period': period, 'dueOn': _isoDay(dueOn)}));

  Future<Bill> changeAmount(String billId, int amount, bool everyMonth) async =>
      _bill(await _put('/bills/$billId/amount', {'amount': amount, 'everyMonth': everyMonth}));

  Future<void> remind(String billId) => _post('/bills/$billId/remind');

  /// Reminds every late unit of the month; returns how many.
  Future<int> remindLate(String period) async =>
      _int((await _post('/remind', {'period': period}) as Map<String, dynamic>)['count']);

  Future<Bill> cancel(String billId, String reason) async =>
      _bill(await _post('/bills/$billId/cancel', {'reason': reason}));

  Future<Bill> removePenalty(String billId, String reason) async =>
      _bill(await _post('/bills/$billId/remove-penalty', {'reason': reason}));

  Future<Bill> enterPayment(String billId, String method, String reference, DateTime paidOn) async =>
      _bill(await _post('/bills/$billId/payments',
          {'method': method, if (reference.isNotEmpty) 'reference': reference, 'paidOn': _isoDay(paidOn)}));

  Future<List<PendingPayment>> pending() async => (await _get('/payments') as List<dynamic>)
      .map((e) => PendingPayment.fromJson(e as Map<String, dynamic>))
      .toList();

  Future<Bill> confirm(String paymentId) async => _bill(await _post('/payments/$paymentId/confirm'));

  Future<Bill> refuse(String paymentId, String reason) async =>
      _bill(await _post('/payments/$paymentId/refuse', {'reason': reason}));

  Future<void> addExpense(String title, int amount, DateTime spentOn, UploadFile? photo) =>
      SocietyApi.instance.inSociety((t) => _api.postMultipartFiles('$_base/expenses',
          fields: {'title': title, 'amount': '$amount', 'spentOn': _isoDay(spentOn)},
          filePart: 'photo',
          files: [if (photo != null) photo],
          bearer: t));

  Future<void> removeExpense(String expenseId, String reason) =>
      _post('/expenses/$expenseId/remove', {'reason': reason});

  Future<Uri> expensePhoto(String expenseId) async => _link(await _post('/expenses/$expenseId/photo'));
}
