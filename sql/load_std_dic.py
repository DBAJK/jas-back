"""
원천 표준사전(HOWS_D403_001_데이터표준사전.xlsx) → T_STD_DOMAIN / T_STD_WORD / T_STD_TERM 적재

  출처(SRC_SE)  : MCEE 기후부, KECO 환경공단, MOIS 행정안전부, HWIS2 2차
  식별          : (SRC_SE, SRC_NO = 시트 행 번호), ID = '{SRC_SE}-{W|T|D}{SRC_NO}'
                  → 여러 번 실행해도 같은 행을 덮어쓴다 (자체 표준 'W0001' 형식 ID 와 겹치지 않음)
  용어 → 도메인 : 같은 출처의 도메인명 → 행정안전부 → 나머지 출처 순으로 찾는다
  등록 · 수정자 : jgkim

  사전 조건 : sql/01_std.sql 의 [2] · [3] · [8] 적용
  실행      : (기본은 검증만 하는 dry-run, DB 에 쓰려면 --apply)
    D:/git/pbl/jas-mcp/.venv/Scripts/python.exe -I sql/load_std_dic.py "<엑셀 경로>"
    D:/git/pbl/jas-mcp/.venv/Scripts/python.exe -I sql/load_std_dic.py "<엑셀 경로>" --apply
    --only MCEE,MOIS  : 단어 · 용어를 일부 출처만 (도메인은 용어 연결을 위해 항상 전체)
"""
import argparse
import re
import sys
import zipfile
from collections import Counter, defaultdict
from pathlib import Path
from xml.etree import ElementTree as ET

import psycopg
from psycopg.types.json import Jsonb

sys.stdout.reconfigure(encoding="utf-8")

USER_ID = "jgkim"
APP_YML = Path(__file__).resolve().parent.parent / "src" / "main" / "resources" / "application.yml"
SRC_ORDER = ["MCEE", "KECO", "MOIS", "HWIS2"]

