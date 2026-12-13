package com.moa.backend.common.storage;

import com.moa.backend.common.exception.BusinessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/**
 * 사진 파일의 저장·삭제를 DB 트랜잭션 결과에 맞춘다. 커밋되면 이전 파일을, 롤백되면 새로 올린 파일을 정리한다.
 */
@Component
public class PostPhotoLifecycle {
    private final PostPhotoStorage postPhotoStorage;

    public PostPhotoLifecycle(PostPhotoStorage postPhotoStorage) {
        this.postPhotoStorage = postPhotoStorage;
    }

    public StoredPhoto replace(MultipartFile photo, String previousFileName) {
        StoredPhoto storedPhoto = postPhotoStorage.store(photo);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                deleteQuietly(status == STATUS_COMMITTED ? previousFileName : storedPhoto.getFileName());
            }
        });
        return storedPhoto;
    }

    public void deleteAfterCommit(String fileName) {
        if (fileName == null) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                deleteQuietly(fileName);
            }
        });
    }

    public PostPhotoFile load(String fileName) {
        return new PostPhotoFile(postPhotoStorage.load(fileName), PostPhotoPolicy.contentTypeFor(fileName));
    }

    private void deleteQuietly(String fileName) {
        if (fileName == null) {
            return;
        }
        try {
            postPhotoStorage.delete(fileName);
        } catch (BusinessException ignored) {
        }
    }
}
