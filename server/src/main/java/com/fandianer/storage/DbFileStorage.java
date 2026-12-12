package com.fandianer.storage;

import com.fandianer.common.exception.BizException;
import com.fandianer.common.result.ResultCode;
import com.fandianer.domain.entity.FileBlob;
import com.fandianer.domain.mapper.FileBlobMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;

/**
 * DB 存储实现：图片二进制直接落 file_blob 表。
 * <p>
 * 适用于小规模部署，读写量较大时可通过 FileStorage 适配对象存储。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.storage.type", havingValue = "db", matchIfMissing = true)
public class DbFileStorage implements FileStorage {

    private static final String ALPHABET = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final int KEY_LENGTH = 22;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final FileBlobMapper fileBlobMapper;

    @Override
    public String type() {
        return "db";
    }

    @Override
    public StoredFile store(byte[] bytes, String contentType, String ext, String sha256,
                            long familyId, String bizType) {
        // 同家庭重复上传同一张图，直接复用，不占第二份空间
        FileBlob existing = fileBlobMapper.selectMetaBySha(familyId, sha256);
        if (existing != null) {
            log.debug("命中图片去重: key={}", existing.getPublicKey());
            return new StoredFile(existing.getPublicKey(), existing.getSha256(),
                    existing.getSize(), existing.getContentType());
        }

        FileBlob blob = new FileBlob();
        blob.setPublicKey(randomKey());
        blob.setFamilyId(familyId);
        blob.setBizType(bizType);
        blob.setContentType(contentType);
        blob.setExt(ext);
        blob.setSize(bytes.length);
        blob.setSha256(sha256);
        blob.setData(bytes);
        fileBlobMapper.insert(blob);

        return new StoredFile(blob.getPublicKey(), sha256, bytes.length, contentType);
    }

    @Override
    public byte[] load(String key) {
        FileBlob blob = fileBlobMapper.selectDataByPublicKey(key);
        byte[] data = blob == null ? null : blob.getData();
        if (data == null || data.length == 0) {
            throw new BizException(ResultCode.NOT_FOUND, "图片不见了");
        }
        return data;
    }

    @Override
    public void delete(String key) {
        FileBlob meta = fileBlobMapper.selectMetaByPublicKey(key);
        if (meta != null) {
            fileBlobMapper.deleteById(meta.getId());
        }
    }

    @Override
    public Meta meta(String key) {
        FileBlob meta = fileBlobMapper.selectMetaByPublicKey(key);
        if (meta == null) {
            throw new BizException(ResultCode.NOT_FOUND, "图片不见了");
        }
        return new Meta(meta.getPublicKey(), meta.getContentType(), meta.getSize());
    }

    /** 22 位 base62，约 131 bit，撞不了 */
    private String randomKey() {
        StringBuilder sb = new StringBuilder(KEY_LENGTH);
        for (int i = 0; i < KEY_LENGTH; i++) {
            sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
