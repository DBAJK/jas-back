-- ============================================================
-- 20_term_domain_link.sql : JAS 프로젝트(25) 도메인 없는 용어 258건 연결 (2026-11-25)
--   표준사전 가져오기 IMP-2026-0001 (행정안전부)에서 원본 도메인에 분류어가 없어 제외된 도메인을
--   분류어를 정해 자체 도메인으로 만들고, 그 도메인을 쓰던 용어를 연결한다.
--
--   원본 도메인 (용어 수)          → 자체 도메인          분류어
--   연월일C8 (134)                 → 연월일C8             YMD
--   연월일시분초D (63)             → 연월일시분초D        DT
--   시분초C6 (33)                  → 시분초C6             HMS
--   율N5,2 (20) · 율N7,2 (1)       → 율N5,2               RT      (개선효율은 N7,2 → N5,2)
--   율N12,6 (1) · 비율N12,9 (1)    → 정밀율N12,6          PRCRT   (환율처럼 정수부가 큰 값, 건폐율은 소수 9 → 6자리)
--   좌표N13,10 (3)                 → 좌표N13,10           CRD
--   암호화번호V256 (1)             → 암호화번호V256       ENCNO
--   신용카드번호V16 (1)            → 신용카드번호V16      CARDNO
--
--   임시 테이블 없이 기존 테이블만 쓴다
--   - 원본 → 새 도메인 대응은 가져오기 행(T_STD_IMPORT_ITEM, IMP-2026-0001)에 남기고, 용어 연결은 그 행을 따라간다
--     (이후 같은 원본 용어를 다시 가져와도 이 도메인에 연결된다 : StdImportDao.copyTerms)
--   - 확정 영역 이력 : 도메인은 1차(NEW), 용어는 다음 차수(MODIFY, 도메인 연결)
--   - 같은 분류어나 도메인명이 이미 자체 표준에 있으면 아무것도 하지 않고 멈춘다
--   상태 : 미적용 (백엔드 재시작 불필요)
-- ============================================================

BEGIN;

-- [0] 확인 : 같은 분류어 · 도메인명이 이미 있거나, 원본 도메인 8개가 없으면 멈춘다
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM T_STD_DOMAIN
               WHERE SRC_SE = 'JAS' AND PROJECT_ID = 25
                   AND (UPPER(DMN_ABBR) IN ('YMD', 'DT', 'HMS', 'RT', 'PRCRT', 'CRD', 'ENCNO', 'CARDNO')
                        OR DMN_NM IN ('연월일C8', '연월일시분초D', '시분초C6', '율N5,2', '정밀율N12,6', '좌표N13,10', '암호화번호V256', '신용카드번호V16'))) THEN
        RAISE EXCEPTION '같은 분류어나 도메인명이 이미 JAS 프로젝트에 있습니다. 확인 후 다시 실행해 주세요.';
    END IF;
    IF (SELECT COUNT(*) FROM T_STD_DOMAIN WHERE DMN_ID IN ('MOIS-D16', 'MOIS-D19', 'MOIS-D13', 'MOIS-D112', 'MOIS-D115', 'MOIS-D109', 'MOIS-D71', 'MOIS-D69')) <> 8 THEN
        RAISE EXCEPTION '원본 도메인 8개를 찾지 못했습니다.';
    END IF;
END $$;

-- [1] 자체 도메인 (명칭 · 분류어만 정하고 나머지 속성은 원본 그대로, ID 는 지금 마지막 번호 다음부터)
INSERT INTO T_STD_DOMAIN (
    DMN_ID, SRC_SE, DMN_NM, DMN_ABBR, DATA_TYPE, DMN_DC
    , DMN_GROUP_NM, DMN_CL_NM, DATA_LEN, DATA_SCALE, PRVC_YN, ENCPT_YN
    , STRG_FRMT, EXPRS_FRMT, UNIT_NM, ALWNC_VL
    , USE_YN, PROJECT_ID, CREATR_ID
)
SELECT
    'D' || LPAD((COALESCE((SELECT MAX(SUBSTRING(DMN_ID FROM 2)::INTEGER) FROM T_STD_DOMAIN WHERE DMN_ID ~ '^D[0-9]+$'), 0) + V.ORD)::TEXT, 4, '0')
    , 'JAS', V.NM, V.ABBR, S.DATA_TYPE, S.DMN_DC
    , S.DMN_GROUP_NM, S.DMN_CL_NM, S.DATA_LEN, S.DATA_SCALE, S.PRVC_YN, S.ENCPT_YN
    , S.STRG_FRMT, S.EXPRS_FRMT, S.UNIT_NM, S.ALWNC_VL
    , 'Y', 25, 'jgkim'
