package jas.jasback.domain.erd.service;

import jas.jasback.com.BaseMap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * ERD 3-way 머지 (공통 조상 base · 현재 브랜치 ours · 합쳐 들어오는 쪽 theirs)
 *
 * 객체의 uuid 로 맞춘다. 같은 id 의 객체가
 *   - ours 와 theirs 가 같으면 그대로,
 *   - 한쪽만 base 에서 바뀌었으면 바뀐 쪽을 (추가 · 수정 · 삭제 모두),
 *   - 양쪽이 서로 다르게 바뀌었으면 충돌.
 *
 * 충돌 단위 (합의한 규칙)
 *   - 테이블 : 이름 · 설명 · 컬럼 어느 하나라도 양쪽이 다르게 바꿨으면 그 테이블 전체가 충돌 (컬럼 단위로 풀지 않는다)
 *   - 관계   : 카디널리티 · 식별 · 부모 컬럼 연결 등을 양쪽이 다르게 바꿨으면 그 관계가 충돌
 *   충돌은 resolutions 로 풀고, 풀리지 않은 충돌이 남아 있으면 결과 스냅샷을 만들지 않는다.
 *     id → "OURS" / "THEIRS" : 그 쪽 내용 그대로
 *     id → 테이블 객체(Map)   : 화면에서 양쪽 컬럼을 골라 합치거나 직접 고친 결과 그대로 (테이블 충돌만)
 *     id → 주제 영역 객체(Map) : 화면에서 이름 / 색을 골라 합치거나 직접 고친 결과 그대로 (주제 영역 충돌만)
 *   주제 영역 충돌 단위 : 이름 / 색을 양쪽이 다르게 바꿨으면 그 주제 영역이 충돌 (위치 / 크기는 충돌이 아니다)
 *
 * 충돌로 보지 않는 것 (화면 배치)
 *   - 테이블 위치, 관계선 연결점(좌/우), 주제 영역의 위치 / 크기 : 양쪽이 달라도 현재 브랜치(ours) 쪽을 따른다.
 *     단, ours 가 안 건드렸으면 theirs 의 변경을 가져온다. 자동 정렬로 위치가 모두 바뀌어도 충돌이 쏟아지지 않게 하려는 것이다.
 *
 * 머지 뒤 정리 : 합쳐진 결과에서 앞뒤가 맞지 않는 관계(없는 테이블 · 컬럼을 가리키는 관계)는 빼고 경고로 알린다.
 */
final class ErdMerger {
    private ErdMerger() {
    }

    // positionDiffs = 양쪽이 같은 테이블을 서로 다른 곳으로 옮긴 경우 (화면이 양쪽 위치를 보여 주고 어느 쪽을 따를지 고르게 한다)
    //   [{ tableId, name, ours : {posX, posY}, theirs : {posX, posY} }]  결과에 들어간 위치는 ours 쪽이다
    // subjectDiffs  = 양쪽이 같은 주제 영역의 위치 / 크기를 서로 다르게 바꾼 경우. 결과에 들어간 것은 ours 쪽이다
    //   [{ subjectId, name, ours : {posX, posY, width, height}, theirs : {...} }]
    record Result(Map<String, Object> snapshot, List<BaseMap> conflicts, List<String> warnings,
                  List<BaseMap> positionDiffs, List<BaseMap> subjectDiffs) {
    }

