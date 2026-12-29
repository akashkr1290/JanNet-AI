import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart' hide Text;
import 'package:flutter/services.dart' show SystemNavigator;

import '../platform_status.dart';
import '../theme/jan_tokens.dart';
import '../update/update_banner.dart';
import 'jan_liquid.dart';
import 'jan_logo.dart';
import 'jan_surfaces.dart';
import '../l10n/tr_text.dart';

/// One navigation destination in a role's home shell.
class JanDestination {
  final String label;
  final IconData icon;
  final IconData selectedIcon;
  final WidgetBuilder builder;

  /// Large page heading shown above the page; null hides it (for pages that
  /// render their own greeting/heading).
  final String? heading;
  final String? subheading;

  const JanDestination({
    required this.label,
    required this.icon,
    IconData? selectedIcon,
    required this.builder,
    this.heading,
    this.subheading,
  }) : selectedIcon = selectedIcon ?? icon;
}

/// A top-bar action (notifications, settings, appeals ...).
class JanShellAction {
  final IconData icon;
  final String tooltip;
  final VoidCallback onPressed;

  /// A dot on the icon while true (new messages).
  final ValueListenable<bool>? dot;

  const JanShellAction({required this.icon, required this.tooltip, required this.onPressed, this.dot});

  Widget button() {
    final listenable = dot;
    if (listenable == null) return IconButton(onPressed: onPressed, icon: Icon(icon), tooltip: trs(tooltip));
    return ValueListenableBuilder<bool>(
      valueListenable: listenable,
      builder: (context, on, _) => IconButton(
        onPressed: onPressed,
        icon: Badge(isLabelVisible: on, smallSize: 10, backgroundColor: JanColors.error, child: Icon(icon)),
        tooltip: on ? '${trs(tooltip)}, ${trs('new')}' : trs(tooltip),
      ),
    );
  }
}

/// Adaptive home shell shared by every role (citizen, officer, verification,
/// department head, admin, society):
///  * phones/tablets: JanNet top bar + floating liquid-glass bottom
///    navigation;
///  * web/desktop (>= [JanBreakpoints.expanded]): a raised soft side panel
///    with the logo and role, a glass top bar, and width-capped content.
/// Only the selected page is built (same behaviour as the previous shells).
///
/// Back goes to the tab opened before this one, then to the first tab; there a
/// second Back within two seconds closes the app. It never signs out.
class JanShell extends StatefulWidget {
  final String roleLabel;
  final List<JanDestination> destinations;
  final int currentIndex;
  final ValueChanged<int> onDestinationSelected;
  final List<JanShellAction> actions;
  final VoidCallback onLogout;

  /// Who is signed in (name, role, department), shown under the logo on the
  /// wide layout and at the top of the page on phones. Null shows [roleLabel].
  final Widget? identity;

  /// Optional floating button (the citizen's JanNet Sahayak button).
  final Widget? floatingActionButton;

  /// Optional Civic / Society switch, above the page (in the side panel on
  /// wide screens).
  final Widget? modeSwitch;

  const JanShell({
    super.key,
    required this.roleLabel,
    this.identity,
    this.floatingActionButton,
    this.modeSwitch,
    required this.destinations,
    required this.currentIndex,
    required this.onDestinationSelected,
    required this.actions,
    required this.onLogout,
  });

  @override
  State<JanShell> createState() => _JanShellState();
}

class _JanShellState extends State<JanShell> {
  static const _closeWindow = Duration(seconds: 2);

  /// Tabs to go back to, oldest first.
  final List<int> _visited = [];
  bool _goingBack = false;
  DateTime? _lastBackOnFirstTab;

  @override
  void didUpdateWidget(JanShell oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.currentIndex == widget.currentIndex) return;
    if (!_goingBack) {
      _visited.remove(oldWidget.currentIndex); // each tab at most once, so Back never loops
      _visited.add(oldWidget.currentIndex);
    }
    _visited.remove(widget.currentIndex);
    _goingBack = false;
  }

  void _back() {
    _visited.removeWhere((i) => i >= widget.destinations.length);
    if (_visited.isNotEmpty || widget.currentIndex != 0) {
      final target = _visited.isEmpty ? 0 : _visited.removeLast();
      _goingBack = true;
      widget.onDestinationSelected(target);
      return;
    }
    final now = DateTime.now();
    final last = _lastBackOnFirstTab;
    if (last != null && now.difference(last) < _closeWindow) {
      SystemNavigator.pop();
      return;
    }
    _lastBackOnFirstTab = now;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(const SnackBar(duration: _closeWindow, content: Text('Press Back again to close the app.')));
  }

  @override
  Widget build(BuildContext context) {
    return PopScope<Object?>(
      canPop: Navigator.of(context).canPop(),
      onPopInvokedWithResult: (didPop, _) {
        if (!didPop) _back();
      },
      child: _JanShellLayout(widget),
    );
  }
}

