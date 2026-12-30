package com.abt.sys.service.impl;

import com.abt.sys.exception.BusinessException;
import com.abt.sys.service.WeChatOfficialAccountMessageService;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static com.abt.sys.service.WeChatOfficialAccountMessageService.SendStatus.*;
import static org.apache.commons.lang3.StringUtils.isBlank;

/** 管理服务号接口凭据，并将微信受理、拒绝和结果未知区分开。 */
@Service
@Slf4j
public class WeChatOfficialAccountMessageServiceImpl implements WeChatOfficialAccountMessageService {
    private static final URI WECHAT_API = URI.create("https://api.weixin.qq.com");
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);
    private static final Set<Integer> INVALID_TOKEN_CODES = Set.of(40001, 40014, 42001);

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final URI apiRoot;
    private final String appId;
    private final String appSecret;
    private CachedToken cachedToken;

    @Value("${wechat.official-account.mini-program-app-id:}")
    private String miniProgramAppId;

    @Value("${wechat.official-account.mini-program-app-secret:}")
    private String miniProgramAppSecret;

    @Autowired
    public WeChatOfficialAccountMessageServiceImpl(ObjectMapper objectMapper,
            @Value("${wechat.official-account.app-id:}") String appId,
            @Value("${wechat.official-account.app-secret:}") String appSecret) {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build(),
                objectMapper, WECHAT_API, appId, appSecret);
    }

    WeChatOfficialAccountMessageServiceImpl(HttpClient httpClient, ObjectMapper objectMapper,
            URI apiRoot, String appId, String appSecret) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.apiRoot = apiRoot;
        this.appId = appId;
        this.appSecret = appSecret;
    }

    @Override
    public String findMiniProgramUnionId(String code) {
        if (isBlank(miniProgramAppId) || isBlank(miniProgramAppSecret)) {
            throw new BusinessException("小程序微信绑定尚未配置");
        }
        URI uri = UriComponentsBuilder.fromUri(apiRoot.resolve("/sns/jscode2session"))
                .queryParam("appid", "{appId}").queryParam("secret", "{secret}")
                .queryParam("js_code", "{code}").queryParam("grant_type", "authorization_code")
                .encode().buildAndExpand(miniProgramAppId, miniProgramAppSecret, code).toUri();
        IdentityResponse identity = readIdentity(uri);
        if (isBlank(identity.unionId())) {
            throw new BusinessException("微信未返回统一身份，请确认小程序已关联微信开放平台");
        }
        return identity.unionId();
    }

    @Override
    public String findFollowerUnionId(String openId) {
        IdentityResponse identity = findFollower(openId);
        return Integer.valueOf(1).equals(identity.subscribe()) ? identity.unionId() : null;
    }

    @Override
    public boolean isVerifiedFollower(String openId) {
        IdentityResponse identity = findFollower(openId);
        return openId.equals(identity.openId()) && Integer.valueOf(1).equals(identity.subscribe());
    }

    private IdentityResponse findFollower(String openId) {
        TokenLookup lookup = accessToken(null);
        if (lookup.token() == null) {
            throw new BusinessException("暂时无法获取公众号接口凭据");
        }
        URI uri = UriComponentsBuilder.fromUri(apiRoot.resolve("/cgi-bin/user/info"))
                .queryParam("access_token", "{token}").queryParam("openid", "{openId}")
                .encode().buildAndExpand(lookup.token().value(), openId).toUri();
        return readIdentity(uri);
    }

    @Override
    public String createBindingQr(String scene, int expiresIn) {
        TokenLookup lookup = accessToken(null);
        if (lookup.token() == null) throw new BusinessException("暂时无法获取公众号接口凭据");
        URI uri = UriComponentsBuilder.fromUri(apiRoot.resolve("/cgi-bin/qrcode/create"))
                .queryParam("access_token", "{token}").encode().buildAndExpand(lookup.token().value()).toUri();
        var payload = Map.of("expire_seconds", expiresIn, "action_name", "QR_STR_SCENE",
                "action_info", Map.of("scene", Map.of("scene_str", scene)));
        try {
            QrResponse response = post(uri, payload, QrResponse.class);
            if (response != null && !isBlank(response.ticket())) {
                return UriComponentsBuilder.fromUriString("https://mp.weixin.qq.com/cgi-bin/showqrcode")
                        .queryParam("ticket", "{ticket}").encode().buildAndExpand(response.ticket()).toUriString();
            }
            log.warn("微信拒绝生成绑定二维码，微信错误码={}", response == null ? null : response.errorCode());
        } catch (IOException ex) {
            log.warn("生成微信绑定二维码失败，异常类型={}", ex.getClass().getSimpleName());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        throw new BusinessException("生成服务号绑定二维码失败，请稍后再试");
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record QrResponse(String ticket, @JsonProperty("errcode") Integer errorCode) {
    }

    private IdentityResponse readIdentity(URI uri) {
        try {
            var request = HttpRequest.newBuilder(uri).timeout(REQUEST_TIMEOUT).GET().build();
            var response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 200) {
                var result = objectMapper.readValue(response.body(), IdentityResponse.class);
                if (result.errorCode() == null || result.errorCode() == 0) {
                    return result;
                }
                log.warn("微信身份接口拒绝请求，微信错误码={}", result.errorCode());
            }
        } catch (IOException ex) {
            log.warn("查询微信身份失败，异常类型={}", ex.getClass().getSimpleName());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        throw new BusinessException("获取微信身份失败，请稍后再试");
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record IdentityResponse(@JsonProperty("unionid") String unionId,
                                    @JsonProperty("openid") String openId, Integer subscribe,
                                    @JsonProperty("errcode") Integer errorCode) {
    }

    @Override
    public SendResult sendTemplateMessage(TemplateMessage message) {
        if (message == null || isBlank(message.openId()) || isBlank(message.templateId())
                || message.data() == null || message.data().isEmpty()
                || message.data().entrySet().stream().anyMatch(entry -> isBlank(entry.getKey()) || entry.getValue() == null)) {
            return new SendResult(NOT_SENT, null, null, "请提供服务号收件人、模板和有效的模板字段");
        }
        MiniProgram miniProgram = message.miniProgram();
        if (miniProgram != null && (isBlank(miniProgram.appId()) || isBlank(miniProgram.pagePath()))) {
            return new SendResult(NOT_SENT, null, null, "请提供小程序 AppID 和跳转页面路径");
        }
        if (isBlank(appId) || isBlank(appSecret)) {
            return new SendResult(NOT_SENT, null, null, "未配置微信服务号发送凭据");
        }

        Map<String, TemplateValue> data = new LinkedHashMap<>();
        message.data().forEach((key, value) -> data.put(key, new TemplateValue(value)));
        MiniProgramTarget target = miniProgram == null ? null
                : new MiniProgramTarget(miniProgram.appId(), miniProgram.pagePath());
        SendRequest request = new SendRequest(message.openId(), message.templateId(), data, target);

        TokenLookup token = accessToken(null);
        if (token.token() == null) {
            return new SendResult(NOT_SENT, null, token.errorCode(), "未能获取微信服务号接口凭据");
        }

        SendResult result = send(request, token.token().value());
        if (result.status() == REJECTED && INVALID_TOKEN_CODES.contains(result.weChatErrorCode())) {
            TokenLookup refreshed = accessToken(token.token());
            if (refreshed.token() != null && !Objects.equals(refreshed.token().value(), token.token().value())) {
                return send(request, refreshed.token().value());
            }
        }
        return result;
    }

    /** 普通模式刷新凭据，避免使其他使用同一服务号的程序持有的凭据失效。 */
    private synchronized TokenLookup accessToken(CachedToken rejectedToken) {
        Instant now = Instant.now();
        if (cachedToken != null && cachedToken != rejectedToken && now.isBefore(cachedToken.refreshAt())) {
            return new TokenLookup(cachedToken, null);
        }
        cachedToken = null;
        try {
            URI uri = apiRoot.resolve("/cgi-bin/stable_token");
            TokenResponse response = post(uri, new TokenRequest("client_credential", appId, appSecret, false),
                    TokenResponse.class);
            if (response == null || isBlank(response.accessToken()) || response.expiresIn() <= 0
                    || (response.errorCode() != null && response.errorCode() != 0)) {
                Integer code = response == null ? null : response.errorCode();
                log.error("获取微信服务号接口凭据失败，微信错误码={}", code);
                return new TokenLookup(null, code);
            }
            if (rejectedToken != null && rejectedToken.value().equals(response.accessToken())) {
                return new TokenLookup(null, null);
            }
            long refreshAhead = Math.min(60, response.expiresIn() / 10);
            cachedToken = new CachedToken(response.accessToken(), now.plusSeconds(response.expiresIn() - refreshAhead));
            return new TokenLookup(cachedToken, null);
        } catch (IOException ex) {
            log.error("获取微信服务号接口凭据失败，异常类型={}", ex.getClass().getSimpleName());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("获取微信服务号接口凭据被中断");
        }
        return new TokenLookup(null, null);
    }

    private SendResult send(SendRequest request, String token) {
        URI uri = UriComponentsBuilder.fromUri(apiRoot.resolve("/cgi-bin/message/template/send"))
                .queryParam("access_token", "{token}").encode().buildAndExpand(token).toUri();
        try {
            SendResponse response = post(uri, request, SendResponse.class);
            if (response != null && response.errorCode() != null) {
                if (response.errorCode() != 0) {
                    log.error("微信拒绝服务号模板消息，微信错误码={}", response.errorCode());
                    return new SendResult(REJECTED, null, response.errorCode(), "微信拒绝发送模板消息");
                }
                if (!isBlank(response.messageId())) {
                    return new SendResult(ACCEPTED, response.messageId(), null, "微信已受理模板消息");
                }
            }
            log.error("微信服务号模板消息响应缺少有效的受理结果");
        } catch (IOException ex) {
            log.error("发送微信服务号模板消息结果未知，异常类型={}", ex.getClass().getSimpleName());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("发送微信服务号模板消息被中断，结果未知");
        }
        return new SendResult(UNKNOWN, null, null, "微信模板消息发送结果未知");
    }

    private <T> T post(URI uri, Object payload, Class<T> responseType) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(objectMapper.writeValueAsBytes(payload))).build();
        HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("微信接口 HTTP 状态 " + response.statusCode());
        }
        return objectMapper.readValue(response.body(), responseType);
    }

    private record CachedToken(String value, Instant refreshAt) {
    }

    private record TokenLookup(CachedToken token, Integer errorCode) {
    }

    private record TokenRequest(@JsonProperty("grant_type") String grantType, String appid, String secret,
                                @JsonProperty("force_refresh") boolean forceRefresh) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record TokenResponse(@JsonProperty("access_token") String accessToken,
                                 @JsonProperty("expires_in") long expiresIn,
                                 @JsonProperty("errcode") Integer errorCode) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record SendRequest(String touser, @JsonProperty("template_id") String templateId,
                               Map<String, TemplateValue> data, MiniProgramTarget miniprogram) {
    }

    private record TemplateValue(String value) {
    }

    private record MiniProgramTarget(String appid, String pagepath) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record SendResponse(@JsonProperty("errcode") Integer errorCode,
                                @JsonProperty("msgid") String messageId) {
    }
}
