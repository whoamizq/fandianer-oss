package com.fandianer.domain.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 文件二进制。首期图片就存这张表，data 字段是 LONGBLOB。
 * 切对象存储后这张表可以保留（存元信息、不存 data），也可以整体弃用。
 */
@Data
@TableName("file_blob")
public class FileBlob implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 对外 key，随机串，防止按 id 遍历 */
    private String publicKey;

    private Long familyId;

    /** dish / avatar */
    private String bizType;

    private String contentType;

    private String ext;

    private Integer size;

    /** 内容指纹，同家庭内去重 */
    private String sha256;

    private byte[] data;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;
}
