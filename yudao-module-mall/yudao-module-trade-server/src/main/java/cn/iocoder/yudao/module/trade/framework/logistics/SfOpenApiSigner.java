package cn.iocoder.yudao.module.trade.framework.logistics;

import lombok.SneakyThrows;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/** 顺丰开放平台 msgDigest 签名。 */
public final class SfOpenApiSigner {

    private SfOpenApiSigner() {
    }

    @SneakyThrows
    public static String sign(String msgData, long timestamp, String checkWord) {
        return sign(msgData, timestamp, checkWord, "STANDARD_MD5");
    }

    @SneakyThrows
    public static String sign(String msgData, long timestamp, String checkWord, String signingMode) {
        String source = msgData + timestamp + checkWord;
        if ("SIMPLE_MD5".equals(signingMode)) {
            byte[] digest = MessageDigest.getInstance("MD5").digest(source.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(digest);
        }
        if (signingMode != null && !signingMode.isBlank() && !"STANDARD_MD5".equals(signingMode)) {
            throw new IllegalArgumentException("Unsupported SF signing mode: " + signingMode);
        }
        String encodedSource = URLEncoder.encode(source, StandardCharsets.UTF_8);
        byte[] digest = MessageDigest.getInstance("MD5").digest(encodedSource.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(digest);
    }

    public static String signSimple(String msgData, long timestamp, String checkWord) {
        return sign(msgData, timestamp, checkWord, "SIMPLE_MD5");
    }

}
