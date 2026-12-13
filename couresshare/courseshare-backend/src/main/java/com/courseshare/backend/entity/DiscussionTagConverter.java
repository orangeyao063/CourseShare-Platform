package com.courseshare.backend.entity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Discussion.Tag 与数据库字符串的双向转换。
 *
 * 为什么需要：数据库列是 MySQL ENUM('course-content','exam-prep','resource')，用连字符；
 * 而 Java 枚举标识符不允许连字符（只能写 course_content）。
 * 直接用 @Enumerated(STRING) 写入会报 "Data truncated for column 'tag'"，接口返回 500。
 *
 * 所以持久化时把下划线换成连字符，读取时两种写法都兼容。
 */
@Converter
public class DiscussionTagConverter implements AttributeConverter<Discussion.Tag, String> {

    @Override
    public String convertToDatabaseColumn(Discussion.Tag attribute) {
        return attribute == null ? null : attribute.name().replace('_', '-');
    }

    @Override
    public Discussion.Tag convertToEntityAttribute(String dbData) {
        return Discussion.Tag.fromValue(dbData);
    }
}
