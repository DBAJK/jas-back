-- ═════════════════════════════════════════════════════════
-- 03. 시큐어코딩 점검 (소스 ZIP 업로드 → 비동기 1차 line rule 점검, 오탐 관리)
--   테이블
--     T_SEC_RULE    : 점검 룰 (한 줄 정규식). 확장자별로 적용, 조치 구분(FIX 즉시 수정 · REVIEW 우선 검토 · INFO 참고)
--     T_SEC_SCAN    : 점검 1회 (프로젝트 · 점검명 · 상태 WAIT/RUNNING/DONE/FAIL · 건수)
--     T_SEC_FINDING : 탐지 1건 (파일 · 줄 번호 · 줄 내용 · 룰 · 오탐 여부)
--     T_SEC_FP      : 오탐 등록 (프로젝트 · 룰 · 파일 경로 · 줄 내용 해시). 다음 점검부터 같은 탐지를 자동으로 오탐 처리한다
--   사전 조건 : 02_chat.sql 의 [7] (시큐어코딩 메뉴)
--   상태 : 미적용 (2026-10-27 작성). 여러 번 실행해도 되도록 IF NOT EXISTS · ON CONFLICT 사용
--   룰 문구의 달러 중괄호는 '$' || '{' 로 이어 쓴다 (DBeaver 등 SQL 도구가 변수 입력창을 띄우지 않도록)
-- ═════════════════════════════════════════════════════════
BEGIN;

CREATE TABLE IF NOT EXISTS T_SEC_RULE (
    RULE_ID     VARCHAR(20)   NOT NULL,
    RULE_NM     VARCHAR(100)  NOT NULL,
    CTGRY_NM    VARCHAR(50)   NOT NULL,
    PATTERN     VARCHAR(1000) NOT NULL,
    FILE_EXTS   VARCHAR(200)  NOT NULL,
    ACTION_SE   VARCHAR(10)   NOT NULL DEFAULT 'REVIEW',
    MASK_YN     CHAR(1)       NOT NULL DEFAULT 'N',
    RULE_DC     VARCHAR(1000),
    GUIDE       VARCHAR(1000),
    SORT_ORD    INTEGER       NOT NULL DEFAULT 0,
    USE_YN      CHAR(1)       NOT NULL DEFAULT 'Y',
    CRT_DT      TIMESTAMP     NOT NULL DEFAULT NOW(),
    MDFCN_DT    TIMESTAMP,
    MDFR_ID     VARCHAR(100),
    CONSTRAINT PK_SEC_RULE PRIMARY KEY (RULE_ID),
    CONSTRAINT CK_SEC_RULE_ACTION CHECK (ACTION_SE IN ('FIX', 'REVIEW', 'INFO'))
);

COMMENT ON TABLE  T_SEC_RULE           IS '시큐어코딩 점검 룰 (한 줄 정규식)';
COMMENT ON COLUMN T_SEC_RULE.CTGRY_NM  IS '보안약점 분류 (SQL 삽입, XSS, 하드코딩된 비밀정보 등)';
COMMENT ON COLUMN T_SEC_RULE.PATTERN   IS 'Java 정규식. 한 줄 단위로 검사';
COMMENT ON COLUMN T_SEC_RULE.FILE_EXTS IS '적용 확장자 (쉼표 구분, 예: java,jsp)';
COMMENT ON COLUMN T_SEC_RULE.ACTION_SE IS '조치 구분 (FIX 즉시 수정, REVIEW 우선 검토, INFO 참고)';
COMMENT ON COLUMN T_SEC_RULE.MASK_YN   IS '탐지 줄 내용 저장 시 값 가리기 (비밀번호 등)';

CREATE SEQUENCE IF NOT EXISTS SEQ_SEC_SCAN;

