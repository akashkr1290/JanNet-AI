import 'package:flutter/services.dart';
import 'package:image_picker/image_picker.dart' show XFile;

import '../../../core/api/upload_file.dart';

const _channel = MethodChannel('jannet/photo');

/// Lets the person choose a PDF on the phone (MainActivity.kt); null when
/// nothing was chosen.
Future<UploadFile?> pickPdf() async {
  final chosen = await _channel.invokeMapMethod<String, String>('pickPdf');
  if (chosen == null) return null;
  return UploadFile(
      bytes: await XFile(chosen['original']!).readAsBytes(), filename: 'document.pdf', contentType: 'application/pdf');
}
