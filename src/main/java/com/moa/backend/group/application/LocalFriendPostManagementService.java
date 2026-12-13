package com.moa.backend.group.application;

import com.moa.backend.common.exception.BusinessException;
import com.moa.backend.common.exception.ErrorCode;
import com.moa.backend.common.storage.PostPhotoFile;
import com.moa.backend.common.storage.PostPhotoLifecycle;
import com.moa.backend.common.storage.StoredPhoto;
import com.moa.backend.personalfeed.infrastructure.persistence.AppUserEntity;
import com.moa.backend.personalfeed.infrastructure.persistence.AppUserJpaRepository;
import com.moa.backend.personalfeed.infrastructure.persistence.CommentJpaRepository;
import com.moa.backend.personalfeed.infrastructure.persistence.FriendGroupEntity;
import com.moa.backend.personalfeed.infrastructure.persistence.FriendGroupJpaRepository;
import com.moa.backend.personalfeed.infrastructure.persistence.GroupMemberJpaRepository;
import com.moa.backend.personalfeed.infrastructure.persistence.PostEmotionEntity;
import com.moa.backend.personalfeed.infrastructure.persistence.PostEmotionJpaRepository;
import com.moa.backend.personalfeed.infrastructure.persistence.PostEntity;
import com.moa.backend.personalfeed.infrastructure.persistence.PostJpaRepository;
import com.moa.backend.personalfeed.infrastructure.persistence.ReactionJpaRepository;
import com.moa.backend.personalfeed.infrastructure.persistence.TagEntity;
import com.moa.backend.personalfeed.infrastructure.persistence.TagJpaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@Profile("local")
public class LocalFriendPostManagementService {
    private static final Set<String> EMOTION_CODES = Set.of("JOY", "SADNESS", "ANGER", "ANXIETY", "CALM", "TIRED");

    private final AppUserJpaRepository appUserJpaRepository;
    private final FriendGroupJpaRepository friendGroupJpaRepository;
    private final GroupMemberJpaRepository groupMemberJpaRepository;
    private final PostJpaRepository postJpaRepository;
    private final PostEmotionJpaRepository postEmotionJpaRepository;
    private final CommentJpaRepository commentJpaRepository;
    private final ReactionJpaRepository reactionJpaRepository;
    private final TagJpaRepository tagJpaRepository;
    private final PostPhotoLifecycle postPhotoLifecycle;

    public LocalFriendPostManagementService(
            AppUserJpaRepository appUserJpaRepository,
            FriendGroupJpaRepository friendGroupJpaRepository,
            GroupMemberJpaRepository groupMemberJpaRepository,
            PostJpaRepository postJpaRepository,
            PostEmotionJpaRepository postEmotionJpaRepository,
            CommentJpaRepository commentJpaRepository,
            ReactionJpaRepository reactionJpaRepository,
            TagJpaRepository tagJpaRepository,
            PostPhotoLifecycle postPhotoLifecycle
    ) {
        this.appUserJpaRepository = appUserJpaRepository;
        this.friendGroupJpaRepository = friendGroupJpaRepository;
        this.groupMemberJpaRepository = groupMemberJpaRepository;
        this.postJpaRepository = postJpaRepository;
        this.postEmotionJpaRepository = postEmotionJpaRepository;
        this.commentJpaRepository = commentJpaRepository;
        this.reactionJpaRepository = reactionJpaRepository;
        this.tagJpaRepository = tagJpaRepository;
        this.postPhotoLifecycle = postPhotoLifecycle;
    }

    @Transactional
    public Long createFriendPost(Long userId, Long groupId, String emotionCode, String content, List<String> tags, String photoUrl) {
        AppUserEntity user = appUserJpaRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        FriendGroupEntity group = friendGroupJpaRepository.findById(groupId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GROUP_NOT_FOUND));
        if (!groupMemberJpaRepository.existsByGroupIdAndUserId(group.getId(), user.getId())) {
            throw new BusinessException(ErrorCode.GROUP_ACCESS_DENIED);
        }

