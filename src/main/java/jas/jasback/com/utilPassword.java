package jas.jasback.com;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 비밀번호 : 저장은 BCrypt 해시. 확인은 BCrypt 해시와 예전 평문 값을 모두 받는다.
 * 예전 평문 값은 sql/23_user_pwd_bcrypt.sql 로 한꺼번에 바꾼다. 다 바꾼 뒤에는 평문 확인을 지운다.
 * (같은 DB 를 쓰는 예전 서버가 남아 있을 수 있어 로그인할 때 자동으로 바꾸지는 않는다)
 */
public class utilPassword {
    private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder();
    /** 없는 아이디로 로그인할 때 비교할 해시 (어떤 입력과도 맞지 않는 무작위 값). 있는 아이디와 응답 시간을 같게 한다 */
    public static final String DUMMY_HASH = ENCODER.encode(java.util.UUID.randomUUID().toString());

    public static String hash(String raw) {
        return ENCODER.encode(raw);
    }

    public static boolean matches(String raw, String stored) {
        if (raw == null || stored == null || stored.isEmpty()) {
            return false;
        }
        if (isHash(stored)) {
            return ENCODER.matches(raw, stored);
        }
        // 예전 평문 값 : 길이 차이로 시간이 새지 않게 상수 시간 비교
        return MessageDigest.isEqual(raw.getBytes(StandardCharsets.UTF_8), stored.getBytes(StandardCharsets.UTF_8));
    }

    /** BCrypt 해시 모양($2a$ · $2b$ · $2y$, 60자)인지 */
    public static boolean isHash(String stored) {
        return stored != null && stored.length() == 60 && stored.matches("^\\$2[aby]\\$\\d{2}\\$.*");
    }
}
