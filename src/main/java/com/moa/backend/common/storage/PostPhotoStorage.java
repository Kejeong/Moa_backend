package com.moa.backend.common.storage;

import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

public interface PostPhotoStorage {
    StoredPhoto store(MultipartFile photo);

    Resource load(String fileName);

    void delete(String fileName);
}