# 시트별 매핑 : 대상 컬럼 → 엑셀 헤더명 (헤더가 깨진 2차 시트는 열 번호)
#   '@' 로 시작하는 대상은 도메인 출처 부가정보 (T_STD_DOMAIN.SRC_ATTR JSONB 의 키, 01_std.sql [8])
SHEETS = {
    "DOMAIN": {
        "MCEE": ("기후부_표준도메인", {
            "DMN_NM": "도메인명", "DMN_ABBR": "분류어", "DMN_DC": "도메인설명",
            "_TYPE": "논리데이터타입", "DATA_LEN": "길이", "DATA_SCALE": "길이(소수점)",
            "DMN_GROUP_NM": "도메인그룹", "PRVC_YN": "개인정보여부", "ENCPT_YN": "암호화여부",
            "@도메인유형": "도메인유형", "@코드유형명": "코드유형명", "@코드상세유형명": "코드상세유형명",
            "@제정차수": "공통표준제정차수", "@공통표준도메인명": "공통표준도메인명",
        }),
        "KECO": ("환경공단_표준도메인", {
            "DMN_NM": "표준도메인명(*)", "DMN_ABBR": "분류어", "DMN_DC": "도메인설명",
            "_TYPE": "논리데이터타입(*)", "DATA_LEN": "길이(*)", "DATA_SCALE": "길이(소수점)",
            "DMN_GROUP_NM": "도메인그룹(*)", "PRVC_YN": "개인정보여부", "ENCPT_YN": "암호화여부",
            "@도메인유형": "도메인유형",
        }),
        "MOIS": ("행정안전부_표준도메인", {
            "DMN_NM": "공통표준도메인명", "DMN_DC": "공통표준도메인설명",
            "_TYPE": "데이터타입", "DATA_LEN": "데이터길이", "DATA_SCALE": "데이터소수점길이",
            "DMN_GROUP_NM": "공통표준도메인그룹명", "DMN_CL_NM": "공통표준도메인분류명",
            "@저장형식": "저장형식", "@표현형식": "표현형식", "@단위": "단위", "@허용값": "허용값",
            "@제정차수": "제정차수", "@개정구분": "개정구분명(폐기 또는 변경)", "@개정항목": "개정항목", "@개정사유": "개정사유",
        }),
        "HWIS2": ("2차_표준도메인", {
            "DMN_GROUP_NM": 3, "DMN_NM": 4, "DMN_CL_NM": 5, "_TYPE": 8, "DATA_LEN": 9, "DATA_SCALE": 10,
        }),
    },
    "WORD": {
        "MCEE": ("기후부 표준단어", {
            "WORD_NM": "표준단어명", "ENG_ABBR_NM": "표준단어 영문약어명", "ENG_NM": "표준단어 영문명", "WORD_DC": "표준단어 설명",
            "FRM_WORD_YN": "형식단어여부", "DMN_CL_NM": "표준도메인분류명", "SYN_LIST": "이음동의어 목록",
            "PRHB_WORD_LIST": "금칙어 목록", "RVSN_SE_NM": "변경구분", "CMN_STD_YN": "범정부표준여부",
        }),
        "KECO": ("환경공단_표준단어", {
            "WORD_NM": "표준단어명(*)", "ENG_NM": "표준단어 영문명(*)", "ENG_ABBR_NM": "표준단어 영문약어명(*)",
            "WORD_DC": "표준단어 설명", "SYN_LIST": "이음동의어 목록", "_WORD_TYPE": "표준단어유형",
        }),
        "MOIS": ("행정안전부_표준단어", {
            "WORD_NM": "공통표준단어명", "ENG_ABBR_NM": "공통표준단어영문약어명", "ENG_NM": "공통표준단어 영문명",
            "WORD_DC": "공통표준단어 설명", "FRM_WORD_YN": "형식단어여부", "DMN_CL_NM": "공통표준도메인분류명",
            "SYN_LIST": "이음동의어 목록", "PRHB_WORD_LIST": "금칙어 목록", "ENACT_ORDR": "제정차수",
            "RVSN_SE_NM": "개정구분명(폐기 또는 변경)", "RVSN_ARTCL": "개정항목", "RVSN_RSN": "개정사유",
        }),
        "HWIS2": ("2차_표준단어", {
            "WORD_NM": 3, "ENG_ABBR_NM": 4, "ENG_NM": 5, "WORD_DC": 6,
        }),
    },
    "TERM": {
        "MCEE": ("기후부_표준용어", {
            "TERM_NM": "용어명", "ENG_ABBR_NM": "용어영문명", "_DMN_NM": "도메인명", "TERM_DC": "용어설명",
            "PRVC_YN": "개인정보여부", "ENCPT_YN": "암호화여부", "_STD_YN": "표준여부",
            "ENACT_ORDR": "공통표준제정차수", "CMN_STD_MPNG_YN": "공통표준매핑여부", "CMN_STD_TERM_NM": "공통표준용어명",
        }),
        "KECO": ("환경공단_표준용어", {
            "TERM_NM": "표준용어명(*)", "ENG_ABBR_NM": "표준용어 영문명(*)", "_DMN_NM": "표준도메인명(*)",
            "TERM_DC": "표준용어설명", "PRVC_YN": "개인정보여부", "ENCPT_YN": "암호화여부", "_STD_YN": "표준여부",
        }),
        "MOIS": ("행정안전부_표준용어", {
            "TERM_NM": "공통표준용어명", "TERM_DC": "공통표준용어설명", "ENG_ABBR_NM": "공통표준용어영문약어명",
            "_DMN_NM": "공통표준도메인명", "ALWNC_VL": "허용값", "STRG_FRMT": "저장 형식", "EXPRS_FRMT": "표현 형식",
            "ADMIN_STD_CD_NM": "행정표준코드명", "JRSDC_INST_NM": "소관기관명", "SYN_LIST": "용어 이음동의어 목록",
            "ENACT_ORDR": "제정차수", "RVSN_SE_NM": "개정구분명(폐기 또는 변경)", "RVSN_ARTCL": "개정항목", "RVSN_RSN": "개정사유",
        }),
        "HWIS2": ("2차_표준용어", {
            "ENACT_ORDR": "제정차수", "TERM_NM": "공통표준용어명", "TERM_DC": "공통표준용어설명",
            "ENG_ABBR_NM": "공통표준용어영문약어명", "_DMN_NM": "공통표준도메인명", "ALWNC_VL": "허용값",
            "STRG_FRMT": "저장 형식", "EXPRS_FRMT": "표현 형식", "ADMIN_STD_CD_NM": "행정표준코드명",
            "JRSDC_INST_NM": "소관기관명", "SYN_LIST": "용어 이음동의어 목록",
        }),
    },
}

TABLE = {"DOMAIN": ("T_STD_DOMAIN", "DMN_ID", "D"), "WORD": ("T_STD_WORD", "WORD_ID", "W"), "TERM": ("T_STD_TERM", "TERM_ID", "T")}
# 비면 안 되는 컬럼 (비어 있으면 건너뜀)
REQUIRED = {"DOMAIN": ["DMN_NM"], "WORD": ["WORD_NM", "ENG_ABBR_NM"], "TERM": ["TERM_NM", "ENG_ABBR_NM"]}
YN_COLUMNS = {"PRVC_YN", "ENCPT_YN", "FRM_WORD_YN", "CMN_STD_YN", "CMN_STD_MPNG_YN"}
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


