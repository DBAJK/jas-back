-- ============================================================
-- 16_sec_fp_req.sql : 시큐어코딩 오탐 신청
--   일반 사용자는 점검 결과에서 탐지를 "오탐 신청"하고, 관리자(오탐 관리 수정 권한)가 승인 · 반려한다
--   승인하면 기존 오탐 처리와 같다 (T_SEC_FP 등록 → 다음 점검부터 같은 줄 자동 오탐)
--   키는 오탐 등록(T_SEC_FP)과 같은 (프로젝트 · 룰 · 파일 · 줄 내용 해시) : 같은 줄이면 어느 점검에서 신청해도 한 건
--   상태 : WAIT 신청 / APPROVED 승인 / REJECTED 반려 (반려된 줄은 다시 신청할 수 있다)
--   상태 : 미적용 (적용 후 백엔드 재시작)
-- ============================================================

BEGIN;

CREATE TABLE IF NOT EXISTS T_SEC_FP_REQ (
    PROJECT_ID  INTEGER      NOT NULL,
    RULE_ID     VARCHAR(20)  NOT NULL,
    FILE_PATH   VARCHAR(500) NOT NULL,
    LINE_HASH   VARCHAR(64)  NOT NULL,
    SCAN_SN     BIGINT,                              -- 신청한 점검 (점검을 지워도 신청은 남는다)
    LINE_NO     INTEGER,
    LINE_CN     VARCHAR(500),
    REQ_RSN     VARCHAR(500) NOT NULL,
    STTS_CD     VARCHAR(10)  NOT NULL DEFAULT 'WAIT',
    REQ_ID      VARCHAR(100) NOT NULL,
    REQ_DT      TIMESTAMP    NOT NULL DEFAULT NOW(),
    PRCS_ID     VARCHAR(100),
    PRCS_DT     TIMESTAMP,
    RJCT_RSN    VARCHAR(500),
    CONSTRAINT PK_SEC_FP_REQ PRIMARY KEY (PROJECT_ID, RULE_ID, FILE_PATH, LINE_HASH),
    CONSTRAINT FK_SEC_FP_REQ_PROJECT FOREIGN KEY (PROJECT_ID) REFERENCES T_PROJECT (PROJECT_ID),
    CONSTRAINT CK_SEC_FP_REQ_STTS CHECK (STTS_CD IN ('WAIT', 'APPROVED', 'REJECTED'))
);
CREATE INDEX IF NOT EXISTS IX_SEC_FP_REQ_STTS ON T_SEC_FP_REQ (PROJECT_ID, STTS_CD);

COMMENT ON TABLE  T_SEC_FP_REQ          IS '시큐어코딩 오탐 신청';
COMMENT ON COLUMN T_SEC_FP_REQ.LINE_HASH IS '줄 내용 해시 (T_SEC_FINDING.LINE_HASH)';
COMMENT ON COLUMN T_SEC_FP_REQ.REQ_RSN  IS '신청 사유';
COMMENT ON COLUMN T_SEC_FP_REQ.STTS_CD  IS 'WAIT 신청 / APPROVED 승인 / REJECTED 반려';
COMMENT ON COLUMN T_SEC_FP_REQ.RJCT_RSN IS '반려 사유';

-- 공통코드 : 오탐 신청 상태 (이름 · 정렬만 코드관리에서)
INSERT INTO T_CODE (CODE_ID, CODE_NM, CODE_DC, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
VALUES ('SEC_FP_REQ_STTS', '오탐 신청 상태', '시큐어코딩 오탐 신청 상태 (고정 값 : 이름 · 정렬만 변경)', NOW(), 'jgkim', NOW(), 'jgkim')
ON CONFLICT (CODE_ID) DO NOTHING;
INSERT INTO T_CODE_DTL (CODE_ID, DTL_CODE_ID, DTL_CODE_NM, SORT_ORD, USE_YN, CREATR_ID, MDFR_ID) VALUES
    ('SEC_FP_REQ_STTS', 'WAIT',     '오탐 신청', 1, 'Y', 'jgkim', 'jgkim'),
    ('SEC_FP_REQ_STTS', 'APPROVED', '오탐 승인', 2, 'Y', 'jgkim', 'jgkim'),
    ('SEC_FP_REQ_STTS', 'REJECTED', '신청 반려', 3, 'Y', 'jgkim', 'jgkim')
ON CONFLICT (CODE_ID, DTL_CODE_ID) DO NOTHING;

COMMIT;
