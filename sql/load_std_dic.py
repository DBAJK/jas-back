"""
공통 표준(회사 표준관리 툴의 공통표준 내보내기) → T_CMN_STD_WORD / T_CMN_STD_DOMAIN / T_CMN_STD_TERM 적재 (차수 단위)

  파일          : 공통표준단어_{출처}.xlsx (시트 WORD), 공통표준도메인_{출처}.xlsx (시트 DOMAIN), 공통표준용어_{출처}.xlsx (시트 TERM)
                  첫 행이 헤더. 셋 중 필요한 파일만 지정해도 된다
  출처(--src)   : MCEE 기후부 · KECO 환경공단 · MOIS 행정안전부 · HWIS2 2차 (기본 MOIS). 공통 표준은 모든 프로젝트가 같이 본다
  차수(--ordr)  : 이 파일을 넣는 차수. 각 행의 STD_ORDR 에 적는다 (따로 차수 테이블 없음)
                  출처의 마지막 차수(세 테이블 STD_ORDR 최댓값, 다시 넣기) 또는 마지막 차수 + 1 (새 차수) 만 된다
  차수 반영     : 직전 차수까지의 최신 행과 비교해 바뀐 행만 이 차수의 행으로 넣고, 이전 행은 LTST_YN = 'N' 으로 내린다
                    NEW    : 처음 나온 표준
                    MODIFY : 내용 · 상태가 바뀐 표준
                    DELETE : 직전 차수에는 있었는데 이번 파일에 없는 표준 (STTS_CD = 'DISUSE', --term-limit 로 일부만 넣을 때는 만들지 않음)
                  같은 차수를 다시 넣으면 그 종류의 이 차수 행을 지우고 다시 계산한다
  식별          : 단어명 · 도메인명 · 용어명으로 기존 ID 를 찾아 쓴다 (파일을 다시 받아 행 순서가 바뀌어도 같은 표준)
                  새 표준은 '{출처}-W{번호}' · '{출처}-D{번호}' · '{출처}-T{번호}', SRC_NO = 그 번호
  폐기          : 개정구분이 폐기 · 삭제이거나 제정차수에 '(폐기)' 가 있으면 STTS_CD = 'DISUSE'
                  제정차수 · 개정 항목은 저장하지 않는다 (우리 이력은 차수로 관리)
  분류어        : 도메인 내보내기에 분류어가 없어, 도메인분류명과 이름이 같은 형식단어의 영문약어로 채운다 (없으면 NULL)
  용어 → 도메인 : 도메인명으로 같은 출처의 공통 표준 도메인을 찾는다 (이번에 넣는 도메인 → 이미 적재된 도메인)
  등록 · 수정자 : jgkim

  사전 조건 : sql/01_std.sql 의 [14] 적용
  실행      : (기본은 검증만 하는 dry-run, DB 에 쓰려면 --apply)
    D:/git/pbl/jas-mcp/.venv/Scripts/python.exe -I D:/git/pbl/jas-back/sql/load_std_dic.py --src MOIS --ordr 2 \
        --word "<공통표준단어_MOIS.xlsx>" --domain "<공통표준도메인_MOIS.xlsx>" --term "<공통표준용어_MOIS.xlsx>"
    --term-limit N : 폐기되지 않은 용어를 파일 순서대로 앞에서 N 건만 넣는다
"""
import argparse
import re
import sys
import zipfile
from collections import Counter
from pathlib import Path
from xml.etree import ElementTree as ET

import psycopg

sys.stdout.reconfigure(encoding="utf-8")
sys.stderr.reconfigure(encoding="utf-8")

USER_ID = "jgkim"
APP_YML = Path(__file__).resolve().parent.parent / "src" / "main" / "resources" / "application.yml"
SOURCES = ("MCEE", "KECO", "MOIS", "HWIS2")

