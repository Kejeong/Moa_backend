package com.moa.backend.common.storage;

import com.moa.backend.common.exception.BusinessException;
import com.moa.backend.common.exception.ErrorCode;
import java.util.Set;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

public final class PostPhotoPolicy {
    public static final long MAX_PHOTO_SIZE_BYTES = 10 * 1024 * 1024;
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(MediaType.IMAGE_JPEG_VALUE, MediaType.IMAGE_PNG_VALUE, "image/webp");
    private static final String FILE_NAME_PATTERN = "[0-9a-fA-F-]+\\.(jpg|png|webp)";

    private PostPhotoPolicy() {
    }

    public static void validate(MultipartFile photo) {
        if (photo == null || photo.isEmpty() || photo.getSize() > MAX_PHOTO_SIZE_BYTES || !ALLOWED_CONTENT_TYPES.contains(photo.getContentType())) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
    }

    public static void requireStoredFileName(String fileName) {
        if (fileName == null || !fileName.matches(FILE_NAME_PATTERN)) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
    }

    public static String extensionFor(String contentType) {
        return switch (contentType) {
            case MediaType.IMAGE_JPEG_VALUE -> ".jpg";
            case MediaType.IMAGE_PNG_VALUE -> ".png";
            case "image/webp" -> ".webp";
            default -> throw new BusinessException(ErrorCode.INVALID_REQUEST);
        };
    }

    public static MediaType contentTypeFor(String fileName) {
        if (fileName.endsWith(".jpg")) {
            return MediaType.IMAGE_JPEG;
        }
        if (fileName.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }
        if (fileName.endsWith(".webp")) {
            return MediaType.parseMediaType("image/webp");
        }
        throw new BusinessException(ErrorCode.POST_NOT_FOUND);
    }
}
