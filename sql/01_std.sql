-- ═════════════════════════════════════════════════════════
-- 01. 표준사전 관리 메뉴 (표준단어 관리 · 표준용어 관리 · 표준사전 가져오기)
--   표준사전(단어 · 용어 · 도메인 · 동의어)과 가져오기 이력 로컬 스크립트를 실행 순서대로 합친 파일 (2026-10-27)
--   신청 · 승인 · 표준관리자 · AI 추천 테이블은 채팅 메뉴(02_chat.sql)에 있다.
--   각 구역 머리에 원본 파일명과 공유 DB 적용 상태를 적었다. 원본은 sql/_archive 에 있다.
--
--   사전 조건 : 시스템관리 스크립트 (git 의 menu_*.sql · menu_auth_ddl.sql : T_MENU · T_MENU_AUTH), T_PROJECT (프로젝트 관리 메뉴)
--   넣지 않은 로컬 파일 (sql/_archive 에 보관)
--     menu_fix_code_detail.sql   : 메뉴 3depth 허용(menu_lvl3_ddl.sql)으로 필요 없어진 정정
--     project_all_20261022.sql   : project_std_ddl · std_import_ddl · chat_project_channel 을 합친 중복본
--   공통 표준은 T_STD_* 에 출처(SRC_SE)로 구분해 함께 둔다 (2026-11-10 결정, [14] 공통 표준 분리는 적용하지 않음)
--     주의 : sql/load_std_dic.py 는 [14] 기준(T_CMN_STD_*)으로 바뀌어 있어 새 공통 표준을 넣기 전에 T_STD_* 기준으로 되돌려야 한다
--
--   지금 공유 DB 에 실행할 것 : [3] → [6] → [7] → [8] → [9] → [10] → [11] → [12] → [13]  ([14] 는 실행하지 않는다)
--     [9] 는 백엔드가 PROJECT_ID 를 넣고 거르도록 바뀐 뒤 실행 (지금 코드는 바뀌어 있음),
--     02_chat.sql 의 [6] 과 같은 시점에 실행한다 (프로젝트 키 2단계)
--     [12] 확정 영역(T_JS_STD_*)은 테이블만 만든다. 승인 로직을 이 테이블로 바꾸기 전까지는 비어 있다
-- ═════════════════════════════════════════════════════════

-- ═════════════════════════════════════════════════════════
-- [1] 표준사전 테이블 · 샘플 데이터 (단어 · 도메인 · 용어 · 동의어)
--   원본 : chat_ddl.sql 의 '2. 표준사전' · '5. 초기 데이터' 중 표준사전
--   상태 : 적용됨 (2026-10-27 공유 DB 확인)
-- ═════════════════════════════════════════════════════════
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- ─────────────────────────────────────────────────────────
-- 2. 표준사전 (단어 · 용어 · 도메인 · 동의어)
-- ─────────────────────────────────────────────────────────

-- 표준단어 : jas-mcp 초안 테이블과 동일. 이미 있으면 컬럼만 추가한다.
CREATE TABLE IF NOT EXISTS t_std_word (
    word_id      varchar(20)  PRIMARY KEY,
    word_nm      varchar(100) NOT NULL,
    eng_nm       varchar(200) NOT NULL,
    eng_abbr_nm  varchar(50)  NOT NULL,
    word_dc      varchar(1000),
    use_yn       char(1)      NOT NULL DEFAULT 'Y',
    crt_dt       timestamp    NOT NULL DEFAULT now(),
    creatr_id    varchar(50),
    mdfcn_dt     timestamp,
    mdfr_id      varchar(50)
);
ALTER TABLE t_std_word ADD COLUMN IF NOT EXISTS word_se      varchar(20) DEFAULT '명사';   -- 형태 (명사 / 접미사)
ALTER TABLE t_std_word ADD COLUMN IF NOT EXISTS stts_cd      varchar(20) DEFAULT 'USE';    -- USE 사용 / DEPRECATED 폐기예정
ALTER TABLE t_std_word ADD COLUMN IF NOT EXISTS rplc_word_id varchar(20);                  -- 대체 단어
ALTER TABLE t_std_word ADD COLUMN IF NOT EXISTS rplc_dt      date;                         -- 대체(통합) 일자
CREATE UNIQUE INDEX IF NOT EXISTS ux_std_word_abbr ON t_std_word (upper(eng_abbr_nm));
CREATE INDEX IF NOT EXISTS ix_std_word_nm_trgm ON t_std_word USING gin (word_nm gin_trgm_ops);

