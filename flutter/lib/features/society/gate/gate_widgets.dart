import 'package:flutter/material.dart' hide Text;
import 'package:url_launcher/url_launcher.dart';

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import 'gate_api.dart';

/// Shared gate widgets, matching the Figma file "JanNet Society - App
/// screens" (page "Gate (Section 4)"): status chip, visitor card, quick
/// action tile and small buttons.

/// "2:40" for 160 seconds (minutes and seconds the visitor has waited).
String waitingClock(int seconds) {
  final s = seconds < 0 ? 0 : seconds;
  return '${s ~/ 60}:${(s % 60).toString().padLeft(2, '0')}';
}

/// Time of day in the phone's own time zone: "08:15 AM".
String clockTime(DateTime? time) {
  if (time == null) return '';
  final t = time.toLocal();
  final h = t.hour % 12 == 0 ? 12 : t.hour % 12;
  return '${h.toString().padLeft(2, '0')}:${t.minute.toString().padLeft(2, '0')} ${t.hour < 12 ? 'AM' : 'PM'}';
}

/// Icon of a visitor type.
IconData gateKindIcon(String kind) => switch (kind) {
      GateKind.delivery => Icons.redeem_rounded,
      GateKind.cab => Icons.local_taxi_outlined,
      GateKind.service => Icons.handyman_outlined,
      GateKind.resident => Icons.directions_car_outlined,
      _ => Icons.people_alt_outlined,
    };

/// Opens a link outside the app (browser, phone dialer, WhatsApp). Returns false when nothing could open it.
Future<bool> openExternal(Uri uri) async {
  try {
    return await launchUrl(uri, mode: LaunchMode.externalApplication);
  } catch (_) {
    return false;
  }
}

/// Status chip: amber waiting (with the time), teal inside, blue parcel,
/// red not let in, grey left or no answer.
class GateStatusChip extends StatelessWidget {
  final String status;
  final int waitingSeconds;
  const GateStatusChip({super.key, required this.status, this.waitingSeconds = 0});

  @override
  Widget build(BuildContext context) {
    final (Color bg, Color fg) = switch (status) {
      GateStatus.waiting => (JanColors.amberLight, JanColors.amberDark),
      GateStatus.inside => (JanColors.tealLight, JanColors.teal),
      GateStatus.parcelAtGate => (JanColors.primaryLight, JanColors.primary),
      GateStatus.denied => (JanColors.errorLight, JanColors.error),
      _ => (JanColors.surfaceAlt, JanColors.muted),
    };
    final waiting = status == GateStatus.waiting && waitingSeconds > 0;
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(color: bg, borderRadius: BorderRadius.circular(8)),
      child: Text(waiting ? '${trs('Waiting')} ${waitingClock(waitingSeconds)}' : GateStatus.label(status),
          style: TextStyle(color: fg, fontSize: 12, fontWeight: FontWeight.w700)),
    );
  }
}

/// Rounded icon tile.
class GateTile extends StatelessWidget {
  final IconData icon;
  final Color background;
  final Color foreground;
  final double size;
  const GateTile({super.key, required this.icon, this.background = JanColors.primaryLight,
      this.foreground = JanColors.primary, this.size = 42});

  @override
  Widget build(BuildContext context) => Container(
        width: size,
        height: size,
        decoration: BoxDecoration(color: background, borderRadius: BorderRadius.circular(size * 0.28)),
        child: Icon(icon, color: foreground, size: size * 0.5),
      );
}

/// Small button used inside cards (Figma "Button / ...").
class GateButton extends StatelessWidget {
  final String label;
  final VoidCallback? onPressed;
  final GateButtonKind kind;
  const GateButton({super.key, required this.label, required this.onPressed, this.kind = GateButtonKind.outline});

  @override
  Widget build(BuildContext context) {
    final style = ButtonStyle(
      padding: const WidgetStatePropertyAll(EdgeInsets.symmetric(horizontal: 12, vertical: 10)),
      shape: WidgetStatePropertyAll(RoundedRectangleBorder(borderRadius: BorderRadius.circular(10))),
      textStyle: const WidgetStatePropertyAll(TextStyle(fontSize: 13, fontWeight: FontWeight.w700)),
    );
    final child = Text(label, textAlign: TextAlign.center);
    return switch (kind) {
      GateButtonKind.primary => FilledButton(onPressed: onPressed, style: style, child: child),
      GateButtonKind.danger => FilledButton(
          onPressed: onPressed,
          style: style.copyWith(
            backgroundColor: const WidgetStatePropertyAll(JanColors.errorLight),
            foregroundColor: const WidgetStatePropertyAll(JanColors.error),
          ),
          child: child),
      GateButtonKind.outline => OutlinedButton(onPressed: onPressed, style: style, child: child),
    };
  }
}