FROM (VALUES
    ('MOIS-D16',  '연월일C8',        'YMD',    1),
    ('MOIS-D19',  '연월일시분초D',   'DT',     2),
    ('MOIS-D13',  '시분초C6',        'HMS',    3),
    ('MOIS-D112', '율N5,2',          'RT',     4),
    ('MOIS-D115', '정밀율N12,6',     'PRCRT',  5),
    ('MOIS-D109', '좌표N13,10',      'CRD',    6),
    ('MOIS-D71',  '암호화번호V256',  'ENCNO',  7),
    ('MOIS-D69',  '신용카드번호V16', 'CARDNO', 8)
) AS V (SRC_ID, NM, ABBR, ORD)
    JOIN T_STD_DOMAIN S ON S.DMN_ID = V.SRC_ID;

-- [2] 가져오기 IMP-2026-0001 의 행으로 기록 (원본 → 새 도메인 대응. As-Is : 원본, To-Be : 정한 명칭 · 분류어)
INSERT INTO T_STD_IMPORT_ITEM (IMPORT_SN, ITEM_SN, STD_SE, SRC_ID, NEW_ID, ROW_SE, AS_IS_NM, AS_IS_ABBR, TO_BE_NM, TO_BE_ABBR)
SELECT
    1
    , (SELECT MAX(ITEM_SN) FROM T_STD_IMPORT_ITEM WHERE IMPORT_SN = 1) + ROW_NUMBER() OVER (ORDER BY D.DMN_ID)
    , 'DOMAIN', S.DMN_ID, D.DMN_ID, 'MODIFY', S.DMN_NM, S.DMN_ABBR, D.DMN_NM, D.DMN_ABBR
FROM T_STD_DOMAIN D
    JOIN T_STD_DOMAIN S
        ON S.DMN_ID = CASE D.DMN_ABBR
                          WHEN 'YMD' THEN 'MOIS-D16'   WHEN 'DT' THEN 'MOIS-D19'     WHEN 'HMS' THEN 'MOIS-D13'
                          WHEN 'RT' THEN 'MOIS-D112'   WHEN 'PRCRT' THEN 'MOIS-D115' WHEN 'CRD' THEN 'MOIS-D109'
                          WHEN 'ENCNO' THEN 'MOIS-D71' WHEN 'CARDNO' THEN 'MOIS-D69'
                      END
WHERE D.SRC_SE = 'JAS' AND D.PROJECT_ID = 25
    AND D.DMN_ABBR IN ('YMD', 'DT', 'HMS', 'RT', 'PRCRT', 'CRD', 'ENCNO', 'CARDNO');

-- [3] 도메인 확정 이력 1차
INSERT INTO T_JS_STD_DOMAIN (
    DMN_ID, STD_ORDR, PROJECT_ID, CHG_SE, STTS_CD, LTST_YN
    , DMN_NM, DMN_ABBR, DATA_TYPE, DATA_LEN, DATA_SCALE, DMN_DC, DMN_GROUP_NM, DMN_CL_NM
    , STRG_FRMT, EXPRS_FRMT, UNIT_NM, ALWNC_VL, PRVC_YN, ENCPT_YN
    , APLCN_DT, CHG_RSN, IMPORT_SN, APRVR_ID, CRT_DT, CREATR_ID
)
SELECT
    D.DMN_ID, 1, D.PROJECT_ID, 'NEW', 'USE', 'Y'
    , D.DMN_NM, D.DMN_ABBR, D.DATA_TYPE, D.DATA_LEN, D.DATA_SCALE, D.DMN_DC, D.DMN_GROUP_NM, D.DMN_CL_NM
    , D.STRG_FRMT, D.EXPRS_FRMT, D.UNIT_NM, D.ALWNC_VL, COALESCE(D.PRVC_YN, 'N'), COALESCE(D.ENCPT_YN, 'N')
    , NOW(), '표준사전 가져오기 보완 (분류어 없는 도메인 · 용어 연결)', 1, 'jgkim', NOW(), 'jgkim'
FROM T_STD_DOMAIN D
WHERE D.SRC_SE = 'JAS' AND D.PROJECT_ID = 25
    AND D.DMN_ABBR IN ('YMD', 'DT', 'HMS', 'RT', 'PRCRT', 'CRD', 'ENCNO', 'CARDNO')
    AND NOT EXISTS (SELECT 1 FROM T_JS_STD_DOMAIN J WHERE J.DMN_ID = D.DMN_ID);

-- [4] 용어 연결 : 이 가져오기로 들어온 용어 중 도메인이 빈 것 → 원본 용어의 도메인을 [2] 의 대응으로 따라간다
--     자릿수만 다른 율은 하나로 모은다 (율N7,2 → 율N5,2, 비율N12,9 → 율N12,6)
UPDATE T_STD_TERM N
SET DMN_ID = DI.NEW_ID, MDFCN_DT = NOW(), MDFR_ID = 'jgkim'
FROM T_STD_IMPORT_ITEM TI
    JOIN T_STD_TERM S ON S.TERM_ID = TI.SRC_ID
    JOIN T_STD_IMPORT_ITEM DI
        ON DI.IMPORT_SN = 1 AND DI.STD_SE = 'DOMAIN'
        AND DI.SRC_ID = CASE S.DMN_ID WHEN 'MOIS-D114' THEN 'MOIS-D112' WHEN 'MOIS-D110' THEN 'MOIS-D115' ELSE S.DMN_ID END
