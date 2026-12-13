package com.moa.backend.common.storage;

import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;

@Getter
@AllArgsConstructor
public class PostPhotoFile {
    private final Resource resource;
    private final MediaType contentType;
}
