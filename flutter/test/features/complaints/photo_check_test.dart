import 'package:flutter_test/flutter_test.dart';
import 'package:jannet_ai/core/api/api_exception.dart';
import 'package:jannet_ai/features/complaints/photo_check.dart';

void main() {
  group('PhotoCheckResult.fromJson', () {
    test('reads the backend answer', () {
      final r = PhotoCheckResult.fromJson({
        'acceptable': true,
        'suggestedCategory': 'POTHOLE',
        'checkedBy': 'GEMINI',
      });
      expect(r.acceptable, isTrue);
      expect(r.suggestedCategory, 'POTHOLE');
      expect(r.checkedBy, 'GEMINI');
    });

    test('missing fields fall back safely', () {
      final r = PhotoCheckResult.fromJson(const {});
      expect(r.acceptable, isTrue);
      expect(r.suggestedCategory, isNull);
      expect(r.checkedBy, 'SKIPPED');
    });
  });

  group('isPhotoRefusal', () {
    ApiException error(int status, String code) =>
        ApiException(status: status, error: code, message: 'msg');

    test('a photo that shows no problem is a refusal', () {
      expect(isPhotoRefusal(error(422, 'PHOTO_NOT_RELEVANT')), isTrue);
    });

    test('a blurry or too small photo is a refusal', () {
      expect(isPhotoRefusal(error(422, 'IMAGE_QUALITY_REJECTED')), isTrue);
    });

    test('other errors are not about the photo', () {
      expect(isPhotoRefusal(error(422, 'VALIDATION_FAILED')), isFalse);
      expect(isPhotoRefusal(error(429, 'COMPLAINT_LIMIT_EXCEEDED')), isFalse);
      expect(isPhotoRefusal(error(503, 'MAINTENANCE')), isFalse);
      expect(isPhotoRefusal(ApiException.network()), isFalse);
      expect(isPhotoRefusal(Exception('offline')), isFalse);
    });
  });
}
