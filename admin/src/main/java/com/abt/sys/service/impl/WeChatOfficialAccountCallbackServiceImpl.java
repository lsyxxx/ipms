package com.abt.sys.service.impl;

import com.abt.sys.model.dto.WeChatOfficialAccountCallbackQuery;
import com.abt.sys.service.WeChatOfficialAccountBindingService;
import com.abt.sys.service.WeChatOfficialAccountBindingAdminService;
import com.abt.sys.service.WeChatOfficialAccountCallbackService;
import com.abt.sys.service.WeChatNotificationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.apache.commons.lang3.StringUtils.isBlank;

/** 处理微信服务号关注事件与模板消息投递回执。 */
@Service
@Slf4j
public class WeChatOfficialAccountCallbackServiceImpl implements WeChatOfficialAccountCallbackService {
    private static final int MAX_BODY_LENGTH = 16_384;
    private static final int WECHAT_PADDING_BLOCK_SIZE = 32;
    private static final int WECHAT_RANDOM_PREFIX_LENGTH = 16;
    private static final long CALLBACK_CLOCK_SKEW_SECONDS = 300;
    private static final Pattern OPEN_ID = Pattern.compile("[a-zA-Z0-9_-]{1,128}");
    private static final Pattern MESSAGE_ID = Pattern.compile("[0-9]{1,64}");

    private final WeChatOfficialAccountBindingService bindings;
    private final WeChatNotificationService notifications;
    private final WeChatOfficialAccountBindingAdminService bindingAdmin;
    private final String appId;
    private final String callbackToken;
    private final byte[] aesKey;

    public WeChatOfficialAccountCallbackServiceImpl(WeChatOfficialAccountBindingService bindings,
            WeChatNotificationService notifications, WeChatOfficialAccountBindingAdminService bindingAdmin,
            @Value("${wechat.official-account.app-id:}") String appId,
            @Value("${wechat.official-account.callback-token:}") String callbackToken,
            @Value("${wechat.official-account.encoding-aes-key:}") String encodingAesKey) {
        this.bindings = bindings;
        this.notifications = notifications;
        this.bindingAdmin = bindingAdmin;
        this.appId = appId;
        this.callbackToken = callbackToken;
        this.aesKey = decodeAesKey(encodingAesKey);
    }

    @Override
    public boolean verify(WeChatOfficialAccountCallbackQuery query) {
        return configured() && !isBlank(query.echostr()) && fresh(query.timestamp())
                && signatureMatches(query.signature(), callbackToken, query.timestamp(), query.nonce());
    }

    @Override
    public boolean receive(WeChatOfficialAccountCallbackQuery query, String body) {
        if (!configured() || !fresh(query.timestamp()) || isBlank(query.msg_signature())
                || isBlank(body) || body.length() > MAX_BODY_LENGTH) {
            return false;
        }
        Element message;
        try {
            String encrypted = field(parse(body), "Encrypt");
            if (!signatureMatches(query.msg_signature(), callbackToken, query.timestamp(), query.nonce(), encrypted)) {
                return false;
            }
            message = parse(decrypt(encrypted));
        } catch (GeneralSecurityException | IOException | SAXException | ParserConfigurationException
                 | IllegalArgumentException ex) {
            log.error("公众号回调解析或解密失败，异常类型={}", ex.getClass().getSimpleName());
            return false;
        }

        if ("event".equals(field(message, "MsgType"))) {
            handleEvent(message);
        }
        return true;
    }

    private void handleEvent(Element message) {
        String event = field(message, "Event");
        if ("TEMPLATESENDJOBFINISH".equals(event)) {
            String messageId = field(message, "MsgID");
            String status = field(message, "Status");
            if (MESSAGE_ID.matcher(messageId).matches() && !isBlank(status)) {
                notifications.recordReceipt(messageId, "success".equals(status));
            }
        } else if ("subscribe".equals(event) || "unsubscribe".equals(event) || "SCAN".equals(event)) {
            String openId = field(message, "FromUserName");
            if (!OPEN_ID.matcher(openId).matches()) return;
            boolean subscribe = "subscribe".equals(event);
            String eventKey = field(message, "EventKey");
            if ((subscribe && eventKey.startsWith("qrscene_")) || "SCAN".equals(event)) {
                String scene = subscribe ? eventKey.substring("qrscene_".length()) : eventKey;
                if (bindingAdmin.acceptScan(scene, openId)) return;
            }
            if (subscribe || "unsubscribe".equals(event)) bindings.updateFollowStatus(openId, subscribe);
        }
    }

