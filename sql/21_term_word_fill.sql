-- ============================================================
-- 21_term_word_fill.sql : JAS 프로젝트(25) 용어의 빠진 구성 단어 채우기 (2026-11-25)
--   표준사전 가져오기 IMP-2026-0001 (행정안전부)은 단어를 앞 1,000개만 가져와서
--   용어 633건이 표준단어에 없는 단어 약어 238종(YMD · DT · END · BBS …)을 쓰고 있다.
--   238종은 모두 행정안전부 원본에 1개씩 있고 자체 표준단어와 이름이 겹치지 않는다 (2026-11-25 확인)
--
--   [1] 빠진 단어를 원본에서 자체 표준단어로 복사 (가져오기와 같은 방식 : 명칭 · 약어 · 속성 그대로)
--   [2] 가져오기 IMP-2026-0001 의 행으로 기록 (원본 → 새 단어)
--   [3] 단어 확정 이력 1차
--   [4] 자체 표준 용어 전체의 구성 단어명(CMPS_WORD_NM)을 다시 만든다 (예 : 주문+금액)
--       구성 단어가 모두 있는 용어만. 구성 단어명은 약어에서 나오는 값이라 용어 이력 차수는 올리지 않는다
--   [5] 가져오기 단어 건수 다시 계산
--   임시 테이블 없이 기존 테이블만 쓴다. 상태 : 미적용 (백엔드 재시작 불필요)
-- ============================================================

BEGIN;

-- [1] 빠진 단어 : 자체 표준 용어 약어를 _ 로 나눈 단어 중 자체 표준단어에 없는 것 → 행정안전부 원본 단어
INSERT INTO T_STD_WORD (
    WORD_ID, SRC_SE, WORD_NM, ENG_NM, ENG_ABBR_NM, WORD_DC, WORD_SE, FRM_WORD_YN
    , DMN_CL_NM, PRHB_WORD_LIST
    , STTS_CD, USE_YN, PROJECT_ID, CREATR_ID
)
SELECT
    'W' || LPAD((COALESCE((SELECT MAX(SUBSTRING(WORD_ID FROM 2)::INTEGER) FROM T_STD_WORD WHERE WORD_ID ~ '^W[0-9]+$'), 0)
                 + ROW_NUMBER() OVER (ORDER BY S.SRC_NO, S.WORD_ID))::TEXT, 4, '0')
    , 'JAS', S.WORD_NM, S.ENG_NM, UPPER(S.ENG_ABBR_NM), S.WORD_DC, COALESCE(S.WORD_SE, '명사'), S.FRM_WORD_YN
    , S.DMN_CL_NM, S.PRHB_WORD_LIST
    , 'USE', 'Y', 25, 'jgkim'
FROM T_STD_WORD S
WHERE S.SRC_SE = 'MOIS' AND S.USE_YN = 'Y'
    AND UPPER(S.ENG_ABBR_NM) IN (
        SELECT DISTINCT P.PART
        FROM T_STD_TERM T, UNNEST(STRING_TO_ARRAY(UPPER(T.ENG_ABBR_NM), '_')) AS P (PART)
        WHERE T.SRC_SE = 'JAS' AND T.PROJECT_ID = 25 AND P.PART <> ''
    )
    AND NOT EXISTS (SELECT 1 FROM T_STD_WORD J
                    WHERE J.SRC_SE = 'JAS' AND J.PROJECT_ID = 25 AND UPPER(J.ENG_ABBR_NM) = UPPER(S.ENG_ABBR_NM));

-- [2] 가져오기 행 : 이번에 넣은 단어 (아직 확정 이력이 없는 자체 표준단어 중 원본과 약어가 같은 것)
INSERT INTO T_STD_IMPORT_ITEM (IMPORT_SN, ITEM_SN, STD_SE, SRC_ID, NEW_ID, ROW_SE, AS_IS_NM, AS_IS_ABBR, TO_BE_NM, TO_BE_ABBR)
SELECT
    1
    , (SELECT MAX(ITEM_SN) FROM T_STD_IMPORT_ITEM WHERE IMPORT_SN = 1) + ROW_NUMBER() OVER (ORDER BY J.WORD_ID)
    , 'WORD', S.WORD_ID, J.WORD_ID, 'NEW', S.WORD_NM, S.ENG_ABBR_NM, J.WORD_NM, J.ENG_ABBR_NM
FROM T_STD_WORD J
    JOIN T_STD_WORD S ON S.SRC_SE = 'MOIS' AND S.USE_YN = 'Y' AND UPPER(S.ENG_ABBR_NM) = UPPER(J.ENG_ABBR_NM)