CREATE TABLE IF NOT EXISTS T_SEC_SCAN (
    SCAN_SN     BIGINT        NOT NULL,
    PROJECT_ID  INTEGER       NOT NULL,
    SCAN_NM     VARCHAR(200)  NOT NULL,
    FILE_NM     VARCHAR(300),
    FILE_EXTS   VARCHAR(200)  NOT NULL,
    STTS_CD     VARCHAR(10)   NOT NULL DEFAULT 'WAIT',
    FILE_CNT    INTEGER       NOT NULL DEFAULT 0,
    FINDING_CNT INTEGER       NOT NULL DEFAULT 0,
    FIX_CNT     INTEGER       NOT NULL DEFAULT 0,
    REVIEW_CNT  INTEGER       NOT NULL DEFAULT 0,
    FP_CNT      INTEGER       NOT NULL DEFAULT 0,
    FAIL_RSN    VARCHAR(1000),
    CRT_DT      TIMESTAMP     NOT NULL DEFAULT NOW(),
    END_DT      TIMESTAMP,
    CREATR_ID   VARCHAR(100),
    CONSTRAINT PK_SEC_SCAN PRIMARY KEY (SCAN_SN),
    CONSTRAINT FK_SEC_SCAN_PROJECT FOREIGN KEY (PROJECT_ID) REFERENCES T_PROJECT (PROJECT_ID),
    CONSTRAINT CK_SEC_SCAN_STTS CHECK (STTS_CD IN ('WAIT', 'RUNNING', 'DONE', 'FAIL'))
);

CREATE INDEX IF NOT EXISTS IX_SEC_SCAN_PROJECT ON T_SEC_SCAN (PROJECT_ID, CRT_DT DESC);

COMMENT ON TABLE  T_SEC_SCAN             IS '시큐어코딩 점검 (소스 ZIP 1건)';
COMMENT ON COLUMN T_SEC_SCAN.FILE_EXTS   IS '점검한 파일 유형 (쉼표 구분)';
COMMENT ON COLUMN T_SEC_SCAN.STTS_CD     IS '상태 (WAIT 대기, RUNNING 진행중, DONE 완료, FAIL 실패)';
COMMENT ON COLUMN T_SEC_SCAN.FILE_CNT    IS '점검한 파일 수';
COMMENT ON COLUMN T_SEC_SCAN.FINDING_CNT IS '탐지 수 (오탐 제외)';
COMMENT ON COLUMN T_SEC_SCAN.FIX_CNT     IS '즉시 수정 탐지 수 (오탐 제외)';
COMMENT ON COLUMN T_SEC_SCAN.REVIEW_CNT  IS '우선 검토 탐지 수 (오탐 제외)';
COMMENT ON COLUMN T_SEC_SCAN.FP_CNT      IS '오탐 처리 수';