    @SuppressWarnings("unchecked")
    static Result merge(Map<String, Object> base, Map<String, Object> ours, Map<String, Object> theirs, Map<String, Object> resolutions) {
        List<BaseMap> conflicts = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        List<BaseMap> positionDiffs = new ArrayList<>();
        List<BaseMap> subjectDiffs = new ArrayList<>();

        // ───────── 테이블 ─────────
        Map<String, Map<String, Object>> baseTables = index(list(base, "tables"), "tableId");
        Map<String, Map<String, Object>> oursTables = index(list(ours, "tables"), "tableId");
        Map<String, Map<String, Object>> theirsTables = index(list(theirs, "tables"), "tableId");

        Map<String, Map<String, Object>> mergedTables = new LinkedHashMap<>();
        for (String id : union(oursTables, theirsTables)) {
            Map<String, Object> b = baseTables.get(id);
            Map<String, Object> o = oursTables.get(id);
            Map<String, Object> t = theirsTables.get(id);

            Map<String, Object> chosen;
            Object oc = tableContent(o);
            Object tc = tableContent(t);
            Object bc = tableContent(b);
            if (Objects.equals(oc, tc)) {
                chosen = o;
            } else if (Objects.equals(bc, oc)) {
                chosen = t;
            } else if (Objects.equals(bc, tc)) {
                chosen = o;
            } else {
                Object resolution = resolutions.get(id);
                if (resolution == null) {
                    conflicts.add(conflict("TABLE", id, tableName(o, t, b), state(b, o), state(b, t),
                            tableView(b), tableView(o), tableView(t), o, t));
                    continue;
                }
                chosen = resolution instanceof Map<?, ?> custom ? customTable(id, custom) : "THEIRS".equals(String.valueOf(resolution)) ? t : o;
            }
            if (chosen == null) {
                continue;   // 삭제된 테이블
            }

            // 위치 : ours 가 안 건드렸으면 theirs 의 변경을, 아니면 ours 를 따른다
            Map<String, Object> merged = new LinkedHashMap<>(chosen);
            Map<String, Object> layoutFrom = layoutSource(b, o, t, ErdMerger::tableLayout);
            merged.put("posX", number(layoutFrom.get("posX")));
            merged.put("posY", number(layoutFrom.get("posY")));
            merged.put("subjectId", null);   // 어느 영역 안에 있는지는 화면이 위치로 다시 정한다
            mergedTables.put(id, merged);

            // 양쪽이 모두 base 에서 위치를 옮겼고 서로 다른 곳이면 어느 쪽 위치를 따를지 사용자가 정하도록 알린다
            if (o != null && t != null) {
                Map<String, Object> lb = tableLayout(b);
                Map<String, Object> lo = tableLayout(o);
                Map<String, Object> lt = tableLayout(t);
                boolean oursMoved = b == null || !Objects.equals(lb, lo);
                boolean theirsMoved = b == null || !Objects.equals(lb, lt);
                if (oursMoved && theirsMoved && !Objects.equals(lo, lt)) {
                    positionDiffs.add(new BaseMap().set("tableId", id).set("name", text(merged.get("tableNm"))).set("ours", lo).set("theirs", lt));
                }
            }
        }

        // ───────── 관계 ─────────
        Map<String, Map<String, Object>> baseRelations = index(list(base, "relations"), "relId");
        Map<String, Map<String, Object>> oursRelations = index(list(ours, "relations"), "relId");
        Map<String, Map<String, Object>> theirsRelations = index(list(theirs, "relations"), "relId");

        Map<String, Map<String, Object>> mergedRelations = new LinkedHashMap<>();
        for (String id : union(oursRelations, theirsRelations)) {
            Map<String, Object> b = baseRelations.get(id);
            Map<String, Object> o = oursRelations.get(id);
            Map<String, Object> t = theirsRelations.get(id);

            Map<String, Object> chosen;
            Object oc = relationContent(o);
            Object tc = relationContent(t);
            Object bc = relationContent(b);
            if (Objects.equals(oc, tc)) {
                chosen = o;
            } else if (Objects.equals(bc, oc)) {
                chosen = t;
            } else if (Objects.equals(bc, tc)) {
                chosen = o;
            } else {
                Object resolution = resolutions.get(id);
                if (resolution == null) {
                    conflicts.add(conflict("RELATION", id, relationName(o, t, b, oursTables, theirsTables, baseTables), state(b, o), state(b, t),
                            relationView(b, baseTables), relationView(o, oursTables), relationView(t, theirsTables), null, null));
                    continue;
                }
                if (resolution instanceof Map<?, ?>) {
                    throw new IllegalArgumentException("관계는 내 것 / 상대 것 중에서만 고를 수 있습니다.");
                }
                chosen = "THEIRS".equals(String.valueOf(resolution)) ? t : o;
            }
            if (chosen == null) {
                continue;
            }

            Map<String, Object> merged = new LinkedHashMap<>(chosen);
            Map<String, Object> layoutFrom = layoutSource(b, o, t, ErdMerger::relationLayout);
            merged.put("sourceHandle", layoutFrom.get("sourceHandle"));
            merged.put("targetHandle", layoutFrom.get("targetHandle"));
            mergedRelations.put(id, merged);
        }

        // ───────── 주제 영역 (이름 / 색은 충돌 대상, 위치 / 크기는 배치 정보라서 충돌 없이 ours 우선) ─────────
        Map<String, Map<String, Object>> baseSubjects = index(list(base, "subjects"), "subjectId");
        Map<String, Map<String, Object>> oursSubjects = index(list(ours, "subjects"), "subjectId");
        Map<String, Map<String, Object>> theirsSubjects = index(list(theirs, "subjects"), "subjectId");

        List<Map<String, Object>> mergedSubjects = new ArrayList<>();
        for (String id : union(oursSubjects, theirsSubjects)) {
            Map<String, Object> b = baseSubjects.get(id);
            Map<String, Object> o = oursSubjects.get(id);
            Map<String, Object> t = theirsSubjects.get(id);

            // 한쪽이 지운 주제 영역 : 지운 쪽이 안 건드렸으면 다른 쪽을, 아니면 ours 를 따른다 (충돌로 묻지 않는다)
            if (o == null || t == null) {
                Map<String, Object> chosen = Objects.equals(subjectFull(o), subjectFull(b)) ? t : o;
                if (chosen != null) {
                    mergedSubjects.add(new LinkedHashMap<>(chosen));
                }
                continue;
            }

            // 이름 / 색 : 양쪽이 다르게 바꿨으면 충돌
            Object cb = subjectContent(b);
            Object co = subjectContent(o);
            Object ct = subjectContent(t);
            Map<String, Object> source;
            if (Objects.equals(co, ct)) {
                source = o;
            } else if (Objects.equals(cb, co)) {
                source = t;
            } else if (Objects.equals(cb, ct)) {
                source = o;
            } else {
                Object resolution = resolutions.get(id);
                if (resolution == null) {
                    conflicts.add(conflict("SUBJECT", id, subjectName(o, t, b), state(b, o), state(b, t),
                            subjectView(b), subjectView(o), subjectView(t), o, t));
                    continue;
                }
                source = resolution instanceof Map<?, ?> custom ? customSubject(id, custom) : "THEIRS".equals(String.valueOf(resolution)) ? t : o;
            }

            // 위치 / 크기 : ours 가 안 건드렸으면 theirs 의 변경을, 아니면 ours 를 따른다
            Map<String, Object> layoutFrom = layoutSource(b, o, t, ErdMerger::subjectLayout);
            Map<String, Object> merged = new LinkedHashMap<>(source);
            merged.putAll(layoutFrom);
            mergedSubjects.add(merged);

            // 위치 / 크기를 양쪽이 모두 바꿨고 서로 다르면 어느 쪽을 따를지 사용자가 정하도록 알린다
            Map<String, Object> lb = subjectLayout(b);
            Map<String, Object> lo = subjectLayout(o);
            Map<String, Object> lt = subjectLayout(t);
            boolean oursMoved = b == null || !Objects.equals(lb, lo);
            boolean theirsMoved = b == null || !Objects.equals(lb, lt);
            if (oursMoved && theirsMoved && !Objects.equals(lo, lt)) {
                subjectDiffs.add(new BaseMap().set("subjectId", id).set("name", text(merged.get("subjectNm"))).set("ours", lo).set("theirs", lt));
            }
        }

        if (!conflicts.isEmpty()) {
            return new Result(null, conflicts, warnings, positionDiffs, subjectDiffs);
        }

        // ───────── 정리 : 앞뒤가 맞지 않는 관계 빼기 ─────────
        Map<String, Set<String>> columnIdsByTable = new HashMap<>();
        mergedTables.forEach((tableId, table) -> {
            Set<String> ids = new HashSet<>();
            for (Map<String, Object> column : list(table, "columns")) ids.add(text(column.get("columnId")));
            columnIdsByTable.put(tableId, ids);
        });

        List<Map<String, Object>> validRelations = new ArrayList<>();
        for (Map<String, Object> relation : mergedRelations.values()) {
            String parentId = text(relation.get("parentTableId"));
            String childId = text(relation.get("childTableId"));
            boolean valid = columnIdsByTable.containsKey(parentId) && columnIdsByTable.containsKey(childId);
            if (valid) {
                for (Map<String, Object> column : list(relation, "columns")) {
                    if (!columnIdsByTable.get(parentId).contains(text(column.get("parentColumnId")))
                            || !columnIdsByTable.get(childId).contains(text(column.get("childColumnId")))) {
                        valid = false;
                        break;
                    }
                }
            }

            if (valid) {
                validRelations.add(relation);
                continue;
            }

            // 관계를 빼면 그 관계가 자식에 만들어 둔 FK 표시도 일반 컬럼으로 돌려놓는다
            Map<String, Object> child = mergedTables.get(childId);
            if (child != null) {
                Set<String> fkColumnIds = new HashSet<>();
                for (Map<String, Object> column : list(relation, "columns")) fkColumnIds.add(text(column.get("childColumnId")));
                List<Map<String, Object>> columns = new ArrayList<>();
                for (Map<String, Object> column : list(child, "columns")) {
                    Map<String, Object> copy = new LinkedHashMap<>(column);
                    if (fkColumnIds.contains(text(column.get("columnId")))) copy.put("fkYn", "N");
                    columns.add(copy);
                }
                child.put("columns", columns);
            }
            warnings.add("관계 (" + tableLabel(mergedTables.get(parentId), oursTables.get(parentId), theirsTables.get(parentId), baseTables.get(parentId))
                    + " → " + tableLabel(mergedTables.get(childId), oursTables.get(childId), theirsTables.get(childId), baseTables.get(childId))
                    + ") 가 합쳐진 결과의 테이블 / 컬럼과 맞지 않아 제외했습니다.");
        }

        Set<String> names = new HashSet<>();
        for (Map<String, Object> table : mergedTables.values()) {
            String name = text(table.get("tableNm"));
            if (!name.isEmpty() && !names.add(name.toLowerCase())) {
                warnings.add("테이블 이름이 겹칩니다. (" + name + ") 저장하기 전에 이름을 바꿔 주세요.");
            }
        }

        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("dbmsCd", Objects.equals(text(ours.get("dbmsCd")), text(base.get("dbmsCd"))) ? theirs.get("dbmsCd") : ours.get("dbmsCd"));
        snapshot.put("subjects", mergedSubjects);
        snapshot.put("tables", new ArrayList<>(mergedTables.values()));
        snapshot.put("relations", validRelations);
        return new Result(snapshot, conflicts, warnings, positionDiffs, subjectDiffs);
    }

