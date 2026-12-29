import 'package:flutter/material.dart' hide Text;

import '../../core/l10n/tr_text.dart';
import '../../core/theme/jan_tokens.dart';

/// The screens of the Civic preview (civic_preview_screen.dart). All names,
/// numbers and places here are made up.
class PreviewTab {
  final IconData icon;
  final String name;
  const PreviewTab(this.icon, this.name);
}

class PreviewStep {
  /// Index in [PreviewRole.tabs].
  final int tab;
  final String title;
  final String text;
  final List<Widget> Function() draw;
  const PreviewStep(this.tab, this.title, this.text, this.draw);
}

class PreviewRole {
  final String name;
  final IconData icon;
  final List<PreviewTab> tabs;
  final List<PreviewStep> steps;
  const PreviewRole(this.name, this.icon, this.tabs, this.steps);
}

const _pothole = Icons.edit_road_rounded;
const _garbage = Icons.delete_outline_rounded;
const _light = Icons.light_outlined;
const _water = Icons.water_drop_outlined;

final previewRoles = <PreviewRole>[
  PreviewRole('Citizen', Icons.person_outline_rounded, const [
    PreviewTab(Icons.dashboard_outlined, 'Dashboard'),
    PreviewTab(Icons.add_a_photo_outlined, 'Submit'),
    PreviewTab(Icons.list_alt_outlined, 'My Complaints'),
    PreviewTab(Icons.groups_outlined, 'Community'),
  ], [
    PreviewStep(0, 'Dashboard', 'See all your complaints at a glance.', () => [
          _button('Report an Issue', Icons.add_a_photo_outlined),
          _stats([('5', 'Total'), ('2', 'Pending'), ('1', 'In Progress'), ('2', 'Closed')]),
          _item(_pothole, 'Pothole', 'SAMPLE-0005', 'Assigned'),
          _item(_garbage, 'Garbage', 'SAMPLE-0004', 'Closed'),
        ]),
    PreviewStep(1, 'Take a photo', 'Capture the problem with your camera or pick a photo from your gallery.', () => [
          _photo(),
          _button('Use Camera', Icons.photo_camera_outlined),
          _button('Choose Photo', Icons.photo_library_outlined, main: false),
        ]),
    PreviewStep(1, 'Photo check', 'The AI model checks the photo and suggests the category', () => [
          _photo(marked: true),
          _card([_line('Pothole'), _line('The photo is clear')]),
          _bar('Pothole', 0.9),
        ]),
    PreviewStep(1, 'Confirm the place',
        'Check the detected location, or search for an area and move the pin to the exact spot.', () => [
          _map(),
          _button('Yes, correct', Icons.check_rounded),
          _button('No, change it', Icons.close_rounded, main: false),
        ]),
    PreviewStep(1, 'Report Submitted', 'You get a reference number to follow the complaint.', () => [
          const SizedBox(height: 40),
          Icon(Icons.check_circle_rounded, color: JanColors.teal, size: 84),
          const SizedBox(height: 12),
          _center('SAMPLE-0005'),
          const SizedBox(height: 12),
          _button('Track Status', Icons.timeline_rounded),
        ]),
    PreviewStep(2, 'My Complaints', 'Open a complaint to see its status.', () => [
          _item(_pothole, 'Pothole', 'SAMPLE-0005', 'In Progress'),
          _item(_garbage, 'Garbage', 'SAMPLE-0004', 'Closed'),
          _item(_light, 'Street Light', 'SAMPLE-0003', 'Assigned'),
          _item(_water, 'Water Leakage', 'SAMPLE-0002', 'Closed'),
        ]),
    PreviewStep(2, 'Status Timeline', 'Follow every step until the problem is fixed.', () => [
          _photo(height: 90),
          _card([
            _line('Submitted'),
            _line('Under Review'),
            _line('Verified'),
            _line('Assigned'),
            _line('In Progress', icon: Icons.construction_rounded),
            _line('Resolved', done: false),
          ]),
        ]),
    PreviewStep(2, 'Is the issue fixed?', 'Compare the photos, then close the complaint or open it again.', () => [
          _beforeAfter(),
          _button('Yes - Confirm Resolution', Icons.check_rounded),
          _button('Open it again', Icons.replay_rounded, main: false),
        ]),
    PreviewStep(3, 'Community', 'Where civic issues are being reported across your city.', () => [
          _stats([('24', 'Total reports'), ('6', 'Open issues')]),
          _bar('Pothole', 0.8),
          _bar('Garbage', 0.5),
          _bar('Street Light', 0.3),
        ]),
    PreviewStep(0, 'Ask Sahayak', 'Ask about your complaint in your own language.', () => [
          _bubble('Where is my complaint?', mine: true),
          _bubble('Follow every step until the problem is fixed.'),
          _bubble('How do I report a problem?', mine: true),
          _bubble('Capture the problem with your camera or pick a photo from your gallery.'),
        ]),
    PreviewStep(0, 'Notifications', 'You get a message when the status changes.', () => [
          _item(Icons.notifications_outlined, 'Resolved', 'SAMPLE-0005'),
          _item(Icons.notifications_outlined, 'In Progress', 'SAMPLE-0005'),
          _item(Icons.notifications_outlined, 'Assigned', 'SAMPLE-0005'),
          _item(Icons.notifications_outlined, 'Verified', 'SAMPLE-0005'),
        ]),
  ]),
  PreviewRole('Verification Team', Icons.verified_outlined, const [
    PreviewTab(Icons.fact_check_outlined, 'AI Review Queue'),
    PreviewTab(Icons.gavel_rounded, 'Appeals'),
    PreviewTab(Icons.wrong_location_outlined, 'Location Check'),
  ], [
    PreviewStep(0, 'AI Review Queue', 'Low-confidence AI results waiting for a human decision', () => [
          _item(_pothole, 'Pothole', 'SAMPLE-0012', 'Under Review'),
          _item(_garbage, 'Garbage', 'SAMPLE-0011', 'Under Review'),
          _item(_water, 'Water Leakage', 'SAMPLE-0010', 'Under Review'),
        ]),
    PreviewStep(0, 'Verify Complaint', 'Check the photo and the category, then accept or reject.', () => [
          _photo(marked: true),
          _card([_field('Category', 'Pothole')]),
          _button('Accept AI Classification', Icons.check_rounded),
          _button('Reject', Icons.close_rounded, main: false),
        ]),
    PreviewStep(1, 'Appeals', 'Citizen appeals against rejected complaints', () => [
          _item(_garbage, 'Garbage', 'SAMPLE-0009', 'Pending'),
          _item(_light, 'Street Light', 'SAMPLE-0008', 'Pending'),
        ]),
    PreviewStep(2, 'Location Check', 'Confirm the ward where no ward map could prove it', () => [
          _map(),
          _card([_field('Ward', '1')]),
          _button('Confirm location', Icons.check_rounded),
        ]),
  ]),
  PreviewRole('Officer and maintenance', Icons.engineering_outlined, const [
    PreviewTab(Icons.dashboard_outlined, 'Dashboard'),
    PreviewTab(Icons.inbox_outlined, 'Queue'),
  ], [
    PreviewStep(0, 'Dashboard', 'Your open work and what is late.', () => [
          _stats([('3', 'Assigned'), ('1', 'In Progress'), ('8', 'Resolved'), ('0', 'Overdue')]),
          _item(_pothole, 'Pothole', 'SAMPLE-0005', 'Assigned'),
        ]),
    PreviewStep(1, 'Queue', 'Complaints assigned to you', () => [
          _item(_pothole, 'Pothole', 'SAMPLE-0005', 'Assigned'),
          _item(_light, 'Street Light', 'SAMPLE-0007', 'In Progress'),
          _item(Icons.radio_button_checked_rounded, 'Open Manhole', 'SAMPLE-0006', 'Escalated'),
        ]),
    PreviewStep(1, 'Update Status', 'Start the work and write a short note.', () => [
          _photo(height: 100),
          _card([_line('Assigned'), _line('In Progress', icon: Icons.construction_rounded)]),
          _button('Update Status', Icons.sync_rounded),
        ]),
    PreviewStep(1, 'Photo of the repair', 'Add a photo of the finished repair. The citizen then checks it.', () => [
          _photo(repaired: true),
          _card([_line('Resolved')]),
          _button('Submit', Icons.send_rounded),
        ]),
  ]),
  PreviewRole('Department Head', Icons.supervisor_account_outlined, const [
    PreviewTab(Icons.inbox_outlined, 'Queue'),
    PreviewTab(Icons.bar_chart_rounded, 'Performance'),
    PreviewTab(Icons.dashboard_outlined, 'Dashboard'),
    PreviewTab(Icons.gavel_rounded, 'Appeals'),
    PreviewTab(Icons.wrong_location_outlined, 'Location'),
  ], [
    PreviewStep(0, 'Department Queue', 'See every complaint of the department and who works on it.', () => [
          _item(_pothole, 'Pothole', 'SAMPLE-0005', 'Assigned'),
          _item(_pothole, 'Pothole', 'SAMPLE-0004', 'Escalated'),
          _item(Icons.radio_button_checked_rounded, 'Open Manhole', 'SAMPLE-0006', 'In Progress'),
        ]),
    PreviewStep(1, 'Department Performance', 'Compare the work and the delays of the officers.', () => [
          _stats([('12', 'Total'), ('9', 'Resolved')]),
          _bar('Government Officer', 0.8, number: '1'),
          _bar('Government Officer', 0.6, number: '2'),
          _bar('Government Officer', 0.4, number: '3'),
        ]),
    PreviewStep(2, 'Department Dashboard', 'The numbers of the whole department.', () => [
          _stats([('12', 'Total'), ('3', 'Open'), ('9', 'Resolved'), ('1', 'Escalated')]),
          _bar('Pothole', 0.7),
          _bar('Open Manhole', 0.3),
        ]),
    PreviewStep(3, 'Pending Appeals', 'Citizen appeals against rejected complaints', () => [
          _item(_pothole, 'Pothole', 'SAMPLE-0003', 'Pending'),
          _button('Accept', Icons.check_rounded),
          _button('Reject', Icons.close_rounded, main: false),
        ]),
    PreviewStep(4, 'Location Check', 'Confirm the ward where no ward map could prove it', () => [
          _map(),
          _card([_field('Ward', '1')]),
          _button('Confirm location', Icons.check_rounded),
        ]),
  ]),
  PreviewRole('Administrator', Icons.admin_panel_settings_outlined, const [
    PreviewTab(Icons.dashboard_outlined, 'Dashboard'),
    PreviewTab(Icons.people_outline_rounded, 'Users'),
    PreviewTab(Icons.tune_rounded, 'Settings'),
    PreviewTab(Icons.domain_outlined, 'Setup'),
    PreviewTab(Icons.alt_route_rounded, 'Routing'),
    PreviewTab(Icons.history_rounded, 'Audit Log'),
  ], [
    PreviewStep(0, 'Admin Dashboard', 'The numbers of all departments.', () => [
          _stats([('48', 'Total'), ('11', 'Open'), ('35', 'Resolved'), ('2', 'Escalated')]),
          _bar('Pothole', 0.8),
          _bar('Garbage', 0.6),
          _bar('Water Leakage', 0.3),
        ]),
    PreviewStep(1, 'User Management', 'Add staff and switch accounts on or off.', () => [
          _item(Icons.engineering_outlined, 'Government Officer', '', 'Active'),
          _item(Icons.supervisor_account_outlined, 'Department Head', '', 'Active'),
          _item(Icons.verified_outlined, 'Verification Team', '', 'Active'),
        ]),
    PreviewStep(2, 'Platform Settings', 'Set the limits that the whole platform follows.', () => [
          _bar('Low', 0.9),
          _bar('Medium', 0.6),
          _bar('High', 0.4),
          _bar('Critical', 0.2),
          _button('Save', Icons.check_rounded),
        ]),
    PreviewStep(3, 'Municipal Setup', 'Manage departments, wards and sensitive zones.', () => [
          _item(Icons.apartment_outlined, 'Departments'),
          _item(Icons.map_outlined, 'Wards'),
          _item(Icons.school_outlined, 'Sensitive zones'),
          _item(Icons.build_circle_outlined, 'Maintenance'),
        ]),
    PreviewStep(4, 'Routing Rules', 'Choose which department gets each type of problem.', () => [
          _item(_pothole, 'Pothole', '', 'Active'),
          _item(_garbage, 'Garbage', '', 'Active'),
          _item(_water, 'Water Leakage', '', 'Active'),
          _item(_light, 'Street Light', '', 'Active'),
        ]),
    PreviewStep(5, 'Audit Log', 'See who changed what and when.', () => [
          _item(Icons.sync_rounded, 'Update Status', 'SAMPLE-0005'),
          _item(Icons.people_outline_rounded, 'User Management', '10:42'),
          _item(Icons.alt_route_rounded, 'Routing Rules', '10:15'),
          _item(Icons.tune_rounded, 'Platform Settings', '09:58'),
        ]),
  ]),
];

