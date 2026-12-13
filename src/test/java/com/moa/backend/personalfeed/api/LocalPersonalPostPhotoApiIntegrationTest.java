package com.moa.backend.personalfeed.api;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.moa.backend.personalfeed.application.LocalPersonalPostManagementService;
import com.moa.backend.personalfeed.infrastructure.persistence.AppUserEntity;
import com.moa.backend.personalfeed.infrastructure.persistence.AppUserJpaRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "local"})
@Transactional
class LocalPersonalPostPhotoApiIntegrationTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LocalPersonalPostManagementService personalPostManagementService;

    @Autowired
    private AppUserJpaRepository appUserJpaRepository;

    private Long currentUserId;
    private Long otherUserId;

    @BeforeEach
    void setUp() {
        currentUserId = appUserJpaRepository.save(AppUserEntity.create("photo-user", "사진 사용자")).getId();
        otherUserId = appUserJpaRepository.save(AppUserEntity.create("photo-other", "다른 사용자")).getId();
    }

    @Test
    void ownerUploadsAndReadsThePersonalPostPhoto() throws Exception {
        Long postId = personalPostManagementService.createPersonalPost(currentUserId, "JOY", "사진 기록", List.of(), null);

        String photoUrl = uploadPhoto(postId, currentUserId, new byte[]{1, 2, 3});

        mockMvc.perform(get("/api/v1" + photoUrl).with(loginAs(currentUserId)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(new byte[]{1, 2, 3}));
    }

    @Test
    void doesNotExposeAPersonalPhotoToAnotherUserOrAnonymousRequests() throws Exception {
        Long postId = personalPostManagementService.createPersonalPost(currentUserId, "JOY", "사진 기록", List.of(), null);
        String photoUrl = uploadPhoto(postId, currentUserId, new byte[]{1});

        mockMvc.perform(get("/api/v1" + photoUrl).with(loginAs(otherUserId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("POST_NOT_FOUND"));
        mockMvc.perform(get("/api/v1" + photoUrl))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsUploadingToAnotherUsersPersonalPost() throws Exception {
        Long otherPostId = personalPostManagementService.createPersonalPost(otherUserId, "JOY", "남의 기록", List.of(), null);

        mockMvc.perform(multipart("/api/v1/personal-feed/posts/{postId}/photo", otherPostId)
                        .file(new MockMultipartFile("photo", "a.png", MediaType.IMAGE_PNG_VALUE, new byte[]{1}))
                        .with(loginAs(currentUserId)))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsUnsupportedAndEmptyPhotos() throws Exception {
        Long postId = personalPostManagementService.createPersonalPost(currentUserId, "JOY", "사진 기록", List.of(), null);

        mockMvc.perform(multipart("/api/v1/personal-feed/posts/{postId}/photo", postId)
                        .file(new MockMultipartFile("photo", "a.gif", MediaType.IMAGE_GIF_VALUE, new byte[]{1}))
                        .with(loginAs(currentUserId)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(multipart("/api/v1/personal-feed/posts/{postId}/photo", postId)
                        .file(new MockMultipartFile("photo", "a.png", MediaType.IMAGE_PNG_VALUE, new byte[0]))
                        .with(loginAs(currentUserId)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void removesThePhotoAndDeniesAccessAfterwards() throws Exception {
        Long postId = personalPostManagementService.createPersonalPost(currentUserId, "JOY", "사진 기록", List.of(), null);
        String photoUrl = uploadPhoto(postId, currentUserId, new byte[]{1});

        mockMvc.perform(delete("/api/v1/personal-feed/posts/{postId}/photo", postId).with(loginAs(currentUserId)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1" + photoUrl).with(loginAs(currentUserId)))
                .andExpect(status().isNotFound());
    }

    @Test
    void keepsTheUploadedPhotoWhenThePostIsUpdatedWithoutAPhotoUrl() throws Exception {
        Long postId = personalPostManagementService.createPersonalPost(currentUserId, "JOY", "사진 기록", List.of(), null);
        String photoUrl = uploadPhoto(postId, currentUserId, new byte[]{9});

        mockMvc.perform(patch("/api/v1/personal-feed/posts/{postId}", postId)
                        .with(loginAs(currentUserId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"emotionCode\":\"CALM\",\"content\":\"수정\",\"tags\":[]}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1" + photoUrl).with(loginAs(currentUserId)))
                .andExpect(status().isOk())
                .andExpect(content().bytes(new byte[]{9}));
    }

    private String uploadPhoto(Long postId, Long userId, byte[] bytes) throws Exception {
        String response = mockMvc.perform(multipart("/api/v1/personal-feed/posts/{postId}/photo", postId)
                        .file(new MockMultipartFile("photo", "a.png", MediaType.IMAGE_PNG_VALUE, bytes))
                        .with(loginAs(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.photoUrl").isString())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return response.replaceAll(".*\"photoUrl\":\"([^\"]+)\".*", "$1");
    }

    private RequestPostProcessor loginAs(Long userId) {
        return jwt().jwt(builder -> builder.subject(userId.toString()));
    }
}
