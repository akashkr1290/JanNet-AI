import 'dart:async';
import 'dart:js_interop';

import 'package:web/web.dart' as web;

import '../../../core/api/upload_file.dart';

Future<UploadFile?> _read(web.File? file) async {
  if (file == null) return null;
  final bytes = (await file.arrayBuffer().toDart).toDart.asUint8List();
  return UploadFile(bytes: bytes, filename: 'document.pdf', contentType: 'application/pdf');
}

/// Lets the person choose a PDF in the browser; null when nothing was chosen.
Future<UploadFile?> pickPdf() {
  final done = Completer<UploadFile?>();
  final input = web.HTMLInputElement()
    ..type = 'file'
    ..accept = 'application/pdf';
  input.addEventListener(
    'change',
    ((web.Event _) {
      if (!done.isCompleted) done.complete(_read(input.files?.item(0)));
    }).toJS,
  );
  input.addEventListener(
    'cancel',
    ((web.Event _) {
      if (!done.isCompleted) done.complete(null);
    }).toJS,
  );
  input.click();
  return done.future;
}