// ---- parts of the drawn screens ----

Widget _box(Widget child, {EdgeInsets padding = const EdgeInsets.all(10)}) => Container(
      margin: const EdgeInsets.only(bottom: 8),
      padding: padding,
      decoration: BoxDecoration(
        color: JanColors.card,
        borderRadius: JanRadius.smAll,
        border: Border.all(color: JanColors.divider),
      ),
      child: child,
    );

Widget _card(List<Widget> children) =>
    _box(Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: children));

Widget _line(String text, {bool done = true, IconData? icon}) => Padding(
      padding: const EdgeInsets.symmetric(vertical: 4),
      child: Row(children: [
        Icon(icon ?? (done ? Icons.check_circle_rounded : Icons.radio_button_unchecked_rounded),
            size: 18, color: done ? JanColors.teal : JanColors.muted),
        const SizedBox(width: 8),
        Expanded(child: Text(text, style: TextStyle(color: done ? JanColors.ink : JanColors.muted, fontSize: 14))),
      ]),
    );

Widget _field(String name, String value) => Row(children: [
      Expanded(child: Text(name, style: TextStyle(color: JanColors.muted, fontSize: 13))),
      const SizedBox(width: 8),
      Flexible(
          child: Text(value, style: TextStyle(color: JanColors.navy, fontSize: 14, fontWeight: FontWeight.w700))),
    ]);

