package com.moa.backend.common.storage;

import com.moa.backend.common.exception.BusinessException;
import com.moa.backend.common.exception.ErrorCode;
import java.io.IOException;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.multipart.MultipartFile;

/**
 * Supabase Storage REST API를 사용한다. 버킷은 Private으로 두고, 서버가 service role 키로만 접근한다.
 * 사진 조회는 항상 백엔드를 거치므로 그룹 멤버십·작성자 검사가 우회되지 않는다.
 */
@Component
@ConditionalOnProperty(name = "moa.photo-storage.type", havingValue = "supabase")
public class SupabasePostPhotoStorage implements PostPhotoStorage {
    private final RestClient restClient;
    private final String objectPath;

    public SupabasePostPhotoStorage(
            @Value("${moa.photo-storage.supabase.url}") String url,
            @Value("${moa.photo-storage.supabase.service-key}") String serviceKey,
            @Value("${moa.photo-storage.supabase.bucket}") String bucket
    ) {
        this.restClient = RestClient.builder()
                .baseUrl(url.replaceAll("/+$", ""))
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + serviceKey)
                .build();
        this.objectPath = "/storage/v1/object/" + bucket + "/";
    }

    @Override
    public StoredPhoto store(MultipartFile photo) {
        PostPhotoPolicy.validate(photo);
        String fileName = UUID.randomUUID() + PostPhotoPolicy.extensionFor(photo.getContentType());
        try {
            restClient.post()
                    .uri(objectPath + fileName)
                    .contentType(MediaType.parseMediaType(photo.getContentType()))
                    .body(photo.getBytes())
                    .retrieve()
                    .toBodilessEntity();
            return new StoredPhoto(fileName, PostPhotoPolicy.contentTypeFor(fileName));
        } catch (IOException | RestClientException exception) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
    }

    @Override
    public Resource load(String fileName) {
        PostPhotoPolicy.requireStoredFileName(fileName);
        try {
            byte[] content = restClient.get()
                    .uri(objectPath + fileName)
                    .retrieve()
                    .onStatus(HttpStatusCode::is4xxClientError, (request, response) -> {
                        throw new BusinessException(ErrorCode.POST_NOT_FOUND);
                    })
                    .body(byte[].class);
            if (content == null) {
                throw new BusinessException(ErrorCode.POST_NOT_FOUND);
            }
            return new ByteArrayResource(content);
        } catch (RestClientException exception) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
    }

    @Override
    public void delete(String fileName) {
        PostPhotoPolicy.requireStoredFileName(fileName);
        try {
            restClient.delete()
                    .uri(objectPath + fileName)
                    .retrieve()
                    .onStatus(status -> status.value() == 404, (request, response) -> { })
                    .toBodilessEntity();
        } catch (RestClientException exception) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
    }
}