-- 도메인
CREATE TABLE IF NOT EXISTS t_std_domain (
    dmn_id     varchar(20)  PRIMARY KEY,
    dmn_nm     varchar(100) NOT NULL,            -- 일시
    dmn_abbr   varchar(50)  NOT NULL,            -- DTTM
    data_type  varchar(50),                      -- TIMESTAMP, VARCHAR(100) ...
    dmn_dc     varchar(1000),
    use_yn     char(1)      NOT NULL DEFAULT 'Y',
    crt_dt     timestamp    NOT NULL DEFAULT now(),
    creatr_id  varchar(50),
    mdfcn_dt   timestamp,
    mdfr_id    varchar(50)
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_std_domain_abbr ON t_std_domain (upper(dmn_abbr));

-- 표준용어
CREATE TABLE IF NOT EXISTS t_std_term (
    term_id      varchar(20)  PRIMARY KEY,
    term_nm      varchar(200) NOT NULL,          -- 고객등록일시
    eng_abbr_nm  varchar(100) NOT NULL,          -- CUST_REG_DTTM
    dmn_id       varchar(20),
    term_dc      varchar(1000),
    stts_cd      varchar(20)  NOT NULL DEFAULT 'USE',
    use_yn       char(1)      NOT NULL DEFAULT 'Y',
    crt_dt       timestamp    NOT NULL DEFAULT now(),
    creatr_id    varchar(50),
    mdfcn_dt     timestamp,
    mdfr_id      varchar(50)
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_std_term_abbr ON t_std_term (upper(eng_abbr_nm));
CREATE INDEX IF NOT EXISTS ix_std_term_nm_trgm ON t_std_term USING gin (term_nm gin_trgm_ops);
CREATE INDEX IF NOT EXISTS ix_std_term_abbr_trgm ON t_std_term USING gin (eng_abbr_nm gin_trgm_ops);

-- 동의어 (유사어)
CREATE TABLE IF NOT EXISTS t_std_synonym (
    syn_id     bigserial    PRIMARY KEY,
    std_se     varchar(10)  NOT NULL,            -- WORD / TERM
    std_id     varchar(20)  NOT NULL,            -- 표준 단어·용어 ID
    syn_nm     varchar(200) NOT NULL,            -- 동의어명 (생성일시)
    syn_abbr   varchar(100),                     -- 동의어 약어 (CRE_DTTM)
    use_yn     char(1)      NOT NULL DEFAULT 'Y',
    crt_dt     timestamp    NOT NULL DEFAULT now(),
    creatr_id  varchar(50)
);

-- 도메인
INSERT INTO t_std_domain (dmn_id, dmn_nm, dmn_abbr, data_type, dmn_dc) VALUES
    ('D0001', '일시',   'DTTM', 'TIMESTAMP',     '날짜와 시각'),
    ('D0002', '일자',   'DT',   'VARCHAR(8)',    'YYYYMMDD 형식 날짜'),
    ('D0003', '명칭',   'NM',   'VARCHAR(100)',  '이름 · 명칭'),
    ('D0004', '코드',   'CD',   'VARCHAR(10)',   '코드값'),
    ('D0005', '금액',   'AMT',  'NUMERIC(15)',   '원 단위 금액'),
    ('D0006', '여부',   'YN',   'CHAR(1)',       'Y / N'),
    ('D0007', '번호',   'NO',   'VARCHAR(20)',   '식별 번호'),
    ('D0008', '식별자', 'ID',   'VARCHAR(50)',   '시스템 식별자'),
    ('D0009', '내용',   'CN',   'TEXT',          '긴 텍스트'),
    ('D0010', '수',     'CNT',  'INTEGER',       '건수 · 개수')
ON CONFLICT DO NOTHING;

-- 표준단어 (샘플) : jas-mcp 샘플(W0001~W0005)에 이어서 추가
INSERT INTO t_std_word (word_id, word_nm, eng_nm, eng_abbr_nm, word_dc, word_se) VALUES
    ('W0101', '등록',   'Registration',   'REG',  '등록',          '명사'),
    ('W0102', '생성',   'Creation',       'CRE',  '생성',          '명사'),
    ('W0103', '일시',   'Date Time',      'DTTM', '날짜와 시각',   '명사'),
    ('W0104', '금액',   'Amount',         'AMT',  '금액',          '명사'),
    ('W0105', '여부',   'Yes or No',      'YN',   '여부',          '접미사'),
    ('W0106', '코드',   'Code',           'CD',   '코드',          '명사'),
    ('W0107', '회원',   'Member',         'MBR',  '회원',          '명사'),
    ('W0108', '등급',   'Grade',          'GRD',  '등급',          '명사'),
    ('W0109', '구분',   'Type',           'TP',   '구분',          '명사'),
    ('W0110', '식별자', 'Identifier',     'ID',   '식별자',        '명사'),
    ('W0111', '총',     'Total',          'TOT',  '총',            '접두사'),
    ('W0112', '탈퇴',   'Withdrawal',     'WDRW', '탈퇴',          '명사'),
    ('W0113', '회원등급', 'Member Grade', 'MBR_GRD', '회원 등급',  '명사')
ON CONFLICT DO NOTHING;

-- 폐기예정 단어 → 대체 단어 안내 예시 (고객등급 → 회원등급)
INSERT INTO t_std_word (word_id, word_nm, eng_nm, eng_abbr_nm, word_dc, word_se, stts_cd, rplc_word_id, rplc_dt) VALUES
    ('W0114', '고객등급', 'Customer Grade', 'CUST_GRD', '회원등급으로 통합', '명사', 'DEPRECATED', 'W0113', DATE '2026-08-14')
ON CONFLICT DO NOTHING;

-- 표준용어 (샘플)
INSERT INTO t_std_term (term_id, term_nm, eng_abbr_nm, dmn_id, term_dc) VALUES
    ('T0001', '고객명',     'CUST_NM',      'D0003', '고객+명'),
    ('T0002', '고객번호',   'CUST_NO',      'D0007', '고객+번호'),
    ('T0003', '고객식별자', 'CUST_ID',      'D0008', '고객+식별자'),
    ('T0004', '생성일시',   'CRE_DTTM',     'D0001', '생성+일시'),
    ('T0005', '주문일자',   'ORD_DT',       'D0002', '주문+일자'),
    ('T0006', '주문총금액', 'ORD_TOT_AMT',  'D0005', '주문+총+금액')
ON CONFLICT DO NOTHING;


-- ═════════════════════════════════════════════════════════
-- [2] 표준사전 컬럼 보완 (출처 구분 · 원천 사전 항목)
--   원본 : std_dic_ddl.sql
--   상태 : 적용됨 (2026-10-27 공유 DB 확인)
-- ═════════════════════════════════════════════════════════
-- 표준사전(단어 · 도메인 · 용어) 컬럼 보완
--   기준 : HOWS_D403_001_데이터표준사전.xlsx (기후부 / 환경공단 / 행정안전부 / 2차 표준)
--   chat_ddl.sql 적용 이후 상태 기준. 여러 번 실행해도 되도록 IF (NOT) EXISTS 사용
--
--   1. 출처 구분(SRC_SE) 추가 : 기존 행은 모두 'JAS'(자체 표준)
--        JAS   : 자체 표준 (채팅 신청 · 승인으로 등록)
--        MCEE  : 기후부 표준        (1순위)
--        KECO  : 한국환경공단 표준   (2순위)
--        MOIS  : 행정안전부 공통표준 (3순위)
--        HWIS2 : 2차 사업 표준       (4순위)
--   2. 유니크 키 변경
--        원천 사전은 같은 출처 안에서도 약어가 중복된다 (예: 2차 단어 NM 5건, 환경공단 단어 ZIP 4건)
--        → 원천 행은 (SRC_SE, SRC_NO : 원천 시트 번호) 로 식별하고,
--          약어 유니크는 자체 표준(SRC_SE = 'JAS') 에만 건다 (채팅봇 약어 조회 동작 유지)
--   3. 엑셀 항목 중 없던 컬럼 추가, 단어 설명 길이 확장 (2차 단어 설명 최대 1,164자)
--   4. 용어의 구성 단어(고객+명)를 TERM_DC 에서 CMPS_WORD_NM 으로 분리 (TERM_DC 는 설명 용도)
BEGIN;

-- ═══════════════ 1. 표준단어 ═══════════════
ALTER TABLE T_STD_WORD
    ADD COLUMN IF NOT EXISTS SRC_SE         VARCHAR(10)  NOT NULL DEFAULT 'JAS',
    ADD COLUMN IF NOT EXISTS SRC_NO         INTEGER,
    ADD COLUMN IF NOT EXISTS FRM_WORD_YN    CHAR(1)      NOT NULL DEFAULT 'N',
    ADD COLUMN IF NOT EXISTS DMN_CL_NM      VARCHAR(100),
    ADD COLUMN IF NOT EXISTS PRHB_WORD_LIST VARCHAR(500),
    ADD COLUMN IF NOT EXISTS CMN_STD_YN     CHAR(1)      NOT NULL DEFAULT 'N',
    ADD COLUMN IF NOT EXISTS ENACT_ORDR     VARCHAR(50),
    ADD COLUMN IF NOT EXISTS RVSN_SE_NM     VARCHAR(20),
    ADD COLUMN IF NOT EXISTS RVSN_ARTCL     VARCHAR(100),
    ADD COLUMN IF NOT EXISTS RVSN_RSN       VARCHAR(500);

ALTER TABLE T_STD_WORD ALTER COLUMN WORD_DC TYPE VARCHAR(4000);

-- 접미사 · 접두사 단어(YN, 총 ...)는 형식단어로 본다
UPDATE T_STD_WORD SET FRM_WORD_YN = 'Y' WHERE SRC_SE = 'JAS' AND WORD_SE IN ('접미사', '접두사');

COMMENT ON COLUMN T_STD_WORD.SRC_SE         IS '출처 구분 (JAS 자체, MCEE 기후부, KECO 환경공단, MOIS 행정안전부, HWIS2 2차)';
COMMENT ON COLUMN T_STD_WORD.SRC_NO         IS '원천 사전 시트 번호 (자체 표준은 NULL)';
COMMENT ON COLUMN T_STD_WORD.WORD_DC        IS '표준단어 설명';
COMMENT ON COLUMN T_STD_WORD.FRM_WORD_YN    IS '형식단어(분류어) 여부';
COMMENT ON COLUMN T_STD_WORD.DMN_CL_NM      IS '표준도메인 분류명';
COMMENT ON COLUMN T_STD_WORD.PRHB_WORD_LIST IS '금칙어 목록';
COMMENT ON COLUMN T_STD_WORD.CMN_STD_YN     IS '범정부(공통) 표준 여부';
COMMENT ON COLUMN T_STD_WORD.ENACT_ORDR     IS '제정 차수 (예: 8차(2025-11))';
COMMENT ON COLUMN T_STD_WORD.RVSN_SE_NM     IS '개정 구분 (폐기 / 변경)';
COMMENT ON COLUMN T_STD_WORD.RVSN_ARTCL     IS '개정 항목';
COMMENT ON COLUMN T_STD_WORD.RVSN_RSN       IS '개정 사유';

DROP INDEX IF EXISTS UX_STD_WORD_ABBR;
CREATE UNIQUE INDEX IF NOT EXISTS UX_STD_WORD_JAS_ABBR ON T_STD_WORD (UPPER(ENG_ABBR_NM)) WHERE SRC_SE = 'JAS';
CREATE UNIQUE INDEX IF NOT EXISTS UX_STD_WORD_SRC_NO   ON T_STD_WORD (SRC_SE, SRC_NO) WHERE SRC_NO IS NOT NULL;
CREATE INDEX IF NOT EXISTS IX_STD_WORD_ABBR ON T_STD_WORD (UPPER(ENG_ABBR_NM));


-- ═══════════════ 2. 표준도메인 ═══════════════
--   DATA_TYPE 은 기존 코드 호환을 위해 표시형 전체 타입(VARCHAR(100), NUMERIC(15,2))을 유지하고
--   길이 · 소수점은 DATA_LEN · DATA_SCALE 로 분리해 둔다
ALTER TABLE T_STD_DOMAIN
    ADD COLUMN IF NOT EXISTS SRC_SE          VARCHAR(10)  NOT NULL DEFAULT 'JAS',
    ADD COLUMN IF NOT EXISTS SRC_NO          INTEGER,
    ADD COLUMN IF NOT EXISTS DMN_ENG_NM      VARCHAR(200),
    ADD COLUMN IF NOT EXISTS DMN_GROUP_NM    VARCHAR(50),
    ADD COLUMN IF NOT EXISTS DMN_CL_NM       VARCHAR(100),
    ADD COLUMN IF NOT EXISTS DMN_TYPE_NM     VARCHAR(20),
    ADD COLUMN IF NOT EXISTS DATA_LEN        INTEGER,
    ADD COLUMN IF NOT EXISTS DATA_SCALE      INTEGER,
    ADD COLUMN IF NOT EXISTS CD_TYPE_NM      VARCHAR(50),
    ADD COLUMN IF NOT EXISTS CD_DTL_TYPE_NM  VARCHAR(50),
    ADD COLUMN IF NOT EXISTS INDIV_CD_TBL_NM VARCHAR(100),
    ADD COLUMN IF NOT EXISTS PRVC_YN         CHAR(1)      NOT NULL DEFAULT 'N',
    ADD COLUMN IF NOT EXISTS ENCPT_YN        CHAR(1)      NOT NULL DEFAULT 'N',
    ADD COLUMN IF NOT EXISTS STRG_FRMT       VARCHAR(100),
    ADD COLUMN IF NOT EXISTS EXPRS_FRMT      VARCHAR(200),
    ADD COLUMN IF NOT EXISTS UNIT_NM         VARCHAR(50),
    ADD COLUMN IF NOT EXISTS ALWNC_VL        VARCHAR(500),
    ADD COLUMN IF NOT EXISTS UPPER_DMN_NM    VARCHAR(100),
    ADD COLUMN IF NOT EXISTS ENACT_ORDR      VARCHAR(50),
    ADD COLUMN IF NOT EXISTS CMN_STD_DMN_NM  VARCHAR(100),
    ADD COLUMN IF NOT EXISTS RVSN_SE_NM      VARCHAR(20),
    ADD COLUMN IF NOT EXISTS RVSN_ARTCL      VARCHAR(100),
    ADD COLUMN IF NOT EXISTS RVSN_RSN        VARCHAR(500);

-- 기존 DATA_TYPE 에서 길이 · 소수점 분리
UPDATE T_STD_DOMAIN
SET
    DATA_LEN = (REGEXP_MATCH(DATA_TYPE, '\((\d+)'))[1]::INTEGER
    , DATA_SCALE = (REGEXP_MATCH(DATA_TYPE, '\(\d+\s*,\s*(\d+)\)'))[1]::INTEGER
WHERE
    DATA_LEN IS NULL
    AND DATA_TYPE ~ '\(\d+';

COMMENT ON COLUMN T_STD_DOMAIN.SRC_SE          IS '출처 구분 (JAS 자체, MCEE 기후부, KECO 환경공단, MOIS 행정안전부, HWIS2 2차)';
COMMENT ON COLUMN T_STD_DOMAIN.SRC_NO          IS '원천 사전 시트 번호 (자체 표준은 NULL)';
COMMENT ON COLUMN T_STD_DOMAIN.DMN_NM          IS '도메인명 (원천 사전은 금액N15, 명V100 형식)';
COMMENT ON COLUMN T_STD_DOMAIN.DMN_ABBR        IS '분류어 (NM, AMT, CD ...)';
COMMENT ON COLUMN T_STD_DOMAIN.DATA_TYPE       IS '데이터 타입 (표시용 전체 타입. 예: VARCHAR(100))';
COMMENT ON COLUMN T_STD_DOMAIN.DMN_ENG_NM      IS '도메인 영문명';
COMMENT ON COLUMN T_STD_DOMAIN.DMN_GROUP_NM    IS '도메인 그룹 (금액, 코드, 수 ...)';
COMMENT ON COLUMN T_STD_DOMAIN.DMN_CL_NM       IS '도메인 분류명 (가격, 금액 ...)';
COMMENT ON COLUMN T_STD_DOMAIN.DMN_TYPE_NM     IS '도메인 유형 (코드도메인 등)';
COMMENT ON COLUMN T_STD_DOMAIN.DATA_LEN        IS '데이터 길이';
COMMENT ON COLUMN T_STD_DOMAIN.DATA_SCALE      IS '데이터 소수점 길이';
COMMENT ON COLUMN T_STD_DOMAIN.CD_TYPE_NM      IS '코드 유형명 (공통코드 ...)';
COMMENT ON COLUMN T_STD_DOMAIN.CD_DTL_TYPE_NM  IS '코드 상세 유형명 (단일코드 ...)';
COMMENT ON COLUMN T_STD_DOMAIN.INDIV_CD_TBL_NM IS '개별 코드 테이블';
COMMENT ON COLUMN T_STD_DOMAIN.PRVC_YN         IS '개인정보 여부';
COMMENT ON COLUMN T_STD_DOMAIN.ENCPT_YN        IS '암호화 여부';
COMMENT ON COLUMN T_STD_DOMAIN.STRG_FRMT       IS '저장 형식';
COMMENT ON COLUMN T_STD_DOMAIN.EXPRS_FRMT      IS '표현 형식';
COMMENT ON COLUMN T_STD_DOMAIN.UNIT_NM         IS '단위';
COMMENT ON COLUMN T_STD_DOMAIN.ALWNC_VL        IS '허용값';
COMMENT ON COLUMN T_STD_DOMAIN.UPPER_DMN_NM    IS '상위 도메인명';
COMMENT ON COLUMN T_STD_DOMAIN.ENACT_ORDR      IS '제정 차수';
COMMENT ON COLUMN T_STD_DOMAIN.CMN_STD_DMN_NM  IS '공통표준 도메인명';
COMMENT ON COLUMN T_STD_DOMAIN.RVSN_SE_NM      IS '개정 구분 (폐기 / 변경)';
COMMENT ON COLUMN T_STD_DOMAIN.RVSN_ARTCL      IS '개정 항목';
COMMENT ON COLUMN T_STD_DOMAIN.RVSN_RSN        IS '개정 사유';

-- 원천 사전은 같은 분류어(NM)에 길이별 도메인(명V100, 명V300)이 여러 개 → 분류어 유니크는 자체 표준만
DROP INDEX IF EXISTS UX_STD_DOMAIN_ABBR;
CREATE UNIQUE INDEX IF NOT EXISTS UX_STD_DOMAIN_JAS_ABBR ON T_STD_DOMAIN (UPPER(DMN_ABBR)) WHERE SRC_SE = 'JAS';
CREATE UNIQUE INDEX IF NOT EXISTS UX_STD_DOMAIN_SRC_NO   ON T_STD_DOMAIN (SRC_SE, SRC_NO) WHERE SRC_NO IS NOT NULL;
CREATE INDEX IF NOT EXISTS IX_STD_DOMAIN_ABBR ON T_STD_DOMAIN (UPPER(DMN_ABBR));
CREATE INDEX IF NOT EXISTS IX_STD_DOMAIN_NM   ON T_STD_DOMAIN (SRC_SE, DMN_NM);


-- ═══════════════ 3. 표준용어 ═══════════════
ALTER TABLE T_STD_TERM
    ADD COLUMN IF NOT EXISTS SRC_SE          VARCHAR(10)  NOT NULL DEFAULT 'JAS',
    ADD COLUMN IF NOT EXISTS SRC_NO          INTEGER,
    ADD COLUMN IF NOT EXISTS CMPS_WORD_NM    VARCHAR(500),
    ADD COLUMN IF NOT EXISTS PRVC_YN         CHAR(1)      NOT NULL DEFAULT 'N',
    ADD COLUMN IF NOT EXISTS ENCPT_YN        CHAR(1)      NOT NULL DEFAULT 'N',
    ADD COLUMN IF NOT EXISTS ALWNC_VL        VARCHAR(500),
    ADD COLUMN IF NOT EXISTS STRG_FRMT       VARCHAR(100),
    ADD COLUMN IF NOT EXISTS EXPRS_FRMT      VARCHAR(200),
    ADD COLUMN IF NOT EXISTS ADMIN_STD_CD_NM VARCHAR(100),
    ADD COLUMN IF NOT EXISTS JRSDC_INST_NM   VARCHAR(100),
    ADD COLUMN IF NOT EXISTS SYN_LIST        VARCHAR(500),
    ADD COLUMN IF NOT EXISTS ENACT_ORDR      VARCHAR(50),
    ADD COLUMN IF NOT EXISTS CMN_STD_MPNG_YN CHAR(1)      NOT NULL DEFAULT 'N',
    ADD COLUMN IF NOT EXISTS CMN_STD_TERM_NM VARCHAR(200),
    ADD COLUMN IF NOT EXISTS RVSN_SE_NM      VARCHAR(20),
    ADD COLUMN IF NOT EXISTS RVSN_ARTCL      VARCHAR(100),
    ADD COLUMN IF NOT EXISTS RVSN_RSN        VARCHAR(500);

-- 기존 TERM_DC 에 들어 있던 구성 단어(고객+명)를 CMPS_WORD_NM 으로 복사
--   TERM_DC 는 채팅봇 등록 로직이 아직 구성 단어를 쓰고 있어 그대로 둔다 (매퍼 수정 후 정리)
UPDATE T_STD_TERM
SET
    CMPS_WORD_NM = TERM_DC
WHERE
    CMPS_WORD_NM IS NULL
    AND TERM_DC LIKE '%+%';

COMMENT ON COLUMN T_STD_TERM.SRC_SE          IS '출처 구분 (JAS 자체, MCEE 기후부, KECO 환경공단, MOIS 행정안전부, HWIS2 2차)';
COMMENT ON COLUMN T_STD_TERM.SRC_NO          IS '원천 사전 시트 번호 (자체 표준은 NULL)';
COMMENT ON COLUMN T_STD_TERM.TERM_DC         IS '표준용어 설명';
COMMENT ON COLUMN T_STD_TERM.CMPS_WORD_NM    IS '구성 단어 (예: 고객+등록+일시)';
COMMENT ON COLUMN T_STD_TERM.PRVC_YN         IS '개인정보 여부';
COMMENT ON COLUMN T_STD_TERM.ENCPT_YN        IS '암호화 여부';
COMMENT ON COLUMN T_STD_TERM.ALWNC_VL        IS '허용값';
COMMENT ON COLUMN T_STD_TERM.STRG_FRMT       IS '저장 형식';
COMMENT ON COLUMN T_STD_TERM.EXPRS_FRMT      IS '표현 형식';
COMMENT ON COLUMN T_STD_TERM.ADMIN_STD_CD_NM IS '행정표준 코드명';
COMMENT ON COLUMN T_STD_TERM.JRSDC_INST_NM   IS '소관 기관명';
COMMENT ON COLUMN T_STD_TERM.SYN_LIST        IS '용어 이음동의어 목록 (원천 사전 원문, 자체 표준은 T_STD_SYNONYM 사용)';
COMMENT ON COLUMN T_STD_TERM.ENACT_ORDR      IS '제정 차수';
COMMENT ON COLUMN T_STD_TERM.CMN_STD_MPNG_YN IS '공통표준 매핑 여부';
COMMENT ON COLUMN T_STD_TERM.CMN_STD_TERM_NM IS '공통표준 용어명';
COMMENT ON COLUMN T_STD_TERM.RVSN_SE_NM      IS '개정 구분 (폐기 / 변경)';
COMMENT ON COLUMN T_STD_TERM.RVSN_ARTCL      IS '개정 항목';
COMMENT ON COLUMN T_STD_TERM.RVSN_RSN        IS '개정 사유';

DROP INDEX IF EXISTS UX_STD_TERM_ABBR;
CREATE UNIQUE INDEX IF NOT EXISTS UX_STD_TERM_JAS_ABBR ON T_STD_TERM (UPPER(ENG_ABBR_NM)) WHERE SRC_SE = 'JAS';
CREATE UNIQUE INDEX IF NOT EXISTS UX_STD_TERM_SRC_NO   ON T_STD_TERM (SRC_SE, SRC_NO) WHERE SRC_NO IS NOT NULL;
CREATE INDEX IF NOT EXISTS IX_STD_TERM_ABBR ON T_STD_TERM (UPPER(ENG_ABBR_NM));

COMMIT;


-- ═════════════════════════════════════════════════════════
-- [3] 표준사전 컬럼 보완 2 (단어 이음동의어 목록 · 도메인 분류어 길이)
--   원본 : std_dic_ddl_2.sql
--   상태 : 미적용 (2026-10-27 공유 DB 확인)
-- ═════════════════════════════════════════════════════════
-- 표준사전 컬럼 보완 2 : 표준단어 이음동의어 목록, 도메인 분류어 길이 확장
--   std_dic_ddl.sql 에서 용어(T_STD_TERM.SYN_LIST)만 추가하고 단어가 빠졌던 것 보완
--   원천 사전의 이음동의어는 원문 그대로 보관 (자체 표준 동의어는 T_STD_SYNONYM)
ALTER TABLE T_STD_WORD ADD COLUMN IF NOT EXISTS SYN_LIST VARCHAR(500);
COMMENT ON COLUMN T_STD_WORD.SYN_LIST IS '이음동의어 목록 (원천 사전 원문, 자체 표준은 T_STD_SYNONYM 사용)';

-- 원천 도메인의 분류어는 허용 분류어 목록이다 (예: 수N4,2 → RN,MCNT,DFYRS,... 최대 192자)
ALTER TABLE T_STD_DOMAIN ALTER COLUMN DMN_ABBR TYPE VARCHAR(500);
COMMENT ON COLUMN T_STD_DOMAIN.DMN_ABBR IS '분류어 (자체 표준은 1개, 원천 사전은 쉼표로 구분한 허용 분류어 목록)';


-- ═════════════════════════════════════════════════════════
-- [4] 프로젝트별 표준사전 1단계 : 사전 테이블에 PROJECT_ID
--   원본 : project_std_ddl.sql 중 표준사전 부분
--   상태 : 적용됨 (2026-10-27 공유 DB 확인)
-- ═════════════════════════════════════════════════════════
-- 프로젝트별 표준사전 (1단계) : 사전 · 신청 · 표준관리자에 PROJECT_ID 추가
--   표준사전(단어 · 용어 · 도메인 · 동의어)은 프로젝트마다 다르다. 상단 프로젝트 선택에 따라 기준 사전이 바뀐다.
--   PROJECT_ID 가 NULL 인 행은 모든 프로젝트가 같이 보는 원천 사전(MCEE · KECO · MOIS · HWIS2) 이다.
--   자체 표준(SRC_SE = 'JAS') 행은 반드시 한 프로젝트에 속한다. (2단계에서 CHECK 로 강제)
--
--   1단계는 지금 코드와 함께 돌아가도록 컬럼을 NULL 허용으로만 추가하고 기존 행을 채운다.
--   백엔드가 PROJECT_ID 를 넣고 거르도록 바뀐 뒤 sql/project_std_ddl_2.sql 을 실행한다.
--   사전 조건 : sql/std_dic_ddl.sql 적용. 여러 번 실행해도 되도록 IF NOT EXISTS 사용
BEGIN;

-- ───── 표준사전 ─────
ALTER TABLE T_STD_WORD    ADD COLUMN IF NOT EXISTS PROJECT_ID INTEGER;
ALTER TABLE T_STD_TERM    ADD COLUMN IF NOT EXISTS PROJECT_ID INTEGER;
ALTER TABLE T_STD_DOMAIN  ADD COLUMN IF NOT EXISTS PROJECT_ID INTEGER;
ALTER TABLE T_STD_SYNONYM ADD COLUMN IF NOT EXISTS PROJECT_ID INTEGER;

COMMENT ON COLUMN T_STD_WORD.PROJECT_ID    IS '프로젝트 ID (T_PROJECT). NULL 이면 원천 공통 사전';
COMMENT ON COLUMN T_STD_TERM.PROJECT_ID    IS '프로젝트 ID (T_PROJECT). NULL 이면 원천 공통 사전';
COMMENT ON COLUMN T_STD_DOMAIN.PROJECT_ID  IS '프로젝트 ID (T_PROJECT). NULL 이면 원천 공통 사전';
COMMENT ON COLUMN T_STD_SYNONYM.PROJECT_ID IS '프로젝트 ID (T_PROJECT). NULL 이면 원천 공통 사전';

CREATE INDEX IF NOT EXISTS IX_STD_WORD_PROJECT    ON T_STD_WORD    (PROJECT_ID, SRC_SE);
CREATE INDEX IF NOT EXISTS IX_STD_TERM_PROJECT    ON T_STD_TERM    (PROJECT_ID, SRC_SE);
CREATE INDEX IF NOT EXISTS IX_STD_DOMAIN_PROJECT  ON T_STD_DOMAIN  (PROJECT_ID, SRC_SE);
CREATE INDEX IF NOT EXISTS IX_STD_SYNONYM_PROJECT ON T_STD_SYNONYM (PROJECT_ID);

-- ───── 외래키 (프로젝트는 DEL_YN 으로 지우므로 행 삭제는 막는다) ─────
DO $$
DECLARE
    t TEXT;
BEGIN
    FOREACH t IN ARRAY ARRAY['T_STD_WORD', 'T_STD_TERM', 'T_STD_DOMAIN', 'T_STD_SYNONYM'] LOOP
        IF NOT EXISTS (SELECT 1 FROM PG_CONSTRAINT WHERE CONNAME = 'fk_' || LOWER(SUBSTR(t, 3)) || '_project') THEN
            EXECUTE FORMAT('ALTER TABLE %s ADD CONSTRAINT FK_%s_PROJECT FOREIGN KEY (PROJECT_ID) REFERENCES T_PROJECT (PROJECT_ID)',
                           t, SUBSTR(t, 3));
        END IF;
    END LOOP;
END $$;

-- ───── 기존 자체 표준 행 → 기본 프로젝트 (PROJECT_ID = 1, 'TEST 프로젝트') ─────
--   다른 프로젝트로 옮기려면 아래 1 을 바꿔서 실행한다.
UPDATE T_STD_WORD    SET PROJECT_ID = 1 WHERE SRC_SE = 'JAS' AND PROJECT_ID IS NULL;
UPDATE T_STD_TERM    SET PROJECT_ID = 1 WHERE SRC_SE = 'JAS' AND PROJECT_ID IS NULL;
UPDATE T_STD_DOMAIN  SET PROJECT_ID = 1 WHERE SRC_SE = 'JAS' AND PROJECT_ID IS NULL;
UPDATE T_STD_SYNONYM S
SET PROJECT_ID = COALESCE(W.PROJECT_ID, T.PROJECT_ID)
FROM T_STD_SYNONYM X
    LEFT JOIN T_STD_WORD W ON X.STD_SE = 'WORD' AND W.WORD_ID = X.STD_ID
    LEFT JOIN T_STD_TERM T ON X.STD_SE = 'TERM' AND T.TERM_ID = X.STD_ID
WHERE S.SYN_ID = X.SYN_ID
    AND S.PROJECT_ID IS NULL;

COMMIT;


-- ═════════════════════════════════════════════════════════
-- [5] 표준사전 가져오기 이력 (T_STD_IMPORT · T_STD_IMPORT_ITEM)
--   원본 : std_import_ddl.sql
--   상태 : 적용됨 (2026-10-27 공유 DB 확인)
-- ═════════════════════════════════════════════════════════
-- 표준사전 가져오기 이력 (화면설계 UID_DST_DIC_004)
--   원천 사전(MCEE · KECO · MOIS · HWIS2)의 단어 · 용어 · 도메인을 자체 표준(JAS)으로 복사할 때
--   가져오기 1회 = T_STD_IMPORT 1건, 가져온 행마다 As-Is(원본) / To-Be(자체 표준) 스냅샷 1건
--   용어의 도메인 연결은 이 이력의 (STD_SE = 'DOMAIN', SRC_ID → NEW_ID) 로 찾는다
--   사전 조건 : sql/std_dic_ddl.sql 적용. 여러 번 실행해도 되도록 IF NOT EXISTS 사용
BEGIN;

CREATE SEQUENCE IF NOT EXISTS SEQ_STD_IMPORT;

CREATE TABLE IF NOT EXISTS T_STD_IMPORT (
    IMPORT_SN   BIGINT       NOT NULL,
    IMPORT_NO   VARCHAR(20)  NOT NULL,
    PROJECT_ID  INTEGER,
    SRC_SE      VARCHAR(10)  NOT NULL,
    TRGT_SE     VARCHAR(10)  NOT NULL DEFAULT 'JAS',
    WORD_CNT    INTEGER      NOT NULL DEFAULT 0,
    TERM_CNT    INTEGER      NOT NULL DEFAULT 0,
    DMN_CNT     INTEGER      NOT NULL DEFAULT 0,
    MDFCN_CNT   INTEGER      NOT NULL DEFAULT 0,
    CRT_DT      TIMESTAMP    NOT NULL DEFAULT NOW(),
    CREATR_ID   VARCHAR(50),
    CONSTRAINT PK_STD_IMPORT PRIMARY KEY (IMPORT_SN),
    CONSTRAINT UX_STD_IMPORT_NO UNIQUE (IMPORT_NO),
    CONSTRAINT FK_STD_IMPORT_PROJECT FOREIGN KEY (PROJECT_ID) REFERENCES T_PROJECT (PROJECT_ID)
);

COMMENT ON TABLE  T_STD_IMPORT           IS '표준사전 가져오기';
COMMENT ON COLUMN T_STD_IMPORT.IMPORT_SN IS '가져오기 일련번호 (SEQ_STD_IMPORT)';
COMMENT ON COLUMN T_STD_IMPORT.IMPORT_NO IS '가져오기 번호 (IMP-YYYY-0001)';
COMMENT ON COLUMN T_STD_IMPORT.PROJECT_ID IS '가져오기 대상 프로젝트 ID (이 프로젝트 사전에 적재)';
COMMENT ON COLUMN T_STD_IMPORT.SRC_SE    IS '원본 출처 (MCEE 기후부, KECO 환경공단, MOIS 행정안전부, HWIS2 2차)';
COMMENT ON COLUMN T_STD_IMPORT.TRGT_SE   IS '대상 (JAS 자체 표준)';
COMMENT ON COLUMN T_STD_IMPORT.WORD_CNT  IS '가져온 단어 수';
COMMENT ON COLUMN T_STD_IMPORT.TERM_CNT  IS '가져온 용어 수';
COMMENT ON COLUMN T_STD_IMPORT.DMN_CNT   IS '가져온 도메인 수';
COMMENT ON COLUMN T_STD_IMPORT.MDFCN_CNT IS 'To-Be 로 수정해 가져온 수';

CREATE TABLE IF NOT EXISTS T_STD_IMPORT_ITEM (
    IMPORT_SN   BIGINT       NOT NULL,
    ITEM_SN     INTEGER      NOT NULL,
    STD_SE      VARCHAR(10)  NOT NULL,
    SRC_ID      VARCHAR(20)  NOT NULL,
    NEW_ID      VARCHAR(20)  NOT NULL,
    ROW_SE      VARCHAR(10)  NOT NULL,
    AS_IS_NM    VARCHAR(200),
    AS_IS_ABBR  VARCHAR(500),
    TO_BE_NM    VARCHAR(200) NOT NULL,
    TO_BE_ABBR  VARCHAR(100) NOT NULL,
    CONSTRAINT PK_STD_IMPORT_ITEM PRIMARY KEY (IMPORT_SN, ITEM_SN),
    CONSTRAINT FK_STD_IMPORT_ITEM FOREIGN KEY (IMPORT_SN) REFERENCES T_STD_IMPORT (IMPORT_SN) ON DELETE CASCADE,
    CONSTRAINT CK_STD_IMPORT_ITEM_SE CHECK (STD_SE IN ('WORD', 'TERM', 'DOMAIN') AND ROW_SE IN ('NEW', 'MODIFY'))
);

CREATE INDEX IF NOT EXISTS IX_STD_IMPORT_ITEM_SRC ON T_STD_IMPORT_ITEM (STD_SE, SRC_ID);

COMMENT ON TABLE  T_STD_IMPORT_ITEM            IS '표준사전 가져오기 행별 As-Is / To-Be 스냅샷';
COMMENT ON COLUMN T_STD_IMPORT_ITEM.STD_SE     IS '대상 구분 (WORD 단어, TERM 용어, DOMAIN 도메인)';
COMMENT ON COLUMN T_STD_IMPORT_ITEM.SRC_ID     IS '원본 ID (원천 사전 행)';
COMMENT ON COLUMN T_STD_IMPORT_ITEM.NEW_ID     IS '자체 표준으로 생성된 ID';
COMMENT ON COLUMN T_STD_IMPORT_ITEM.ROW_SE     IS '구분 (NEW 원본 그대로, MODIFY To-Be 로 수정)';
COMMENT ON COLUMN T_STD_IMPORT_ITEM.AS_IS_NM   IS 'As-Is 명칭 (원본 단어명 · 용어명 · 도메인명)';
COMMENT ON COLUMN T_STD_IMPORT_ITEM.AS_IS_ABBR IS 'As-Is 영문약어 · 분류어';
COMMENT ON COLUMN T_STD_IMPORT_ITEM.TO_BE_NM   IS 'To-Be 명칭';
COMMENT ON COLUMN T_STD_IMPORT_ITEM.TO_BE_ABBR IS 'To-Be 영문약어 · 분류어';

COMMIT;


-- ═════════════════════════════════════════════════════════
-- [6] 메뉴 등록 : 표준사전 관리 > 표준단어 관리 · 표준용어 관리
--   원본 : std_menu.sql
--   상태 : 미적용 (2026-10-27 공유 DB 확인)
-- ═════════════════════════════════════════════════════════
-- 표준사전 관리 메뉴 등록 (화면설계 UID_DST_DIC_001 · UID_DST_DIC_002)
--   1depth  표준사전 관리 (채팅 다음, 3번째)
--   2depth  ├ 표준단어 관리  /std/WordManage
--           └ 표준용어 관리  /std/TermManage  (용어 / 도메인 탭)
--   등록 · 수정자 : jgkim
BEGIN;

-- 채팅 다음 자리를 비우기 위해 뒤쪽 1depth 메뉴 순서를 한 칸씩 민다
UPDATE T_MENU
SET
    MENU_ORD = MENU_ORD + 1
    , MDFCN_DT = CURRENT_TIMESTAMP
    , MDFR_ID = 'jgkim'
WHERE
    UPPER_MENU_ID IS NULL
    AND MENU_ORD >= 3;

WITH P AS (
    INSERT INTO T_MENU (MENU_ID, MENU_LVL, UPPER_MENU_ID, MENU_NM, MENU_URL, MENU_ORD, ICON, LEFT_MENU_YN, USE_YN, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
    VALUES (NEXTVAL('SEQ_MENU')::VARCHAR, 1, NULL, '표준사전 관리', NULL, 3, 'book', 'Y', 'Y', CURRENT_TIMESTAMP, 'jgkim', CURRENT_TIMESTAMP, 'jgkim')
    RETURNING MENU_ID
)
INSERT INTO T_MENU (MENU_ID, MENU_LVL, UPPER_MENU_ID, MENU_NM, MENU_URL, MENU_ORD, ICON, LEFT_MENU_YN, USE_YN, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
SELECT NEXTVAL('SEQ_MENU')::VARCHAR, 2, P.MENU_ID, C.MENU_NM, C.MENU_URL, C.MENU_ORD, NULL, 'Y', 'Y', CURRENT_TIMESTAMP, 'jgkim', CURRENT_TIMESTAMP, 'jgkim'
FROM P
CROSS JOIN (VALUES
    ('표준단어 관리', '/std/WordManage', 1)
    , ('표준용어 관리', '/std/TermManage', 2)
) AS C (MENU_NM, MENU_URL, MENU_ORD);

COMMIT;


-- ═════════════════════════════════════════════════════════
-- [7] 메뉴 등록 : 표준사전 관리 > 표준사전 가져오기
--   원본 : std_import_menu.sql
--   상태 : 미적용 (2026-10-27 공유 DB 확인)
-- ═════════════════════════════════════════════════════════
-- 표준사전 가져오기 메뉴 등록 (화면설계 UID_DST_DIC_004)
--   사전 조건 : sql/std_menu.sql (1depth '표준사전 관리'), sql/std_import_ddl.sql
--   2depth  표준사전 관리
--           ├ 표준단어 관리
--           ├ 표준용어 관리
--           └ 표준사전 가져오기  /std/StdImport  (3번째)
--   관리자(admin) 권한에 조회 · 등록 권한을 준다 (다른 권한은 메뉴권한관리 화면에서)
--   등록 · 수정자 : jgkim
BEGIN;

WITH P AS (
    SELECT MENU_ID FROM T_MENU WHERE UPPER_MENU_ID IS NULL AND MENU_NM = '표준사전 관리' LIMIT 1
), M AS (
    INSERT INTO T_MENU (MENU_ID, MENU_LVL, UPPER_MENU_ID, MENU_NM, MENU_URL, MENU_ORD, ICON, LEFT_MENU_YN, USE_YN, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
    SELECT NEXTVAL('SEQ_MENU')::VARCHAR, 2, P.MENU_ID, '표준사전 가져오기', '/std/StdImport', 3, NULL, 'Y', 'Y', CURRENT_TIMESTAMP, 'jgkim', CURRENT_TIMESTAMP, 'jgkim'
    FROM P
    WHERE NOT EXISTS (SELECT 1 FROM T_MENU WHERE MENU_URL = '/std/StdImport')
    RETURNING MENU_ID
)
INSERT INTO T_MENU_AUTH (AUTH_ID, MENU_ID, C_YN, R_YN, U_YN, D_YN, CREATR_ID, MDFR_ID)
SELECT 'admin', M.MENU_ID, 'Y', 'Y', 'Y', 'N', 'jgkim', 'jgkim'
FROM M
ON CONFLICT (AUTH_ID, MENU_ID) DO NOTHING;

COMMIT;


-- ═════════════════════════════════════════════════════════
-- [8] 단어 · 도메인 컬럼 정리 : 회사 표준관리 툴(MOIS 공통표준) 내보내기 기준
--   상태 : 미적용 (2026-10-28 작성, 이전 std_dic_ddl_3.sql 의 SRC_ATTR 안 대체)
-- ═════════════════════════════════════════════════════════
-- 원천 사전은 회사 표준관리 툴에서 내려받는 공통표준단어_MOIS.xlsx · 공통표준도메인_MOIS.xlsx 만 쓴다
--   (이전에는 HOWS_D403_001 통합 엑셀의 4개 출처 헤더를 합집합으로 받아 컬럼이 많았다)
--   - 내보내기에 있는 표준 정의 항목은 남기고, 내보내기에 없는 컬럼(기후부 · 환경공단 전용)은 지운다
--   - 내보내기에 있어도 행정안전부의 버전 이력(제정차수 · 개정구분 · 개정항목 · 개정사유)은 지운다
--     우리 이력은 확정 영역([12])의 차수로 관리하고, 폐기 여부는 적재할 때 상태(STTS_CD · USE_YN)로 바꿔 넣는다
--
--   표준단어 : 25 → 20 컬럼 ([3] 의 SYN_LIST 포함 21)
--     삭제 : CMN_STD_YN(기후부 전용), ENACT_ORDR, RVSN_SE_NM, RVSN_ARTCL, RVSN_RSN
--     유지 : 단어명 · 영문약어명 · 영문명 · 설명 · 형식단어여부 · 도메인분류명 · 금칙어 (+ 이음동의어 SYN_LIST)
--   표준도메인 : 34 → 23 컬럼
--     삭제 : DMN_ENG_NM · INDIV_CD_TBL_NM · UPPER_DMN_NM (값 없음), DMN_TYPE_NM · CD_TYPE_NM · CD_DTL_TYPE_NM ·
--            CMN_STD_DMN_NM (기후부 · 환경공단 전용), ENACT_ORDR, RVSN_SE_NM, RVSN_ARTCL, RVSN_RSN
--     유지 : 그룹명 · 분류명 · 도메인명 · 설명 · 데이터타입 · 길이 · 소수점길이 · 저장형식 · 표현형식 · 단위 · 허용값
--            분류어(DMN_ABBR) 는 내보내기에 없어 적재 시 같은 이름의 형식단어 약어로 채운다
--   표준용어 : 용어 내보내기 파일을 받은 뒤 같은 기준으로 따로 정리한다
--
--   사전 조건 : [2] · [3] 적용. 삭제할 컬럼은 화면 · 로직에서 쓰지 않는다 (가져오기 복사 쿼리 StdImportDao.xml 은 함께 수정)
--   적용 후   : load_std_dic.py 로 MOIS 내보내기 파일 적재
BEGIN;

ALTER TABLE T_STD_WORD
DROP COLUMN IF EXISTS CMN_STD_YN,
    DROP COLUMN IF EXISTS ENACT_ORDR,
    DROP COLUMN IF EXISTS RVSN_SE_NM,
    DROP COLUMN IF EXISTS RVSN_ARTCL,
    DROP COLUMN IF EXISTS RVSN_RSN;

ALTER TABLE T_STD_DOMAIN
DROP COLUMN IF EXISTS DMN_ENG_NM,
    DROP COLUMN IF EXISTS INDIV_CD_TBL_NM,
    DROP COLUMN IF EXISTS UPPER_DMN_NM,
    DROP COLUMN IF EXISTS DMN_TYPE_NM,
    DROP COLUMN IF EXISTS CD_TYPE_NM,
    DROP COLUMN IF EXISTS CD_DTL_TYPE_NM,
    DROP COLUMN IF EXISTS CMN_STD_DMN_NM,
    DROP COLUMN IF EXISTS ENACT_ORDR,
    DROP COLUMN IF EXISTS RVSN_SE_NM,
    DROP COLUMN IF EXISTS RVSN_ARTCL,
    DROP COLUMN IF EXISTS RVSN_RSN;

COMMENT ON TABLE  T_STD_DOMAIN            IS '표준도메인';
COMMENT ON COLUMN T_STD_DOMAIN.DMN_ID     IS '도메인 ID';
COMMENT ON COLUMN T_STD_DOMAIN.DMN_DC     IS '도메인 설명';
COMMENT ON COLUMN T_STD_DOMAIN.DMN_ABBR   IS '분류어 (NM, AMT, PRC ...). 원천 사전은 같은 이름의 형식단어 약어, 없으면 빈 값';
COMMENT ON COLUMN T_STD_DOMAIN.STRG_FRMT  IS '저장 형식 (예: 10자리 이내 문자)';
COMMENT ON COLUMN T_STD_DOMAIN.EXPRS_FRMT IS '표현 형식 (예: 9999-99-99)';
COMMENT ON COLUMN T_STD_DOMAIN.UNIT_NM    IS '단위';
COMMENT ON COLUMN T_STD_DOMAIN.ALWNC_VL   IS '허용값';
COMMENT ON COLUMN T_STD_WORD.STTS_CD      IS '상태 (USE 사용, DEPRECATED 폐기예정). 원천 사전의 폐기는 DEPRECATED';
COMMENT ON COLUMN T_STD_DOMAIN.USE_YN     IS '사용 여부 (원천 사전에서 폐기된 도메인은 N)';

COMMIT;


-- ═════════════════════════════════════════════════════════
-- [9] 프로젝트별 표준사전 2단계 : 유니크 · 키를 프로젝트 기준으로
--   원본 : project_std_ddl_2.sql 중 표준사전 · 가져오기 부분
--   상태 : 미적용 (2026-10-27 공유 DB 확인)
-- ═════════════════════════════════════════════════════════
-- 프로젝트별 표준사전 (2단계) : 유니크 · 키를 프로젝트 기준으로 바꾼다
--   사전 조건 : sql/project_std_ddl.sql 적용, 백엔드가 PROJECT_ID 를 넣고 거르도록 바뀐 뒤 실행
--   (지금 코드로 이 스크립트를 먼저 실행하면 승인 · AI 추천 저장이 실패한다)
--
--   - 자체 표준 약어 유니크 : 전체 → 프로젝트 안에서만 (프로젝트가 다르면 같은 약어 허용)
--   - 원천 행 식별 (SRC_SE, SRC_NO) : 같은 원천 행을 프로젝트별로 둘 수 있게 PROJECT_ID 포함
--   - 자체 표준 행은 PROJECT_ID 필수
--   - 표준관리자 · 추천 캐시 키에 PROJECT_ID 포함
BEGIN;

-- ───── 자체 표준 약어 유니크 ─────
DROP INDEX IF EXISTS UX_STD_WORD_JAS_ABBR;
DROP INDEX IF EXISTS UX_STD_TERM_JAS_ABBR;
DROP INDEX IF EXISTS UX_STD_DOMAIN_JAS_ABBR;
CREATE UNIQUE INDEX UX_STD_WORD_JAS_ABBR   ON T_STD_WORD   (PROJECT_ID, UPPER(ENG_ABBR_NM)) WHERE SRC_SE = 'JAS';
CREATE UNIQUE INDEX UX_STD_TERM_JAS_ABBR   ON T_STD_TERM   (PROJECT_ID, UPPER(ENG_ABBR_NM)) WHERE SRC_SE = 'JAS';
CREATE UNIQUE INDEX UX_STD_DOMAIN_JAS_ABBR ON T_STD_DOMAIN (PROJECT_ID, UPPER(DMN_ABBR))    WHERE SRC_SE = 'JAS';

-- ───── 원천 행 식별 ─────
DROP INDEX IF EXISTS UX_STD_WORD_SRC_NO;
DROP INDEX IF EXISTS UX_STD_TERM_SRC_NO;
DROP INDEX IF EXISTS UX_STD_DOMAIN_SRC_NO;
CREATE UNIQUE INDEX UX_STD_WORD_SRC_NO   ON T_STD_WORD   (COALESCE(PROJECT_ID, 0), SRC_SE, SRC_NO) WHERE SRC_NO IS NOT NULL;
CREATE UNIQUE INDEX UX_STD_TERM_SRC_NO   ON T_STD_TERM   (COALESCE(PROJECT_ID, 0), SRC_SE, SRC_NO) WHERE SRC_NO IS NOT NULL;
CREATE UNIQUE INDEX UX_STD_DOMAIN_SRC_NO ON T_STD_DOMAIN (COALESCE(PROJECT_ID, 0), SRC_SE, SRC_NO) WHERE SRC_NO IS NOT NULL;

-- ───── 자체 표준은 프로젝트 필수 ─────
ALTER TABLE T_STD_WORD   DROP CONSTRAINT IF EXISTS CK_STD_WORD_JAS_PROJECT;
ALTER TABLE T_STD_TERM   DROP CONSTRAINT IF EXISTS CK_STD_TERM_JAS_PROJECT;
ALTER TABLE T_STD_DOMAIN DROP CONSTRAINT IF EXISTS CK_STD_DOMAIN_JAS_PROJECT;
ALTER TABLE T_STD_WORD   ADD CONSTRAINT CK_STD_WORD_JAS_PROJECT   CHECK (SRC_SE <> 'JAS' OR PROJECT_ID IS NOT NULL);
ALTER TABLE T_STD_TERM   ADD CONSTRAINT CK_STD_TERM_JAS_PROJECT   CHECK (SRC_SE <> 'JAS' OR PROJECT_ID IS NOT NULL);
ALTER TABLE T_STD_DOMAIN ADD CONSTRAINT CK_STD_DOMAIN_JAS_PROJECT CHECK (SRC_SE <> 'JAS' OR PROJECT_ID IS NOT NULL);

-- ───── 가져오기 ─────
ALTER TABLE T_STD_IMPORT ALTER COLUMN PROJECT_ID SET NOT NULL;

COMMIT;


-- ═════════════════════════════════════════════════════════
-- [10] 유사어 검증 (화면설계 UID_DST_DIC_003) : 반려 이력 · 메뉴
--   상태 : 미적용 (2026-10-27 작성)
-- ═════════════════════════════════════════════════════════
-- 유사어 검증 : 프로젝트 사전 안에서 이름 · 약어가 비슷한 단어 · 용어 쌍을 찾아 동의어로 등록하거나 반려(별개로 확정)한다
--   동의어 등록은 T_STD_SYNONYM 에 남기고, 반려한 쌍은 T_STD_SIMILAR_RJCT 에 남겨 다시 후보로 나오지 않게 한다
--   쌍은 (STD_ID_A < STD_ID_B) 로 한 방향만 저장한다
--   메뉴 : 표준사전 관리 > 유사어 검증 (/std/SimilarVerify, 3번째). 표준사전 가져오기는 4번째로 민다
--   사전 조건 : [6] · [7] 메뉴 등록
BEGIN;

CREATE TABLE IF NOT EXISTS T_STD_SIMILAR_RJCT (
    PROJECT_ID  INTEGER      NOT NULL,
    STD_SE      VARCHAR(10)  NOT NULL,
    STD_ID_A    VARCHAR(20)  NOT NULL,
    STD_ID_B    VARCHAR(20)  NOT NULL,
    RJCT_RSN    VARCHAR(500),
    CRT_DT      TIMESTAMP    NOT NULL DEFAULT NOW(),
    CREATR_ID   VARCHAR(100),
    CONSTRAINT PK_STD_SIMILAR_RJCT PRIMARY KEY (PROJECT_ID, STD_SE, STD_ID_A, STD_ID_B),
    CONSTRAINT FK_STD_SIMILAR_RJCT_PROJECT FOREIGN KEY (PROJECT_ID) REFERENCES T_PROJECT (PROJECT_ID),
    CONSTRAINT CK_STD_SIMILAR_RJCT CHECK (STD_SE IN ('WORD', 'TERM') AND STD_ID_A < STD_ID_B)
);

COMMENT ON TABLE  T_STD_SIMILAR_RJCT          IS '유사어 검증 반려 (별개 단어 · 용어로 확정한 쌍)';
COMMENT ON COLUMN T_STD_SIMILAR_RJCT.STD_SE   IS '구분 (WORD 단어, TERM 용어)';
COMMENT ON COLUMN T_STD_SIMILAR_RJCT.STD_ID_A IS '쌍의 앞 ID (STD_ID_A < STD_ID_B)';
COMMENT ON COLUMN T_STD_SIMILAR_RJCT.STD_ID_B IS '쌍의 뒤 ID';
COMMENT ON COLUMN T_STD_SIMILAR_RJCT.RJCT_RSN IS '반려 사유';

-- 메뉴 : 표준사전 가져오기를 4번째로 밀고 유사어 검증을 3번째에
UPDATE T_MENU
SET MENU_ORD = 4, MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim'
WHERE MENU_URL = '/std/StdImport';

WITH P AS (
    SELECT MENU_ID FROM T_MENU WHERE UPPER_MENU_ID IS NULL AND MENU_NM = '표준사전 관리' LIMIT 1
), M AS (
    INSERT INTO T_MENU (MENU_ID, MENU_LVL, UPPER_MENU_ID, MENU_NM, MENU_URL, MENU_ORD, ICON, LEFT_MENU_YN, USE_YN, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
    SELECT NEXTVAL('SEQ_MENU')::VARCHAR, 2, P.MENU_ID, '유사어 검증', '/std/SimilarVerify', 3, NULL, 'Y', 'Y', CURRENT_TIMESTAMP, 'jgkim', CURRENT_TIMESTAMP, 'jgkim'
    FROM P
    WHERE NOT EXISTS (SELECT 1 FROM T_MENU WHERE MENU_URL = '/std/SimilarVerify')
    RETURNING MENU_ID
)
INSERT INTO T_MENU_AUTH (AUTH_ID, MENU_ID, C_YN, R_YN, U_YN, D_YN, CREATR_ID, MDFR_ID)
SELECT 'admin', M.MENU_ID, 'Y', 'Y', 'Y', 'Y', 'jgkim', 'jgkim'
FROM M
ON CONFLICT (AUTH_ID, MENU_ID) DO NOTHING;

COMMIT;


-- ═════════════════════════════════════════════════════════
-- [11] 메뉴 권한 : 표준단어 관리 · 표준용어 관리 (admin)
--   상태 : 미적용 (2026-10-27 작성)
-- ═════════════════════════════════════════════════════════
-- [6] 은 메뉴만 만들고 권한(T_MENU_AUTH)을 주지 않아 로그인 메뉴 목록에 나오지 않는다
-- 관리자(admin) 권한에 조회 · 등록 · 수정 · 삭제를 준다. 화면의 등록 · 수정 · 삭제 버튼은 프로젝트 표준관리자(T_PROJECT_USER.PRJ_AUTH_CD = MNGR)에게만 보인다
BEGIN;

INSERT INTO T_MENU_AUTH (AUTH_ID, MENU_ID, C_YN, R_YN, U_YN, D_YN, CREATR_ID, MDFR_ID)
SELECT 'admin', M.MENU_ID, 'Y', 'Y', 'Y', 'Y', 'jgkim', 'jgkim'
FROM T_MENU M
WHERE M.MENU_URL IN ('/std/WordManage', '/std/TermManage')
ON CONFLICT (AUTH_ID, MENU_ID) DO NOTHING;

COMMIT;


-- ═════════════════════════════════════════════════════════
-- [12] 확정 영역 : 프로젝트 표준사전 (T_JS_STD_WORD · T_JS_STD_TERM · T_JS_STD_DOMAIN)
--   상태 : 미적용 (2026-10-28 작성)
-- ═════════════════════════════════════════════════════════
-- 표준사전은 두 영역으로 나눈다 (발표 자료 06 · 07 쪽)
--   작업 영역 T_STD_*    : 채팅 신청 · 원천 사전 가져오기 결과를 담는 임시 저장. 검토 · 수정 · 반려가 일어난다
--   확정 영역 T_JS_STD_* : /승인을 거친 표준만 차수와 함께 쌓는다. 조회 · 용어 검증 · DDL 생성은 이 영역을 기준으로 한다
--
--   - ID 는 작업 영역 행의 ID 를 그대로 쓴다 (WORD_ID = T_STD_WORD.WORD_ID). 같은 표준의 차수는 같은 ID 로 이어진다
--   - 승인할 때마다 차수(STD_ORDR) + 1 행을 새로 넣고, 직전 차수는 LTST_YN = 'N' 으로만 내린다 (행은 지우지 않음)
--       구분(CHG_SE) : NEW 신규 / MODIFY 변경 / DELETE 삭제
--       상태(STTS_CD) : USE 사용 / DEPRECATED 폐기예정 / DISUSE 폐기  (DELETE 차수는 DISUSE)
--   - /조회 는 최신 차수(LTST_YN = 'Y')만 본다 → V_JS_STD_WORD · V_JS_STD_TERM · V_JS_STD_DOMAIN
--   - 근거 : 채팅 신청(REQ_SN · REQ_ITEM_SN) 또는 표준사전 가져오기(IMPORT_SN) 중 하나
--   - 약어 유니크는 프로젝트 안의 최신 · 폐기 아닌 차수끼리만 (폐기한 약어는 다시 쓸 수 있다)
--   - 지금 백엔드는 승인 시 작업 영역(T_STD_*)에 바로 넣는다. 승인 로직을 이 테이블로 바꾸는 작업은 따로 한다
--   사전 조건 : T_PROJECT, [4] (작업 영역 PROJECT_ID)
BEGIN;

-- ───── 표준단어 ─────
CREATE TABLE IF NOT EXISTS T_JS_STD_WORD (
    WORD_ID       VARCHAR(20)   NOT NULL,
    STD_ORDR      INTEGER       NOT NULL,
    PROJECT_ID    INTEGER       NOT NULL,
    CHG_SE        VARCHAR(10)   NOT NULL,
    STTS_CD       VARCHAR(20)   NOT NULL DEFAULT 'USE',
    LTST_YN       CHAR(1)       NOT NULL DEFAULT 'Y',
    WORD_NM       VARCHAR(100)  NOT NULL,
    ENG_NM        VARCHAR(200)  NOT NULL,
    ENG_ABBR_NM   VARCHAR(50)   NOT NULL,
    WORD_DC       VARCHAR(4000),
    WORD_SE       VARCHAR(20),
    FRM_WORD_YN   CHAR(1)       NOT NULL DEFAULT 'N',
    RPLC_WORD_ID  VARCHAR(20),
    APLCN_DT      TIMESTAMP     NOT NULL DEFAULT NOW(),
    CHG_RSN       VARCHAR(500),
    REQ_SN        BIGINT,
    REQ_ITEM_SN   INTEGER,
    IMPORT_SN     BIGINT,
    APRVR_ID      VARCHAR(100),
    CRT_DT        TIMESTAMP     NOT NULL DEFAULT NOW(),
    CREATR_ID     VARCHAR(100),
    MDFCN_DT      TIMESTAMP,
    MDFR_ID       VARCHAR(100),
    CONSTRAINT PK_JS_STD_WORD PRIMARY KEY (WORD_ID, STD_ORDR),
    CONSTRAINT FK_JS_STD_WORD_PROJECT FOREIGN KEY (PROJECT_ID) REFERENCES T_PROJECT (PROJECT_ID),
    CONSTRAINT CK_JS_STD_WORD_SE CHECK (
        CHG_SE IN ('NEW', 'MODIFY', 'DELETE')
        AND STTS_CD IN ('USE', 'DEPRECATED', 'DISUSE')
        AND LTST_YN IN ('Y', 'N')
        AND FRM_WORD_YN IN ('Y', 'N')
        AND STD_ORDR >= 1
    )
);

CREATE UNIQUE INDEX IF NOT EXISTS UX_JS_STD_WORD_LTST ON T_JS_STD_WORD (WORD_ID) WHERE LTST_YN = 'Y';
CREATE UNIQUE INDEX IF NOT EXISTS UX_JS_STD_WORD_ABBR ON T_JS_STD_WORD (PROJECT_ID, UPPER(ENG_ABBR_NM)) WHERE LTST_YN = 'Y' AND STTS_CD <> 'DISUSE';
CREATE INDEX IF NOT EXISTS IX_JS_STD_WORD_PROJECT ON T_JS_STD_WORD (PROJECT_ID, LTST_YN);
CREATE INDEX IF NOT EXISTS IX_JS_STD_WORD_NM_TRGM ON T_JS_STD_WORD USING GIN (WORD_NM GIN_TRGM_OPS);

COMMENT ON TABLE  T_JS_STD_WORD              IS '프로젝트 표준단어 (확정 영역, 차수 이력)';
COMMENT ON COLUMN T_JS_STD_WORD.WORD_ID      IS '단어 ID (작업 영역 T_STD_WORD.WORD_ID 와 같음)';
COMMENT ON COLUMN T_JS_STD_WORD.STD_ORDR     IS '차수 (1 부터, 승인할 때마다 + 1)';
COMMENT ON COLUMN T_JS_STD_WORD.PROJECT_ID   IS '프로젝트 ID';
COMMENT ON COLUMN T_JS_STD_WORD.CHG_SE       IS '구분 (NEW 신규, MODIFY 변경, DELETE 삭제)';
COMMENT ON COLUMN T_JS_STD_WORD.STTS_CD      IS '상태 (USE 사용, DEPRECATED 폐기예정, DISUSE 폐기)';
COMMENT ON COLUMN T_JS_STD_WORD.LTST_YN      IS '최신 차수 여부 (조회는 Y 만, 이전 차수는 N 으로 내리고 보관)';
COMMENT ON COLUMN T_JS_STD_WORD.WORD_NM      IS '단어명';
COMMENT ON COLUMN T_JS_STD_WORD.ENG_NM       IS '영문명';
COMMENT ON COLUMN T_JS_STD_WORD.ENG_ABBR_NM  IS '영문약어명';
COMMENT ON COLUMN T_JS_STD_WORD.WORD_DC      IS '단어 설명';
COMMENT ON COLUMN T_JS_STD_WORD.WORD_SE      IS '형태 (명사 / 접미사 / 접두사)';
COMMENT ON COLUMN T_JS_STD_WORD.FRM_WORD_YN  IS '형식단어(분류어) 여부';
COMMENT ON COLUMN T_JS_STD_WORD.RPLC_WORD_ID IS '대체 단어 ID (폐기예정 · 폐기 시 안내)';
COMMENT ON COLUMN T_JS_STD_WORD.APLCN_DT     IS '반영 일시 (이 차수가 확정된 시각)';
COMMENT ON COLUMN T_JS_STD_WORD.CHG_RSN      IS '변경 사유';
COMMENT ON COLUMN T_JS_STD_WORD.REQ_SN       IS '근거 신청 일련번호 (T_STD_REQ)';
COMMENT ON COLUMN T_JS_STD_WORD.REQ_ITEM_SN  IS '근거 신청 항목 순번 (T_STD_REQ_ITEM)';
COMMENT ON COLUMN T_JS_STD_WORD.IMPORT_SN    IS '근거 가져오기 일련번호 (T_STD_IMPORT)';
COMMENT ON COLUMN T_JS_STD_WORD.APRVR_ID     IS '승인자 ID';

-- ───── 표준도메인 ─────
CREATE TABLE IF NOT EXISTS T_JS_STD_DOMAIN (
    DMN_ID        VARCHAR(20)   NOT NULL,
    STD_ORDR      INTEGER       NOT NULL,
    PROJECT_ID    INTEGER       NOT NULL,
    CHG_SE        VARCHAR(10)   NOT NULL,
    STTS_CD       VARCHAR(20)   NOT NULL DEFAULT 'USE',
    LTST_YN       CHAR(1)       NOT NULL DEFAULT 'Y',
    DMN_NM        VARCHAR(100)  NOT NULL,
    DMN_ABBR      VARCHAR(50)   NOT NULL,
    DATA_TYPE     VARCHAR(50),
    DATA_LEN      INTEGER,
    DATA_SCALE    INTEGER,
    DMN_DC        VARCHAR(1000),
    DMN_GROUP_NM  VARCHAR(50),
    DMN_CL_NM     VARCHAR(100),
    STRG_FRMT     VARCHAR(100),
    EXPRS_FRMT    VARCHAR(200),
    UNIT_NM       VARCHAR(50),
    ALWNC_VL      VARCHAR(500),
    PRVC_YN       CHAR(1)       NOT NULL DEFAULT 'N',
    ENCPT_YN      CHAR(1)       NOT NULL DEFAULT 'N',
    APLCN_DT      TIMESTAMP     NOT NULL DEFAULT NOW(),
    CHG_RSN       VARCHAR(500),
    REQ_SN        BIGINT,
    REQ_ITEM_SN   INTEGER,
    IMPORT_SN     BIGINT,
    APRVR_ID      VARCHAR(100),
    CRT_DT        TIMESTAMP     NOT NULL DEFAULT NOW(),
    CREATR_ID     VARCHAR(100),
    MDFCN_DT      TIMESTAMP,
    MDFR_ID       VARCHAR(100),
    CONSTRAINT PK_JS_STD_DOMAIN PRIMARY KEY (DMN_ID, STD_ORDR),
    CONSTRAINT FK_JS_STD_DOMAIN_PROJECT FOREIGN KEY (PROJECT_ID) REFERENCES T_PROJECT (PROJECT_ID),
    CONSTRAINT CK_JS_STD_DOMAIN_SE CHECK (
        CHG_SE IN ('NEW', 'MODIFY', 'DELETE')
        AND STTS_CD IN ('USE', 'DEPRECATED', 'DISUSE')
        AND LTST_YN IN ('Y', 'N')
        AND PRVC_YN IN ('Y', 'N')
        AND ENCPT_YN IN ('Y', 'N')
        AND STD_ORDR >= 1
    )
);

CREATE UNIQUE INDEX IF NOT EXISTS UX_JS_STD_DOMAIN_LTST ON T_JS_STD_DOMAIN (DMN_ID) WHERE LTST_YN = 'Y';
CREATE UNIQUE INDEX IF NOT EXISTS UX_JS_STD_DOMAIN_NM ON T_JS_STD_DOMAIN (PROJECT_ID, DMN_NM) WHERE LTST_YN = 'Y' AND STTS_CD <> 'DISUSE';
CREATE INDEX IF NOT EXISTS IX_JS_STD_DOMAIN_ABBR ON T_JS_STD_DOMAIN (PROJECT_ID, UPPER(DMN_ABBR)) WHERE LTST_YN = 'Y';

COMMENT ON TABLE  T_JS_STD_DOMAIN              IS '프로젝트 표준도메인 (확정 영역, 차수 이력)';
COMMENT ON COLUMN T_JS_STD_DOMAIN.DMN_ID       IS '도메인 ID (작업 영역 T_STD_DOMAIN.DMN_ID 와 같음)';
COMMENT ON COLUMN T_JS_STD_DOMAIN.STD_ORDR     IS '차수 (1 부터, 승인할 때마다 + 1)';
COMMENT ON COLUMN T_JS_STD_DOMAIN.PROJECT_ID   IS '프로젝트 ID';
COMMENT ON COLUMN T_JS_STD_DOMAIN.CHG_SE       IS '구분 (NEW 신규, MODIFY 변경, DELETE 삭제)';
COMMENT ON COLUMN T_JS_STD_DOMAIN.STTS_CD      IS '상태 (USE 사용, DEPRECATED 폐기예정, DISUSE 폐기)';
COMMENT ON COLUMN T_JS_STD_DOMAIN.LTST_YN      IS '최신 차수 여부 (조회는 Y 만, 이전 차수는 N 으로 내리고 보관)';
COMMENT ON COLUMN T_JS_STD_DOMAIN.DMN_NM       IS '도메인명 (예: 금액N15, 명V100)';
COMMENT ON COLUMN T_JS_STD_DOMAIN.DMN_ABBR     IS '분류어 (NM, AMT, CD ...). 같은 분류어에 길이별 도메인이 여러 개일 수 있다';
COMMENT ON COLUMN T_JS_STD_DOMAIN.DATA_TYPE    IS '데이터 타입 (표시용 전체 타입. 예: VARCHAR(100))';
COMMENT ON COLUMN T_JS_STD_DOMAIN.DATA_LEN     IS '데이터 길이';
COMMENT ON COLUMN T_JS_STD_DOMAIN.DATA_SCALE   IS '데이터 소수점 길이';
COMMENT ON COLUMN T_JS_STD_DOMAIN.DMN_DC       IS '도메인 설명';
COMMENT ON COLUMN T_JS_STD_DOMAIN.DMN_GROUP_NM IS '도메인 그룹 (금액, 코드, 수 ...)';
COMMENT ON COLUMN T_JS_STD_DOMAIN.DMN_CL_NM    IS '도메인 분류명 (가격, 금액 ...)';
COMMENT ON COLUMN T_JS_STD_DOMAIN.STRG_FRMT    IS '저장 형식';
COMMENT ON COLUMN T_JS_STD_DOMAIN.EXPRS_FRMT   IS '표현 형식';
COMMENT ON COLUMN T_JS_STD_DOMAIN.UNIT_NM      IS '단위';
COMMENT ON COLUMN T_JS_STD_DOMAIN.ALWNC_VL     IS '허용값';
COMMENT ON COLUMN T_JS_STD_DOMAIN.PRVC_YN      IS '개인정보 여부';
COMMENT ON COLUMN T_JS_STD_DOMAIN.ENCPT_YN     IS '암호화 여부';
COMMENT ON COLUMN T_JS_STD_DOMAIN.APLCN_DT     IS '반영 일시 (이 차수가 확정된 시각)';
COMMENT ON COLUMN T_JS_STD_DOMAIN.CHG_RSN      IS '변경 사유';
COMMENT ON COLUMN T_JS_STD_DOMAIN.REQ_SN       IS '근거 신청 일련번호 (T_STD_REQ)';
COMMENT ON COLUMN T_JS_STD_DOMAIN.REQ_ITEM_SN  IS '근거 신청 항목 순번 (T_STD_REQ_ITEM)';
COMMENT ON COLUMN T_JS_STD_DOMAIN.IMPORT_SN    IS '근거 가져오기 일련번호 (T_STD_IMPORT)';
COMMENT ON COLUMN T_JS_STD_DOMAIN.APRVR_ID     IS '승인자 ID';

-- ───── 표준용어 ─────
CREATE TABLE IF NOT EXISTS T_JS_STD_TERM (
    TERM_ID       VARCHAR(20)   NOT NULL,
    STD_ORDR      INTEGER       NOT NULL,
    PROJECT_ID    INTEGER       NOT NULL,
    CHG_SE        VARCHAR(10)   NOT NULL,
    STTS_CD       VARCHAR(20)   NOT NULL DEFAULT 'USE',
    LTST_YN       CHAR(1)       NOT NULL DEFAULT 'Y',
    TERM_NM       VARCHAR(200)  NOT NULL,
    ENG_ABBR_NM   VARCHAR(100)  NOT NULL,
    DMN_ID        VARCHAR(20),
    CMPS_WORD_NM  VARCHAR(500),
    TERM_DC       VARCHAR(1000),
    PRVC_YN       CHAR(1)       NOT NULL DEFAULT 'N',
    ENCPT_YN      CHAR(1)       NOT NULL DEFAULT 'N',
    ALWNC_VL      VARCHAR(500),
    APLCN_DT      TIMESTAMP     NOT NULL DEFAULT NOW(),
    CHG_RSN       VARCHAR(500),
    REQ_SN        BIGINT,
    REQ_ITEM_SN   INTEGER,
    IMPORT_SN     BIGINT,
    APRVR_ID      VARCHAR(100),
    CRT_DT        TIMESTAMP     NOT NULL DEFAULT NOW(),
    CREATR_ID     VARCHAR(100),
    MDFCN_DT      TIMESTAMP,
    MDFR_ID       VARCHAR(100),
    CONSTRAINT PK_JS_STD_TERM PRIMARY KEY (TERM_ID, STD_ORDR),
    CONSTRAINT FK_JS_STD_TERM_PROJECT FOREIGN KEY (PROJECT_ID) REFERENCES T_PROJECT (PROJECT_ID),
    CONSTRAINT CK_JS_STD_TERM_SE CHECK (
        CHG_SE IN ('NEW', 'MODIFY', 'DELETE')
        AND STTS_CD IN ('USE', 'DEPRECATED', 'DISUSE')
        AND LTST_YN IN ('Y', 'N')
        AND PRVC_YN IN ('Y', 'N')
        AND ENCPT_YN IN ('Y', 'N')
        AND STD_ORDR >= 1
    )
);

CREATE UNIQUE INDEX IF NOT EXISTS UX_JS_STD_TERM_LTST ON T_JS_STD_TERM (TERM_ID) WHERE LTST_YN = 'Y';
CREATE UNIQUE INDEX IF NOT EXISTS UX_JS_STD_TERM_ABBR ON T_JS_STD_TERM (PROJECT_ID, UPPER(ENG_ABBR_NM)) WHERE LTST_YN = 'Y' AND STTS_CD <> 'DISUSE';
CREATE INDEX IF NOT EXISTS IX_JS_STD_TERM_PROJECT ON T_JS_STD_TERM (PROJECT_ID, LTST_YN);
CREATE INDEX IF NOT EXISTS IX_JS_STD_TERM_NM_TRGM ON T_JS_STD_TERM USING GIN (TERM_NM GIN_TRGM_OPS);

COMMENT ON TABLE  T_JS_STD_TERM              IS '프로젝트 표준용어 (확정 영역, 차수 이력)';
COMMENT ON COLUMN T_JS_STD_TERM.TERM_ID      IS '용어 ID (작업 영역 T_STD_TERM.TERM_ID 와 같음)';
COMMENT ON COLUMN T_JS_STD_TERM.STD_ORDR     IS '차수 (1 부터, 승인할 때마다 + 1)';
COMMENT ON COLUMN T_JS_STD_TERM.PROJECT_ID   IS '프로젝트 ID';
COMMENT ON COLUMN T_JS_STD_TERM.CHG_SE       IS '구분 (NEW 신규, MODIFY 변경, DELETE 삭제)';
COMMENT ON COLUMN T_JS_STD_TERM.STTS_CD      IS '상태 (USE 사용, DEPRECATED 폐기예정, DISUSE 폐기)';
COMMENT ON COLUMN T_JS_STD_TERM.LTST_YN      IS '최신 차수 여부 (조회는 Y 만, 이전 차수는 N 으로 내리고 보관)';
COMMENT ON COLUMN T_JS_STD_TERM.TERM_NM      IS '용어명';
COMMENT ON COLUMN T_JS_STD_TERM.ENG_ABBR_NM  IS '영문약어명 (컬럼명)';
COMMENT ON COLUMN T_JS_STD_TERM.DMN_ID       IS '도메인 ID (T_JS_STD_DOMAIN 최신 차수)';
COMMENT ON COLUMN T_JS_STD_TERM.CMPS_WORD_NM IS '구성 단어 (예: 고객+등록+일시)';
COMMENT ON COLUMN T_JS_STD_TERM.TERM_DC      IS '용어 설명';
COMMENT ON COLUMN T_JS_STD_TERM.PRVC_YN      IS '개인정보 여부';
COMMENT ON COLUMN T_JS_STD_TERM.ENCPT_YN     IS '암호화 여부';
COMMENT ON COLUMN T_JS_STD_TERM.ALWNC_VL     IS '허용값';
COMMENT ON COLUMN T_JS_STD_TERM.APLCN_DT     IS '반영 일시 (이 차수가 확정된 시각)';
COMMENT ON COLUMN T_JS_STD_TERM.CHG_RSN      IS '변경 사유';
COMMENT ON COLUMN T_JS_STD_TERM.REQ_SN       IS '근거 신청 일련번호 (T_STD_REQ)';
COMMENT ON COLUMN T_JS_STD_TERM.REQ_ITEM_SN  IS '근거 신청 항목 순번 (T_STD_REQ_ITEM)';
COMMENT ON COLUMN T_JS_STD_TERM.IMPORT_SN    IS '근거 가져오기 일련번호 (T_STD_IMPORT)';
COMMENT ON COLUMN T_JS_STD_TERM.APRVR_ID     IS '승인자 ID';

-- ───── 최신 차수 조회 뷰 (/조회 · 용어 검증 · DDL 생성 기준) ─────
CREATE OR REPLACE VIEW V_JS_STD_WORD AS
SELECT * FROM T_JS_STD_WORD WHERE LTST_YN = 'Y';

CREATE OR REPLACE VIEW V_JS_STD_DOMAIN AS
SELECT * FROM T_JS_STD_DOMAIN WHERE LTST_YN = 'Y';

CREATE OR REPLACE VIEW V_JS_STD_TERM AS
SELECT * FROM T_JS_STD_TERM WHERE LTST_YN = 'Y';

COMMENT ON VIEW V_JS_STD_WORD   IS '프로젝트 표준단어 최신 차수';
COMMENT ON VIEW V_JS_STD_DOMAIN IS '프로젝트 표준도메인 최신 차수';
COMMENT ON VIEW V_JS_STD_TERM   IS '프로젝트 표준용어 최신 차수';

COMMIT;

-- 확인 : 단어 하나의 차수 이력
-- SELECT WORD_ID, STD_ORDR, CHG_SE, STTS_CD, LTST_YN, ENG_ABBR_NM, APLCN_DT FROM T_JS_STD_WORD WHERE WORD_ID = 'W0114' ORDER BY STD_ORDR;


-- ═════════════════════════════════════════════════════════
-- [13] 용어 컬럼 정리 (MOIS 내보내기 기준) · 확정 영역 키에 PROJECT_ID
--   상태 : 미적용 (2026-10-28 작성)
-- ═════════════════════════════════════════════════════════
-- 1. 표준용어 : 공통표준용어_MOIS.xlsx (시트 TERM) 기준으로 [8] 과 같은 원칙으로 정리한다
--      29 → 23 컬럼
--      삭제 : ENACT_ORDR, RVSN_SE_NM, RVSN_ARTCL, RVSN_RSN (행정안전부 버전 이력),
--             CMN_STD_MPNG_YN (기후부 전용, 원천 값 전부 'N'), CMN_STD_TERM_NM (기후부 전용)
--      유지 : 용어명 · 설명 · 영문약어명 · 도메인 · 허용값 · 저장형식 · 표현형식 · 행정표준코드명 · 소관기관명 · 이음동의어(SYN_LIST)
--      가져오기 복사 쿼리(StdImportDao.xml copyTerm)는 함께 수정
-- 2. 확정 영역 용어에 작업 영역과 같은 형식 컬럼 추가 (저장형식 · 표현형식 · 행정표준코드명 · 소관기관명)
-- 3. 확정 영역 키에 PROJECT_ID 포함
--      [12] 의 PK (ID, 차수) 로는 같은 MOIS 원천 행을 여러 프로젝트에 넣을 수 없다
--      → PK (PROJECT_ID, ID, 차수), 최신 차수 유니크 (PROJECT_ID, ID)
--      공유 DB 는 MOIS 일괄 등록 스크립트로 이미 바뀌어 있다. 여러 번 실행해도 된다
--   사전 조건 : [8] · [12] 적용
BEGIN;

-- ───── 1. 표준용어 컬럼 정리 ─────
ALTER TABLE T_STD_TERM
    DROP COLUMN IF EXISTS ENACT_ORDR,
    DROP COLUMN IF EXISTS RVSN_SE_NM,
    DROP COLUMN IF EXISTS RVSN_ARTCL,
    DROP COLUMN IF EXISTS RVSN_RSN,
    DROP COLUMN IF EXISTS CMN_STD_MPNG_YN,
    DROP COLUMN IF EXISTS CMN_STD_TERM_NM;

COMMENT ON COLUMN T_STD_TERM.STTS_CD IS '상태 (USE 사용, DEPRECATED 폐기예정, VERIFY 검토). 원천 사전의 폐기는 DEPRECATED';
COMMENT ON COLUMN T_STD_TERM.USE_YN  IS '사용 여부 (최신 원천 내보내기 파일에 없는 원천 행은 N)';

-- ───── 2. 확정 영역 용어 형식 컬럼 ─────
ALTER TABLE T_JS_STD_TERM
    ADD COLUMN IF NOT EXISTS STRG_FRMT       VARCHAR(100),
    ADD COLUMN IF NOT EXISTS EXPRS_FRMT      VARCHAR(200),
    ADD COLUMN IF NOT EXISTS ADMIN_STD_CD_NM VARCHAR(100),
    ADD COLUMN IF NOT EXISTS JRSDC_INST_NM   VARCHAR(100);

COMMENT ON COLUMN T_JS_STD_TERM.STRG_FRMT       IS '저장 형식';
COMMENT ON COLUMN T_JS_STD_TERM.EXPRS_FRMT      IS '표현 형식';
COMMENT ON COLUMN T_JS_STD_TERM.ADMIN_STD_CD_NM IS '행정표준 코드명';
COMMENT ON COLUMN T_JS_STD_TERM.JRSDC_INST_NM   IS '소관 기관명';

-- ───── 3. 확정 영역 키에 PROJECT_ID ─────
ALTER TABLE T_JS_STD_WORD   DROP CONSTRAINT IF EXISTS PK_JS_STD_WORD;
ALTER TABLE T_JS_STD_WORD   ADD CONSTRAINT PK_JS_STD_WORD   PRIMARY KEY (PROJECT_ID, WORD_ID, STD_ORDR);
ALTER TABLE T_JS_STD_TERM   DROP CONSTRAINT IF EXISTS PK_JS_STD_TERM;
ALTER TABLE T_JS_STD_TERM   ADD CONSTRAINT PK_JS_STD_TERM   PRIMARY KEY (PROJECT_ID, TERM_ID, STD_ORDR);
ALTER TABLE T_JS_STD_DOMAIN DROP CONSTRAINT IF EXISTS PK_JS_STD_DOMAIN;
ALTER TABLE T_JS_STD_DOMAIN ADD CONSTRAINT PK_JS_STD_DOMAIN PRIMARY KEY (PROJECT_ID, DMN_ID, STD_ORDR);

DROP INDEX IF EXISTS UX_JS_STD_WORD_LTST;
DROP INDEX IF EXISTS UX_JS_STD_TERM_LTST;
DROP INDEX IF EXISTS UX_JS_STD_DOMAIN_LTST;
CREATE UNIQUE INDEX UX_JS_STD_WORD_LTST   ON T_JS_STD_WORD   (PROJECT_ID, WORD_ID) WHERE LTST_YN = 'Y';
CREATE UNIQUE INDEX UX_JS_STD_TERM_LTST   ON T_JS_STD_TERM   (PROJECT_ID, TERM_ID) WHERE LTST_YN = 'Y';
CREATE UNIQUE INDEX UX_JS_STD_DOMAIN_LTST ON T_JS_STD_DOMAIN (PROJECT_ID, DMN_ID)  WHERE LTST_YN = 'Y';

COMMIT;



-- ═════════════════════════════════════════════════════════
-- [14] 공통 표준 분리 : T_CMN_STD_* (출처별 차수) · 프로젝트 사전의 출처 참조
--   상태 : 적용하지 않음 (2026-10-28 작성, 2026-11-10 보류)
--     공통 표준은 T_STD_* 에 그대로 두고 화면은 DMN_ID 조인으로 보여 주기로 했다. 백엔드 · jas-mcp 쿼리도 T_STD_* 를 읽는다
--     공통 표준의 차수 관리가 필요해지면 이 구역과 쿼리를 다시 검토한다
-- ═════════════════════════════════════════════════════════
-- 표준사전을 세 영역으로 나눈다
--   공통 표준     T_CMN_STD_* : 기후부(MCEE) · 환경공단(KECO) · 행정안전부(MOIS) · 2차(HWIS2) 원천 사전. 모든 프로젝트가 같이 보는 읽기 전용 원본
--                               sql/load_std_dic.py 로만 넣는다. 프로젝트 화면 · 승인으로는 바꾸지 않는다
--   작업 영역     T_STD_*     : 프로젝트의 신청 · 가져오기 · 검토 중인 임시 저장 (SRC_SE = 'JAS' 만)
--   프로젝트 사전 T_JS_STD_*  : 승인을 거친 프로젝트 표준 (차수 관리, [12])
--
--   공통 표준 차수
--   - 출처마다 공통 표준 파일을 받아 넣은 기준이 차수다. 따로 차수 테이블 없이 단어 · 도메인 · 용어 행의 STD_ORDR 에 몇 차인지 적는다
--     (출처별 1 부터, 새 파일을 넣을 때마다 + 1. 지금 출처의 마지막 차수 = 세 테이블 STD_ORDR 의 최댓값)
--   - 확정 영역과 같은 방식 : 새 차수를 넣을 때 바뀐 행만 그 차수의 행으로 쌓고, 이전 행은 LTST_YN = 'N' 으로 내린다
--       CHG_SE  : NEW 신규 / MODIFY 변경 / DELETE 파일에서 빠짐 (DELETE 차수는 STTS_CD = 'DISUSE')
--       STTS_CD : USE 사용 / DEPRECATED 폐기예정 / DISUSE 폐기 (원천 파일의 폐기 · 삭제 표시도 DISUSE)
--   - ID 는 출처 접두어로 출처끼리 겹치지 않는다 (MOIS-W1, MOIS-D1, MOIS-T1 ...). 같은 표준의 차수는 같은 ID 로 이어진다
--   - 조회 · 가져오기 · AI 추천은 최신 차수만 본다 → V_CMN_STD_WORD · V_CMN_STD_DOMAIN · V_CMN_STD_TERM
--
--   출처 참조 (CMN_SRC_SE · CMN_STD_ID · CMN_STD_ORDR)
--   - 공통 표준에서 가져온 작업 영역 행 · 프로젝트 사전 행에 어느 출처 몇 차의 어떤 표준을 채택했는지 남긴다 (자체 생성이면 NULL)
--   - 공통 표준이 개정되면 채택 차수와 최신 차수를 비교해 영향받는 프로젝트 표준을 찾는다 (반영은 프로젝트 관리자가 판단)
--
--   이관 (2.)
--   - 작업 영역의 원천 행(SRC_SE <> 'JAS', 2026-10-28 기준 MOIS 단어 3,281 · 도메인 126 · 용어 1,000)을 공통 표준 1차로 옮기고 작업 영역에서 지운다
--   - MOIS 일괄 등록 스크립트로 프로젝트 1 확정 영역에 넣은 원천 행(공통 표준과 같은 ID, 출처 참조 없음)도 지운다.
--     공통 표준은 프로젝트 사전이 아니다. 프로젝트에 필요한 표준은 표준사전 가져오기 · 채팅 신청으로 넣는다
--   - 옮긴 · 지운 행 수는 DBeaver 출력 탭(NOTICE)에 나온다
--
--   사전 조건 : [8] · [12] · [13] 적용
--   실행 : 1. 은 그대로, 2. 는 DO 블록이라 BEGIN ~ COMMIT 을 모두 선택하고 Alt+X (스크립트 실행)
BEGIN;

-- ───── 1-1. 공통 표준단어 ─────
CREATE TABLE IF NOT EXISTS T_CMN_STD_WORD (
    WORD_ID        VARCHAR(20)   NOT NULL,
    STD_ORDR       INTEGER       NOT NULL,
    SRC_SE         VARCHAR(10)   NOT NULL,
    CHG_SE         VARCHAR(10)   NOT NULL,
    STTS_CD        VARCHAR(20)   NOT NULL DEFAULT 'USE',
    LTST_YN        CHAR(1)       NOT NULL DEFAULT 'Y',
    SRC_NO         INTEGER,
    WORD_NM        VARCHAR(100)  NOT NULL,
    ENG_NM         VARCHAR(200)  NOT NULL,
    ENG_ABBR_NM    VARCHAR(50)   NOT NULL,
    WORD_DC        VARCHAR(4000),
    WORD_SE        VARCHAR(20),
    FRM_WORD_YN    CHAR(1)       NOT NULL DEFAULT 'N',
    DMN_CL_NM      VARCHAR(100),
    SYN_LIST       VARCHAR(500),
    PRHB_WORD_LIST VARCHAR(500),
    CRT_DT         TIMESTAMP     NOT NULL DEFAULT NOW(),
    CREATR_ID      VARCHAR(100),
    MDFCN_DT       TIMESTAMP,
    MDFR_ID        VARCHAR(100),
    CONSTRAINT PK_CMN_STD_WORD PRIMARY KEY (WORD_ID, STD_ORDR),
    CONSTRAINT CK_CMN_STD_WORD_SE CHECK (
        SRC_SE IN ('MCEE', 'KECO', 'MOIS', 'HWIS2')
        AND STD_ORDR >= 1
        AND CHG_SE IN ('NEW', 'MODIFY', 'DELETE')
        AND STTS_CD IN ('USE', 'DEPRECATED', 'DISUSE')
        AND LTST_YN IN ('Y', 'N')
        AND FRM_WORD_YN IN ('Y', 'N')
    )
);

CREATE UNIQUE INDEX IF NOT EXISTS UX_CMN_STD_WORD_LTST ON T_CMN_STD_WORD (WORD_ID) WHERE LTST_YN = 'Y';
CREATE INDEX IF NOT EXISTS IX_CMN_STD_WORD_SRC ON T_CMN_STD_WORD (SRC_SE, LTST_YN);
CREATE INDEX IF NOT EXISTS IX_CMN_STD_WORD_ABBR ON T_CMN_STD_WORD (UPPER(ENG_ABBR_NM)) WHERE LTST_YN = 'Y';
CREATE INDEX IF NOT EXISTS IX_CMN_STD_WORD_NM_TRGM ON T_CMN_STD_WORD USING GIN (WORD_NM GIN_TRGM_OPS);

COMMENT ON TABLE  T_CMN_STD_WORD                IS '공통 표준단어 (기후부 · 환경공단 · 행정안전부 원천 사전, 출처별 차수 이력)';
COMMENT ON COLUMN T_CMN_STD_WORD.WORD_ID        IS '단어 ID (출처 접두어 포함. 예: MOIS-W1)';
COMMENT ON COLUMN T_CMN_STD_WORD.STD_ORDR       IS '차수 (출처별 1 부터, 공통 표준 파일을 새로 넣을 때마다 + 1)';
COMMENT ON COLUMN T_CMN_STD_WORD.SRC_SE         IS '출처 (MCEE 기후부, KECO 환경공단, MOIS 행정안전부, HWIS2 2차)';
COMMENT ON COLUMN T_CMN_STD_WORD.CHG_SE         IS '구분 (NEW 신규, MODIFY 변경, DELETE 파일에서 빠짐)';
COMMENT ON COLUMN T_CMN_STD_WORD.STTS_CD        IS '상태 (USE 사용, DEPRECATED 폐기예정, DISUSE 폐기)';
COMMENT ON COLUMN T_CMN_STD_WORD.LTST_YN        IS '최신 차수 여부 (조회는 Y 만)';
COMMENT ON COLUMN T_CMN_STD_WORD.SRC_NO         IS '출처 내 번호 (ID 의 숫자)';
COMMENT ON COLUMN T_CMN_STD_WORD.WORD_NM        IS '단어명';
COMMENT ON COLUMN T_CMN_STD_WORD.ENG_NM         IS '영문명';
COMMENT ON COLUMN T_CMN_STD_WORD.ENG_ABBR_NM    IS '영문약어명';
COMMENT ON COLUMN T_CMN_STD_WORD.WORD_DC        IS '단어 설명';
COMMENT ON COLUMN T_CMN_STD_WORD.WORD_SE        IS '형태 (명사 / 접미사 / 접두사)';
COMMENT ON COLUMN T_CMN_STD_WORD.FRM_WORD_YN    IS '형식단어(분류어) 여부';
COMMENT ON COLUMN T_CMN_STD_WORD.DMN_CL_NM      IS '도메인 분류명';
COMMENT ON COLUMN T_CMN_STD_WORD.SYN_LIST       IS '이음동의어 목록';
COMMENT ON COLUMN T_CMN_STD_WORD.PRHB_WORD_LIST IS '금칙어 목록';

-- ───── 1-2. 공통 표준도메인 ─────
CREATE TABLE IF NOT EXISTS T_CMN_STD_DOMAIN (
    DMN_ID        VARCHAR(20)   NOT NULL,
    STD_ORDR      INTEGER       NOT NULL,
    SRC_SE        VARCHAR(10)   NOT NULL,
    CHG_SE        VARCHAR(10)   NOT NULL,
    STTS_CD       VARCHAR(20)   NOT NULL DEFAULT 'USE',
    LTST_YN       CHAR(1)       NOT NULL DEFAULT 'Y',
    SRC_NO        INTEGER,
    DMN_NM        VARCHAR(100)  NOT NULL,
    DMN_ABBR      VARCHAR(500),
    DATA_TYPE     VARCHAR(50),
    DATA_LEN      INTEGER,
    DATA_SCALE    INTEGER,
    DMN_DC        VARCHAR(1000),
    DMN_GROUP_NM  VARCHAR(50),
    DMN_CL_NM     VARCHAR(100),
    STRG_FRMT     VARCHAR(100),
    EXPRS_FRMT    VARCHAR(200),
    UNIT_NM       VARCHAR(50),
    ALWNC_VL      VARCHAR(500),
    PRVC_YN       CHAR(1)       NOT NULL DEFAULT 'N',
    ENCPT_YN      CHAR(1)       NOT NULL DEFAULT 'N',
    CRT_DT        TIMESTAMP     NOT NULL DEFAULT NOW(),
    CREATR_ID     VARCHAR(100),
    MDFCN_DT      TIMESTAMP,
    MDFR_ID       VARCHAR(100),
    CONSTRAINT PK_CMN_STD_DOMAIN PRIMARY KEY (DMN_ID, STD_ORDR),
    CONSTRAINT CK_CMN_STD_DOMAIN_SE CHECK (
        SRC_SE IN ('MCEE', 'KECO', 'MOIS', 'HWIS2')
        AND STD_ORDR >= 1
        AND CHG_SE IN ('NEW', 'MODIFY', 'DELETE')
        AND STTS_CD IN ('USE', 'DEPRECATED', 'DISUSE')
        AND LTST_YN IN ('Y', 'N')
        AND PRVC_YN IN ('Y', 'N')
        AND ENCPT_YN IN ('Y', 'N')
    )
);

CREATE UNIQUE INDEX IF NOT EXISTS UX_CMN_STD_DOMAIN_LTST ON T_CMN_STD_DOMAIN (DMN_ID) WHERE LTST_YN = 'Y';
CREATE INDEX IF NOT EXISTS IX_CMN_STD_DOMAIN_NM ON T_CMN_STD_DOMAIN (SRC_SE, DMN_NM) WHERE LTST_YN = 'Y';

COMMENT ON TABLE  T_CMN_STD_DOMAIN              IS '공통 표준도메인 (기후부 · 환경공단 · 행정안전부 원천 사전, 출처별 차수 이력)';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.DMN_ID       IS '도메인 ID (출처 접두어 포함. 예: MOIS-D1)';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.STD_ORDR     IS '차수 (출처별 1 부터, 공통 표준 파일을 새로 넣을 때마다 + 1)';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.SRC_SE       IS '출처 (MCEE 기후부, KECO 환경공단, MOIS 행정안전부, HWIS2 2차)';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.CHG_SE       IS '구분 (NEW 신규, MODIFY 변경, DELETE 파일에서 빠짐)';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.STTS_CD      IS '상태 (USE 사용, DEPRECATED 폐기예정, DISUSE 폐기)';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.LTST_YN      IS '최신 차수 여부 (조회는 Y 만)';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.SRC_NO       IS '출처 내 번호 (ID 의 숫자)';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.DMN_NM       IS '도메인명 (예: 금액N15, 명V100)';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.DMN_ABBR     IS '분류어 (도메인 분류명과 같은 형식단어의 영문약어, 못 찾으면 NULL)';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.DATA_TYPE    IS '데이터 타입 (표시용 전체 타입. 예: VARCHAR(100))';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.DATA_LEN     IS '데이터 길이';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.DATA_SCALE   IS '데이터 소수점 길이';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.DMN_DC       IS '도메인 설명';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.DMN_GROUP_NM IS '도메인 그룹 (금액, 코드, 수 ...)';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.DMN_CL_NM    IS '도메인 분류명 (가격, 금액 ...)';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.STRG_FRMT    IS '저장 형식';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.EXPRS_FRMT   IS '표현 형식';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.UNIT_NM      IS '단위';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.ALWNC_VL     IS '허용값';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.PRVC_YN      IS '개인정보 여부';
COMMENT ON COLUMN T_CMN_STD_DOMAIN.ENCPT_YN     IS '암호화 여부';

-- ───── 1-3. 공통 표준용어 ─────
CREATE TABLE IF NOT EXISTS T_CMN_STD_TERM (
    TERM_ID         VARCHAR(20)   NOT NULL,
    STD_ORDR        INTEGER       NOT NULL,
    SRC_SE          VARCHAR(10)   NOT NULL,
    CHG_SE          VARCHAR(10)   NOT NULL,
    STTS_CD         VARCHAR(20)   NOT NULL DEFAULT 'USE',
    LTST_YN         CHAR(1)       NOT NULL DEFAULT 'Y',
    SRC_NO          INTEGER,
    TERM_NM         VARCHAR(200)  NOT NULL,
    ENG_ABBR_NM     VARCHAR(100)  NOT NULL,
    DMN_ID          VARCHAR(20),
    CMPS_WORD_NM    VARCHAR(500),
    TERM_DC         VARCHAR(1000),
    PRVC_YN         CHAR(1)       NOT NULL DEFAULT 'N',
    ENCPT_YN        CHAR(1)       NOT NULL DEFAULT 'N',
    ALWNC_VL        VARCHAR(500),
    STRG_FRMT       VARCHAR(100),
    EXPRS_FRMT      VARCHAR(200),
    ADMIN_STD_CD_NM VARCHAR(100),
    JRSDC_INST_NM   VARCHAR(100),
    SYN_LIST        VARCHAR(500),
    CRT_DT          TIMESTAMP     NOT NULL DEFAULT NOW(),
    CREATR_ID       VARCHAR(100),
    MDFCN_DT        TIMESTAMP,
    MDFR_ID         VARCHAR(100),
    CONSTRAINT PK_CMN_STD_TERM PRIMARY KEY (TERM_ID, STD_ORDR),
    CONSTRAINT CK_CMN_STD_TERM_SE CHECK (
        SRC_SE IN ('MCEE', 'KECO', 'MOIS', 'HWIS2')
        AND STD_ORDR >= 1
        AND CHG_SE IN ('NEW', 'MODIFY', 'DELETE')
        AND STTS_CD IN ('USE', 'DEPRECATED', 'DISUSE')
        AND LTST_YN IN ('Y', 'N')
        AND PRVC_YN IN ('Y', 'N')
        AND ENCPT_YN IN ('Y', 'N')
    )
);

CREATE UNIQUE INDEX IF NOT EXISTS UX_CMN_STD_TERM_LTST ON T_CMN_STD_TERM (TERM_ID) WHERE LTST_YN = 'Y';
CREATE INDEX IF NOT EXISTS IX_CMN_STD_TERM_SRC ON T_CMN_STD_TERM (SRC_SE, LTST_YN);
CREATE INDEX IF NOT EXISTS IX_CMN_STD_TERM_ABBR ON T_CMN_STD_TERM (UPPER(ENG_ABBR_NM)) WHERE LTST_YN = 'Y';
CREATE INDEX IF NOT EXISTS IX_CMN_STD_TERM_NM_TRGM ON T_CMN_STD_TERM USING GIN (TERM_NM GIN_TRGM_OPS);

COMMENT ON TABLE  T_CMN_STD_TERM                 IS '공통 표준용어 (기후부 · 환경공단 · 행정안전부 원천 사전, 출처별 차수 이력)';
COMMENT ON COLUMN T_CMN_STD_TERM.TERM_ID         IS '용어 ID (출처 접두어 포함. 예: MOIS-T1)';
COMMENT ON COLUMN T_CMN_STD_TERM.STD_ORDR        IS '차수 (출처별 1 부터, 공통 표준 파일을 새로 넣을 때마다 + 1)';
COMMENT ON COLUMN T_CMN_STD_TERM.SRC_SE          IS '출처 (MCEE 기후부, KECO 환경공단, MOIS 행정안전부, HWIS2 2차)';
COMMENT ON COLUMN T_CMN_STD_TERM.CHG_SE          IS '구분 (NEW 신규, MODIFY 변경, DELETE 파일에서 빠짐)';
COMMENT ON COLUMN T_CMN_STD_TERM.STTS_CD         IS '상태 (USE 사용, DEPRECATED 폐기예정, DISUSE 폐기)';
COMMENT ON COLUMN T_CMN_STD_TERM.LTST_YN         IS '최신 차수 여부 (조회는 Y 만)';
COMMENT ON COLUMN T_CMN_STD_TERM.SRC_NO          IS '출처 내 번호 (ID 의 숫자)';
COMMENT ON COLUMN T_CMN_STD_TERM.TERM_NM         IS '용어명';
COMMENT ON COLUMN T_CMN_STD_TERM.ENG_ABBR_NM     IS '영문약어명 (컬럼명)';
COMMENT ON COLUMN T_CMN_STD_TERM.DMN_ID          IS '도메인 ID (같은 출처의 T_CMN_STD_DOMAIN)';
COMMENT ON COLUMN T_CMN_STD_TERM.CMPS_WORD_NM    IS '구성 단어';
COMMENT ON COLUMN T_CMN_STD_TERM.TERM_DC         IS '용어 설명';
COMMENT ON COLUMN T_CMN_STD_TERM.PRVC_YN         IS '개인정보 여부';
COMMENT ON COLUMN T_CMN_STD_TERM.ENCPT_YN        IS '암호화 여부';
COMMENT ON COLUMN T_CMN_STD_TERM.ALWNC_VL        IS '허용값';
COMMENT ON COLUMN T_CMN_STD_TERM.STRG_FRMT       IS '저장 형식';
COMMENT ON COLUMN T_CMN_STD_TERM.EXPRS_FRMT      IS '표현 형식';
COMMENT ON COLUMN T_CMN_STD_TERM.ADMIN_STD_CD_NM IS '행정표준 코드명';
COMMENT ON COLUMN T_CMN_STD_TERM.JRSDC_INST_NM   IS '소관 기관명';
COMMENT ON COLUMN T_CMN_STD_TERM.SYN_LIST        IS '용어 이음동의어 목록';

-- ───── 1-4. 최신 차수 조회 뷰 (표준단어 · 표준용어 관리 조회, 표준사전 가져오기, AI 추천 기준) ─────
CREATE OR REPLACE VIEW V_CMN_STD_WORD AS
SELECT * FROM T_CMN_STD_WORD WHERE LTST_YN = 'Y';

CREATE OR REPLACE VIEW V_CMN_STD_DOMAIN AS
SELECT * FROM T_CMN_STD_DOMAIN WHERE LTST_YN = 'Y';

CREATE OR REPLACE VIEW V_CMN_STD_TERM AS
SELECT * FROM T_CMN_STD_TERM WHERE LTST_YN = 'Y';

COMMENT ON VIEW V_CMN_STD_WORD   IS '공통 표준단어 최신 차수';
COMMENT ON VIEW V_CMN_STD_DOMAIN IS '공통 표준도메인 최신 차수';
COMMENT ON VIEW V_CMN_STD_TERM   IS '공통 표준용어 최신 차수';

-- ───── 1-5. 출처 참조 : 작업 영역 · 프로젝트 사전 ─────
ALTER TABLE T_STD_WORD      ADD COLUMN IF NOT EXISTS CMN_SRC_SE VARCHAR(10), ADD COLUMN IF NOT EXISTS CMN_STD_ID VARCHAR(20), ADD COLUMN IF NOT EXISTS CMN_STD_ORDR INTEGER;
ALTER TABLE T_STD_DOMAIN    ADD COLUMN IF NOT EXISTS CMN_SRC_SE VARCHAR(10), ADD COLUMN IF NOT EXISTS CMN_STD_ID VARCHAR(20), ADD COLUMN IF NOT EXISTS CMN_STD_ORDR INTEGER;
ALTER TABLE T_STD_TERM      ADD COLUMN IF NOT EXISTS CMN_SRC_SE VARCHAR(10), ADD COLUMN IF NOT EXISTS CMN_STD_ID VARCHAR(20), ADD COLUMN IF NOT EXISTS CMN_STD_ORDR INTEGER;
ALTER TABLE T_JS_STD_WORD   ADD COLUMN IF NOT EXISTS CMN_SRC_SE VARCHAR(10), ADD COLUMN IF NOT EXISTS CMN_STD_ID VARCHAR(20), ADD COLUMN IF NOT EXISTS CMN_STD_ORDR INTEGER;
ALTER TABLE T_JS_STD_DOMAIN ADD COLUMN IF NOT EXISTS CMN_SRC_SE VARCHAR(10), ADD COLUMN IF NOT EXISTS CMN_STD_ID VARCHAR(20), ADD COLUMN IF NOT EXISTS CMN_STD_ORDR INTEGER;
ALTER TABLE T_JS_STD_TERM   ADD COLUMN IF NOT EXISTS CMN_SRC_SE VARCHAR(10), ADD COLUMN IF NOT EXISTS CMN_STD_ID VARCHAR(20), ADD COLUMN IF NOT EXISTS CMN_STD_ORDR INTEGER;

CREATE INDEX IF NOT EXISTS IX_STD_WORD_CMN      ON T_STD_WORD      (CMN_STD_ID) WHERE CMN_STD_ID IS NOT NULL;
CREATE INDEX IF NOT EXISTS IX_STD_DOMAIN_CMN    ON T_STD_DOMAIN    (CMN_STD_ID) WHERE CMN_STD_ID IS NOT NULL;
CREATE INDEX IF NOT EXISTS IX_STD_TERM_CMN      ON T_STD_TERM      (CMN_STD_ID) WHERE CMN_STD_ID IS NOT NULL;
CREATE INDEX IF NOT EXISTS IX_JS_STD_WORD_CMN   ON T_JS_STD_WORD   (CMN_STD_ID) WHERE CMN_STD_ID IS NOT NULL;
CREATE INDEX IF NOT EXISTS IX_JS_STD_DOMAIN_CMN ON T_JS_STD_DOMAIN (CMN_STD_ID) WHERE CMN_STD_ID IS NOT NULL;
CREATE INDEX IF NOT EXISTS IX_JS_STD_TERM_CMN   ON T_JS_STD_TERM   (CMN_STD_ID) WHERE CMN_STD_ID IS NOT NULL;

COMMENT ON COLUMN T_STD_WORD.CMN_SRC_SE        IS '채택한 공통 표준 출처 (자체 생성이면 NULL)';
COMMENT ON COLUMN T_STD_WORD.CMN_STD_ID        IS '채택한 공통 표준 ID (T_CMN_STD_WORD.WORD_ID)';
COMMENT ON COLUMN T_STD_WORD.CMN_STD_ORDR      IS '채택 당시 공통 표준 차수';
COMMENT ON COLUMN T_STD_DOMAIN.CMN_SRC_SE      IS '채택한 공통 표준 출처 (자체 생성이면 NULL)';
COMMENT ON COLUMN T_STD_DOMAIN.CMN_STD_ID      IS '채택한 공통 표준 ID (T_CMN_STD_DOMAIN.DMN_ID)';
COMMENT ON COLUMN T_STD_DOMAIN.CMN_STD_ORDR    IS '채택 당시 공통 표준 차수';
COMMENT ON COLUMN T_STD_TERM.CMN_SRC_SE        IS '채택한 공통 표준 출처 (자체 생성이면 NULL)';
COMMENT ON COLUMN T_STD_TERM.CMN_STD_ID        IS '채택한 공통 표준 ID (T_CMN_STD_TERM.TERM_ID)';
COMMENT ON COLUMN T_STD_TERM.CMN_STD_ORDR      IS '채택 당시 공통 표준 차수';
COMMENT ON COLUMN T_JS_STD_WORD.CMN_SRC_SE     IS '채택한 공통 표준 출처 (자체 생성이면 NULL)';
COMMENT ON COLUMN T_JS_STD_WORD.CMN_STD_ID     IS '채택한 공통 표준 ID (T_CMN_STD_WORD.WORD_ID)';
COMMENT ON COLUMN T_JS_STD_WORD.CMN_STD_ORDR   IS '채택 당시 공통 표준 차수';
COMMENT ON COLUMN T_JS_STD_DOMAIN.CMN_SRC_SE   IS '채택한 공통 표준 출처 (자체 생성이면 NULL)';
COMMENT ON COLUMN T_JS_STD_DOMAIN.CMN_STD_ID   IS '채택한 공통 표준 ID (T_CMN_STD_DOMAIN.DMN_ID)';
COMMENT ON COLUMN T_JS_STD_DOMAIN.CMN_STD_ORDR IS '채택 당시 공통 표준 차수';
COMMENT ON COLUMN T_JS_STD_TERM.CMN_SRC_SE     IS '채택한 공통 표준 출처 (자체 생성이면 NULL)';
COMMENT ON COLUMN T_JS_STD_TERM.CMN_STD_ID     IS '채택한 공통 표준 ID (T_CMN_STD_TERM.TERM_ID)';
COMMENT ON COLUMN T_JS_STD_TERM.CMN_STD_ORDR   IS '채택 당시 공통 표준 차수';

-- ───── 1-6. 가져오기 이력에 원본 차수 ─────
ALTER TABLE T_STD_IMPORT_ITEM ADD COLUMN IF NOT EXISTS SRC_ORDR INTEGER;
COMMENT ON COLUMN T_STD_IMPORT_ITEM.SRC_ORDR IS '가져온 공통 표준 차수 (T_CMN_STD_*.STD_ORDR)';

COMMIT;

-- ───── 2. 이관 : 작업 영역 원천 행 → 공통 표준 1차, 작업 영역 · 프로젝트 사전의 원천 행 정리 (DO 블록 안에 빈 줄 없음) ─────
BEGIN;
DO $$
DECLARE
    V_CNT INTEGER;
BEGIN
    -- 자체 표준이 원천 행을 가리키면 지울 수 없다 (용어 → 도메인, 대체 단어)
    SELECT COUNT(*) INTO V_CNT FROM T_STD_TERM T JOIN T_STD_DOMAIN D ON D.DMN_ID = T.DMN_ID WHERE T.SRC_SE = 'JAS' AND D.SRC_SE <> 'JAS';
    IF V_CNT > 0 THEN RAISE EXCEPTION '원천 도메인을 쓰는 자체 용어가 %건 있습니다. 먼저 자체 도메인으로 바꾸세요', V_CNT; END IF;
    SELECT COUNT(*) INTO V_CNT FROM T_STD_WORD W JOIN T_STD_WORD R ON R.WORD_ID = W.RPLC_WORD_ID WHERE W.SRC_SE = 'JAS' AND R.SRC_SE <> 'JAS';
    IF V_CNT > 0 THEN RAISE EXCEPTION '원천 단어를 대체 단어로 쓰는 자체 단어가 %건 있습니다', V_CNT; END IF;
    -- 도메인 (원천 파일의 폐기는 USE_YN = 'N' 으로 들어와 있다 → DISUSE)
    INSERT INTO T_CMN_STD_DOMAIN (
        DMN_ID, STD_ORDR, SRC_SE, CHG_SE, STTS_CD, LTST_YN, SRC_NO, DMN_NM, DMN_ABBR, DATA_TYPE, DATA_LEN, DATA_SCALE, DMN_DC
        , DMN_GROUP_NM, DMN_CL_NM, STRG_FRMT, EXPRS_FRMT, UNIT_NM, ALWNC_VL, PRVC_YN, ENCPT_YN, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID
    )
    SELECT
        D.DMN_ID, 1, D.SRC_SE, 'NEW', CASE WHEN D.USE_YN = 'Y' THEN 'USE' ELSE 'DISUSE' END, 'Y', D.SRC_NO, D.DMN_NM, NULLIF(D.DMN_ABBR, '')
        , D.DATA_TYPE, D.DATA_LEN, D.DATA_SCALE, D.DMN_DC, D.DMN_GROUP_NM, D.DMN_CL_NM, D.STRG_FRMT, D.EXPRS_FRMT, D.UNIT_NM, D.ALWNC_VL
        , D.PRVC_YN, D.ENCPT_YN, D.CRT_DT, D.CREATR_ID, D.MDFCN_DT, D.MDFR_ID
    FROM T_STD_DOMAIN D
    WHERE D.SRC_SE <> 'JAS'
    ON CONFLICT (DMN_ID, STD_ORDR) DO NOTHING;
    GET DIAGNOSTICS V_CNT = ROW_COUNT;
    RAISE NOTICE '공통 표준 도메인 % 건 이관', V_CNT;
    -- 단어 (원천 파일의 폐기는 STTS_CD = 'DEPRECATED' 로 들어와 있다 → DISUSE)
    INSERT INTO T_CMN_STD_WORD (
        WORD_ID, STD_ORDR, SRC_SE, CHG_SE, STTS_CD, LTST_YN, SRC_NO, WORD_NM, ENG_NM, ENG_ABBR_NM, WORD_DC, WORD_SE, FRM_WORD_YN
        , DMN_CL_NM, SYN_LIST, PRHB_WORD_LIST, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID
    )
    SELECT
        W.WORD_ID, 1, W.SRC_SE, 'NEW', CASE WHEN W.USE_YN = 'Y' AND COALESCE(W.STTS_CD, 'USE') <> 'DEPRECATED' THEN 'USE' ELSE 'DISUSE' END, 'Y', W.SRC_NO
        , W.WORD_NM, W.ENG_NM, W.ENG_ABBR_NM, W.WORD_DC, W.WORD_SE, W.FRM_WORD_YN, W.DMN_CL_NM, W.SYN_LIST, W.PRHB_WORD_LIST
        , W.CRT_DT, W.CREATR_ID, W.MDFCN_DT, W.MDFR_ID
    FROM T_STD_WORD W
    WHERE W.SRC_SE <> 'JAS'
    ON CONFLICT (WORD_ID, STD_ORDR) DO NOTHING;
    GET DIAGNOSTICS V_CNT = ROW_COUNT;
    RAISE NOTICE '공통 표준 단어 % 건 이관', V_CNT;
    -- 용어
    INSERT INTO T_CMN_STD_TERM (
        TERM_ID, STD_ORDR, SRC_SE, CHG_SE, STTS_CD, LTST_YN, SRC_NO, TERM_NM, ENG_ABBR_NM, DMN_ID, CMPS_WORD_NM, TERM_DC
        , PRVC_YN, ENCPT_YN, ALWNC_VL, STRG_FRMT, EXPRS_FRMT, ADMIN_STD_CD_NM, JRSDC_INST_NM, SYN_LIST, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID
    )
    SELECT
        T.TERM_ID, 1, T.SRC_SE, 'NEW', CASE WHEN T.USE_YN = 'Y' AND T.STTS_CD <> 'DEPRECATED' THEN 'USE' ELSE 'DISUSE' END, 'Y', T.SRC_NO
        , T.TERM_NM, T.ENG_ABBR_NM, T.DMN_ID, T.CMPS_WORD_NM, T.TERM_DC, T.PRVC_YN, T.ENCPT_YN, T.ALWNC_VL, T.STRG_FRMT, T.EXPRS_FRMT
        , T.ADMIN_STD_CD_NM, T.JRSDC_INST_NM, T.SYN_LIST, T.CRT_DT, T.CREATR_ID, T.MDFCN_DT, T.MDFR_ID
    FROM T_STD_TERM T
    WHERE T.SRC_SE <> 'JAS'
    ON CONFLICT (TERM_ID, STD_ORDR) DO NOTHING;
    GET DIAGNOSTICS V_CNT = ROW_COUNT;
    RAISE NOTICE '공통 표준 용어 % 건 이관', V_CNT;
    -- 프로젝트 사전에 통째로 넣은 원천 행 (MOIS 일괄 등록 스크립트) : 공통 표준과 같은 ID 이고 출처 참조가 없는 행
    DELETE FROM T_JS_STD_TERM J WHERE J.CMN_STD_ID IS NULL AND EXISTS (SELECT 1 FROM T_CMN_STD_TERM C WHERE C.TERM_ID = J.TERM_ID);
    GET DIAGNOSTICS V_CNT = ROW_COUNT;
    RAISE NOTICE '프로젝트 사전 용어 % 건 삭제', V_CNT;
    DELETE FROM T_JS_STD_WORD J WHERE J.CMN_STD_ID IS NULL AND EXISTS (SELECT 1 FROM T_CMN_STD_WORD C WHERE C.WORD_ID = J.WORD_ID);
    GET DIAGNOSTICS V_CNT = ROW_COUNT;
    RAISE NOTICE '프로젝트 사전 단어 % 건 삭제', V_CNT;
    DELETE FROM T_JS_STD_DOMAIN J WHERE J.CMN_STD_ID IS NULL AND EXISTS (SELECT 1 FROM T_CMN_STD_DOMAIN C WHERE C.DMN_ID = J.DMN_ID);
    GET DIAGNOSTICS V_CNT = ROW_COUNT;
    RAISE NOTICE '프로젝트 사전 도메인 % 건 삭제', V_CNT;
    -- 작업 영역의 원천 행
    DELETE FROM T_STD_TERM WHERE SRC_SE <> 'JAS';
    GET DIAGNOSTICS V_CNT = ROW_COUNT;
    RAISE NOTICE '작업 영역 원천 용어 % 건 삭제', V_CNT;
    DELETE FROM T_STD_WORD WHERE SRC_SE <> 'JAS';
    GET DIAGNOSTICS V_CNT = ROW_COUNT;
    RAISE NOTICE '작업 영역 원천 단어 % 건 삭제', V_CNT;
    DELETE FROM T_STD_DOMAIN WHERE SRC_SE <> 'JAS';
    GET DIAGNOSTICS V_CNT = ROW_COUNT;
    RAISE NOTICE '작업 영역 원천 도메인 % 건 삭제', V_CNT;
END $$;
COMMIT;

-- 확인 : 출처 · 차수 · 상태별 건수 (MOIS 1차 : 단어 USE 3277 / DISUSE 4, 도메인 USE 123 / DISUSE 3, 용어 USE 1000)
-- SELECT 'WORD' AS STD_SE, SRC_SE, STD_ORDR, STTS_CD, COUNT(*) FROM T_CMN_STD_WORD GROUP BY 2, 3, 4
-- UNION ALL SELECT 'DOMAIN', SRC_SE, STD_ORDR, STTS_CD, COUNT(*) FROM T_CMN_STD_DOMAIN GROUP BY 2, 3, 4
-- UNION ALL SELECT 'TERM', SRC_SE, STD_ORDR, STTS_CD, COUNT(*) FROM T_CMN_STD_TERM GROUP BY 2, 3, 4 ORDER BY 1, 2, 3, 4;
-- 확인 : 작업 영역 · 프로젝트 사전에 원천 행이 남지 않았는지 (모두 0)
-- SELECT (SELECT COUNT(*) FROM T_STD_WORD WHERE SRC_SE <> 'JAS') + (SELECT COUNT(*) FROM T_STD_DOMAIN WHERE SRC_SE <> 'JAS') + (SELECT COUNT(*) FROM T_STD_TERM WHERE SRC_SE <> 'JAS') AS STD_SRC
--      , (SELECT COUNT(*) FROM T_JS_STD_WORD WHERE CMN_STD_ID IS NULL AND WORD_ID LIKE 'MOIS-%') AS JS_MOIS;
-- 개정 영향 : 프로젝트 사전이 채택한 차수보다 공통 표준 최신 차수가 높은 단어
-- SELECT J.PROJECT_ID, J.WORD_ID, J.WORD_NM, J.CMN_STD_ID, J.CMN_STD_ORDR, C.STD_ORDR AS LTST_ORDR, C.CHG_SE, C.STTS_CD
-- FROM V_JS_STD_WORD J JOIN V_CMN_STD_WORD C ON C.WORD_ID = J.CMN_STD_ID WHERE C.STD_ORDR > J.CMN_STD_ORDR;
