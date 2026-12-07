package com.zxp.dormrepair.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AiInputSanitizerTest {

    @Test
    void removesIdentityAndSpecificLocationButKeepsFaultMeaning() {
        String safe = AiInputSanitizer.sanitize(
                "我叫张三，学号 S20230001，电话 13800138000，邮箱 zhangsan@example.com，宿舍 B7-402，浴室地漏一直往外冒水。");

        assertFalse(safe.contains("张三"));
        assertFalse(safe.contains("S20230001"));
        assertFalse(safe.contains("13800138000"));
        assertFalse(safe.contains("zhangsan@example.com"));
        assertFalse(safe.contains("B7-402"));
        assertTrue(safe.contains("浴室地漏一直往外冒水"));
    }

    @Test
    void keepsBusinessMarkersThatOnlyLookLikeBuildingCodes() {
        String safe = AiInputSanitizer.sanitize("E03-FIXTURE 浴室水一直在漏");
        assertTrue(safe.contains("E03-FIXTURE"));
    }

    @Test
    void normalizesBlankAndWhitespaceOnlyInput() {
        String safe = AiInputSanitizer.sanitize("  \r\n  ");
        assertFalse(safe.isBlank());
        assertTrue(safe.contains("判断维修类型"));
    }
}
