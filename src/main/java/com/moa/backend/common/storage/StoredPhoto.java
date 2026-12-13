package com.moa.backend.common.storage;

import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.MediaType;

@Getter
@AllArgsConstructor
public class StoredPhoto {
    private final String fileName;
    private final MediaType contentType;
}