# 내보내기 매핑 : 대상 컬럼 → 엑셀 헤더명 ('_' 로 시작하는 대상은 변환에만 쓰고 저장하지 않음)
MAPPING = {
    "WORD": {
        "WORD_NM": "표준단어명", "ENG_ABBR_NM": "영문약어명", "ENG_NM": "영문명", "WORD_DC": "단어설명",
        "FRM_WORD_YN": "형식단어여부", "DMN_CL_NM": "도메인분류명", "SYN_LIST": "이음동의어", "PRHB_WORD_LIST": "금칙어",
        "_ENACT": "제정차수", "_RVSN": "개정구분",
    },
    "DOMAIN": {
        "DMN_GROUP_NM": "도메인그룹명", "DMN_CL_NM": "도메인분류명", "DMN_NM": "도메인명", "DMN_DC": "도메인설명",
        "_TYPE": "데이터타입", "DATA_LEN": "데이터길이", "DATA_SCALE": "소수점길이",
        "STRG_FRMT": "저장형식", "EXPRS_FRMT": "표현형식", "UNIT_NM": "단위", "ALWNC_VL": "허용값",
        "_ENACT": "제정차수", "_RVSN": "개정구분",
    },
    "TERM": {
        "TERM_NM": "표준용어명", "TERM_DC": "용어설명", "ENG_ABBR_NM": "영문약어명", "_DMN_NM": "도메인명",
        "ALWNC_VL": "허용값", "STRG_FRMT": "저장형식", "EXPRS_FRMT": "표현형식",
        "ADMIN_STD_CD_NM": "행정표준코드명", "JRSDC_INST_NM": "소관기관명", "SYN_LIST": "용어이음동의어",
        "_ENACT": "제정차수", "_RVSN": "개정구분",
    },
}

KINDS = ("DOMAIN", "WORD", "TERM")
TABLE = {
    "DOMAIN": ("T_CMN_STD_DOMAIN", "DMN_ID", "D", "DMN_NM"),
    "WORD": ("T_CMN_STD_WORD", "WORD_ID", "W", "WORD_NM"),
    "TERM": ("T_CMN_STD_TERM", "TERM_ID", "T", "TERM_NM"),
}
# 차수 비교 대상 (하나라도 다르면 MODIFY)
CONTENT = {
    "DOMAIN": ["DMN_NM", "DMN_ABBR", "DATA_TYPE", "DATA_LEN", "DATA_SCALE", "DMN_DC", "DMN_GROUP_NM", "DMN_CL_NM",
               "STRG_FRMT", "EXPRS_FRMT", "UNIT_NM", "ALWNC_VL", "STTS_CD"],
    "WORD": ["WORD_NM", "ENG_NM", "ENG_ABBR_NM", "WORD_DC", "FRM_WORD_YN", "DMN_CL_NM", "SYN_LIST", "PRHB_WORD_LIST", "STTS_CD"],
    "TERM": ["TERM_NM", "ENG_ABBR_NM", "DMN_ID", "TERM_DC", "ALWNC_VL", "STRG_FRMT", "EXPRS_FRMT",
             "ADMIN_STD_CD_NM", "JRSDC_INST_NM", "SYN_LIST", "STTS_CD"],
}
# 비면 안 되는 컬럼 (비어 있으면 건너뜀)
REQUIRED = {"DOMAIN": ["DMN_NM"], "WORD": ["WORD_NM", "ENG_ABBR_NM"], "TERM": ["TERM_NM", "ENG_ABBR_NM"]}
YN_COLUMNS = {"FRM_WORD_YN"}
INT_COLUMNS = {"DATA_LEN", "DATA_SCALE"}
EMPTY = {"", "-", "N/A"}


# ───────────────────────── 엑셀 (표준 라이브러리만 사용) ─────────────────────────
M = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
R = "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}"


def col_no(ref):
    n = 0
    for c in re.match(r"[A-Z]+", ref).group():
        n = n * 26 + ord(c) - 64
    return n