# ───────────────────────── 시트 → 행 ─────────────────────────
def read_sheet(wb, kind, src, stats):
    sheet, mapping = SHEETS[kind][src]
    rows = iter(wb.rows(sheet))
    _, header = next(rows)
    header_col = {re.sub(r"\s+", " ", v).strip(): k for k, v in header.items()}
    cols = {}
    for target, h in mapping.items():
        if isinstance(h, int):
            cols[target] = h
        elif h in header_col:
            cols[target] = header_col[h]
        else:
            raise SystemExit(f"[{sheet}] 헤더 '{h}' 를 찾을 수 없습니다")

    out = []
    for row_no, values in rows:
        rec = {t: clean(values.get(c)) for t, c in cols.items()}
        if not any(rec.values()):
            continue
        src_no = row_no - 1
        if any(rec.get(c) is None for c in REQUIRED[kind]):
            stats[f"{kind}.{src}.필수값누락"] += 1
            continue
        rec["SRC_SE"], rec["SRC_NO"] = src, src_no
        rec[TABLE[kind][1]] = f"{src}-{TABLE[kind][2]}{src_no}"
        for c in YN_COLUMNS & rec.keys():
            rec[c] = "Y" if (rec[c] or "").upper() in ("Y", "T") else "N"
        for c in INT_COLUMNS & rec.keys():
            rec[c] = to_int(rec[c])
        out.append(rec)
    return out


def finish_domain(rec):
    data_type = rec.pop("_TYPE", None)
    if data_type and rec.get("DATA_LEN") is not None:
        size = f"{rec['DATA_LEN']},{rec['DATA_SCALE']}" if rec.get("DATA_SCALE") else f"{rec['DATA_LEN']}"
        data_type = f"{data_type}({size})"
    rec["DATA_TYPE"] = data_type
    rec["DMN_ABBR"] = rec.get("DMN_ABBR") or ""
    attr = {k[1:]: rec.pop(k) for k in [k for k in rec if k.startswith("@")]}
    attr = {k: v for k, v in attr.items() if v is not None}
    rec["SRC_ATTR"] = Jsonb(attr) if attr else None


def finish_word(rec):
    word_type = rec.pop("_WORD_TYPE", None)
    if word_type == "분류어":
        rec["FRM_WORD_YN"] = "Y"
    rec["ENG_NM"] = rec.get("ENG_NM") or rec["ENG_ABBR_NM"]
    rec["STTS_CD"] = "DEPRECATED" if rec.get("RVSN_SE_NM") in ("폐기", "삭제") else "USE"


def finish_term(rec, domain_index, stats):
    dmn_nm = rec.pop("_DMN_NM", None)
    std_yn = rec.pop("_STD_YN", None)
    rec["DMN_ID"] = None
    if dmn_nm:
        for src in [rec["SRC_SE"], "MOIS"] + SRC_ORDER:
            if (src, dmn_nm) in domain_index:
                rec["DMN_ID"] = domain_index[(src, dmn_nm)]
                if src != rec["SRC_SE"]:
                    stats[f"TERM.{rec['SRC_SE']}.도메인_타출처연결"] += 1
                break
        else:
            stats[f"TERM.{rec['SRC_SE']}.도메인_미연결"] += 1
    if rec.get("RVSN_SE_NM") in ("폐기", "삭제"):
        rec["STTS_CD"] = "DEPRECATED"
    elif std_yn == "N":
        rec["STTS_CD"] = "VERIFY"
    else:
        rec["STTS_CD"] = "USE"


# ───────────────────────── DB ─────────────────────────
def connect(read_only):
    yml = APP_YML.read_text(encoding="utf-8")
    host, port, db = re.search(r"postgresql://([^:/]+):(\d+)/(\w+)", yml).groups()
    user = re.search(r"username:\s*(\S+)", yml).group(1)
    pw = re.search(r"password:\s*(\S+)", yml).group(1)
    opts = "-c default_transaction_read_only=on" if read_only else ""
    return psycopg.connect(host=host, port=port, dbname=db, user=user, password=pw, options=opts)


def column_limits(con, table):
    rows = con.execute(
        "SELECT UPPER(COLUMN_NAME), CHARACTER_MAXIMUM_LENGTH FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_NAME = %s",
        (table.lower(),),
    ).fetchall()
    return dict(rows)


