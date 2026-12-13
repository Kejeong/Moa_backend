package com.moa.backend.personalfeed.api;

import com.moa.backend.common.api.ApiResponse;
import com.moa.backend.common.storage.PostPhotoFile;
import com.moa.backend.personalfeed.application.LocalPersonalFeedQueryService;
import com.moa.backend.personalfeed.application.LocalPersonalPostManagementService;
import com.moa.backend.personalfeed.application.LocalRepresentativeEmotionService;
import com.moa.backend.personalfeed.application.PersonalFeedResult;
import com.moa.backend.personalfeed.application.PersonalPostPhotoResult;
import com.moa.backend.personalfeed.application.RepresentativeEmotionResult;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@Profile("local")
@RequestMapping("/api/v1/personal-feed")
@SecurityRequirement(name = "bearerAuth")
public class LocalPersonalFeedController {
        private final LocalPersonalFeedQueryService localPersonalFeedQueryService;
        private final LocalRepresentativeEmotionService localRepresentativeEmotionService;
        private final LocalPersonalPostManagementService localPersonalPostManagementService;

        public LocalPersonalFeedController(
                        LocalPersonalFeedQueryService localPersonalFeedQueryService,
                        LocalRepresentativeEmotionService localRepresentativeEmotionService,
                        LocalPersonalPostManagementService localPersonalPostManagementService) {
                this.localPersonalFeedQueryService = localPersonalFeedQueryService;
                this.localRepresentativeEmotionService = localRepresentativeEmotionService;
                this.localPersonalPostManagementService = localPersonalPostManagementService;
        }

        @GetMapping
        ApiResponse<PersonalFeedResult> getPersonalFeed(
                        @AuthenticationPrincipal Jwt jwt,
                        @RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                        @RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
                return ApiResponse.success(
                                localPersonalFeedQueryService.getPersonalFeed(userId(jwt), startDate, endDate));
        }

        @GetMapping("/tags/recommendations")
        ApiResponse<List<String>> getRecommendedTags(@AuthenticationPrincipal Jwt jwt) {
                return ApiResponse.success(localPersonalFeedQueryService.getRecommendedTags(userId(jwt)));
        }

        @PutMapping("/posts/{postId}/representative-emotion")
        ApiResponse<RepresentativeEmotionResult> selectRepresentativeEmotion(
                        @AuthenticationPrincipal Jwt jwt,
                        @PathVariable("postId") Long postId) {
                return ApiResponse.success(
                                localRepresentativeEmotionService.selectRepresentativeEmotion(userId(jwt), postId));
        }

        @DeleteMapping("/posts/{postId}/representative-emotion")
        ApiResponse<Void> clearRepresentativeEmotion(@AuthenticationPrincipal Jwt jwt, @PathVariable("postId") Long postId) {
                localRepresentativeEmotionService.clearRepresentativeEmotion(userId(jwt), postId);
                return ApiResponse.success(null);
        }

        @PostMapping("/posts")
        @ResponseStatus(HttpStatus.CREATED)
        ApiResponse<Long> createPersonalPost(
                        @AuthenticationPrincipal Jwt jwt,
                        @Valid @RequestBody CreatePersonalPostRequest request) {
                return ApiResponse.success(localPersonalPostManagementService.createPersonalPost(
                                userId(jwt),
                                request.getEmotionCode(),
                                request.getContent(),
                                request.getTags(),
                                request.getPhotoUrl()));
        }

        @PatchMapping("/posts/{postId}")
        ApiResponse<Void> updatePersonalPost(
                        @AuthenticationPrincipal Jwt jwt,
                        @PathVariable("postId") Long postId,
                        @Valid @RequestBody UpdatePersonalPostRequest request) {
                localPersonalPostManagementService.updatePersonalPost(
                                userId(jwt),
                                postId,
                                request.getEmotionCode(),
                                request.getContent(),
                                request.getTags(),
                                request.getPhotoUrl());
                return ApiResponse.success(null);
        }

        @DeleteMapping("/posts/{postId}")
        ApiResponse<Void> deletePersonalPost(@AuthenticationPrincipal Jwt jwt, @PathVariable("postId") Long postId) {
                localPersonalPostManagementService.delete(userId(jwt), postId);
                return ApiResponse.success(null);
        }

        @PostMapping(path = "/posts/{postId}/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
        ApiResponse<PersonalPostPhotoResult> uploadPersonalPostPhoto(
                        @AuthenticationPrincipal Jwt jwt,
                        @PathVariable("postId") Long postId,
                        @RequestParam("photo") MultipartFile photo) {
                return ApiResponse.success(localPersonalPostManagementService.uploadPersonalPostPhoto(userId(jwt), postId, photo));
        }

        @DeleteMapping("/posts/{postId}/photo")
        ApiResponse<Void> deletePersonalPostPhoto(@AuthenticationPrincipal Jwt jwt, @PathVariable("postId") Long postId) {
                localPersonalPostManagementService.deletePersonalPostPhoto(userId(jwt), postId);
                return ApiResponse.success(null);
        }

        @GetMapping("/posts/{postId}/photo/{fileName:.+}")
        ResponseEntity<Resource> getPersonalPostPhoto(
                        @AuthenticationPrincipal Jwt jwt,
                        @PathVariable("postId") Long postId,
                        @PathVariable("fileName") String fileName) {
                PostPhotoFile photo = localPersonalPostManagementService.loadPersonalPostPhoto(userId(jwt), postId, fileName);
                return ResponseEntity.ok().contentType(photo.getContentType()).body(photo.getResource());
        }

        private Long userId(Jwt jwt) {
                return Long.valueOf(jwt.getSubject());
        }
}
