import 'package:flutter/material.dart' hide Text;

import '../../../core/api/upload_file.dart';
import '../../../core/l10n/tr_text.dart';
import '../../../core/theme/jan_tokens.dart';
import '../billing/billing_api.dart' show dayLabel;
import '../billing/billing_widgets.dart';
import '../helpdesk/helpdesk_widgets.dart';
import '../living/living_widgets.dart';
import '../society_api.dart';
import 'file_choice.dart';
import 'office_api.dart';

/// House rules, forms and accounts. Residents see theirs, the admin team also
/// the papers of the committee; only the Society Admin adds and removes.
class DocumentsScreen extends StatefulWidget {
  final Future<List<SocietyDocument>> Function()? loadAll;
  final bool? admin;
  const DocumentsScreen({super.key, this.loadAll, this.admin});

  @override
  State<DocumentsScreen> createState() => _DocumentsScreenState();
}

class _DocumentsScreenState extends LivingState<DocumentsScreen, List<SocietyDocument>> {
  bool get _admin => widget.admin ?? SocietySession.instance.isAdmin;
  bool get _team => _admin || SocietySession.instance.isTeam;
  bool _committee = false;

  @override
  String get title => 'Documents and rules';

  @override
  Future<List<SocietyDocument>> load() => widget.loadAll?.call() ?? OfficeApi.instance.documents();

  Future<void> _add() async {
    final added = await showDialog<bool>(context: context, builder: (_) => AddDocumentDialog(forCommittee: _committee));
    if (added == true && mounted) reload();
  }

  Future<void> _remove(SocietyDocument d) async {
    final yes = await confirmAction(context,
        title: 'Remove this document?', message: 'Nobody can open it any more.', action: 'Remove');
    if (yes && mounted) await run(() => OfficeApi.instance.removeDocument(d.documentId), 'Removed');
  }

  @override
  Widget? fab(List<SocietyDocument> data) => _admin
      ? FloatingActionButton.extended(
          onPressed: _add, icon: const Icon(Icons.add_rounded), label: const Text('Add a document'))
      : null;

  @override
  List<Widget> rows(List<SocietyDocument> data) {
    final shown = data.where((d) => d.forCommittee == _committee).toList();
    return [
      if (_team) ...[
        Wrap(
          spacing: JanSpace.xs,
          runSpacing: JanSpace.xs,
          children: [
            HelpdeskFilterChip(
                label: 'For residents', selected: !_committee, onTap: () => setState(() => _committee = false)),
            HelpdeskFilterChip(
                label: 'Only for the admin team', selected: _committee, onTap: () => setState(() => _committee = true)),
          ],
        ),
        const SizedBox(height: JanSpace.sm),
      ],
      if (shown.isEmpty) Text('No document yet.', style: TextStyle(color: JanColors.muted)),
      for (final d in shown)
        LivingRow(
          icon: d.pdf ? Icons.picture_as_pdf_outlined : Icons.image_outlined,
          title: d.title,
          lines: [
            [
              dayLabel(d.addedAt?.toLocal()),
              if (_team) trs('Opened by {0} people').replaceAll('{0}', '${d.readBy}'),
            ].join('  |  '),
          ],
          onTap: () => openFile(context, () => OfficeApi.instance.openDocument(d.documentId)),
          trailing: _admin
              ? IconButton(
                  tooltip: trs('Remove'),
                  onPressed: busy ? null : () => _remove(d),
                  icon: Icon(Icons.delete_outline_rounded, color: JanColors.error))
              : Icon(Icons.open_in_new_rounded, color: JanColors.muted),
        ),
    ];
  }
}

class AddDocumentDialog extends StatefulWidget {
  final bool forCommittee;
  const AddDocumentDialog({super.key, this.forCommittee = false});

  @override
  State<AddDocumentDialog> createState() => _AddDocumentDialogState();
}

class _AddDocumentDialogState extends State<AddDocumentDialog> {
  final _title = TextEditingController();
  late bool _committee = widget.forCommittee;
  bool _tell = true;
  UploadFile? _file;

  @override
  void dispose() {
    _title.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => FormDialog(
        title: 'Add a document',
        action: 'Add',
        fields: (context, refresh) => [
          TextField(
              controller: _title,
              maxLength: 80,
              decoration: InputDecoration(labelText: trs('Name'), hintText: trs('Example: House rules'))),
          FileChoice(file: _file, onChanged: (f) => refresh(() => _file = f)),
          SwitchListTile(
            contentPadding: EdgeInsets.zero,
            value: _committee,
            onChanged: (v) => refresh(() => _committee = v),
            title: const Text('Only for the admin team'),
          ),
          SwitchListTile(
            contentPadding: EdgeInsets.zero,
            value: _tell,
            onChanged: (v) => refresh(() => _tell = v),
            title: const Text('Send a message about it'),
          ),
        ],
        onDone: () async {
          if (_title.text.trim().isEmpty) return 'Write a name';
          if (_file == null) return 'Add a PDF or a photo';
          await OfficeApi.instance.addDocument(_title.text.trim(), _file!, forCommittee: _committee, tell: _tell);
          return null;
        },
      );
}