    private boolean configured() {
        return !isBlank(appId) && !isBlank(callbackToken) && aesKey.length == 32;
    }

    private boolean fresh(String timestamp) {
        try {
            long seconds = Long.parseLong(timestamp);
            long now = Instant.now().getEpochSecond();
            return seconds >= now - CALLBACK_CLOCK_SKEW_SECONDS && seconds <= now + CALLBACK_CLOCK_SKEW_SECONDS;
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    private boolean signatureMatches(String signature, String... values) {
        if (isBlank(signature) || Arrays.stream(values).anyMatch(org.apache.commons.lang3.StringUtils::isBlank)) {
            return false;
        }
        Arrays.sort(values);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(String.join("", values).getBytes(UTF_8));
            return MessageDigest.isEqual(HexFormat.of().formatHex(digest).getBytes(UTF_8), signature.getBytes(UTF_8));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("运行环境缺少微信回调所需的签名算法", ex);
        }
    }

    /** 微信明文由随机前缀、四字节消息长度、消息和服务号 AppID 组成。 */
    private String decrypt(String encrypted) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(aesKey, "AES"),
                new IvParameterSpec(aesKey, 0, WECHAT_RANDOM_PREFIX_LENGTH));
        byte[] data = cipher.doFinal(Base64.getDecoder().decode(encrypted));
        if (data.length == 0 || data.length % WECHAT_PADDING_BLOCK_SIZE != 0) {
            throw new IllegalArgumentException("微信消息长度无效");
        }
        int padding = Byte.toUnsignedInt(data[data.length - 1]);
        int messageOffset = WECHAT_RANDOM_PREFIX_LENGTH + Integer.BYTES;
        int end = data.length - padding;
        if (padding < 1 || padding > WECHAT_PADDING_BLOCK_SIZE || end <= messageOffset) {
            throw new IllegalArgumentException("微信消息填充无效");
        }
        for (int index = end; index < data.length; index++) {
            if (Byte.toUnsignedInt(data[index]) != padding) {
                throw new IllegalArgumentException("微信消息填充无效");
            }
        }
        int length = ByteBuffer.wrap(data, WECHAT_RANDOM_PREFIX_LENGTH, Integer.BYTES).getInt();
        if (length <= 0 || length > end - messageOffset) {
            throw new IllegalArgumentException("微信消息正文长度无效");
        }
        int appIdOffset = messageOffset + length;
        if (!appId.equals(new String(data, appIdOffset, end - appIdOffset, UTF_8))) {
            throw new IllegalArgumentException("微信消息 AppID 校验失败");
        }
        return new String(data, messageOffset, length, UTF_8);
    }

    private Element parse(String xml) throws ParserConfigurationException, IOException, SAXException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var parser = factory.newDocumentBuilder();
        parser.setErrorHandler(new DefaultHandler());
        return parser.parse(new InputSource(new StringReader(xml))).getDocumentElement();
    }

    private String field(Element parent, String name) {
        var nodes = parent.getElementsByTagName(name);
        return nodes.getLength() == 1 ? nodes.item(0).getTextContent() : "";
    }

    private byte[] decodeAesKey(String encodingAesKey) {
        if (isBlank(encodingAesKey)) {
            return new byte[0];
        }
        try {
            return Base64.getDecoder().decode(encodingAesKey);
        } catch (IllegalArgumentException ex) {
            log.error("微信服务号回调 EncodingAESKey 格式无效");
            return new byte[0];
        }
    }
}