class Workbook:
    def __init__(self, path):
        self.zip = zipfile.ZipFile(path)
        self.strings = [
            "".join(t.text or "" for t in si.iter(M + "t"))
            for si in ET.fromstring(self.zip.read("xl/sharedStrings.xml")).findall(M + "si")
        ]
        rels = {r.get("Id"): r.get("Target") for r in ET.fromstring(self.zip.read("xl/_rels/workbook.xml.rels"))}
        self.sheets = {
            s.get("name"): "xl/" + rels[s.get(R + "id")].replace("/xl/", "").lstrip("/")
            for s in ET.fromstring(self.zip.read("xl/workbook.xml")).find(M + "sheets")
        }

    def rows(self, sheet):
        """(엑셀 행 번호, {열 번호: 값}) 목록. 첫 행은 헤더"""
        root = ET.fromstring(self.zip.read(self.sheets[sheet]))
        for row in root.find(M + "sheetData").findall(M + "row"):
            values = {}
            for c in row.findall(M + "c"):
                t = c.get("t")
                if t == "inlineStr":
                    val = "".join(x.text or "" for x in c.iter(M + "t"))
                else:
                    v = c.find(M + "v")
                    if v is None:
                        continue
                    val = self.strings[int(v.text)] if t == "s" else v.text
                values[col_no(c.get("r"))] = val
            yield int(row.get("r")), values


def clean(val):
    if val is None:
        return None
    val = val.replace("_x000D_", "").replace("\r", "").strip()
    return None if val in EMPTY else val


def to_int(val):
    if val is None:
        return None
    try:
        return int(float(val))
    except ValueError:
        return None


def norm(val):
    return None if val in (None, "") else val


# ───────────────────────── 파일 → 행 ─────────────────────────
def read_file(path, kind, stats):
    """내보내기 파일의 첫 시트를 읽는다. 헤더가 다르면 (다른 종류의 파일이면) 멈춘다"""
    wb = Workbook(path)
    sheet = next(iter(wb.sheets))
    rows = iter(wb.rows(sheet))
    _, header = next(rows)
    header_col = {re.sub(r"\s+", " ", v).strip(): k for k, v in header.items()}
    missing = [h for h in MAPPING[kind].values() if h not in header_col]
    if missing:
        raise SystemExit(
            f"[{Path(path).name}] {kind} 내보내기 헤더 {missing} 가 없습니다 (시트 '{sheet}', 헤더 {list(header_col)}). "
            "다른 종류의 파일인지 확인하세요"
        )
    cols = {target: header_col[h] for target, h in MAPPING[kind].items()}
    name_col = TABLE[kind][3]

    out, seen = [], set()
    for _, values in rows:
        rec = {t: clean(values.get(c)) for t, c in cols.items()}
        if not any(rec.values()):
            continue
        if any(rec.get(c) is None for c in REQUIRED[kind]):
            stats[f"{kind}.필수값누락"] += 1
            continue
        if rec[name_col] in seen:  # 이름이 ID 를 정하므로 같은 이름은 첫 행만
            stats[f"{kind}.이름중복_제외"] += 1
            continue
        seen.add(rec[name_col])
        for c in YN_COLUMNS & rec.keys():
            rec[c] = "Y" if (rec[c] or "").upper() in ("Y", "T") else "N"
        for c in INT_COLUMNS & rec.keys():
            rec[c] = to_int(rec[c])
        out.append(rec)
    return out


def is_disused(rec):
    """개정구분이 폐기 · 삭제이거나 제정차수에 '(폐기)' 가 붙은 행 (둘 중 한쪽에만 표시된 행이 있다)
    '(폐기후제정)' · '(폐기후 제정)' 은 다시 제정된 사용 중 표준이라 폐기가 아니다"""
    enact = rec.pop("_ENACT", None) or ""
    rvsn = rec.pop("_RVSN", None)
    return rvsn in ("폐기", "삭제") or re.search(r"\(\s*폐기\s*\)", enact) is not None


def set_status(kind, rec, stats):
    rec["STTS_CD"] = "DISUSE" if is_disused(rec) else "USE"
    if rec["STTS_CD"] == "DISUSE":
        stats[f"{kind}.파일_폐기표시"] += 1


def finish_word(rec, stats):
    rec["ENG_NM"] = rec.get("ENG_NM") or rec["ENG_ABBR_NM"]
    set_status("WORD", rec, stats)


def finish_domain(rec, abbr_by_cl, stats):
    data_type = rec.pop("_TYPE", None)
    if not rec.get("DATA_LEN"):
        rec["DATA_LEN"] = None
    if not rec.get("DATA_SCALE"):
        rec["DATA_SCALE"] = None
    if data_type and rec["DATA_LEN"] is not None:
        size = f"{rec['DATA_LEN']},{rec['DATA_SCALE']}" if rec["DATA_SCALE"] else f"{rec['DATA_LEN']}"
        data_type = f"{data_type}({size})"
    rec["DATA_TYPE"] = data_type
    rec["DMN_ABBR"] = abbr_by_cl.get(rec.get("DMN_CL_NM"))
    if not rec["DMN_ABBR"]:
        stats["DOMAIN.분류어_없음"] += 1
    set_status("DOMAIN", rec, stats)