    // ───────── 두 커밋 비교 (머지와 달리 합치지 않고 무엇이 달라졌는지만 알려 준다) ─────────
    //   [{ kind : TABLE / RELATION / SUBJECT, id, name, state : ADD / DELETE / MODIFY / MOVE, fromView, toView }]
    //   MODIFY = 내용(이름 / 컬럼 / 관계 속성 / 주제 영역 이름 · 색)이 달라짐, MOVE = 위치 / 크기(관계선은 연결점)만 달라짐
    //   fromView / toView 는 충돌 화면과 같은 형식({fields, itemsLabel, items}) 이고, 없던 / 지워진 쪽은 null
    static List<BaseMap> diff(Map<String, Object> from, Map<String, Object> to) {
        List<BaseMap> changes = new ArrayList<>();

        Map<String, Map<String, Object>> fromTables = index(list(from, "tables"), "tableId");
        Map<String, Map<String, Object>> toTables = index(list(to, "tables"), "tableId");
        for (String id : union(toTables, fromTables)) {
            Map<String, Object> f = fromTables.get(id);
            Map<String, Object> t = toTables.get(id);
            String state = diffState(f, t, tableContent(f), tableContent(t), tableLayout(f), tableLayout(t));
            if (state != null) {
                changes.add(change("TABLE", id, tableName(t, f), state, tableView(f), tableView(t)));
            }
        }

        Map<String, Map<String, Object>> fromRelations = index(list(from, "relations"), "relId");
        Map<String, Map<String, Object>> toRelations = index(list(to, "relations"), "relId");
        for (String id : union(toRelations, fromRelations)) {
            Map<String, Object> f = fromRelations.get(id);
            Map<String, Object> t = toRelations.get(id);
            String state = diffState(f, t, relationContent(f), relationContent(t), relationLayout(f), relationLayout(t));
            if (state != null) {
                changes.add(change("RELATION", id, relationName(t, f, null, toTables, fromTables, new HashMap<>()), state,
                        relationView(f, fromTables), relationView(t, toTables)));
            }
        }

        Map<String, Map<String, Object>> fromSubjects = index(list(from, "subjects"), "subjectId");
        Map<String, Map<String, Object>> toSubjects = index(list(to, "subjects"), "subjectId");
        for (String id : union(toSubjects, fromSubjects)) {
            Map<String, Object> f = fromSubjects.get(id);
            Map<String, Object> t = toSubjects.get(id);
            String state = diffState(f, t, subjectContent(f), subjectContent(t), subjectLayout(f), subjectLayout(t));
            if (state != null) {
                changes.add(change("SUBJECT", id, subjectName(t, f, null), state, subjectView(f), subjectView(t)));
            }
        }
        return changes;
    }

