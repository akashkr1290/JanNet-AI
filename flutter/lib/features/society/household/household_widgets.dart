import 'package:flutter/material.dart' hide Text;

import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../../../core/widgets/jan_surfaces.dart';
import '../society_api.dart';
import 'household_api.dart';

/// "RT" for Ravi Tiwari.
String initials(String name) {
  final words = name.trim().split(RegExp(r'\s+')).where((w) => w.isNotEmpty).toList();
  if (words.isEmpty) return '?';
  final first = words.first.characters.first;
  return (words.length == 1 ? first : first + words.last.characters.first).toUpperCase();
}

/// Rounded square with a person's initials.
class InitialsTile extends StatelessWidget {
  final String name;
  final double size;
  const InitialsTile(this.name, {super.key, this.size = 42});

  @override
  Widget build(BuildContext context) => ExcludeSemantics(
        child: Container(
          width: size,
          height: size,
          alignment: Alignment.center,
          decoration: BoxDecoration(color: JanColors.primaryLight, borderRadius: BorderRadius.circular(12)),
          child: Text(initials(name), style: TextStyle(color: JanColors.primary, fontWeight: FontWeight.w800)),
        ),
      );
}

/// Small label with the role.
class RoleChip extends StatelessWidget {
  final String? role;
  final String? text;
  const RoleChip(String this.role, {super.key}) : text = null;

  /// Any other short label in the same look.
  const RoleChip.text(String this.text, {super.key}) : role = null;

  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
        decoration: BoxDecoration(color: JanColors.primaryLight, borderRadius: BorderRadius.circular(8)),
        child: Text(text ?? SocietyRole.label(role!),
            style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w700, color: JanColors.primary)),
      );
}

/// Name, details and role of one person.
class PersonRow extends StatelessWidget {
  final String name;
  final String detail;
  final String role;
  final VoidCallback? onTap;
  const PersonRow({super.key, required this.name, required this.detail, required this.role, this.onTap});

  @override
  Widget build(BuildContext context) => InkWell(
        onTap: onTap,
        borderRadius: JanRadius.smAll,
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: JanSpace.xs),
          child: Row(
            children: [
              InitialsTile(name),
              const SizedBox(width: JanSpace.sm),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(name, style: const TextStyle(fontWeight: FontWeight.w700)),
                    if (detail.isNotEmpty) Text(detail, style: TextStyle(fontSize: 13, color: JanColors.muted)),
                  ],
                ),
              ),
              RoleChip(role),
              if (onTap != null) Icon(Icons.chevron_right_rounded, color: JanColors.muted),
            ],
          ),
        ),
      );
}

/// What I may do in the flat, for people who cannot change it themselves.
class MyRightsCard extends StatelessWidget {
  final HomeRights rights;
  const MyRightsCard({super.key, required this.rights});

  Widget _line(String text, bool on) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 4),
        child: Row(
          children: [
            Icon(on ? Icons.check_circle_outline_rounded : Icons.lock_outline_rounded,
                color: on ? JanColors.teal : JanColors.amberDark, size: 20),
            const SizedBox(width: JanSpace.xs),
            Expanded(child: Text(text)),
            Text(on ? 'Allowed' : 'Not allowed',
                style: TextStyle(fontWeight: FontWeight.w700, color: on ? JanColors.teal : JanColors.amberDark)),
          ],
        ),
      );

  @override
  Widget build(BuildContext context) => JanCard(
        child: Column(
          children: [
            _line('Let visitors in', rights.admit),
            _line('Make entry codes', rights.makeCodes),
            _line('Add daily help and vehicles', rights.manageHelp),
            _line('Pay bills', rights.pay),
          ],
        ),
      );
}