Widget _center(String text) => Text(text,
    textAlign: TextAlign.center,
    style: TextStyle(color: JanColors.navy, fontSize: 18, fontWeight: FontWeight.w800));

Widget _button(String text, IconData icon, {bool main = true}) => Container(
      margin: const EdgeInsets.only(bottom: 8),
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 11),
      decoration: BoxDecoration(
        color: main ? JanColors.primary : null,
        borderRadius: JanRadius.smAll,
        border: Border.all(color: JanColors.primary),
      ),
      child: Row(mainAxisAlignment: MainAxisAlignment.center, children: [
        Icon(icon, size: 17, color: main ? JanColors.onPrimary : JanColors.primary),
        const SizedBox(width: 8),
        Flexible(
          child: Text(text,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: TextStyle(
                  color: main ? JanColors.onPrimary : JanColors.primary, fontSize: 14, fontWeight: FontWeight.w700)),
        ),
      ]),
    );

Widget _stats(List<(String, String)> values) => Column(children: [
      for (var i = 0; i < values.length; i += 2)
        Row(children: [
          for (final (j, value) in values.skip(i).take(2).indexed) ...[
            if (j > 0) const SizedBox(width: 8),
            Expanded(
              child: _box(Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(value.$1, style: TextStyle(color: JanColors.navy, fontSize: 21, fontWeight: FontWeight.w800)),
                Text(value.$2,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(color: JanColors.muted, fontSize: 12.5)),
              ])),
            ),
          ],
        ]),
    ]);