    // 한 항목의 변화 : 없다가 생기면 ADD, 있다가 없어지면 DELETE, 내용이 다르면 MODIFY, 배치만 다르면 MOVE, 같으면 null
    private static String diffState(Map<String, Object> f, Map<String, Object> t, Object fc, Object tc, Object fl, Object tl) {
        if (f == null && t == null) return null;
        if (f == null) return "ADD";
        if (t == null) return "DELETE";
        if (!Objects.equals(fc, tc)) return "MODIFY";
        if (!Objects.equals(fl, tl)) return "MOVE";
        return null;
    }

    private static BaseMap change(String kind, String id, String name, String state, BaseMap fromView, BaseMap toView) {
        return new BaseMap().set("kind", kind).set("id", id).set("name", name).set("state", state)
                .set("fromView", fromView).set("toView", toView);
    }

    // ───────── 비교용 값 (같은지만 보면 되므로 비교할 항목만 골라 정규화한다) ─────────
    private static Object tableContent(Map<String, Object> table) {
        if (table == null) return null;
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("tableNm", text(table.get("tableNm")));
        content.put("tableLgcNm", text(table.get("tableLgcNm")));
        content.put("tableDc", text(table.get("tableDc")));
        List<Object> columns = new ArrayList<>();
        for (Map<String, Object> column : list(table, "columns")) {
            Map<String, Object> c = new LinkedHashMap<>();
            for (String key : new String[]{"columnId", "columnNm", "columnLgcNm", "columnDc", "dataType", "dataLen", "pkYn", "nnYn", "uqYn", "aiYn", "fkYn", "defaultVal"}) {
                c.put(key, text(column.get(key)));
            }
            columns.add(c);
        }
        content.put("columns", columns);
        return content;
    }