CREATE TABLE IF NOT EXISTS T_SEC_FINDING (
    SCAN_SN     BIGINT        NOT NULL,
    FINDING_SN  INTEGER       NOT NULL,
    RULE_ID     VARCHAR(20)   NOT NULL,
    ACTION_SE   VARCHAR(10)   NOT NULL,
    FILE_PATH   VARCHAR(500)  NOT NULL,
    LINE_NO     INTEGER       NOT NULL,
    LINE_CN     VARCHAR(500),
    LINE_HASH   VARCHAR(64)   NOT NULL,
    FP_YN       CHAR(1)       NOT NULL DEFAULT 'N',
    CONSTRAINT PK_SEC_FINDING PRIMARY KEY (SCAN_SN, FINDING_SN),
    CONSTRAINT FK_SEC_FINDING_SCAN FOREIGN KEY (SCAN_SN) REFERENCES T_SEC_SCAN (SCAN_SN) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS IX_SEC_FINDING_RULE ON T_SEC_FINDING (SCAN_SN, RULE_ID);

COMMENT ON TABLE  T_SEC_FINDING           IS '시큐어코딩 탐지';
COMMENT ON COLUMN T_SEC_FINDING.FILE_PATH IS 'ZIP 안 파일 경로';
COMMENT ON COLUMN T_SEC_FINDING.LINE_CN   IS '탐지 줄 내용 (앞뒤 공백 제거, 500자, 비밀값은 가림)';
COMMENT ON COLUMN T_SEC_FINDING.LINE_HASH IS '줄 내용 해시 (SHA-256, 오탐 자동 처리 기준)';
COMMENT ON COLUMN T_SEC_FINDING.FP_YN     IS '오탐 여부';

CREATE TABLE IF NOT EXISTS T_SEC_FP (
    PROJECT_ID  INTEGER       NOT NULL,
    RULE_ID     VARCHAR(20)   NOT NULL,
    FILE_PATH   VARCHAR(500)  NOT NULL,
    LINE_HASH   VARCHAR(64)   NOT NULL,
    LINE_CN     VARCHAR(500),
    FP_RSN      VARCHAR(500),
    CRT_DT      TIMESTAMP     NOT NULL DEFAULT NOW(),
    CREATR_ID   VARCHAR(100),
    CONSTRAINT PK_SEC_FP PRIMARY KEY (PROJECT_ID, RULE_ID, FILE_PATH, LINE_HASH),
    CONSTRAINT FK_SEC_FP_PROJECT FOREIGN KEY (PROJECT_ID) REFERENCES T_PROJECT (PROJECT_ID)
);

COMMENT ON TABLE  T_SEC_FP        IS '시큐어코딩 오탐 등록 (같은 룰 · 파일 · 줄 내용은 다음 점검부터 자동 오탐 처리)';
COMMENT ON COLUMN T_SEC_FP.FP_RSN IS '오탐 사유';

-- ───── 기본 룰 (행안부 SW 보안약점 항목 중 한 줄 정규식으로 1차 판단할 수 있는 것) ─────
INSERT INTO T_SEC_RULE (RULE_ID, RULE_NM, CTGRY_NM, PATTERN, FILE_EXTS, ACTION_SE, MASK_YN, RULE_DC, GUIDE, SORT_ORD) VALUES
    ('SQL-001', 'SQL 문자열 연결 실행', 'SQL 삽입',
     '(executeQuery|executeUpdate|execute|prepareStatement|createQuery|createNativeQuery|addBatch)\s*\(\s*"[^"]*"\s*\+',
     'java,jsp', 'FIX', 'N', '쿼리 문자열에 값을 + 로 이어 붙여 실행한다', 'PreparedStatement 의 ? 바인딩 또는 MyBatis #{} 를 쓴다', 1),
    ('SQL-002', 'MyBatis $' || '{} 치환', 'SQL 삽입',
     '\$\{[^}]+\}', 'xml', 'REVIEW', 'N', 'MyBatis 매퍼에서 $' || '{} 는 값을 그대로 SQL 에 넣는다', '#{} 로 바꾸거나 허용 값 목록으로 검증한 뒤 쓴다 (정렬 컬럼 등)', 2),
    ('XSS-001', 'JSP 요청값 그대로 출력', '크로스사이트 스크립트',
     '<%=\s*request\.getParameter', 'jsp', 'FIX', 'N', '요청 파라미터를 이스케이프 없이 출력한다', 'JSTL <c:out> 또는 fn:escapeXml 로 출력한다', 3),
    ('XSS-002', 'EL 요청값 출력', '크로스사이트 스크립트',
     '\$\{\s*param\.', 'jsp', 'REVIEW', 'N', 'EL 로 요청 파라미터를 출력한다', '<c:out value="$' || '{param.x}"/> 처럼 이스케이프해서 출력한다', 4),
    ('PATH-001', '요청값으로 파일 경로 생성', '경로 조작',
     'new\s+File\s*\([^)]*getParameter', 'java,jsp', 'FIX', 'N', '요청 파라미터로 파일 경로를 만든다', '파일명만 받고 허용 디렉터리 · 확장자를 검증한다 (../ 차단)', 5),
    ('CMD-001', '운영체제 명령 실행', '운영체제 명령어 삽입',
     '(Runtime\.getRuntime\(\)\.exec|new\s+ProcessBuilder)\s*\(', 'java,jsp', 'REVIEW', 'N', '외부 프로세스를 실행한다', '입력값을 명령에 넣지 않거나 허용 목록으로 검증한다', 6),
    ('REDIR-001', '요청값으로 리다이렉트', '신뢰되지 않는 URL 주소로 자동접속 연결',
     'sendRedirect\s*\(\s*request\.getParameter', 'java,jsp', 'FIX', 'N', '요청 파라미터 주소로 그대로 이동한다', '허용 도메인 · 경로 목록으로 검증한다', 7),
    ('SECRET-001', '하드코딩된 비밀정보', '하드코딩된 중요정보',
     '(?i)(password|passwd|pwd|secret|api[_-]?key|access[_-]?key|token)\s*[:=]\s*["'']?[^\s"''$#{}]{4,}',
     'java,properties,yml,yaml,xml', 'FIX', 'Y', '비밀번호 · 키 값을 소스나 설정에 그대로 적었다', '환경 변수 · 비밀 저장소로 옮기고 $' || '{ENV} 로 참조한다', 8),
    ('CRYPTO-001', '취약한 암호 · 해시 알고리즘', '취약한 암호화 알고리즘 사용',
     '(?i)(MessageDigest\.getInstance|Cipher\.getInstance)\s*\(\s*"(MD5|SHA-?1|DES|DESede|RC4|AES/ECB)',
     'java', 'FIX', 'N', 'MD5 · SHA-1 · DES · ECB 모드 등 취약한 알고리즘을 쓴다', 'SHA-256 이상, AES/GCM 등 안전한 알고리즘을 쓴다', 9),
    ('RAND-001', '예측 가능한 난수', '적절하지 않은 난수 값 사용',
     '(new\s+Random\s*\(|Math\.random\s*\()', 'java,jsp', 'REVIEW', 'N', '보안 용도에 java.util.Random 을 쓴다', '토큰 · 비밀번호 등에는 SecureRandom 을 쓴다', 10),
    ('XXE-001', 'XML 외부 개체 처리', 'XML 외부개체 참조',
     '(DocumentBuilderFactory|SAXParserFactory|XMLInputFactory)\.newInstance\s*\(', 'java', 'REVIEW', 'N', 'XML 파서 생성 (외부 개체 차단 설정 확인 필요)', 'disallow-doctype-decl 등 외부 개체 차단 기능을 켠다', 11),
    ('COOKIE-001', '쿠키 보안 속성', '보안속성 미포함 쿠키',
     'new\s+Cookie\s*\(', 'java,jsp', 'REVIEW', 'N', '쿠키 생성 (Secure · HttpOnly 설정 확인 필요)', 'setSecure(true) · setHttpOnly(true) 를 설정한다', 12),
    ('CORS-001', 'CORS 전체 허용', '부적절한 CORS 설정',
     '(?i)(allowedOrigins|allowed-origins|Access-Control-Allow-Origin)\W+\*', 'java,properties,yml,yaml,xml', 'REVIEW', 'N', '모든 출처의 요청을 허용한다', '허용할 출처를 명시한다', 13),
    ('ERR-001', '오류 스택 출력', '오류 메시지 정보노출',
     '\.printStackTrace\s*\(', 'java,jsp', 'REVIEW', 'N', '예외 스택을 그대로 출력한다', '로거로 남기고 사용자에게는 일반 메시지만 보여 준다', 14),
    ('DEBUG-001', '표준 출력 디버그 코드', '제거되지 않고 남은 디버그 코드',
     'System\.(out|err)\.print', 'java,jsp', 'INFO', 'N', 'System.out / err 로 출력한다', '로거로 바꾸거나 지운다', 15),
    ('DEBUG-002', '디버그 모드 활성화', '제거되지 않고 남은 디버그 코드',
     '(?i)^\s*(debug|spring\.devtools\.restart\.enabled)\s*[:=]\s*true', 'properties,yml,yaml', 'INFO', 'N', '운영 설정에 디버그가 켜져 있을 수 있다', '운영 프로파일에서는 끈다', 16)
ON CONFLICT (RULE_ID) DO NOTHING;

COMMIT;