Widget _item(IconData icon, String title, [String subtitle = '', String? chip]) => _box(Row(children: [
      Container(
        width: 36,
        height: 36,
        decoration: BoxDecoration(color: JanColors.primaryLight, borderRadius: JanRadius.smAll),
        child: Icon(icon, size: 19, color: JanColors.primary),
      ),
      const SizedBox(width: 10),
      Expanded(
        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(title,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: TextStyle(color: JanColors.navy, fontSize: 14, fontWeight: FontWeight.w700)),
          if (subtitle.isNotEmpty) Text(subtitle, style: TextStyle(color: JanColors.muted, fontSize: 12)),
        ]),
      ),
      if (chip != null)
        Container(
          constraints: const BoxConstraints(maxWidth: 96),
          padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
          decoration: BoxDecoration(color: JanColors.tealLight, borderRadius: JanRadius.smAll),
          child: Text(chip,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: TextStyle(color: JanColors.teal, fontSize: 11.5, fontWeight: FontWeight.w700)),
        ),
    ]));

Widget _bar(String name, double value, {String? number}) => Padding(
      padding: const EdgeInsets.only(bottom: 12),
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        Row(children: [
          Expanded(child: Text(name, style: TextStyle(color: JanColors.ink, fontSize: 13))),
          if (number != null) Text(number, style: TextStyle(color: JanColors.muted, fontSize: 13)),
        ]),
        const SizedBox(height: 5),
        ClipRRect(
          borderRadius: JanRadius.smAll,
          child: LinearProgressIndicator(
              value: value, minHeight: 8, color: JanColors.teal, backgroundColor: JanColors.inset),
        ),
      ]),
    );