    private static Object relationContent(Map<String, Object> relation) {
        if (relation == null) return null;
        Map<String, Object> content = new LinkedHashMap<>();
        for (String key : new String[]{"parentTableId", "childTableId", "identifyingYn", "cardinalityCd", "parentOptionalYn"}) {
            content.put(key, text(relation.get(key)));
        }
        List<Object> columns = new ArrayList<>();
        for (Map<String, Object> column : list(relation, "columns")) {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("parentColumnId", text(column.get("parentColumnId")));
            c.put("childColumnId", text(column.get("childColumnId")));
            columns.add(c);
        }
        content.put("columns", columns);
        return content;
    }

    // 주제 영역 충돌 대상 : 이름 / 색
    private static Map<String, Object> subjectContent(Map<String, Object> subject) {
        if (subject == null) return null;
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("subjectNm", text(subject.get("subjectNm")));
        content.put("color", text(subject.get("color")));
        return content;
    }

    // 주제 영역의 위치 / 크기
    private static Map<String, Object> subjectLayout(Map<String, Object> subject) {
        if (subject == null) return null;
        Map<String, Object> layout = new LinkedHashMap<>();
        for (String key : new String[]{"posX", "posY", "width", "height"}) layout.put(key, number(subject.get(key)));
        return layout;
    }

