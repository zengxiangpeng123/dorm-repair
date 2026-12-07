package com.zxp.dormrepair.service;

import java.text.Normalizer;
import java.util.regex.Pattern;

/** 在 AI 边界统一移除个人标识和具体位置，只保留判断故障所需的业务语义。 */
final class AiInputSanitizer {

    private static final Pattern EMAIL = Pattern.compile(
            "(?i)[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}");
    private static final Pattern MOBILE = Pattern.compile(
            "(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    private static final Pattern STUDENT_NUMBER = Pattern.compile(
            "(?i)(学号|学生号|student\\s*id|studentid)\\s*[:：]?\\s*[a-z0-9_-]{4,}");
    private static final Pattern ACCOUNT_CODE = Pattern.compile(
            "(?i)\\b[a-z]{1,2}\\d{6,}\\b");
    private static final Pattern LABELED_NAME = Pattern.compile(
            "(我叫|姓名|名字|name)\\s*[:：]?\\s*[\\p{IsHan}·]{2,6}");
    private static final Pattern CONTEXT_NAME = Pattern.compile(
            "(^|[，,。；;\\s])([\\p{IsHan}·]{2,4})(?=\\s*[，,]?\\s*(?:学号|电话|手机|邮箱))");
    private static final Pattern LABELED_ROOM = Pattern.compile(
            "(?i)(房间|寝室|宿舍|具体位置|room|dorm)\\s*[:：]?\\s*[a-z]?\\d{1,4}[a-z]?");
    private static final Pattern BUILDING_ROOM = Pattern.compile(
            "(?i)\\bB\\d{1,2}(?:[-－]\\d{1,4}[a-z]?)?\\b");
    private static final Pattern ROOM_SUFFIX = Pattern.compile(
            "(?i)\\b\\d{1,4}[a-z]?\\s*(?:室|房间)");
    private static final Pattern LONG_NUMBER = Pattern.compile(
            "(?<!\\d)\\d{8,20}(?!\\d)");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private AiInputSanitizer() {
    }

    static String sanitize(String desc) {
        String text = Normalizer.normalize(desc == null ? "" : desc, Normalizer.Form.NFKC);
        text = EMAIL.matcher(text).replaceAll("[邮箱已脱敏]");
        text = MOBILE.matcher(text).replaceAll("[电话已脱敏]");
        text = STUDENT_NUMBER.matcher(text).replaceAll("$1[已脱敏]");
        text = ACCOUNT_CODE.matcher(text).replaceAll("[账号已脱敏]");
        text = LABELED_NAME.matcher(text).replaceAll("$1[姓名已脱敏]");
        text = CONTEXT_NAME.matcher(text).replaceAll("$1[姓名已脱敏]");
        text = LABELED_ROOM.matcher(text).replaceAll("$1[位置已脱敏]");
        text = BUILDING_ROOM.matcher(text).replaceAll("[位置已脱敏]");
        text = ROOM_SUFFIX.matcher(text).replaceAll("[位置已脱敏]");
        text = LONG_NUMBER.matcher(text).replaceAll("[编号已脱敏]");
        text = WHITESPACE.matcher(text).replaceAll(" ").trim();
        return text.isBlank() ? "设施出现故障，需要判断维修类型和紧急程度" : text;
    }
}
