package jas.jasback.config;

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
 * - SUBSCRIBE: /topic/ntf/{userId} (알림) 는 본인만 구독
 */
@Component
@RequiredArgsConstructor
public class StompAuthInterceptor implements ChannelInterceptor {
    private static final String TOPIC_PREFIX = "/topic/chat/";
    private static final String NTF_PREFIX = "/topic/ntf/";

    private final JwtUtil jwtUtil;
    private final ChatAccessChecker accessChecker;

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
            Principal principal = () -> userId;
            accessor.setUser(principal);

        } else if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            Principal user = accessor.getUser();
            if (user == null) {
                throw new MessagingException("UNAUTHORIZED");
            }

            String destination = accessor.getDestination();
            if (destination != null
                    && destination.startsWith(TOPIC_PREFIX)
                    && !accessChecker.canAccess(destination.substring(TOPIC_PREFIX.length()), user.getName())) {
                throw new MessagingException("FORBIDDEN");
            }
            if (destination != null
                    && destination.startsWith(NTF_PREFIX)
                    && !destination.substring(NTF_PREFIX.length()).equals(user.getName())) {
                throw new MessagingException("FORBIDDEN");
            }
        }

        return message;
    }
}