    // 이름 / 색 / 위치 / 크기 전부 (한쪽이 지운 주제 영역을 판단할 때)
    private static Map<String, Object> subjectFull(Map<String, Object> subject) {
        if (subject == null) return null;
        Map<String, Object> full = new LinkedHashMap<>(subjectContent(subject));
        full.putAll(subjectLayout(subject));
        return full;
    }

    private static String subjectName(Map<String, Object> o, Map<String, Object> t, Map<String, Object> b) {
        for (Map<String, Object> subject : java.util.Arrays.asList(o, t, b)) {
            if (subject != null && !text(subject.get("subjectNm")).isEmpty()) return text(subject.get("subjectNm"));
        }
        return "(이름 없음)";
    }

    // 충돌 화면용 내용 : 이름 / 색 두 줄 (컬럼 같은 목록은 없다)
    private static BaseMap subjectView(Map<String, Object> subject) {
        if (subject == null) return null;
        List<BaseMap> fields = new ArrayList<>();
        fields.add(field("이름", text(subject.get("subjectNm"))));
        fields.add(field("색", text(subject.get("color"))));
        return new BaseMap().set("fields", fields).set("itemsLabel", null).set("items", new ArrayList<BaseMap>());
    }

    // 화면에서 직접 만든 주제 영역 : id 는 충돌 id 로 고정하고 이름 / 색만 받는다
    private static Map<String, Object> customSubject(String id, Map<?, ?> custom) {
        Map<String, Object> subject = new LinkedHashMap<>();
        custom.forEach((key, value) -> subject.put(String.valueOf(key), value));
        subject.put("subjectId", id);
        if (text(subject.get("subjectNm")).isEmpty()) {
            throw new IllegalArgumentException("주제 영역 이름을 입력해 주세요.");
        }
        return subject;
    }

    private static Map<String, Object> tableLayout(Map<String, Object> table) {
        if (table == null) return null;
        Map<String, Object> layout = new LinkedHashMap<>();
        layout.put("posX", number(table.get("posX")));
        layout.put("posY", number(table.get("posY")));
        return layout;
    }

    private static Map<String, Object> relationLayout(Map<String, Object> relation) {
        if (relation == null) return null;
        Map<String, Object> layout = new LinkedHashMap<>();
        layout.put("sourceHandle", text(relation.get("sourceHandle")));
        layout.put("targetHandle", text(relation.get("targetHandle")));
        return layout;
    }

    // 배치 정보를 어느 쪽에서 가져올지 : ours 가 base 와 같으면(안 건드렸으면) theirs, 아니면 ours
    private static Map<String, Object> layoutSource(Map<String, Object> b, Map<String, Object> o, Map<String, Object> t,
                                                    java.util.function.Function<Map<String, Object>, Map<String, Object>> layout) {
        Map<String, Object> from;
        if (o != null && t != null) {
            from = Objects.equals(layout.apply(b), layout.apply(o)) ? t : o;
        } else {
            from = o != null ? o : t;
        }
        return layout.apply(from);
    }