Widget _bubble(String text, {bool mine = false}) => Align(
      alignment: mine ? AlignmentDirectional.centerEnd : AlignmentDirectional.centerStart,
      child: Container(
        constraints: const BoxConstraints(maxWidth: 210),
        margin: const EdgeInsets.only(bottom: 10),
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 9),
        decoration: BoxDecoration(
          color: mine ? JanColors.primary : JanColors.card,
          borderRadius: JanRadius.mdAll,
          border: Border.all(color: mine ? JanColors.primary : JanColors.divider),
        ),
        child: Text(text,
            style: TextStyle(color: mine ? JanColors.onPrimary : JanColors.ink, fontSize: 13.5, height: 1.35)),
      ),
    );

/// A drawn road with a hole, or the same road repaired.
Widget _photo({double height = 150, bool marked = false, bool repaired = false}) => Container(
      height: height,
      margin: const EdgeInsets.only(bottom: 8),
      decoration: const BoxDecoration(color: Color(0xFF3D4248), borderRadius: JanRadius.smAll),
      child: Center(
        child: repaired
            ? Icon(Icons.check_circle_outline_rounded, color: JanColors.white, size: height * 0.32)
            : Container(
                padding: const EdgeInsets.all(10),
                decoration: BoxDecoration(border: marked ? Border.all(color: const Color(0xFF9CC5FF), width: 2) : null),
                child: Container(
                  width: height * 0.5,
                  height: height * 0.22,
                  decoration: const BoxDecoration(
                      color: Color(0xFF15171A), borderRadius: BorderRadius.all(Radius.elliptical(60, 30))),
                ),
              ),
      ),
    );

Widget _beforeAfter() => Row(children: [
      for (final (i, name) in ['Before', 'After'].indexed) ...[
        if (i > 0) const SizedBox(width: 8),
        Expanded(
          child: Column(children: [
            _photo(height: 110, repaired: i == 1),
            Text(name, style: TextStyle(color: JanColors.muted, fontSize: 13)),
            const SizedBox(height: 10),
          ]),
        ),
      ],
    ]);

/// A drawn map with two roads and the pin.
Widget _map() => Container(
      height: 180,
      margin: const EdgeInsets.only(bottom: 8),
      clipBehavior: Clip.antiAlias,
      decoration: const BoxDecoration(color: Color(0xFFE3E6EA), borderRadius: JanRadius.smAll),
      child: Stack(alignment: Alignment.center, children: [
        Positioned(left: 0, right: 0, top: 104, child: Container(height: 14, color: JanColors.white)),
        Positioned(top: 0, bottom: 0, left: 70, child: Container(width: 14, color: JanColors.white)),
        const Icon(Icons.location_on_rounded, color: Color(0xFFC62828), size: 44),
      ]),
    );
