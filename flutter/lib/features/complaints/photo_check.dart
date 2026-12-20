import '../../core/api/api_exception.dart';

/// Answer of POST /api/v1/complaints/photo-check: the photo can be used.
/// A photo that cannot be used comes back as a 422 [ApiException] instead
/// (see [isPhotoRefusal]).
class PhotoCheckResult {
  final bool acceptable;

  /// The AI's guess of the problem (POTHOLE, GARBAGE_OVERFLOW, ...), only a hint.
  final String? suggestedCategory;

  /// YOLO, GEMINI, FALLBACK (AI could not answer, photo accepted) or SKIPPED.
  final String checkedBy;

  const PhotoCheckResult({required this.acceptable, this.suggestedCategory, required this.checkedBy});

  factory PhotoCheckResult.fromJson(Map<String, dynamic> json) => PhotoCheckResult(
        acceptable: json['acceptable'] as bool? ?? true,
        suggestedCategory: json['suggestedCategory'] as String?,
        checkedBy: json['checkedBy'] as String? ?? 'SKIPPED',
      );
}

/// True when the server refused the PHOTO itself (take another one): it shows
/// no public problem (PHOTO_NOT_RELEVANT) or it is blurry / too small
/// (IMAGE_QUALITY_REJECTED). Any other error is not about the photo.
bool isPhotoRefusal(Object error) =>
    error is ApiException &&
    error.status == 422 &&
    (error.error == 'PHOTO_NOT_RELEVANT' || error.error == 'IMAGE_QUALITY_REJECTED');