    // ───────── 도우미 ─────────
    // 충돌 한 건 : ours / theirs = base 대비 어떻게 바뀌었는가, baseView / oursView / theirsView = 화면에서 나란히 비교할 내용 (없으면 null)
    //   oursData / theirsData = 테이블 충돌일 때 그 쪽 테이블 원본 (화면이 컬럼을 하나씩 골라 합친 결과를 만들 때 쓴다)
    private static BaseMap conflict(String kind, String id, String name, String ours, String theirs,
                                    BaseMap baseView, BaseMap oursView, BaseMap theirsView,
                                    Map<String, Object> oursData, Map<String, Object> theirsData) {
        return new BaseMap().set("kind", kind).set("id", id).set("name", name).set("ours", ours).set("theirs", theirs)
                .set("baseView", baseView).set("oursView", oursView).set("theirsView", theirsView)
                .set("oursData", oursData).set("theirsData", theirsData);
    }

    // 화면에서 직접 만든 테이블 : id 는 충돌 id 로 고정하고, 컬럼은 columnId 가 있는 것만 받는다 (위치는 뒤에서 다시 정한다)
    private static Map<String, Object> customTable(String id, Map<?, ?> custom) {
        Map<String, Object> table = new LinkedHashMap<>();
        custom.forEach((key, value) -> table.put(String.valueOf(key), value));
        table.put("tableId", id);

        List<Map<String, Object>> columns = new ArrayList<>();
        Set<String> columnIds = new HashSet<>();
        for (Map<String, Object> column : list(table, "columns")) {
            String columnId = text(column.get("columnId"));
            if (columnId.isEmpty() || !columnIds.add(columnId)) {
                throw new IllegalArgumentException("직접 합친 테이블의 컬럼이 올바르지 않습니다.");
            }
            columns.add(new LinkedHashMap<>(column));
        }
        table.put("columns", columns);
        return table;
    }

    // ───────── 충돌 화면용 내용 : { fields : [{label, value}], itemsLabel, items : [{key, text}] } ─────────
    //   화면이 base 와 비교해 달라진 줄에 색을 입힐 수 있게, 같은 항목은 늘 같은 label / key 로 만든다
    private static BaseMap field(String label, String value) {
        return new BaseMap().set("label", label).set("value", value);
    }

    private static BaseMap item(String key, String text) {
        return new BaseMap().set("key", key).set("text", text);
    }

    private static BaseMap tableView(Map<String, Object> table) {
        if (table == null) return null;
        List<BaseMap> fields = new ArrayList<>();
        fields.add(field("테이블명", text(table.get("tableNm"))));
        fields.add(field("논리명", text(table.get("tableLgcNm"))));
        fields.add(field("설명", text(table.get("tableDc"))));

        List<BaseMap> items = new ArrayList<>();
        for (Map<String, Object> column : list(table, "columns")) {
            items.add(item(text(column.get("columnId")), columnText(column)));
        }
        return new BaseMap().set("fields", fields).set("itemsLabel", "컬럼").set("items", items);
    }

    private static String columnText(Map<String, Object> column) {
        StringBuilder out = new StringBuilder(text(column.get("columnNm")));
        if (!text(column.get("columnLgcNm")).isEmpty()) out.append(" (").append(text(column.get("columnLgcNm"))).append(")");
        if (!text(column.get("dataType")).isEmpty()) {
            out.append(" · ").append(text(column.get("dataType")));
            if (!text(column.get("dataLen")).isEmpty()) out.append("(").append(text(column.get("dataLen"))).append(")");
        }

        List<String> flags = new ArrayList<>();
        if ("Y".equals(text(column.get("pkYn")))) flags.add("PK");
        if ("Y".equals(text(column.get("nnYn")))) flags.add("NN");
        if ("Y".equals(text(column.get("uqYn")))) flags.add("UQ");
        if ("Y".equals(text(column.get("aiYn")))) flags.add("AI");
        if ("Y".equals(text(column.get("fkYn")))) flags.add("FK");
        if (!flags.isEmpty()) out.append(" · ").append(String.join(" ", flags));

        if (!text(column.get("defaultVal")).isEmpty()) out.append(" · 기본값 ").append(text(column.get("defaultVal")));
        if (!text(column.get("columnDc")).isEmpty()) out.append(" · ").append(text(column.get("columnDc")));
        return out.toString();
    }