def finish_term(rec, dmn_index, stats):
    dmn_nm = rec.pop("_DMN_NM", None)
    rec["DMN_ID"] = dmn_index.get(dmn_nm)
    if dmn_nm and not rec["DMN_ID"]:
        stats["TERM.도메인_미연결"] += 1
    set_status("TERM", rec, stats)


# ───────────────────────── DB ─────────────────────────
def connect(read_only):
    yml = APP_YML.read_text(encoding="utf-8")
    host, port, db = re.search(r"postgresql://([^:/]+):(\d+)/(\w+)", yml).groups()
    user = re.search(r"username:\s*(\S+)", yml).group(1)
    pw = re.search(r"password:\s*(\S+)", yml).group(1)
    opts = "-c default_transaction_read_only=on" if read_only else ""
    return psycopg.connect(host=host, port=port, dbname=db, user=user, password=pw, options=opts)


def fetch_dicts(con, sql, params):
    cur = con.execute(sql, params)
    names = [d.name.upper() for d in cur.description]
    return [dict(zip(names, row)) for row in cur.fetchall()]


def column_limits(con, table):
    rows = con.execute(
        "SELECT UPPER(COLUMN_NAME), CHARACTER_MAXIMUM_LENGTH FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_NAME = %s",
        (table.lower(),),
    ).fetchall()
    return dict(rows)


def check_ordr(con, src, ordr):
    """출처의 마지막 차수(다시 넣기) 또는 마지막 차수 + 1 (새 차수) 만 허용한다. 마지막 차수를 돌려준다
    마지막 차수 = 단어 · 도메인 · 용어 테이블 STD_ORDR 의 최댓값 (종류별로 따로 넣어도 출처의 차수는 하나로 이어진다)"""
    if not con.execute("SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME = 't_cmn_std_word'").fetchone():
        raise SystemExit("T_CMN_STD_WORD 가 없습니다. sql/01_std.sql 의 [14] 를 먼저 적용하세요")
    last = con.execute(
        "SELECT GREATEST("
        "(SELECT COALESCE(MAX(STD_ORDR), 0) FROM T_CMN_STD_WORD WHERE SRC_SE = %(src)s), "
        "(SELECT COALESCE(MAX(STD_ORDR), 0) FROM T_CMN_STD_DOMAIN WHERE SRC_SE = %(src)s), "
        "(SELECT COALESCE(MAX(STD_ORDR), 0) FROM T_CMN_STD_TERM WHERE SRC_SE = %(src)s))",
        {"src": src},
    ).fetchone()[0]
    if ordr < 1 or ordr not in (last, last + 1):
        raise SystemExit(f"{src} 의 마지막 차수는 {last} 입니다. --ordr 는 {last}(다시 넣기) 또는 {last + 1}(새 차수) 만 됩니다")
    return last


def load_existing(con, kind, src, ordr):
    """(직전 차수까지의 최신 행 {ID: 행}, 이름 → (ID, 번호), 다음 번호)
    이름 · 번호는 이 차수 행까지 포함해서 본다 (같은 차수를 다시 넣어도 ID 가 바뀌지 않게)"""
    table, pk, _, name_col = TABLE[kind]
    rows = fetch_dicts(con, f"SELECT * FROM {table} WHERE SRC_SE = %s ORDER BY {pk}, STD_ORDR", (src,))
    base, by_name, next_no = {}, {}, 1
    for row in rows:
        by_name[row[name_col]] = (row[pk], row["SRC_NO"])
        next_no = max(next_no, (row["SRC_NO"] or 0) + 1)
        if row["STD_ORDR"] < ordr:
            base[row[pk]] = row  # 차수 순이라 마지막에 남는 행이 직전 차수까지의 최신
    return base, by_name, next_no


