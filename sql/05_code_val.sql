-- ═════════════════════════════════════════════════════════
-- 05. 표준용어 관리 > 코드 관리 탭 : 코드성 용어의 코드값
--   대상 : 선택한 프로젝트의 자체 표준(SRC_SE = 'JAS') 용어 중 도메인 분류어가 CD(코드)이거나 영문약어가 _CD 로 끝나는 용어
--          예) 고객등급코드(CUST_GRD_CD) → 01 일반 · 02 우수 · 03 VIP
--   표준관리자만 등록 · 수정한다. 저장은 용어 하나의 코드값 목록을 통째로 바꾼다
--   사전 조건 : 01_std.sql (T_STD_TERM, T_PROJECT)
--   상태 : 미적용 (2026-11-09 작성). 여러 번 실행해도 되도록 IF NOT EXISTS 사용
-- ═════════════════════════════════════════════════════════
BEGIN;

CREATE TABLE IF NOT EXISTS T_STD_CODE_VAL (
    PROJECT_ID   INTEGER        NOT NULL,
    TERM_ID      VARCHAR(20)    NOT NULL,
    CODE_VL      VARCHAR(50)    NOT NULL,
    CODE_NM      VARCHAR(200)   NOT NULL,
    CODE_DC      VARCHAR(1000),
    SORT_ORD     INTEGER        NOT NULL DEFAULT 1,
    USE_YN       CHAR(1)        NOT NULL DEFAULT 'Y',
    CRT_DT       TIMESTAMP      NOT NULL DEFAULT NOW(),
    CREATR_ID    VARCHAR(100),
    MDFCN_DT     TIMESTAMP,
    MDFR_ID      VARCHAR(100),
    CONSTRAINT PK_STD_CODE_VAL PRIMARY KEY (PROJECT_ID, TERM_ID, CODE_VL),
    CONSTRAINT FK_STD_CODE_VAL_PROJECT FOREIGN KEY (PROJECT_ID) REFERENCES T_PROJECT (PROJECT_ID),
    CONSTRAINT CK_STD_CODE_VAL_YN CHECK (USE_YN IN ('Y', 'N'))
);

COMMENT ON TABLE  T_STD_CODE_VAL           IS '표준 코드값 (코드성 표준용어의 코드 목록, 프로젝트별)';
COMMENT ON COLUMN T_STD_CODE_VAL.PROJECT_ID IS '프로젝트 ID';
COMMENT ON COLUMN T_STD_CODE_VAL.TERM_ID   IS '표준용어 ID (T_STD_TERM, 자체 표준)';
COMMENT ON COLUMN T_STD_CODE_VAL.CODE_VL   IS '코드값';
COMMENT ON COLUMN T_STD_CODE_VAL.CODE_NM   IS '코드명';
COMMENT ON COLUMN T_STD_CODE_VAL.CODE_DC   IS '코드 설명';
COMMENT ON COLUMN T_STD_CODE_VAL.SORT_ORD  IS '정렬 순서';
COMMENT ON COLUMN T_STD_CODE_VAL.USE_YN    IS '사용 여부';

COMMIT;

-- 확인
-- SELECT V.PROJECT_ID, T.TERM_NM, T.ENG_ABBR_NM, V.CODE_VL, V.CODE_NM, V.SORT_ORD, V.USE_YN
-- FROM T_STD_CODE_VAL V JOIN T_STD_TERM T ON T.TERM_ID = V.TERM_ID ORDER BY 1, 2, V.SORT_ORD;
