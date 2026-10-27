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
--   원천 사전 적재 : sql/load_std_dic.py (이 파일의 [3] · [8] 적용 후)
--
--   지금 공유 DB 에 실행할 것 : [3] → [6] → [7] → [8] → [9]
--     [9] 는 백엔드가 PROJECT_ID 를 넣고 거르도록 바뀐 뒤 실행 (지금 코드는 바뀌어 있음),
--     02_chat.sql 의 [6] 과 같은 시점에 실행한다 (프로젝트 키 2단계)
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
-- [8] 표준도메인 정리 : 핵심 컬럼 + 출처 부가정보(SRC_ATTR)
--   원본 : std_dic_ddl_3.sql
--   상태 : 미적용 (2026-10-27 공유 DB 확인)
-- ═════════════════════════════════════════════════════════
-- 표준사전 컬럼 정리 3 : 표준도메인을 핵심 컬럼 + 출처 부가정보(SRC_ATTR)로 나눈다
--   std_dic_ddl.sql 은 원천 사전 4개 출처(기후부 · 환경공단 · 행정안전부 · 2차)의 헤더를 합집합으로 받아
--   도메인 컬럼이 33개가 되었다. HOWS_D403_001_데이터표준사전.xlsx 도메인 6,019행 기준 채움률을 보고 정리한다
--
--   1. 삭제 (4개 출처 모두 값 0건)
--        DMN_ENG_NM, INDIV_CD_TBL_NM, UPPER_DMN_NM
--   2. SRC_ATTR(JSONB) 로 이동 (특정 출처에만 있는 원천 정보. 화면 · 로직에서 쓰지 않음)
--        도메인유형 · 코드유형명 · 코드상세유형명         : 기후부 · 환경공단
--        저장형식 · 표현형식 · 단위 · 허용값 · 개정 3종 : 행정안전부 (129행)
--        제정차수 · 공통표준도메인명                     : 기후부 일부 · 행정안전부
--      키는 원천 엑셀 헤더명(한글)이고, 값이 없는 키는 넣지 않는다
--   3. 핵심 컬럼으로 남기는 것
--        DMN_ID, DMN_NM, DMN_ABBR, DATA_TYPE, DATA_LEN, DATA_SCALE, DMN_DC, DMN_GROUP_NM, DMN_CL_NM,
--        PRVC_YN, ENCPT_YN, SRC_SE, SRC_NO, SRC_ATTR, USE_YN, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID
--
--   사전 조건 : std_dic_ddl.sql, std_dic_ddl_2.sql 적용
--   적용 후   : load_std_dic.py 로 원천 사전을 (다시) 적재하면 SRC_ATTR 가 채워진다
--   여러 번 실행해도 되도록 이동 대상 컬럼이 남아 있을 때만 옮긴다
BEGIN;

ALTER TABLE T_STD_DOMAIN ADD COLUMN IF NOT EXISTS SRC_ATTR JSONB;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS
        WHERE TABLE_NAME = 't_std_domain' AND COLUMN_NAME = 'strg_frmt'
    ) THEN
        UPDATE T_STD_DOMAIN
        SET
            SRC_ATTR = NULLIF(
                COALESCE(SRC_ATTR, '{}'::JSONB) || JSONB_STRIP_NULLS(JSONB_BUILD_OBJECT(
                    '도메인유형', NULLIF(DMN_TYPE_NM, '')
                    , '코드유형명', NULLIF(CD_TYPE_NM, '')
                    , '코드상세유형명', NULLIF(CD_DTL_TYPE_NM, '')
                    , '저장형식', NULLIF(STRG_FRMT, '')
                    , '표현형식', NULLIF(EXPRS_FRMT, '')
                    , '단위', NULLIF(UNIT_NM, '')
                    , '허용값', NULLIF(ALWNC_VL, '')
                    , '제정차수', NULLIF(ENACT_ORDR, '')
                    , '공통표준도메인명', NULLIF(CMN_STD_DMN_NM, '')
                    , '개정구분', NULLIF(RVSN_SE_NM, '')
                    , '개정항목', NULLIF(RVSN_ARTCL, '')
                    , '개정사유', NULLIF(RVSN_RSN, '')
                ))
                , '{}'::JSONB
            );
    END IF;
END $$;

ALTER TABLE T_STD_DOMAIN
    DROP COLUMN IF EXISTS DMN_ENG_NM,
    DROP COLUMN IF EXISTS INDIV_CD_TBL_NM,
    DROP COLUMN IF EXISTS UPPER_DMN_NM,
    DROP COLUMN IF EXISTS DMN_TYPE_NM,
    DROP COLUMN IF EXISTS CD_TYPE_NM,
    DROP COLUMN IF EXISTS CD_DTL_TYPE_NM,
    DROP COLUMN IF EXISTS STRG_FRMT,
    DROP COLUMN IF EXISTS EXPRS_FRMT,
    DROP COLUMN IF EXISTS UNIT_NM,
    DROP COLUMN IF EXISTS ALWNC_VL,
    DROP COLUMN IF EXISTS ENACT_ORDR,
    DROP COLUMN IF EXISTS CMN_STD_DMN_NM,
    DROP COLUMN IF EXISTS RVSN_SE_NM,
    DROP COLUMN IF EXISTS RVSN_ARTCL,
    DROP COLUMN IF EXISTS RVSN_RSN;

COMMENT ON TABLE  T_STD_DOMAIN          IS '표준도메인';
COMMENT ON COLUMN T_STD_DOMAIN.DMN_ID   IS '도메인 ID';
COMMENT ON COLUMN T_STD_DOMAIN.DMN_DC   IS '도메인 설명';
COMMENT ON COLUMN T_STD_DOMAIN.SRC_ATTR IS '출처 부가정보 (원천 사전에만 있는 항목. 키 = 원천 엑셀 헤더명, 예: {"저장형식": "10자리 문자"})';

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
-- 관리자(admin) 권한에 조회 · 등록 · 수정 · 삭제를 준다. 화면의 등록 · 수정 · 삭제 버튼은 프로젝트 표준관리자(T_STD_MNGR)에게만 보인다
BEGIN;

INSERT INTO T_MENU_AUTH (AUTH_ID, MENU_ID, C_YN, R_YN, U_YN, D_YN, CREATR_ID, MDFR_ID)
SELECT 'admin', M.MENU_ID, 'Y', 'Y', 'Y', 'Y', 'jgkim', 'jgkim'
FROM T_MENU M
WHERE M.MENU_URL IN ('/std/WordManage', '/std/TermManage')
ON CONFLICT (AUTH_ID, MENU_ID) DO NOTHING;

COMMIT;