def diff(kind, src, records, existing, partial, stats):
    """이번 차수에 넣을 행 (CHG_SE 포함). 바뀌지 않은 표준은 넣지 않는다"""
    _, pk, prefix, name_col = TABLE[kind]
    base, by_name, next_no = existing
    out, in_file = [], set()
    for rec in records:
        hit = by_name.get(rec[name_col])
        if hit:
            rec[pk], rec["SRC_NO"] = hit
        else:
            rec[pk], rec["SRC_NO"] = f"{src}-{prefix}{next_no}", next_no
            by_name[rec[name_col]] = (rec[pk], next_no)
            next_no += 1
        in_file.add(rec[pk])
        prev = base.get(rec[pk])
        if prev is None:
            rec["CHG_SE"] = "NEW"
        elif any(norm(prev.get(c)) != norm(rec.get(c)) for c in CONTENT[kind]):
            rec["CHG_SE"] = "MODIFY"
        else:
            stats[f"{kind}.변경없음"] += 1
            continue
        stats[f"{kind}.{rec['CHG_SE']}"] += 1
        out.append(rec)
    if not partial:
        for pk_val, prev in base.items():
            if pk_val in in_file or prev["STTS_CD"] == "DISUSE":
                continue
            row = {c: prev.get(c) for c in CONTENT[kind] + [pk, "SRC_NO"]}
            row["STTS_CD"], row["CHG_SE"] = "DISUSE", "DELETE"
            out.append(row)
            stats[f"{kind}.DELETE"] += 1
    return out


def fit_lengths(kind, records, limits, stats):
    """컬럼 길이 초과 : 약어 · 이름은 행을 건너뛰고, 나머지 설명성 컬럼은 잘라서 넣는다"""
    strict = set(REQUIRED[kind]) | {"DMN_ABBR"}
    kept = []
    for rec in records:
        ok = True
        for c, v in rec.items():
            limit = limits.get(c)
            if isinstance(v, str) and limit and len(v) > limit:
                if c in strict:
                    stats[f"{kind}.길이초과_제외({c})"] += 1
                    ok = False
                    break
                rec[c] = v[:limit]
                stats[f"{kind}.길이초과_잘림({c})"] += 1
        if ok:
            kept.append(rec)
    return kept


def write(con, kind, src, ordr, records):
    """이 차수의 행을 지우고 다시 넣은 뒤, ID 별 마지막 차수만 LTST_YN = 'Y'
    (최신 유니크 인덱스가 있어 새 행은 'N' 으로 넣고, 이전 행 내리기 → 마지막 행 올리기 순으로 바꾼다)"""
    table, pk, _, _ = TABLE[kind]
    con.execute(f"DELETE FROM {table} WHERE SRC_SE = %s AND STD_ORDR = %s", (src, ordr))
    if records:
        cols = sorted({c for r in records for c in r})
        insert_cols = cols + ["SRC_SE", "STD_ORDR", "LTST_YN", "CREATR_ID", "MDFR_ID"]
        sql = f"INSERT INTO {table} ({', '.join(insert_cols)}) VALUES ({', '.join(['%s'] * len(insert_cols))})"
        with con.cursor() as cur:
            cur.executemany(sql, [tuple(r.get(c) for c in cols) + (src, ordr, "N", USER_ID, USER_ID) for r in records])
    last = f"(SELECT {pk}, MAX(STD_ORDR) AS MX FROM {table} WHERE SRC_SE = %s GROUP BY {pk})"
    con.execute(
        f"UPDATE {table} T SET LTST_YN = 'N', MDFCN_DT = CURRENT_TIMESTAMP FROM {last} L "
        f"WHERE T.{pk} = L.{pk} AND T.STD_ORDR < L.MX AND T.LTST_YN = 'Y'", (src,)
    )
    con.execute(
        f"UPDATE {table} T SET LTST_YN = 'Y' FROM {last} L "
        f"WHERE T.{pk} = L.{pk} AND T.STD_ORDR = L.MX AND T.LTST_YN = 'N'", (src,)
    )


