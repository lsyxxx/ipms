package com.abt.sys.service.impl;

import com.abt.sys.controller.WeChatOfficialAccountCallbackController;
import com.abt.sys.service.WeChatOfficialAccountBindingService;
import com.abt.sys.service.WeChatOfficialAccountBindingAdminService;
import com.abt.sys.service.WeChatNotificationService;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 使用签名和加密的模拟微信请求验证真实的回调接口契约。 */
class WeChatOfficialAccountCallbackServiceImplTest {
    private static final String PATH = "/public/wechat/official-account/callback";
    private static final String APP_ID = "wx-test-app";
    private static final String TOKEN = "test-callback-token";
    private static final String NONCE = "84137";
    private static final byte[] KEY = "0123456789abcdef0123456789abcdef".getBytes(UTF_8);

    private final WeChatOfficialAccountBindingService bindings = mock(WeChatOfficialAccountBindingService.class);
    private final WeChatNotificationService notifications = mock(WeChatNotificationService.class);
    private final WeChatOfficialAccountBindingAdminService admin = mock(WeChatOfficialAccountBindingAdminService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new WeChatOfficialAccountCallbackController(
            new WeChatOfficialAccountCallbackServiceImpl(bindings, notifications, admin, APP_ID, TOKEN,
                    Base64.getEncoder().withoutPadding().encodeToString(KEY)))).build();

    @Test
    void echoesTheChallengeAfterWeChatSignatureVerification() throws Exception {
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        mvc.perform(get(PATH).param("timestamp", timestamp).param("nonce", NONCE)
                        .param("signature", signature(TOKEN, timestamp, NONCE)).param("echostr", "12345"))
                .andExpect(status().isOk()).andExpect(content().string("12345"));
        verifyNoInteractions(bindings);
    }

    @Test
    void acknowledgesAuthenticatedTextWithoutChangingEmployeeBindings() throws Exception {
        String xml = """
                <xml>
                  <FromUserName><![CDATA[openid-test]]></FromUserName>
                  <MsgType><![CDATA[text]]></MsgType>
                  <Content><![CDATA[普通文本消息]]></Content>
                </xml>
                """;
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String encrypted = encrypt(xml, APP_ID);
        String body = "<xml><Encrypt><![CDATA[" + encrypted + "]]></Encrypt></xml>";

        mvc.perform(post(PATH).param("timestamp", timestamp).param("nonce", NONCE)
                        .param("msg_signature", "incorrect").contentType("text/xml").content(body))
                .andExpect(status().isForbidden());
        verifyNoInteractions(bindings);

        mvc.perform(post(PATH).param("timestamp", timestamp).param("nonce", NONCE)
                        .param("msg_signature", signature(TOKEN, timestamp, NONCE, encrypted))
                        .contentType("text/xml").content(body))
                .andExpect(status().isOk()).andExpect(content().string("success"));
        verifyNoInteractions(bindings, notifications);
    }

    @Test
    void rejectsSignedMessagesForADifferentAppId() throws Exception {
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String encrypted = encrypt("<xml/>", "wx-other-app");
        mvc.perform(post(PATH).param("timestamp", timestamp).param("nonce", NONCE)
                        .param("msg_signature", signature(TOKEN, timestamp, NONCE, encrypted))
                        .contentType("text/xml").content("<xml><Encrypt>" + encrypted + "</Encrypt></xml>"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(bindings);
    }

    @Test
    void forwardsFollowEventsAndDeliveryReceipts() throws Exception {
        postEvent("""
                <xml><MsgType>event</MsgType><Event>subscribe</Event><FromUserName>openid-test</FromUserName></xml>
                """);
        postEvent("""
                <xml><MsgType>event</MsgType><Event>unsubscribe</Event><FromUserName>openid-test</FromUserName></xml>
                """);
        postEvent("""
                <xml><MsgType>event</MsgType><Event>TEMPLATESENDJOBFINISH</Event>
                <MsgID>9007199254740993</MsgID><Status>success</Status></xml>
                """);
        verify(bindings).updateFollowStatus("openid-test", true);
        verify(bindings).updateFollowStatus("openid-test", false);
        verify(notifications).recordReceipt("9007199254740993", true);
    }

    @Test
    void handlesScanAndFirstFollowUsingTheQrScene() throws Exception {
        when(admin.acceptScan("employee-qr", "openid-test")).thenReturn(true);
        postEvent("""
                <xml><MsgType>event</MsgType><Event>SCAN</Event><FromUserName>openid-test</FromUserName>
                <EventKey>employee-qr</EventKey></xml>
                """);
        postEvent("""
                <xml><MsgType>event</MsgType><Event>subscribe</Event><FromUserName>openid-test</FromUserName>
                <EventKey>qrscene_employee-qr</EventKey></xml>
                """);
        verify(admin, times(2)).acceptScan("employee-qr", "openid-test");
        verifyNoInteractions(bindings);
    }

    private void postEvent(String xml) throws Exception {
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        String encrypted = encrypt(xml, APP_ID);
        mvc.perform(post(PATH).param("timestamp", timestamp).param("nonce", NONCE)
                        .param("msg_signature", signature(TOKEN, timestamp, NONCE, encrypted))
                        .contentType("text/xml").content("<xml><Encrypt>" + encrypted + "</Encrypt></xml>"))
                .andExpect(status().isOk()).andExpect(content().string("success"));
    }

    private static String signature(String... values) throws Exception {
        Arrays.sort(values);
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(String.join("", values).getBytes(UTF_8)));
    }

    private static String encrypt(String xml, String appId) throws Exception {
        byte[] message = xml.getBytes(UTF_8);
        byte[] recipient = appId.getBytes(UTF_8);
        int length = 16 + Integer.BYTES + message.length + recipient.length;
        int padding = 32 - length % 32;
        byte[] plain = ByteBuffer.allocate(length + padding).put(new byte[16]).putInt(message.length)
                .put(message).put(recipient).array();
        Arrays.fill(plain, length, plain.length, (byte) padding);
        Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(KEY, "AES"), new IvParameterSpec(KEY, 0, 16));
        return Base64.getEncoder().encodeToString(cipher.doFinal(plain));
    }
}
