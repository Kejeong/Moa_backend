package com.moa.backend.group.api;

import com.moa.backend.common.api.ApiResponse;
import com.moa.backend.common.storage.PostPhotoFile;
import com.moa.backend.group.application.FriendPostReactionResult;
import com.moa.backend.group.application.GroupFeedResult;
import com.moa.backend.group.application.GroupListResult;
import com.moa.backend.group.application.FriendPostPhotoResult;
import com.moa.backend.group.application.LocalFriendPostManagementService;
import com.moa.backend.group.application.LocalFriendPostReactionService;
import com.moa.backend.group.application.LocalGroupManagementService;
import com.moa.backend.group.application.LocalGroupQueryService;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@Profile("local")
@RequestMapping("/api/v1/groups")
@Tag(name = "그룹")
@SecurityRequirement(name = "bearerAuth")
public class LocalGroupController {
    private final LocalGroupManagementService localGroupManagementService;
    private final LocalGroupQueryService localGroupQueryService;
    private final LocalFriendPostManagementService localFriendPostManagementService;
    private final LocalFriendPostReactionService localFriendPostReactionService;

    public LocalGroupController(
            LocalGroupManagementService localGroupManagementService,
            LocalGroupQueryService localGroupQueryService,
            LocalFriendPostManagementService localFriendPostManagementService,
            LocalFriendPostReactionService localFriendPostReactionService
    ) {
        this.localGroupManagementService = localGroupManagementService;
        this.localGroupQueryService = localGroupQueryService;
        this.localFriendPostManagementService = localFriendPostManagementService;
        this.localFriendPostReactionService = localFriendPostReactionService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "새 그룹 생성")
    ApiResponse<GroupListResult.Group> createGroup(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateGroupRequest request) {
        return ApiResponse.success(localGroupManagementService.createGroup(userId(jwt), request.getName()));
    }

    @PostMapping("/join")
    @Operation(summary = "초대 코드로 그룹 참여")
    ApiResponse<GroupListResult.Group> joinGroup(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody JoinGroupRequest request) {
        return ApiResponse.success(localGroupManagementService.joinGroupByInviteCode(userId(jwt), request.getInviteCode()));
    }

    @PostMapping("/{groupId}/posts")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "그룹 공유 글 또는 감정 공유 작성")
    ApiResponse<Long> createFriendPost(@AuthenticationPrincipal Jwt jwt, @PathVariable("groupId") Long groupId, @Valid @RequestBody CreateFriendPostRequest request) {
        return ApiResponse.success(localFriendPostManagementService.createFriendPost(
                userId(jwt),
                groupId,
                request.getEmotionCode(),
                request.getContent(),
                request.getTags(),
                request.getPhotoUrl()
        ));
    }

    @PatchMapping("/{groupId}/posts/{postId}")
    @Operation(summary = "내 그룹 공유 글 수정", description = "현재 그룹 멤버인 작성자만 감정, 내용, 태그를 수정할 수 있습니다.")
    ApiResponse<Void> updateFriendPost(@AuthenticationPrincipal Jwt jwt, @PathVariable("groupId") Long groupId, @PathVariable("postId") Long postId, @Valid @RequestBody UpdateFriendPostRequest request) {
        localFriendPostManagementService.updateFriendPost(userId(jwt), groupId, postId, request.getEmotionCode(), request.getContent(), request.getTags());
        return ApiResponse.success(null);
    }

    @DeleteMapping("/{groupId}/posts/{postId}")
    @Operation(summary = "내 그룹 공유 글 삭제", description = "현재 그룹 멤버인 작성자만 삭제할 수 있습니다. 삭제한 글은 피드에서 제외됩니다.")
    ApiResponse<Void> deleteFriendPost(@AuthenticationPrincipal Jwt jwt, @PathVariable("groupId") Long groupId, @PathVariable("postId") Long postId) {
        localFriendPostManagementService.deleteFriendPost(userId(jwt), groupId, postId);
        return ApiResponse.success(null);
    }

    @PostMapping("/{groupId}/posts/{postId}/reaction")
    @Operation(
            summary = "친구 글 공감 선택",
            description = "현재 그룹 멤버가 LIKE, CHEER, HUG를 각각 선택할 수 있습니다. 같은 공감을 다시 선택하면 해당 공감만 취소됩니다."
    )
    ApiResponse<FriendPostReactionResult> selectFriendPostReaction(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("groupId") Long groupId,
            @PathVariable("postId") Long postId,
            @Valid @RequestBody SelectFriendPostReactionRequest request
    ) {
        return ApiResponse.success(localFriendPostReactionService.selectReaction(userId(jwt), groupId, postId, request.getReactionType()));
    }

    @DeleteMapping("/{groupId}/posts/{postId}/photo")
    @Operation(summary = "내 그룹 공유 글 사진 삭제")
    ApiResponse<Void> deleteFriendPostPhoto(@AuthenticationPrincipal Jwt jwt, @PathVariable("groupId") Long groupId, @PathVariable("postId") Long postId) {
        localFriendPostManagementService.deleteFriendPostPhoto(userId(jwt), groupId, postId);
        return ApiResponse.success(null);
    }

    @PostMapping(path = "/{groupId}/posts/{postId}/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "그룹 공유 글 사진 업로드")
    ApiResponse<FriendPostPhotoResult> uploadFriendPostPhoto(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("groupId") Long groupId,
            @PathVariable("postId") Long postId,
            @RequestParam("photo") MultipartFile photo) {
        return ApiResponse.success(localFriendPostManagementService.uploadFriendPostPhoto(userId(jwt), groupId, postId, photo));
    }

    @GetMapping("/{groupId}/posts/{postId}/photo/{fileName:.+}")
    @Operation(summary = "그룹 공유 글 사진 조회")
    ResponseEntity<Resource> getFriendPostPhoto(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable("groupId") Long groupId,
            @PathVariable("postId") Long postId,
            @PathVariable("fileName") String fileName) {
        PostPhotoFile photo = localFriendPostManagementService.loadFriendPostPhoto(userId(jwt), groupId, postId, fileName);
        return ResponseEntity.ok()
                .contentType(photo.getContentType())
                .body(photo.getResource());
    }

    @DeleteMapping("/{groupId}")
    @Operation(summary = "그룹 나가기")
    ApiResponse<Void> leaveGroup(@AuthenticationPrincipal Jwt jwt, @PathVariable("groupId") Long groupId) {
        localGroupManagementService.leaveGroup(userId(jwt), groupId);
        return ApiResponse.success(null);
    }

    @GetMapping
    @Operation(summary = "내 그룹 목록 조회")
    ApiResponse<GroupListResult> getGroups(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.success(localGroupQueryService.getGroups(userId(jwt)));
    }

    @GetMapping("/{groupId}/feed")
    @Operation(summary = "그룹 공유 피드 조회")
    ApiResponse<GroupFeedResult> getGroupFeed(@AuthenticationPrincipal Jwt jwt, @PathVariable("groupId") Long groupId) {
        return ApiResponse.success(localGroupQueryService.getGroupFeed(userId(jwt), groupId));
    }

    @GetMapping("/{groupId}/tags/recommendations")
    @Operation(summary = "그룹에서 자주 사용한 태그 추천")
    ApiResponse<List<String>> getRecommendedTags(@AuthenticationPrincipal Jwt jwt, @PathVariable("groupId") Long groupId) {
        return ApiResponse.success(localGroupQueryService.getRecommendedTags(userId(jwt), groupId));
    }

    private Long userId(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