# ───────────────────────── main ─────────────────────────
def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--src", default="MOIS", choices=SOURCES, help="출처 (기본 MOIS)")
    ap.add_argument("--ordr", type=int, required=True, help="차수 (마지막 차수 또는 마지막 차수 + 1)")
    ap.add_argument("--word", help="공통표준단어 내보내기 파일")
    ap.add_argument("--domain", help="공통표준도메인 내보내기 파일")
    ap.add_argument("--term", help="공통표준용어 내보내기 파일")
    ap.add_argument("--term-limit", type=int, help="폐기되지 않은 용어를 파일 순서대로 앞에서 N 건만")
    ap.add_argument("--apply", action="store_true", help="DB 에 적재 (없으면 검증만)")
    args = ap.parse_args()
    files = {"WORD": args.word, "DOMAIN": args.domain, "TERM": args.term}
    if not any(files.values()):
        ap.error("--word · --domain · --term 중 하나 이상 지정하세요")
    src, ordr = args.src, args.ordr

    stats = Counter()
    data = {kind: read_file(path, kind, stats) for kind, path in files.items() if path}

    with connect(read_only=not args.apply) as con:
        last = check_ordr(con, src, ordr)
        latest = "WHERE SRC_SE = %s AND LTST_YN = 'Y'"
        if "WORD" in data:
            for rec in data["WORD"]:
                finish_word(rec, stats)
        if "DOMAIN" in data:
            # 분류어 : 도메인분류명과 이름이 같은 형식단어의 영문약어 (예: 가격 → PRC). 단어 파일이 없으면 적재된 단어에서
            if "WORD" in data:
                abbr_by_cl = {w["WORD_NM"]: w["ENG_ABBR_NM"] for w in data["WORD"] if w.get("FRM_WORD_YN") == "Y"}
            else:
                abbr_by_cl = dict(con.execute(
                    f"SELECT WORD_NM, ENG_ABBR_NM FROM T_CMN_STD_WORD {latest} AND FRM_WORD_YN = 'Y'", (src,)
                ).fetchall())
            for rec in data["DOMAIN"]:
                finish_domain(rec, abbr_by_cl, stats)

        rows, dmn_index = {}, None
        for kind in KINDS:
            if kind not in data:
                continue
            existing = load_existing(con, kind, src, ordr)
            if kind == "TERM":
                # 용어 → 도메인 : 이번에 넣는 도메인 → 이미 적재된 같은 출처 도메인
                if dmn_index is None:
                    dmn_index = dict(con.execute(f"SELECT DMN_NM, DMN_ID FROM T_CMN_STD_DOMAIN {latest}", (src,)).fetchall())
                for rec in data["TERM"]:
                    finish_term(rec, dmn_index, stats)
                if args.term_limit:
                    data["TERM"] = [r for r in data["TERM"] if r["STTS_CD"] == "USE"][:args.term_limit]
            partial = kind == "TERM" and bool(args.term_limit)  # 일부만 넣을 때는 DELETE 를 만들지 않는다
            rows[kind] = fit_lengths(kind, diff(kind, src, data[kind], existing, partial, stats),
                                     column_limits(con, TABLE[kind][0]), stats)
            if kind == "DOMAIN":
                dmn_index = {nm: hit[0] for nm, hit in existing[1].items()}  # diff 가 새 도메인 ID 까지 채운 이름 → ID

        print(f"■ {src} {ordr}차 ({'다시 넣기' if ordr == last else '새 차수'}, 비교 기준 {ordr - 1}차까지의 최신)")
        for kind in KINDS:
            if kind in data:
                print(f"  {TABLE[kind][0]:<17} 파일 {len(data[kind]):>6}건 → 이 차수에 넣을 행 {len(rows[kind]):>6}건")
        print("■ 검증 결과")
        for k in sorted(stats):
            print(f"  {k}: {stats[k]}")
        no_abbr = sorted({r["DMN_CL_NM"] for r in data.get("DOMAIN", []) if not r.get("DMN_ABBR") and r.get("DMN_CL_NM")})
        if no_abbr:
            print(f"  분류어를 못 찾은 도메인분류명: {', '.join(no_abbr)}")

        if not args.apply:
            print("\n(dry-run) DB 에 쓰지 않았습니다. 적재하려면 --apply")
            return
        for kind in KINDS:
            if kind in rows:
                write(con, kind, src, ordr, rows[kind])
                print(f"  {TABLE[kind][0]} 적재 완료")
        con.commit()
    print("완료")


if __name__ == "__main__":
    main()
