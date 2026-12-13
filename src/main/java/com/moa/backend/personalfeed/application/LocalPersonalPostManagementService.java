package com.moa.backend.personalfeed.application;

import com.moa.backend.common.exception.BusinessException;
import com.moa.backend.common.exception.ErrorCode;
import com.moa.backend.common.storage.PostPhotoFile;
import com.moa.backend.common.storage.PostPhotoLifecycle;
import com.moa.backend.common.storage.StoredPhoto;
import com.moa.backend.personalfeed.infrastructure.persistence.AppUserEntity;
import com.moa.backend.personalfeed.infrastructure.persistence.AppUserJpaRepository;
import com.moa.backend.personalfeed.infrastructure.persistence.MainEmotionJpaRepository;
import com.moa.backend.personalfeed.infrastructure.persistence.PostEmotionJpaRepository;
import com.moa.backend.personalfeed.infrastructure.persistence.PostEntity;
import com.moa.backend.personalfeed.infrastructure.persistence.PostJpaRepository;
import com.moa.backend.personalfeed.infrastructure.persistence.TagEntity;
import com.moa.backend.personalfeed.infrastructure.persistence.TagJpaRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@Profile("local")
public class LocalPersonalPostManagementService {
    private static final Set<String> EMOTION_CODES = Set.of(
            "JOY",
            "SADNESS",
            "ANGER",
            "ANXIETY",
            "CALM",
            "TIRED"
    );

    private final PostJpaRepository postJpaRepository;
    private final AppUserJpaRepository appUserJpaRepository;
    private final PostEmotionJpaRepository postEmotionJpaRepository;
    private final MainEmotionJpaRepository mainEmotionJpaRepository;
    private final TagJpaRepository tagJpaRepository;
    private final PostPhotoLifecycle postPhotoLifecycle;

    public LocalPersonalPostManagementService(
            PostJpaRepository postJpaRepository,
            AppUserJpaRepository appUserJpaRepository,
            PostEmotionJpaRepository postEmotionJpaRepository,
            MainEmotionJpaRepository mainEmotionJpaRepository,
            TagJpaRepository tagJpaRepository,
            PostPhotoLifecycle postPhotoLifecycle
    ) {
        this.postJpaRepository = postJpaRepository;
        this.appUserJpaRepository = appUserJpaRepository;
        this.postEmotionJpaRepository = postEmotionJpaRepository;
        this.mainEmotionJpaRepository = mainEmotionJpaRepository;
        this.tagJpaRepository = tagJpaRepository;
        this.postPhotoLifecycle = postPhotoLifecycle;
    }

    @Transactional
    public Long createPersonalPost(
            Long userId,
            String emotionCode,
            String content,
            List<String> tags,
            String photoUrl
    ) {
        AppUserEntity user = appUserJpaRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        String normalizedEmotionCode = normalizeEmotionCode(emotionCode);
        PostEntity post = postJpaRepository.save(PostEntity.createPersonal(
                user,
                content == null ? null : content.trim(),
                Instant.now()
        ));
        post.updatePhotoUrl(photoUrl == null || photoUrl.isBlank() ? null : photoUrl.trim());
        postEmotionJpaRepository.save(
                com.moa.backend.personalfeed.infrastructure.persistence.PostEmotionEntity.create(
                        post,
                        normalizedEmotionCode
                )
        );
        tags.stream()
                .map(tag -> tag.replaceFirst("^#", "").trim())
                .filter(tag -> !tag.isEmpty())
                .distinct()
                .forEach(tag -> post.addTag(findOrCreateTag(post, tag)));
        return post.getId();
    }

