package jas.jasback.com.security;

import jas.jasback.com.BaseMap;
import jas.jasback.domain.user.dao.UserDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 토큰을 받은 뒤 권한이 회수된 사용자를 막는다 (보안 점검 M4).
 * JWT 는 서명만 보면 만료 때까지 유효하므로, 요청마다 그 사용자가 아직 있고 시스템 권한(AUTH_ID)이 있는지 본다.
 * 같은 사용자를 요청마다 조회하지 않도록 결과를 1분 동안 기억한다 : 권한을 해제하면 늦어도 1분 안에 막힌다.
 */
@Component
@RequiredArgsConstructor
public class ActiveUserChecker {
    static final long CACHE_MS = 60 * 1000L;

    private final UserDao userDao;
    private final Map<String, Long> activeUntil = new ConcurrentHashMap<>();

    public boolean isActive(String userId) {
        if (userId == null || userId.isBlank()) {
            return false;
        }
        long now = System.currentTimeMillis();
        Long until = activeUntil.get(userId);
        if (until != null && until > now) {
            return true;
        }
        boolean active = userDao.countActiveUser(new BaseMap().set("userId", userId)) > 0;
        if (active) {
            activeUntil.put(userId, now + CACHE_MS);
        } else {
            activeUntil.remove(userId);
        }
        return active;
    }
}
