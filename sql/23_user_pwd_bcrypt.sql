-- ═════════════════════════════════════════════════════════
-- 23. 비밀번호 평문 → BCrypt 해시 (보안 점검 H5)
--   서버(utilPassword)는 BCrypt 해시와 예전 평문 값을 모두 받는다. 새 가입 · 비밀번호 변경은 해시로 저장한다
--   이 스크립트는 아직 평문인 T_USER.USER_PWD 를 한꺼번에 해시로 바꾼다 (pgcrypto 의 crypt(bf) = $2a$, Spring BCrypt 와 호환)
--   ※ 바꾸면 예전 코드(평문 비교)로 띄운 서버에서는 로그인할 수 없다. 팀 서버가 모두 새 코드로 바뀐 뒤 실행한다
--   ※ 되돌릴 수 없다 (해시에서 평문을 다시 만들 수 없음). 실행 전에 T_USER 를 백업해 두면 안전하다
--   상태 : 미적용 (2026-11-27 작성). 여러 번 실행해도 된다 (이미 해시인 값은 건너뛴다)
-- ═════════════════════════════════════════════════════════
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 바꾸기 전 확인 : 평문 / 해시 개수
SELECT COUNT(*) FILTER (WHERE USER_PWD !~ '^\$2[aby]\$\d{2}\$' OR LENGTH(USER_PWD) <> 60) AS PLAIN_CNT
     , COUNT(*) FILTER (WHERE USER_PWD ~ '^\$2[aby]\$\d{2}\$' AND LENGTH(USER_PWD) = 60) AS HASH_CNT
FROM T_USER;

-- 백업 (필요하면)
-- CREATE TABLE T_USER_PWD_BAK_20261127 AS SELECT USER_ID, USER_PWD FROM T_USER;

BEGIN;

UPDATE T_USER
SET USER_PWD = crypt(USER_PWD, gen_salt('bf', 10))
WHERE USER_PWD IS NOT NULL
  AND USER_PWD <> ''
  AND NOT (USER_PWD ~ '^\$2[aby]\$\d{2}\$' AND LENGTH(USER_PWD) = 60);

COMMIT;

-- 확인 : PLAIN_CNT 가 0 이어야 한다
SELECT COUNT(*) FILTER (WHERE USER_PWD !~ '^\$2[aby]\$\d{2}\$' OR LENGTH(USER_PWD) <> 60) AS PLAIN_CNT
     , COUNT(*) FILTER (WHERE USER_PWD ~ '^\$2[aby]\$\d{2}\$' AND LENGTH(USER_PWD) = 60) AS HASH_CNT
FROM T_USER;

-- 백업 테이블을 만들었다면 확인 후 지운다 (평문이 남아 있다)
-- DROP TABLE T_USER_PWD_BAK_20261127;
