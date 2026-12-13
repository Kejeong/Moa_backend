package com.moa.backend.common.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.moa.backend.common.exception.BusinessException;
import com.moa.backend.common.exception.ErrorCode;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

class SupabasePostPhotoStorageTest {
    private static final String BUCKET = "post-photos";

    private HttpServer server;
    private SupabasePostPhotoStorage storage;
    private final Map<String, byte[]> objects = new ConcurrentHashMap<>();
    private final List<String> authorizations = new CopyOnWriteArrayList<>();
    private volatile int forcedStatus = 0;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/storage/v1/object/" + BUCKET + "/", exchange -> {
            authorizations.add(exchange.getRequestHeaders().getFirst("Authorization"));
            String name = exchange.getRequestURI().getPath().substring(("/storage/v1/object/" + BUCKET + "/").length());
            byte[] responseBody = new byte[0];
            int status = 200;
            if (forcedStatus != 0) {
                status = forcedStatus;
            } else if ("POST".equals(exchange.getRequestMethod())) {
                objects.put(name, exchange.getRequestBody().readAllBytes());
            } else if ("GET".equals(exchange.getRequestMethod())) {
                byte[] found = objects.get(name);
                status = found == null ? 400 : 200;
                responseBody = found == null ? new byte[0] : found;
            } else if ("DELETE".equals(exchange.getRequestMethod())) {
                objects.remove(name);
            }
            exchange.sendResponseHeaders(status, responseBody.length == 0 ? -1 : responseBody.length);
            if (responseBody.length > 0) {
                exchange.getResponseBody().write(responseBody);
            }
            exchange.close();
        });
        server.start();
        storage = new SupabasePostPhotoStorage("http://127.0.0.1:" + server.getAddress().getPort() + "/", "test-service-key", BUCKET);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void storesLoadsAndDeletesAPhotoThroughTheStorageApi() throws Exception {
        byte[] content = {1, 2, 3};

        StoredPhoto stored = storage.store(new MockMultipartFile("photo", "a.png", MediaType.IMAGE_PNG_VALUE, content));

        assertThat(stored.getFileName()).endsWith(".png");
        assertThat(stored.getContentType()).isEqualTo(MediaType.IMAGE_PNG);
        assertThat(objects.get(stored.getFileName())).isEqualTo(content);
        assertThat(storage.load(stored.getFileName()).getContentAsByteArray()).isEqualTo(content);
        storage.delete(stored.getFileName());
        assertThat(objects).isEmpty();
        assertThat(authorizations).allMatch("Bearer test-service-key"::equals);
    }

    @Test
    void rejectsUnsupportedOrOversizedPhotosWithoutCallingTheStorageApi() {
        MockMultipartFile gif = new MockMultipartFile("photo", "a.gif", MediaType.IMAGE_GIF_VALUE, new byte[]{1});
        MockMultipartFile tooLarge = new MockMultipartFile("photo", "a.jpg", MediaType.IMAGE_JPEG_VALUE, new byte[(int) PostPhotoPolicy.MAX_PHOTO_SIZE_BYTES + 1]);

        assertThatThrownBy(() -> storage.store(gif)).isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST));
        assertThatThrownBy(() -> storage.store(tooLarge)).isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST));
        assertThat(authorizations).isEmpty();
    }

    @Test
    void reportsAMissingObjectAsNotFound() {
        assertThatThrownBy(() -> storage.load("11111111-1111-1111-1111-111111111111.jpg"))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.POST_NOT_FOUND));
    }

    @Test
    void rejectsPathTraversalFileNames() {
        assertThatThrownBy(() -> storage.load("../secret.png"))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.POST_NOT_FOUND));
        assertThat(authorizations).isEmpty();
    }

    @Test
    void convertsStorageApiFailuresToInternalErrors() {
        forcedStatus = 500;

        assertThatThrownBy(() -> storage.store(new MockMultipartFile("photo", "a.jpg", MediaType.IMAGE_JPEG_VALUE, new byte[]{1})))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INTERNAL_ERROR));
    }
}