enum GateButtonKind { primary, outline, danger }

/// One register row as a card: type icon, name and type, flat and vehicle,
/// status, and the buttons [actions] (Figma "Visitor / ...").
class GateEntryCard extends StatelessWidget {
  final GateEntry entry;
  final List<Widget> actions;
  final VoidCallback? onTap;
  final bool showFlat;
  const GateEntryCard({super.key, required this.entry, this.actions = const [], this.onTap, this.showFlat = true});

  @override
  Widget build(BuildContext context) {
    final e = entry;
    final resident = e.kind == GateKind.resident;
    final title = resident
        ? trs('Resident vehicle')
        : [e.displayName, [trs(GateKind.label(e.kind)), if (e.company != null) e.company!].join(', ')].join('  |  ');
    final meta = [
      if (showFlat && e.unitLabel != null) e.unitLabel!,
      if (e.vehiclePlate != null) displayPlate(e.vehiclePlate),
      if (e.enteredAt != null) trs('In {0}').replaceAll('{0}', clockTime(e.enteredAt)),
      if (e.exitedAt != null) trs('Out {0}').replaceAll('{0}', clockTime(e.exitedAt)),
      if (e.enteredAt == null && e.createdAt != null) clockTime(e.createdAt),
    ].join('  |  ');
    return Padding(
      padding: const EdgeInsets.only(bottom: JanSpace.xs),
      child: JanCard(
        onTap: onTap,
        semanticLabel: '${e.number}, $title',
        padding: const EdgeInsets.all(14),
        borderRadius: JanRadius.mdAll,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              children: [
                GateTile(
                  icon: gateKindIcon(e.kind),
                  background: resident ? JanColors.tealLight : JanColors.primaryLight,
                  foreground: resident ? JanColors.teal : JanColors.primary,
                ),
                const SizedBox(width: JanSpace.sm),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(title,
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w700, color: JanColors.navy)),
                      if (meta.isNotEmpty)
                        Text(meta, style: const TextStyle(fontSize: 12.5, color: JanColors.muted)),
                      if (e.guardNote != null)
                        Text(e.guardNote!, style: const TextStyle(fontSize: 12.5, color: JanColors.muted)),
                    ],
                  ),
                ),
                const SizedBox(width: JanSpace.xs),
                GateStatusChip(status: e.status, waitingSeconds: e.waitingSeconds),
              ],
            ),
            if (actions.isNotEmpty) ...[
              const SizedBox(height: JanSpace.sm),
              Row(
                children: [
                  for (var i = 0; i < actions.length; i++) ...[
                    if (i > 0) const SizedBox(width: JanSpace.xs),
                    Expanded(child: actions[i]),
                  ],
                ],
              ),
            ],
          ],
        ),
      ),
    );
  }
}

/// Quick action tile on the guard desk (Figma "Action / ...").
class GateQuickAction extends StatelessWidget {
  final IconData icon;
  final String label;
  final Color background;
  final Color foreground;
  final VoidCallback onTap;
  const GateQuickAction({super.key, required this.icon, required this.label, required this.onTap,
      this.background = JanColors.primaryLight, this.foreground = JanColors.primary});

  @override
  Widget build(BuildContext context) => JanCard(
        onTap: onTap,
        semanticLabel: trs(label),
        padding: const EdgeInsets.symmetric(vertical: 12, horizontal: 6),
        borderRadius: JanRadius.mdAll,
        child: Column(
          children: [
            GateTile(icon: icon, background: background, foreground: foreground, size: 40),
            const SizedBox(height: 6),
            Text(label,
                textAlign: TextAlign.center,
                style: const TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700, color: JanColors.navy)),
          ],
        ),
      );
}

/// Grey capital section label (Figma "WAITING FOR THE FLAT").
class GateLabel extends StatelessWidget {
  final String text;
  const GateLabel(this.text, {super.key});

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(top: JanSpace.sm, bottom: JanSpace.xs),
        child: Text(text,
            style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w700, color: JanColors.muted, letterSpacing: 0.4)),
      );
}