        PostEntity post = postJpaRepository.save(PostEntity.createFriend(group, user, normalizeContent(content), Instant.now()));
        post.updatePhotoUrl(normalizePhotoUrl(photoUrl));
        postEmotionJpaRepository.save(PostEmotionEntity.create(post, normalizeEmotionCode(emotionCode)));
        tags.stream()
                .map(tag -> tag.replaceFirst("^#", "").trim())
                .filter(tag -> !tag.isEmpty())
                .distinct()
                .forEach(tag -> post.addTag(findOrCreateTag(user, tag)));
        return post.getId();
    }

    @Transactional
    public void updateFriendPost(Long userId, Long groupId, Long postId, String emotionCode, String content, List<String> tags) {
        PostEntity post = findOwnedFriendPost(userId, groupId, postId);
        String normalizedEmotionCode = normalizeEmotionCode(emotionCode);
        post.getEmotions().stream()
                .findFirst()
                .ifPresentOrElse(
                        emotion -> emotion.changeEmotionName(normalizedEmotionCode),
                        () -> postEmotionJpaRepository.save(PostEmotionEntity.create(post, normalizedEmotionCode))
                );
        post.updateContent(normalizeContent(content));
        post.removeAllTags();
        tags.stream()
                .map(tag -> tag.replaceFirst("^#", "").trim())
                .filter(tag -> !tag.isEmpty())
                .distinct()
                .forEach(tag -> post.addTag(findOrCreateTag(post.getUser(), tag)));
    }

    @Transactional
    public void deleteFriendPost(Long userId, Long groupId, Long postId) {
        PostEntity post = findOwnedFriendPost(userId, groupId, postId);
        String storedFileName = extractStoredFileName(groupId, postId, post.getPhotoUrl());
        commentJpaRepository.deleteAllByPostId(postId);
        reactionJpaRepository.deleteAllByPostId(postId);
        post.removeAllTags();
        postEmotionJpaRepository.deleteAll(post.getEmotions());
        postEmotionJpaRepository.flush();
        postJpaRepository.delete(post);
        postPhotoLifecycle.deleteAfterCommit(storedFileName);
    }

    @Transactional
    public void deleteFriendPostPhoto(Long userId, Long groupId, Long postId) {
        PostEntity post = findOwnedFriendPost(userId, groupId, postId);
        String storedFileName = extractStoredFileName(groupId, postId, post.getPhotoUrl());
        post.updatePhotoUrl(null);
        postPhotoLifecycle.deleteAfterCommit(storedFileName);
    }

    @Transactional
    public FriendPostPhotoResult uploadFriendPostPhoto(Long userId, Long groupId, Long postId, MultipartFile photo) {
        PostEntity post = findOwnedFriendPost(userId, groupId, postId);
        String previousFileName = extractStoredFileName(groupId, postId, post.getPhotoUrl());
        StoredPhoto storedPhoto = postPhotoLifecycle.replace(photo, previousFileName);
        String photoUrl = photoUrl(groupId, postId, storedPhoto.getFileName());
        post.updatePhotoUrl(photoUrl);
        return new FriendPostPhotoResult(photoUrl);
    }

    @Transactional(readOnly = true)
    public PostPhotoFile loadFriendPostPhoto(Long userId, Long groupId, Long postId, String fileName) {
        ensureCurrentUserIsGroupMember(userId, groupId);
        PostEntity post = postJpaRepository.findFriendPostByIdAndGroupId(postId, groupId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
        if (!photoUrl(groupId, postId, fileName).equals(post.getPhotoUrl())) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
        return postPhotoLifecycle.load(fileName);
    }

    private PostEntity findOwnedFriendPost(Long userId, Long groupId, Long postId) {
        ensureCurrentUserIsGroupMember(userId, groupId);
        PostEntity post = postJpaRepository.findFriendPostByIdAndGroupId(postId, groupId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
        if (!userId.equals(post.getUser().getId())) {
            throw new BusinessException(ErrorCode.GROUP_ACCESS_DENIED);
        }
        return post;
    }

    private void ensureCurrentUserIsGroupMember(Long userId, Long groupId) {
        if (!groupMemberJpaRepository.existsByGroupIdAndUserId(groupId, userId)) {
            throw new BusinessException(ErrorCode.GROUP_ACCESS_DENIED);
        }
    }

    private String photoUrl(Long groupId, Long postId, String fileName) {
        return "/groups/" + groupId + "/posts/" + postId + "/photo/" + fileName;
    }

    private String extractStoredFileName(Long groupId, Long postId, String photoUrl) {
        if (photoUrl == null) {
            return null;
        }
        String prefix = "/groups/" + groupId + "/posts/" + postId + "/photo/";
        return photoUrl.startsWith(prefix) ? photoUrl.substring(prefix.length()) : null;
    }

    private TagEntity findOrCreateTag(AppUserEntity user, String content) {
        return tagJpaRepository.findByUserIdAndContent(user.getId(), content)
                .orElseGet(() -> tagJpaRepository.save(TagEntity.create(user, content)));
    }

    private String normalizeEmotionCode(String emotionCode) {
        String normalizedEmotionCode = emotionCode.trim().toUpperCase(Locale.ROOT);
        if (!EMOTION_CODES.contains(normalizedEmotionCode)) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        return normalizedEmotionCode;
    }

    private String normalizeContent(String content) {
        if (content == null || content.isBlank()) {
            return null;
        }
        return content.trim();
    }

    private String normalizePhotoUrl(String photoUrl) {
        if (photoUrl == null || photoUrl.isBlank()) {
            return null;
        }
        return photoUrl.trim();
    }
}
