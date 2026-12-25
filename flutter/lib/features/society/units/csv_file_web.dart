import 'dart:async';
import 'dart:js_interop';

import 'package:web/web.dart' as web;

const bool available = true;

/// Far more than the server takes (300,000 characters, it says so itself); a
/// larger file is something else, such as a photo.
const _maxBytes = 5000000;

Future<String?> _read(web.File? file) async {
  if (file == null || file.size > _maxBytes) return null;
  return (await file.text().toDart).toDart;
}

Future<String?> pick() {
  final done = Completer<String?>();
  final input = web.HTMLInputElement()
    ..type = 'file'
    ..accept = '.csv,text/csv,text/plain';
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

void Function() listenForDrop(void Function(String text) onText) {
  // Without preventDefault the browser opens the dropped file instead.
  final over = ((web.Event event) => event.preventDefault()).toJS;
  final drop = ((web.Event event) {
    event.preventDefault();
    _read((event as web.DragEvent).dataTransfer?.files.item(0)).then((text) {
      if (text != null) onText(text);
    });
  }).toJS;
  web.window.addEventListener('dragover', over);
  web.window.addEventListener('drop', drop);
  return () {
    web.window.removeEventListener('dragover', over);
    web.window.removeEventListener('drop', drop);
  };
}

void download(String name, String text) {
  final url = web.URL.createObjectURL(web.Blob(<JSAny>[text.toJS].toJS));
  web.HTMLAnchorElement()
    ..href = url
    ..download = name
    ..click();
  web.URL.revokeObjectURL(url);
}
