package com.moa.backend.common.storage;

import com.moa.backend.common.exception.BusinessException;
import com.moa.backend.common.exception.ErrorCode;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
@ConditionalOnProperty(name = "moa.photo-storage.type", havingValue = "disk", matchIfMissing = true)
public class DiskPostPhotoStorage implements PostPhotoStorage {
    private final Path storageDirectory;

    public DiskPostPhotoStorage(@Value("${moa.photo-storage.directory:${java.io.tmpdir}/moa-post-photos}") String storageDirectory) {
        this.storageDirectory = Path.of(storageDirectory).toAbsolutePath().normalize();
    }

    @Override
    public StoredPhoto store(MultipartFile photo) {
        PostPhotoPolicy.validate(photo);
        String fileName = UUID.randomUUID() + PostPhotoPolicy.extensionFor(photo.getContentType());
        Path target = resolve(fileName);

        try {
            Files.createDirectories(storageDirectory);
            try (InputStream inputStream = photo.getInputStream()) {
                Files.copy(inputStream, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return new StoredPhoto(fileName, PostPhotoPolicy.contentTypeFor(fileName));
        } catch (IOException exception) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
    }

    @Override
    public Resource load(String fileName) {
        Path file = resolve(fileName);
        try {
            Resource resource = new UrlResource(file.toUri());
            if (!resource.exists() || !resource.isReadable()) {
                throw new BusinessException(ErrorCode.POST_NOT_FOUND);
            }
            return resource;
        } catch (IOException exception) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
    }

    @Override
    public void delete(String fileName) {
        try {
            Files.deleteIfExists(resolve(fileName));
        } catch (IOException exception) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
    }

    private Path resolve(String fileName) {
        PostPhotoPolicy.requireStoredFileName(fileName);
        Path file = storageDirectory.resolve(fileName).normalize();
        if (!file.getParent().equals(storageDirectory)) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
        return file;
    }
}
