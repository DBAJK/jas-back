package jas.jasback.config;

import jas.jasback.com.security.ActiveUserChecker;
import jas.jasback.com.security.jwt.JwtUtil;
import jas.jasback.domain.chat.service.ChatAccessChecker;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

import java.security.Principal;

/**
 * STOMP 인증
 * - CONNECT: Authorization 헤더의 JWT 검증 후 사용자 지정
 * - SUBSCRIBE: /topic/chat/{channelId} 는 REST 와 같은 기준으로 접근할 수 있는 채널만 구독
 *   (속하지 않은 프로젝트의 채널, 다른 사용자의 표준봇 DM, 관리자가 아닌 사용자의 승인 채널 차단)
 * - SUBSCRIBE: /topic/ntf/{userId} (알림) 는 본인만 구독. 그 밖의 목적지는 거부
 * - SEND: 거부 (메시지는 REST 로 받는다)
 * - 구독 뒤 권한이 바뀌는 경우는 StompOutboundInterceptor 가 내보낼 때 다시 본다
 */
@Component
@RequiredArgsConstructor
public class StompAuthInterceptor implements ChannelInterceptor {
    private static final String TOPIC_PREFIX = "/topic/chat/";
    private static final String NTF_PREFIX = "/topic/ntf/";

    private final JwtUtil jwtUtil;
    private final ActiveUserChecker activeUserChecker;
    private final ChatAccessChecker accessChecker;
    private final StompOutboundInterceptor outbound;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            return message;
        }

        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            String bearerToken = accessor.getFirstNativeHeader("Authorization");
            if (bearerToken == null || !bearerToken.startsWith("Bearer ")) {
                throw new MessagingException("UNAUTHORIZED");
            }

            String token = bearerToken.substring(7);
            if (!jwtUtil.validateToken(token)) {
                throw new MessagingException("UNAUTHORIZED");
            }

            String userId = jwtUtil.getUserIdFromToken(token);
            if (!activeUserChecker.isActive(userId)) {
                throw new MessagingException("UNAUTHORIZED");
            }
            Principal principal = () -> userId;
            accessor.setUser(principal);
            outbound.register(accessor.getSessionId(), userId);

        } else if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            Principal user = accessor.getUser();
            if (user == null) {
                throw new MessagingException("UNAUTHORIZED");
            }

            // 허용 목록 (보안 점검 L6) : 채팅 채널 · 내 알림만. 그 밖의 목적지는 거부
            String destination = accessor.getDestination();
            if (destination == null) {
                throw new MessagingException("FORBIDDEN");
            }
            if (destination.startsWith(TOPIC_PREFIX)) {
                if (!accessChecker.canAccess(destination.substring(TOPIC_PREFIX.length()), user.getName())) {
                    throw new MessagingException("FORBIDDEN");
                }
            } else if (destination.startsWith(NTF_PREFIX)) {
                if (!destination.substring(NTF_PREFIX.length()).equals(user.getName())) {
                    throw new MessagingException("FORBIDDEN");
                }
            } else {
                throw new MessagingException("FORBIDDEN");
            }

        } else if (StompCommand.SEND.equals(accessor.getCommand())) {
            // 메시지는 REST 로만 보낸다. SEND 를 받으면 /topic/** 으로 보낸 글이 브로커를 거쳐 다른 구독자에게 그대로 퍼지므로 막는다
            throw new MessagingException("FORBIDDEN");

        } else if (StompCommand.DISCONNECT.equals(accessor.getCommand())) {
            outbound.remove(accessor.getSessionId());
        }

        return message;
    }
}