    @Transactional
    public void updatePersonalPost(
            Long userId,
            Long postId,
            String emotionCode,
            String content,
            List<String> tags,
            String photoUrl
    ) {
        PostEntity post = findOwnedPost(userId, postId);
        String normalizedEmotionCode = normalizeEmotionCode(emotionCode);
        post.getEmotions().stream()
                .findFirst()
                .ifPresentOrElse(
                        emotion -> emotion.changeEmotionName(normalizedEmotionCode),
                        () -> postEmotionJpaRepository.save(
                                com.moa.backend.personalfeed.infrastructure.persistence.PostEmotionEntity.create(
                                        post,
                                        normalizedEmotionCode
                                )
                        )
                );
        post.updateContent(content == null ? null : content.trim());
        if (photoUrl != null) {
            post.updatePhotoUrl(photoUrl.isBlank() ? null : photoUrl.trim());
        }
        post.removeAllTags();
        tags.stream()
                .map(tag -> tag.replaceFirst("^#", "").trim())
                .filter(tag -> !tag.isEmpty())
                .distinct()
                .forEach(tag -> post.addTag(findOrCreateTag(post, tag)));
    }

    private TagEntity findOrCreateTag(PostEntity post, String content) {
        return tagJpaRepository.findByUserIdAndContent(post.getUser().getId(), content)
                .orElseGet(() -> tagJpaRepository.save(TagEntity.create(post.getUser(), content)));
    }

    private String normalizeEmotionCode(String emotionCode) {
        String normalizedEmotionCode = emotionCode.trim().toUpperCase(Locale.ROOT);
        if (!EMOTION_CODES.contains(normalizedEmotionCode)) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        return normalizedEmotionCode;
    }

    @Transactional
    public void delete(Long userId, Long postId) {
        PostEntity post = findOwnedPost(userId, postId);
        String storedFileName = extractStoredFileName(postId, post.getPhotoUrl());
        LocalDate recordDate = post.getCreatedAt().atZone(ZoneOffset.UTC).toLocalDate();
        mainEmotionJpaRepository.findByUserIdAndDate(post.getUser().getId(), recordDate)
                .filter(mainEmotion -> mainEmotion.getPost().getId().equals(postId))
                .ifPresent(mainEmotionJpaRepository::delete);
        mainEmotionJpaRepository.flush();
        postEmotionJpaRepository.deleteAll(post.getEmotions());
        postEmotionJpaRepository.flush();
        postJpaRepository.delete(post);
        postPhotoLifecycle.deleteAfterCommit(storedFileName);
    }

    @Transactional
    public PersonalPostPhotoResult uploadPersonalPostPhoto(Long userId, Long postId, MultipartFile photo) {
        PostEntity post = findOwnedPost(userId, postId);
        String previousFileName = extractStoredFileName(postId, post.getPhotoUrl());
        StoredPhoto storedPhoto = postPhotoLifecycle.replace(photo, previousFileName);
        String photoUrl = photoUrl(postId, storedPhoto.getFileName());
        post.updatePhotoUrl(photoUrl);
        return new PersonalPostPhotoResult(photoUrl);
    }

    @Transactional
    public void deletePersonalPostPhoto(Long userId, Long postId) {
        PostEntity post = findOwnedPost(userId, postId);
        String storedFileName = extractStoredFileName(postId, post.getPhotoUrl());
        post.updatePhotoUrl(null);
        postPhotoLifecycle.deleteAfterCommit(storedFileName);
    }

    @Transactional(readOnly = true)
    public PostPhotoFile loadPersonalPostPhoto(Long userId, Long postId, String fileName) {
        PostEntity post = findOwnedPost(userId, postId);
        if (!photoUrl(postId, fileName).equals(post.getPhotoUrl())) {
            throw new BusinessException(ErrorCode.POST_NOT_FOUND);
        }
        return postPhotoLifecycle.load(fileName);
    }

    private PostEntity findOwnedPost(Long userId, Long postId) {
        return postJpaRepository.findPersonalPostByIdAndUserId(postId, userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
    }

    private String photoUrl(Long postId, String fileName) {
        return "/personal-feed/posts/" + postId + "/photo/" + fileName;
    }

    private String extractStoredFileName(Long postId, String photoUrl) {
        if (photoUrl == null) {
            return null;
        }
        String prefix = "/personal-feed/posts/" + postId + "/photo/";
        return photoUrl.startsWith(prefix) ? photoUrl.substring(prefix.length()) : null;
    }
}