WHERE TI.IMPORT_SN = 1 AND TI.STD_SE = 'TERM'
    AND N.TERM_ID = TI.NEW_ID
    AND N.PROJECT_ID = 25 AND N.SRC_SE = 'JAS'
    AND N.DMN_ID IS NULL;

-- [5] 용어 확정 이력 : 도메인이 비어 있던 최신 차수를 내리고, 다음 차수(도메인 연결)를 넣는다
UPDATE T_JS_STD_TERM J
SET LTST_YN = 'N', MDFCN_DT = NOW(), MDFR_ID = 'jgkim'
FROM T_STD_TERM N
WHERE N.TERM_ID = J.TERM_ID
    AND J.PROJECT_ID = 25 AND J.LTST_YN = 'Y' AND J.DMN_ID IS NULL
    AND N.DMN_ID IS NOT NULL;

INSERT INTO T_JS_STD_TERM (
    TERM_ID, STD_ORDR, PROJECT_ID, CHG_SE, STTS_CD, LTST_YN
    , TERM_NM, ENG_ABBR_NM, DMN_ID, CMPS_WORD_NM, TERM_DC, PRVC_YN, ENCPT_YN, ALWNC_VL
    , STRG_FRMT, EXPRS_FRMT, ADMIN_STD_CD_NM, JRSDC_INST_NM
    , APLCN_DT, CHG_RSN, IMPORT_SN, APRVR_ID, CRT_DT, CREATR_ID
)
SELECT
    N.TERM_ID
    , COALESCE((SELECT MAX(J.STD_ORDR) FROM T_JS_STD_TERM J WHERE J.TERM_ID = N.TERM_ID), 0) + 1
    , N.PROJECT_ID, 'MODIFY'
    , CASE WHEN N.STTS_CD = 'DEPRECATED' THEN 'DEPRECATED' ELSE 'USE' END, 'Y'
    , N.TERM_NM, N.ENG_ABBR_NM, N.DMN_ID, N.CMPS_WORD_NM, N.TERM_DC
    , COALESCE(N.PRVC_YN, 'N'), COALESCE(N.ENCPT_YN, 'N'), N.ALWNC_VL
    , N.STRG_FRMT, N.EXPRS_FRMT, N.ADMIN_STD_CD_NM, N.JRSDC_INST_NM
    , NOW(), '표준사전 가져오기 보완 (도메인 연결)', 1, 'jgkim', NOW(), 'jgkim'
FROM T_STD_TERM N
WHERE N.PROJECT_ID = 25 AND N.SRC_SE = 'JAS'
    AND EXISTS (SELECT 1 FROM T_JS_STD_TERM J WHERE J.TERM_ID = N.TERM_ID)
    AND NOT EXISTS (SELECT 1 FROM T_JS_STD_TERM J WHERE J.TERM_ID = N.TERM_ID AND J.LTST_YN = 'Y');   -- [5] 에서 내린 용어

-- [6] 가져오기 건수 다시 계산 (도메인 42 → 50)
UPDATE T_STD_IMPORT I
SET DMN_CNT = C.DMN_CNT, MDFCN_CNT = C.MDFCN_CNT
FROM (
    SELECT
        COUNT(*) FILTER (WHERE STD_SE = 'DOMAIN') AS DMN_CNT
        , COUNT(*) FILTER (WHERE ROW_SE = 'MODIFY') AS MDFCN_CNT
    FROM T_STD_IMPORT_ITEM
    WHERE IMPORT_SN = 1
) C
WHERE I.IMPORT_SN = 1;

COMMIT;

-- 확인 : 도메인 없는 용어 0건, 새 도메인별 용어 수 (YMD 134 · DT 63 · HMS 33 · RT 21 · CRD 3 · PRCRT 2 · ENCNO 1 · CARDNO 1)
SELECT COUNT(*) AS NO_DMN_TERM FROM T_STD_TERM WHERE PROJECT_ID = 25 AND SRC_SE = 'JAS' AND DMN_ID IS NULL;
SELECT D.DMN_ID, D.DMN_NM, D.DMN_ABBR, D.DATA_TYPE, COUNT(T.TERM_ID) AS TERM_CNT
FROM T_STD_DOMAIN D LEFT JOIN T_STD_TERM T ON T.DMN_ID = D.DMN_ID
WHERE D.PROJECT_ID = 25 AND D.SRC_SE = 'JAS' AND D.DMN_ABBR IN ('YMD', 'DT', 'HMS', 'RT', 'PRCRT', 'CRD', 'ENCNO', 'CARDNO')
GROUP BY 1, 2, 3, 4 ORDER BY 1;
