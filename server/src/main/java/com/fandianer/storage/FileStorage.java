package com.fandianer.storage;

/**
 * 文件存储抽象。
 * <p>
 * 现在的实现只有 DB（{@link DbFileStorage}），图片二进制存 file_blob 表。
 * 将来接了对象存储，只需要新增一个实现类并加
 * {@code @ConditionalOnProperty(name = "app.storage.type", havingValue = "oss")}，
 * 业务代码（FileAppService、DishService）一行都不用改。
 * <p>
 * 约定：key 是对外暴露的随机标识，全局唯一；不保证任何顺序。
 */
public interface FileStorage {

    /** 实现类型标识，与配置 app.storage.type 对应 */
    String type();

    /**
     * 存一份文件。
     *
     * @param bytes       文件二进制
     * @param contentType MIME 类型
     * @param ext         扩展名，不带点
     * @param sha256      内容指纹，用于去重
     * @param familyId    归属家庭
     * @param bizType     业务类型 dish/avatar
     * @return 存储结果（key 用于拼 URL）
     */
    StoredFile store(byte[] bytes, String contentType, String ext, String sha256, long familyId, String bizType);

    /** 按 key 读二进制；找不到抛 404 业务异常 */
    byte[] load(String key);

    /** 读元信息（类型、大小），读图片时用来设响应头 */
    Meta meta(String key);

    /** 删除。不存在时静默成功，方便重复调用 */
    void delete(String key);

    record StoredFile(String key, String sha256, int size, String contentType) {
    }

    record Meta(String key, String contentType, int size) {
    }
}