WHERE J.SRC_SE = 'JAS' AND J.PROJECT_ID = 25
    AND NOT EXISTS (SELECT 1 FROM T_JS_STD_WORD H WHERE H.WORD_ID = J.WORD_ID)
    AND NOT EXISTS (SELECT 1 FROM T_STD_IMPORT_ITEM I WHERE I.NEW_ID = J.WORD_ID);

-- [3] 단어 확정 이력 1차 (확정 이력이 없는 자체 표준단어 = [1] 에서 넣은 단어)
INSERT INTO T_JS_STD_WORD (
    WORD_ID, STD_ORDR, PROJECT_ID, CHG_SE, STTS_CD, LTST_YN
    , WORD_NM, ENG_NM, ENG_ABBR_NM, WORD_DC, WORD_SE, FRM_WORD_YN, RPLC_WORD_ID
    , APLCN_DT, CHG_RSN, IMPORT_SN, APRVR_ID, CRT_DT, CREATR_ID
)
SELECT
    W.WORD_ID, 1, W.PROJECT_ID, 'NEW', 'USE', 'Y'
    , W.WORD_NM, COALESCE(W.ENG_NM, W.ENG_ABBR_NM), W.ENG_ABBR_NM, W.WORD_DC, W.WORD_SE, COALESCE(W.FRM_WORD_YN, 'N'), W.RPLC_WORD_ID
    , NOW(), '표준사전 가져오기 보완 (용어의 빠진 구성 단어)', 1, 'jgkim', NOW(), 'jgkim'
FROM T_STD_WORD W
WHERE W.SRC_SE = 'JAS' AND W.PROJECT_ID = 25
    AND NOT EXISTS (SELECT 1 FROM T_JS_STD_WORD H WHERE H.WORD_ID = W.WORD_ID);

-- [4] 구성 단어명 : 용어 약어의 단어를 순서대로 + 로 잇는다 (구성 단어가 모두 있는 용어만)
UPDATE T_STD_TERM T
SET CMPS_WORD_NM = C.NM
FROM (
    SELECT T.TERM_ID
        , STRING_AGG(W.WORD_NM, '+' ORDER BY P.ORD) AS NM
        , COUNT(W.WORD_ID) AS FOUND
        , COUNT(*) AS PARTS
    FROM T_STD_TERM T
        CROSS JOIN UNNEST(STRING_TO_ARRAY(UPPER(T.ENG_ABBR_NM), '_')) WITH ORDINALITY AS P (PART, ORD)
        LEFT JOIN T_STD_WORD W ON W.SRC_SE = 'JAS' AND W.PROJECT_ID = 25 AND W.USE_YN = 'Y' AND UPPER(W.ENG_ABBR_NM) = P.PART
    WHERE T.SRC_SE = 'JAS' AND T.PROJECT_ID = 25 AND P.PART <> ''
    GROUP BY T.TERM_ID
) C
WHERE T.TERM_ID = C.TERM_ID
    AND C.FOUND = C.PARTS
    AND T.CMPS_WORD_NM IS DISTINCT FROM C.NM;

-- [5] 가져오기 단어 건수 다시 계산 (1000 → 1238)
UPDATE T_STD_IMPORT I
SET WORD_CNT = C.WORD_CNT
FROM (SELECT COUNT(*) FILTER (WHERE STD_SE = 'WORD') AS WORD_CNT FROM T_STD_IMPORT_ITEM WHERE IMPORT_SN = 1) C
WHERE I.IMPORT_SN = 1;

COMMIT;

-- 확인 : 단어가 빠진 용어 0건, 구성 단어명 빈 용어 0건, 가져오기 단어 건수
SELECT COUNT(DISTINCT T.TERM_ID) AS MISSING_WORD_TERM
FROM T_STD_TERM T, UNNEST(STRING_TO_ARRAY(UPPER(T.ENG_ABBR_NM), '_')) AS P (PART)
WHERE T.SRC_SE = 'JAS' AND T.PROJECT_ID = 25 AND P.PART <> ''
    AND NOT EXISTS (SELECT 1 FROM T_STD_WORD W WHERE W.SRC_SE = 'JAS' AND W.PROJECT_ID = 25 AND W.USE_YN = 'Y' AND UPPER(W.ENG_ABBR_NM) = P.PART);
SELECT COUNT(*) AS NO_CMPS_TERM FROM T_STD_TERM WHERE SRC_SE = 'JAS' AND PROJECT_ID = 25 AND COALESCE(CMPS_WORD_NM, '') = '';
SELECT WORD_CNT FROM T_STD_IMPORT WHERE IMPORT_SN = 1;