    private static BaseMap relationView(Map<String, Object> relation, Map<String, Map<String, Object>> tables) {
        if (relation == null) return null;
        String parentId = text(relation.get("parentTableId"));
        String childId = text(relation.get("childTableId"));
        Map<String, Object> parent = tables.get(parentId);
        Map<String, Object> child = tables.get(childId);

        List<BaseMap> fields = new ArrayList<>();
        fields.add(field("부모 테이블", parent == null ? "(없음)" : tableName(parent)));
        fields.add(field("자식 테이블", child == null ? "(없음)" : tableName(child)));
        fields.add(field("관계", text(relation.get("cardinalityCd"))));
        fields.add(field("식별", "Y".equals(text(relation.get("identifyingYn"))) ? "식별" : "비식별"));
        fields.add(field("부모", "Y".equals(text(relation.get("parentOptionalYn"))) ? "선택" : "필수"));

        List<BaseMap> items = new ArrayList<>();
        for (Map<String, Object> column : list(relation, "columns")) {
            String parentColumnId = text(column.get("parentColumnId"));
            String childColumnId = text(column.get("childColumnId"));
            items.add(item(parentColumnId + ">" + childColumnId,
                    columnName(parent, parentColumnId) + " → " + columnName(child, childColumnId)));
        }
        return new BaseMap().set("fields", fields).set("itemsLabel", "연결 컬럼").set("items", items);
    }

    private static String columnName(Map<String, Object> table, String columnId) {
        for (Map<String, Object> column : list(table, "columns")) {
            if (columnId.equals(text(column.get("columnId")))) return text(column.get("columnNm"));
        }
        return "(없음)";
    }

    // base 대비 이 쪽이 어떻게 바뀌었는가 : ADD / MODIFY / DELETE
    private static String state(Map<String, Object> base, Map<String, Object> side) {
        if (side == null) return "DELETE";
        return base == null ? "ADD" : "MODIFY";
    }

    @SafeVarargs
    private static String tableName(Map<String, Object>... candidates) {
        for (Map<String, Object> table : candidates) {
            if (table != null && !text(table.get("tableNm")).isEmpty()) return text(table.get("tableNm"));
        }
        return "(이름 없음)";
    }

    @SafeVarargs
    private static String tableLabel(Map<String, Object>... candidates) {
        return tableName(candidates);
    }

    private static String relationName(Map<String, Object> o, Map<String, Object> t, Map<String, Object> b,
                                       Map<String, Map<String, Object>> oursTables, Map<String, Map<String, Object>> theirsTables,
                                       Map<String, Map<String, Object>> baseTables) {
        Map<String, Object> relation = o != null ? o : (t != null ? t : b);
        if (relation == null) return "(관계)";
        String parentId = text(relation.get("parentTableId"));
        String childId = text(relation.get("childTableId"));
        return tableName(oursTables.get(parentId), theirsTables.get(parentId), baseTables.get(parentId))
                + " → " + tableName(oursTables.get(childId), theirsTables.get(childId), baseTables.get(childId));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Map<String, Object> source, String key) {
        Object value = source == null ? null : source.get(key);
        return value instanceof List<?> list ? (List<Map<String, Object>>) list : new ArrayList<>();
    }

    private static Map<String, Map<String, Object>> index(List<Map<String, Object>> rows, String idKey) {
        Map<String, Map<String, Object>> map = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) map.put(text(row.get(idKey)), row);
        return map;
    }

    private static Set<String> union(Map<String, ?> first, Map<String, ?> second) {
        Set<String> ids = new LinkedHashSet<>(first.keySet());
        ids.addAll(second.keySet());
        return ids;
    }

    // null → "" , 앞뒤 공백 제거 (화면과 DB 가 null 과 빈 문자열을 섞어 써도 같은 값으로 본다)
    private static String text(Object value) {
        return value == null ? "" : value.toString().trim();
    }

    private static double number(Object value) {
        return value instanceof Number n ? n.doubleValue() : 0;
    }
}
