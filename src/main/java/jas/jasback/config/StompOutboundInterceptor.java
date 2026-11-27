package jas.jasback.config;

import jas.jasback.com.security.ActiveUserChecker;
import jas.jasback.domain.chat.service.ChatAccessChecker;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * STOMP 로 내보내는 메시지 검사 (보안 점검 L6).
 * 구독할 때 한 번만 검사하면, 프로젝트에서 빠지거나 표준관리자가 해제돼도 연결이 살아 있는 동안 계속 받는다.
 * 그래서 채널 메시지를 보낼 때마다 받는 사람이 아직 그 채널에 접근할 수 있는지 다시 본다.
 * DB 를 메시지마다 조회하지 않도록 결과를 1분 동안 기억한다 : 권한을 바꾸면 늦어도 1분 안에 받지 못한다.
 */
@Component
@RequiredArgsConstructor
public class StompOutboundInterceptor implements ChannelInterceptor {
    static final long CACHE_MS = 60 * 1000L;
    static final int MAX_CACHE = 50_000;
    private static final String TOPIC_PREFIX = "/topic/chat/";

    private final ActiveUserChecker activeUserChecker;
    private final ChatAccessChecker accessChecker;

    /** STOMP 세션 → 사용자 (CONNECT 때 넣고 DISCONNECT 때 뺀다) */
    private final Map<String, String> sessionUsers = new ConcurrentHashMap<>();
    /** 사용자|채널 → 결과와 만료 시각 */
    private final Map<String, Access> accessCache = new ConcurrentHashMap<>();

    public void register(String sessionId, String userId) {
        if (sessionId != null && userId != null) {
            sessionUsers.put(sessionId, userId);
        }
    }

    public void remove(String sessionId) {
        if (sessionId != null) {
            sessionUsers.remove(sessionId);
        }
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        SimpMessageHeaderAccessor accessor = SimpMessageHeaderAccessor.wrap(message);
        if (accessor.getMessageType() != SimpMessageType.MESSAGE) {
            return message;
        }
        String destination = accessor.getDestination();
        String userId = sessionUsers.get(accessor.getSessionId());
        if (userId == null || !activeUserChecker.isActive(userId)) {
            return null;
        }
        if (destination != null && destination.startsWith(TOPIC_PREFIX)
                && !canAccess(destination.substring(TOPIC_PREFIX.length()), userId)) {
            return null;
        }
        return message;
    }

    private boolean canAccess(String channelId, String userId) {
        long now = System.currentTimeMillis();
        String key = userId + "|" + channelId;
        Access cached = accessCache.get(key);
        if (cached != null && cached.until > now) {
            return cached.allowed;
        }
        boolean allowed = accessChecker.canAccess(channelId, userId);
        if (accessCache.size() > MAX_CACHE) {
            accessCache.values().removeIf((a) -> a.until <= now);
            if (accessCache.size() > MAX_CACHE) {
                accessCache.clear();
            }
        }
        accessCache.put(key, new Access(allowed, now + CACHE_MS));
        return allowed;
    }

    private record Access(boolean allowed, long until) {
    }
}
