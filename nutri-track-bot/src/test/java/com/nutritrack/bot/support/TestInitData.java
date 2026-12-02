package com.nutritrack.bot.support;

import com.nutritrack.bot.miniapp.InitDataValidator;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Builds Telegram Mini App {@code initData} the way Telegram does: URL-encoded fields plus
 * {@code hash = hex(HMAC_SHA256(HMAC_SHA256("WebAppData", botToken), data_check_string))}.
 */
public final class TestInitData {

    public static final String TOKEN = "123456789:TEST-token-for-mini-app-tests_ABCdef";

    private TestInitData() {
    }

    /** The fields a client sends for {@code userId}, signed at {@code authDate}. */
    public static Map<String, String> fields(long userId, String languageCode, Instant authDate) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("query_id", "AAHdF6IQAAAAAN0XohDhrOrc");
        fields.put("user", "{\"id\":" + userId + ",\"first_name\":\"Ann & \\\"Bo\\\"\",\"last_name\":\"Ли\","
                + "\"username\":\"ann_test\",\"language_code\":\"" + languageCode + "\",\"allows_write_to_pm\":true,"
                + "\"photo_url\":\"https://t.me/i/userpic/320/x.svg\"}");
        fields.put("auth_date", String.valueOf(authDate.getEpochSecond()));
        fields.put("signature", "uJ5hGxkJoyqXzjm6Bq0ZqY5_3ahN6qWhoz3uU1xQGx-2ZLuNnVq-c_0kdV0tVKxv0e5yjsj4QpKuMH2EbP7GDw");
        return fields;
    }

    public static String signed(long userId, String languageCode, Instant authDate) {
        return signed(TOKEN, fields(userId, languageCode, authDate));
    }

    /** URL-encoded initData with the hash of {@code fields} under {@code token}. */
    public static String signed(String token, Map<String, String> fields) {
        String hash = InitDataValidator.sign(token, InitDataValidator.dataCheckString(fields));
        Map<String, String> all = new LinkedHashMap<>(fields);
        all.put("hash", hash);
        return encode(all);
    }

    public static String encode(Map<String, String> fields) {
        return fields.entrySet().stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }
}