def fit_lengths(kind, records, limits, stats, apply):
    """컬럼 길이 초과 : 약어 · 이름은 행을 건너뛰고, 나머지 설명성 컬럼은 잘라서 넣는다"""
    strict = set(REQUIRED[kind]) | {"DMN_ABBR"}
    missing = sorted({c for r in records for c in r if c not in limits})
    if missing:
        msg = f"{TABLE[kind][0]} 에 컬럼 {missing} 이 없습니다. 01_std.sql 의 [2] · [3] · [8] 적용 여부를 확인하세요"
        if apply:
            raise SystemExit(msg)
        print("  ※ " + msg + " (dry-run 은 해당 컬럼을 빼고 검증)")
    kept = []
    for rec in records:
        for c in missing:
            rec.pop(c, None)
        ok = True
        for c, v in rec.items():
            limit = limits.get(c)
            if isinstance(v, str) and limit and len(v) > limit:
                if c in strict:
                    stats[f"{kind}.{rec['SRC_SE']}.길이초과_제외({c})"] += 1
                    ok = False
                    break
                rec[c] = v[:limit]
                stats[f"{kind}.{rec['SRC_SE']}.길이초과_잘림({c})"] += 1
        if ok:
            kept.append(rec)
    return kept


def upsert(con, kind, records):
    table, pk, _ = TABLE[kind]
    cols = sorted({c for r in records for c in r})
    rows = [tuple(r.get(c) for c in cols) for r in records]
    insert_cols = cols + ["USE_YN", "CRT_DT", "CREATR_ID", "MDFCN_DT", "MDFR_ID"]
    values = ", ".join(["%s"] * len(cols)) + ", 'Y', CURRENT_TIMESTAMP, %s, CURRENT_TIMESTAMP, %s"
    updates = ", ".join(f"{c} = EXCLUDED.{c}" for c in cols if c != pk)
    sql = (
        f"INSERT INTO {table} ({', '.join(insert_cols)}) VALUES ({values}) "
        f"ON CONFLICT ({pk}) DO UPDATE SET {updates}, USE_YN = 'Y', MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = EXCLUDED.MDFR_ID"
    )
    with con.cursor() as cur:
        cur.executemany(sql, [row + (USER_ID, USER_ID) for row in rows])


# ───────────────────────── main ─────────────────────────
def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("xlsx")
    ap.add_argument("--apply", action="store_true", help="DB 에 적재 (없으면 검증만)")
    ap.add_argument("--only", help="출처 일부만 (예: MCEE,MOIS)")
    args = ap.parse_args()
    sources = args.only.split(",") if args.only else SRC_ORDER

    wb = Workbook(args.xlsx)
    stats = Counter()
    data = defaultdict(list)

    # 도메인은 용어 연결을 위해 --only 와 관계없이 항상 전체 출처를 적재한다
    domain_index = {}
    for src in SRC_ORDER:
        for rec in read_sheet(wb, "DOMAIN", src, stats):
            finish_domain(rec)
            key = (src, rec["DMN_NM"])
            if key in domain_index:
                stats[f"DOMAIN.{src}.중복도메인명"] += 1
            else:
                domain_index[key] = rec["DMN_ID"]
            data["DOMAIN"].append(rec)

    for src in sources:
        for rec in read_sheet(wb, "WORD", src, stats):
            finish_word(rec)
            data["WORD"].append(rec)
        for rec in read_sheet(wb, "TERM", src, stats):
            finish_term(rec, domain_index, stats)
            data["TERM"].append(rec)

    with connect(read_only=not args.apply) as con:
        for kind in ("DOMAIN", "WORD", "TERM"):
            data[kind] = fit_lengths(kind, data[kind], column_limits(con, TABLE[kind][0]), stats, args.apply)

        # 길이 초과로 빠진 도메인을 가리키는 용어는 도메인을 비운다
        loaded_domains = {r["DMN_ID"] for r in data["DOMAIN"]}
        for rec in data["TERM"]:
            if rec["DMN_ID"] and rec["DMN_ID"] not in loaded_domains:
                rec["DMN_ID"] = None
                stats[f"TERM.{rec['SRC_SE']}.도메인_제외로_미연결"] += 1

        print("■ 적재 대상")
        for kind in ("DOMAIN", "WORD", "TERM"):
            by_src = Counter(r["SRC_SE"] for r in data[kind])
            shown = SRC_ORDER if kind == "DOMAIN" else sources
            print(f"  {TABLE[kind][0]:<13} {len(data[kind]):>6}건  " + ", ".join(f"{s} {by_src[s]}" for s in shown))
        print("■ 검증 결과")
        for k in sorted(stats):
            print(f"  {k}: {stats[k]}")

        if not args.apply:
            print("\n(dry-run) DB 에 쓰지 않았습니다. 적재하려면 --apply")
            return
        for kind in ("DOMAIN", "WORD", "TERM"):
            upsert(con, kind, data[kind])
            print(f"  {TABLE[kind][0]} 적재 완료")
        con.commit()
    print("완료")


if __name__ == "__main__":
    main()
