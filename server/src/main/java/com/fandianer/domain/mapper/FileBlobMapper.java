package com.fandianer.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fandianer.domain.entity.FileBlob;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface FileBlobMapper extends BaseMapper<FileBlob> {

    /** 只查元信息，不把 LONGBLOB 拉回来 */
    @Select("""
            SELECT id, public_key, family_id, biz_type, content_type, ext, size, sha256, create_time
            FROM file_blob WHERE public_key = #{publicKey}
            """)
    FileBlob selectMetaByPublicKey(@Param("publicKey") String publicKey);

    /**
     * 查二进制内容。
     * 注意：不要写成 byte[] 返回值 —— MyBatis 会把结果当成单个 byte 处理，
     * 读 LONGBLOB 时会抛 NumberOutOfRange，必须用实体接。
     */
    @Select("SELECT public_key, content_type, size, data FROM file_blob WHERE public_key = #{publicKey}")
    FileBlob selectDataByPublicKey(@Param("publicKey") String publicKey);

    @Select("""
            SELECT id, public_key, family_id, biz_type, content_type, ext, size, sha256, create_time
            FROM file_blob WHERE family_id = #{familyId} AND sha256 = #{sha256}
            """)
    FileBlob selectMetaBySha(@Param("familyId") Long familyId, @Param("sha256") String sha256);
}
