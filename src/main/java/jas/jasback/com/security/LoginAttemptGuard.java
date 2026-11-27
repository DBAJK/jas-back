package jas.jasback.com.security;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 로그인 실패 제한 (보안 점검 M4) : 서버 메모리에만 두므로 서버를 다시 띄우면 초기화된다 (서버 한 대 기준).
 *  - 아이디 + 접속 IP 별 : 10분 안에 5번 틀리면 10분 동안 그 조합의 로그인을 막는다
 *  - 접속 IP 별 : 10분 안에 30번 틀리면 10분 동안 그 IP 의 로그인을 막는다 (여러 아이디를 번갈아 대입하는 경우)
 * 아이디만으로 막지 않는 것은 남이 일부러 틀려서 그 사람 계정을 잠그지 못하게 하려는 것.
 */
@Component
public class LoginAttemptGuard {
    static final int MAX_PER_USER = 5;
    static final int MAX_PER_IP = 30;
    static final long WINDOW_MS = 10 * 60 * 1000L;
    // 기억하는 키 수 상한 (보안 점검 N2) : 서로 다른 아이디를 계속 틀려 메모리를 채우지 못하게
    static final int MAX_KEYS = 50_000;

    private final Map<String, Counter> counters = new ConcurrentHashMap<>();

    /** 막혀 있으면 예외 */
    public void check(String userId, String ip) {
        long now = System.currentTimeMillis();
        if (blocked(userKey(userId, ip), MAX_PER_USER, now) || blocked(ipKey(ip), MAX_PER_IP, now)) {
            throw new IllegalStateException("로그인에 여러 번 실패해 잠시 로그인할 수 없습니다. 10분 뒤에 다시 시도해 주세요.");
        }
    }

    public void fail(String userId, String ip) {
        long now = System.currentTimeMillis();
        add(userKey(userId, ip), now);
        add(ipKey(ip), now);
        if (counters.size() > MAX_KEYS) {
            counters.values().removeIf((c) -> now - c.start > WINDOW_MS);
            // 10분 안의 기록만으로도 넘치면 아이디별 기록을 비운다. IP 별 기록(I|)은 남겨 대입 공격은 계속 막는다
            if (counters.size() > MAX_KEYS) {
                counters.keySet().removeIf((k) -> k.startsWith("U|"));
            }
        }
    }

    public void success(String userId, String ip) {
        counters.remove(userKey(userId, ip));
    }

    private boolean blocked(String key, int max, long now) {
        Counter c = counters.get(key);
        if (c == null) return false;
        if (now - c.start > WINDOW_MS) {
            counters.remove(key, c);
            return false;
        }
        return c.count >= max;
    }

    private void add(String key, long now) {
        counters.compute(key, (k, c) -> (c == null || now - c.start > WINDOW_MS) ? new Counter(now, 1) : new Counter(c.start, c.count + 1));
    }

    private static String userKey(String userId, String ip) {
        return "U|" + String.valueOf(userId).trim().toLowerCase() + "|" + ip;
    }

    private static String ipKey(String ip) {
        return "I|" + ip;
    }

    private record Counter(long start, int count) {
    }
}