class _JanShellLayout extends StatelessWidget {
  final JanShell shell;
  const _JanShellLayout(this.shell);

  @override
  Widget build(BuildContext context) {
    final JanShell(
      :roleLabel,
      :identity,
      :floatingActionButton,
      :modeSwitch,
      :destinations,
      :currentIndex,
      :onDestinationSelected,
      :actions,
      :onLogout,
    ) = shell;
    final destination = destinations[currentIndex];
    final page = KeyedSubtree(key: ValueKey<int>(currentIndex), child: destination.builder(context));
    final wide = JanBreakpoints.isExpanded(context);
    final content = Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        // Audit GAP-037: maintenance / announcement banner for every role.
        const ResponsiveCenter(child: PlatformStatusBanner()),
        const ResponsiveCenter(
          child: Padding(padding: EdgeInsets.symmetric(horizontal: JanSpace.md), child: UpdateBanner()),
        ),
        if (!wide && modeSwitch != null)
          ResponsiveCenter(
            child: Padding(
              padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.xs, JanSpace.md, JanSpace.xxs),
              child: modeSwitch,
            ),
          ),
        // Phones have no side rail: show who is signed in above the page.
        if (!wide && identity != null)
          ResponsiveCenter(
            child: Padding(
              padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.xs, JanSpace.md, 0),
              child: DefaultTextStyle.merge(
                style: TextStyle(color: JanColors.navy),
                child: IconTheme.merge(data: IconThemeData(color: JanColors.navy), child: identity),
              ),
            ),
          ),
        if (destination.heading != null)
          ResponsiveCenter(
            child: Padding(
              padding: const EdgeInsets.fromLTRB(JanSpace.md, JanSpace.xs, JanSpace.md, JanSpace.xs),
              child: JanPageHeading(title: destination.heading!, subtitle: destination.subheading),
            ),
          ),
        Expanded(child: ResponsiveCenter(child: page)),
      ],
    );

    if (wide) {
      return Scaffold(
        floatingActionButton: floatingActionButton,
        body: JanBackdrop(
          child: Row(
            children: [
              Padding(
                padding: const EdgeInsets.all(JanSpace.md),
                child: _SideRail(
                  roleLabel: roleLabel,
                  identity: identity,
                  modeSwitch: modeSwitch,
                  destinations: destinations,
                  currentIndex: currentIndex,
                  onSelect: onDestinationSelected,
                  onLogout: onLogout,
                ),
              ),
              Expanded(
                child: Column(
                  children: [
                    _WideTopBar(title: destination.label, actions: actions),
                    Expanded(child: content),
                  ],
                ),
              ),
            ],
          ),
        ),
      );
    }

    return Scaffold(
      floatingActionButton: floatingActionButton,
      appBar: AppBar(
        // Scales down rather than overflowing when a role has several actions.
        title: const FittedBox(
          fit: BoxFit.scaleDown,
          alignment: Alignment.centerLeft,
          child: JanLogo(markSize: 30, fontSize: 20),
        ),
        actions: [
          for (final a in actions) a.button(),
          IconButton(onPressed: onLogout, icon: const Icon(Icons.logout_rounded), tooltip: trs('Sign out')),
          const SizedBox(width: 4),
        ],
      ),
      body: JanBackdrop(child: SafeArea(top: false, bottom: false, child: content)),
      bottomNavigationBar: SafeArea(
        minimum: const EdgeInsets.fromLTRB(JanSpace.md, 0, JanSpace.md, JanSpace.sm),
        child: JanGlassBar(
          child: NavigationBar(
            selectedIndex: currentIndex,
            onDestinationSelected: onDestinationSelected,
            labelBehavior: NavigationDestinationLabelBehavior.alwaysShow,
            destinations: [
              for (final d in destinations)
                NavigationDestination(icon: Icon(d.icon), selectedIcon: Icon(d.selectedIcon), label: d.label),
            ],
          ),
        ),
      ),
    );
  }
}

class _WideTopBar extends StatelessWidget {
  final String title;
  final List<JanShellAction> actions;
  const _WideTopBar({required this.title, required this.actions});

  @override
  Widget build(BuildContext context) {
    return Container(
      height: 64,
      margin: const EdgeInsets.fromLTRB(0, JanSpace.md, JanSpace.md, JanSpace.xs),
      padding: const EdgeInsets.symmetric(horizontal: JanSpace.lg),
      decoration: BoxDecoration(
        borderRadius: const BorderRadius.all(Radius.circular(22)),
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [JanColors.glass.withValues(alpha: 0.72), JanColors.glass.withValues(alpha: 0.45)],
        ),
        border: Border.all(color: JanColors.glassEdge.withValues(alpha: 0.9), width: 1.2),
        boxShadow: [BoxShadow(color: JanColors.shade.withValues(alpha: 0.35), blurRadius: 20, offset: const Offset(0, 8))],
      ),
      child: Row(
        children: [
          Expanded(
            child: Semantics(
              header: true,
              child: Text(title, style: Theme.of(context).textTheme.titleLarge),
            ),
          ),
          for (final a in actions) a.button(),
        ],
      ),
    );
  }
}

class _SideRail extends StatelessWidget {
  final String roleLabel;
  final Widget? identity;
  final Widget? modeSwitch;
  final List<JanDestination> destinations;
  final int currentIndex;
  final ValueChanged<int> onSelect;
  final VoidCallback onLogout;

  const _SideRail({
    required this.roleLabel,
    this.identity,
    this.modeSwitch,
    required this.destinations,
    required this.currentIndex,
    required this.onSelect,
    required this.onLogout,
  });

  @override
  Widget build(BuildContext context) {
    return Container(
      width: 248,
      decoration: BoxDecoration(
        color: JanColors.background,
        borderRadius: const BorderRadius.all(Radius.circular(28)),
        border: Border.all(color: JanColors.rim),
        boxShadow: JanShadows.raised,
      ),
      child: SafeArea(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const Padding(
              padding: EdgeInsets.fromLTRB(20, 22, 20, 8),
              // Scales down instead of overflowing the fixed 248 px rail
              // (large system text, wide fonts such as the test font).
              child: Align(
                alignment: Alignment.centerLeft,
                child: FittedBox(
                  fit: BoxFit.scaleDown,
                  alignment: Alignment.centerLeft,
                  child: JanLogo(markSize: 32, fontSize: 21),
                ),
              ),
            ),
            Padding(
              padding: const EdgeInsets.fromLTRB(22, 0, 20, 18),
              child: identity != null
                  ? DefaultTextStyle.merge(
                      style: TextStyle(color: JanColors.navy),
                      child: IconTheme.merge(data: IconThemeData(color: JanColors.navy), child: identity!),
                    )
                  : Text(
                      roleLabel.toUpperCase(),
                      style: TextStyle(color: JanColors.muted, fontSize: 11.5, fontWeight: FontWeight.w700, letterSpacing: 1.1),
                    ),
            ),
            if (modeSwitch != null)
              Padding(padding: const EdgeInsets.fromLTRB(12, 0, 12, 14), child: modeSwitch),
            Expanded(
              child: ListView(
                padding: const EdgeInsets.symmetric(horizontal: 12),
                children: [
                  for (var i = 0; i < destinations.length; i++)
                    _RailItem(
                      destination: destinations[i],
                      selected: i == currentIndex,
                      onTap: () => onSelect(i),
                    ),
                ],
              ),
            ),
            Padding(
              padding: const EdgeInsets.all(12),
              child: TextButton.icon(
                onPressed: onLogout,
                style: TextButton.styleFrom(
                  foregroundColor: JanColors.slate,
                  alignment: Alignment.centerLeft,
                  padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 14),
                ),
                icon: const Icon(Icons.logout_rounded),
                label: const Text('Sign out'),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _RailItem extends StatelessWidget {
  final JanDestination destination;
  final bool selected;
  final VoidCallback onTap;

  const _RailItem({required this.destination, required this.selected, required this.onTap});

  @override
  Widget build(BuildContext context) {
    final fg = selected ? JanColors.primary : JanColors.muted;
    return Padding(
      padding: const EdgeInsets.only(bottom: 4),
      child: Semantics(
        selected: selected,
        button: true,
        label: trs(destination.label),
        excludeSemantics: true,
        child: Material(
          color: selected ? JanColors.primaryLight : Colors.transparent,
          borderRadius: JanRadius.mdAll,
          child: InkWell(
            borderRadius: JanRadius.mdAll,
            onTap: onTap,
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 13),
              child: Row(
                children: [
                  Icon(selected ? destination.selectedIcon : destination.icon, color: fg, size: 22),
                  const SizedBox(width: 14),
                  Expanded(
                    child: Text(
                      destination.label,
                      style: TextStyle(color: fg, fontSize: 15, fontWeight: selected ? FontWeight.w700 : FontWeight.w500),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}
